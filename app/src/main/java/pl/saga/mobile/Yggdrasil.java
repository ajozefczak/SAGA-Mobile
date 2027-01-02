package pl.saga.mobile;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.*;
import java.util.*;
import static android.media.MediaMetadataRetriever.*;

final class Yggdrasil extends SQLiteOpenHelper {
    private final ContentResolver resolver;
    private final File root;

    static Yggdrasil shared;
    /** The page and the sync service write at the same time, so they must share one connection. */
    static synchronized Yggdrasil get(Context context){
        if(shared==null)shared=new Yggdrasil(context.getApplicationContext());
        return shared;
    }

    private Yggdrasil(Context context) {
        super(context, "Yggdrasil.db", null, 3);
        resolver = context.getContentResolver();
        root = new File(context.getNoBackupFilesDir(), "Yggdrasil");
        root.mkdirs();
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE tracks(id TEXT PRIMARY KEY NOT NULL,title TEXT NOT NULL," +
            "artist TEXT,album TEXT,ms INTEGER NOT NULL,favorite INTEGER NOT NULL DEFAULT 0,kind TEXT,extras TEXT)");
        links(db);
    }

    /** Jellyfin item to phone track. An empty track marks a file this phone cannot read. */
    private static void links(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE links(item TEXT PRIMARY KEY NOT NULL,track TEXT NOT NULL,stamp TEXT NOT NULL,size INTEGER NOT NULL,favorite INTEGER)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE tracks ADD COLUMN kind TEXT");
            db.execSQL("ALTER TABLE tracks ADD COLUMN extras TEXT");
        }
        if (oldVersion < 3) links(db);
    }

    private String filename(Uri uri) {
        String key = OpenableColumns.DISPLAY_NAME;
        try (Cursor c = resolver.query(uri, new String[]{key}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (RuntimeException ignored) {}
        return "Bez tytułu";
    }

    private String tag(MediaMetadataRetriever m, int key, String fallback) {
        String value = m.extractMetadata(key);
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }

    boolean add(Uri uri, String kind) throws Exception {
        return add(uri,kind,null);
    }

    boolean add(Uri uri, String kind,String source) throws Exception {
        File temp = File.createTempFile("track-", ".part", root);
        try {
            String id;
            try (InputStream input = resolver.openInputStream(uri)) {
                if (input == null) throw new IOException();
                id = AudioCopy.copy(input, temp);
            }
            SQLiteDatabase db = getWritableDatabase();
            File target = new File(root, id);
            boolean exists;
            try (Cursor c = db.rawQuery("SELECT id FROM tracks WHERE id=?", new String[]{id})) {
                exists = c.moveToFirst();
            }
            if (exists && target.isFile()) return false;
            ContentValues row = new ContentValues();
            MediaMetadataRetriever m = new MediaMetadataRetriever();
            try {
                m.setDataSource(temp.getPath());
                if (!"yes".equals(m.extractMetadata(METADATA_KEY_HAS_AUDIO))) throw new IOException();
                if (!kind.equals("Audio") && !"yes".equals(m.extractMetadata(METADATA_KEY_HAS_VIDEO))) throw new IOException();
                row.put("id", id);
                row.put("kind",kind);
                org.json.JSONObject data=new org.json.JSONObject();
                data.put("Year",tag(m,METADATA_KEY_YEAR,""));
                data.put("Genre",tag(m,METADATA_KEY_GENRE,""));
                data.put("Track",tag(m,METADATA_KEY_CD_TRACK_NUMBER,""));
                data.put("Bitrate",tag(m,METADATA_KEY_BITRATE,""));
                data.put("Mime",tag(m,METADATA_KEY_MIMETYPE,""));
                data.put("Added",System.currentTimeMillis());
                if (android.os.Build.VERSION.SDK_INT>=31) data.put("Rate",tag(m,METADATA_KEY_SAMPLERATE,""));
                try {
                    byte[] image=m.getEmbeddedPicture();
                    if(image!=null && image.length<12000000){
                        try(FileOutputStream file=new FileOutputStream(new File(root,id+".jpg"))){file.write(image);}
                        data.put("Cover",true);
                    }
                } catch (Exception ignored) {}
                row.put("extras",data.toString());
                row.put("title", tag(m, METADATA_KEY_TITLE, source==null?filename(uri):source));
                row.put("artist", tag(m, METADATA_KEY_ARTIST, "Nieznany wykonawca"));
                row.put("album", tag(m, METADATA_KEY_ALBUM, "Bez albumu"));
                row.put("ms", Long.parseLong(tag(m, METADATA_KEY_DURATION, "0")));
            } finally { m.release(); }
            if (!temp.renameTo(target)) throw new IOException();
            try {
                if (!exists) db.insertOrThrow("tracks", null, row);
            } catch (RuntimeException e) {
                target.delete();
                throw e;
            }
            return true;
        } finally { temp.delete(); }
    }

    void favorite(String id) {
        getWritableDatabase().execSQL("UPDATE tracks SET favorite=1-favorite WHERE id=?", new Object[]{id});
    }

    boolean isFavorite(String id) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT favorite FROM tracks WHERE id=?",new String[]{id})){
            return c.moveToFirst()&&c.getInt(0)==1;
        }
    }

    void remove(String id) {
        if (getWritableDatabase().delete("tracks","id=?",new String[]{id}) == 1)
            { file(id).delete(); file(id+".jpg").delete(); }
    }

    File file(String id) { return new File(root,id); }

    // ---- sync with the computer ----
    static final class Link {
        String track,stamp;long size;boolean present,unplayable,phone;
        /** Favorite at the last sync, or null before the first one. */
        Boolean favorite;
    }
    long free(){return root.getUsableSpace();}
    File part(String name){return new File(root,"sync-"+name+".part");}
    void clearParts(){
        File[] old=root.listFiles((dir,name)->name.startsWith("sync-")&&name.endsWith(".part"));
        if(old!=null)for(File f:old)f.delete();
    }
    Map<String,Link> links(){
        Map<String,Link> found=new HashMap<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT l.item,l.track,l.stamp,l.size,l.favorite,t.favorite FROM links l LEFT JOIN tracks t ON t.id=l.track",null)){
            while(c.moveToNext()){
                Link l=new Link();
                l.track=c.getString(1);l.stamp=c.getString(2);l.size=c.getLong(3);
                l.favorite=c.isNull(4)?null:c.getInt(4)==1;
                l.present=!c.isNull(5);l.phone=c.getInt(5)==1;l.unplayable=l.track.isEmpty();
                found.put(c.getString(0),l);
            }
        }
        return found;
    }
    Set<String> linked(){
        Set<String> found=new HashSet<>();
        for(Map.Entry<String,Link> e:links().entrySet())if(e.getValue().present||e.getValue().unplayable)found.add(e.getKey());
        return found;
    }
    private void link(SyncSource.Song s,String track){
        ContentValues row=new ContentValues();
        row.put("item",s.id);row.put("track",track);row.put("stamp",s.stamp());row.put("size",s.size);
        SQLiteDatabase db=getWritableDatabase();
        if(db.update("links",row,"item=?",new String[]{s.id})==0)db.insertOrThrow("links",null,row);
    }

    /** Moves a finished download into the library. False when Android cannot read the file. */
    boolean store(SyncSource.Song s,File part,byte[] cover) throws Exception {
        org.json.JSONObject data=new org.json.JSONObject();
        long ms;
        MediaMetadataRetriever m=new MediaMetadataRetriever();
        try{
            m.setDataSource(part.getPath());
            if(!"yes".equals(m.extractMetadata(METADATA_KEY_HAS_AUDIO)))throw new IOException();
            ms=Long.parseLong(tag(m,METADATA_KEY_DURATION,"0"));
            data.put("Bitrate",tag(m,METADATA_KEY_BITRATE,"")).put("Mime",tag(m,METADATA_KEY_MIMETYPE,""));
            if(android.os.Build.VERSION.SDK_INT>=31)data.put("Rate",tag(m,METADATA_KEY_SAMPLERATE,""));
        }catch(IOException|RuntimeException e){
            part.delete();
            // A converted stream may just have been cut short; anything else will not improve by trying again.
            if(!s.convert)link(s,"");
            return false;
        }finally{m.release();}
        if(s.convert&&s.ms-ms>3000+s.ms/50){part.delete();return false;}
        String id=AudioCopy.hash(part);
        File target=file(id);
        if(target.isFile())part.delete();
        else if(!part.renameTo(target))throw new IOException();
        Link old=links().get(s.id);
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            boolean exists;
            try(Cursor c=db.rawQuery("SELECT id FROM tracks WHERE id=?",new String[]{id})){exists=c.moveToFirst();}
            if(!exists){
                ContentValues row=new ContentValues();
                row.put("id",id);row.put("kind","Audio");row.put("title",s.name);row.put("artist","");row.put("album","");row.put("ms",ms>0?ms:s.ms);
                row.put("extras",data.put("Added",System.currentTimeMillis()).toString());
                if(old!=null&&old.phone)row.put("favorite",1);
                db.insertOrThrow("tracks",null,row);
            }
            describe(s,id,cover);
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        // The file was replaced in Jellyfin: drop the previous copy unless another song still uses it.
        if(old!=null&&old.present&&!old.track.equals(id)){
            try(Cursor c=db.rawQuery("SELECT 1 FROM links WHERE track=?",new String[]{old.track})){
                if(!c.moveToFirst())remove(old.track);
            }
        }
        return true;
    }
    /** Copies names, tags and cover from Jellyfin. */
    void describe(SyncSource.Song s,String id,byte[] cover) throws Exception {
        SQLiteDatabase db=getWritableDatabase();
        org.json.JSONObject data;
        try(Cursor c=db.rawQuery("SELECT extras FROM tracks WHERE id=?",new String[]{id})){
            data=new org.json.JSONObject(c.moveToFirst()&&!c.isNull(0)?c.getString(0):"{}");
        }
        String artist=s.artists.isEmpty()?"Unknown artist":String.join(", ",s.artists);
        data.put("Year",s.year>0?String.valueOf(s.year):"").put("Genre",s.genre).put("Track",s.track>0?String.valueOf(s.track):"")
            .put("Disc",s.disc).put("AlbumArtist",s.albumArtist).put("Artists",new org.json.JSONArray(s.artists));
        if(cover!=null&&cover.length>0){
            try(FileOutputStream out=new FileOutputStream(file(id+".jpg"))){out.write(cover);}
            data.put("Cover",true);
        }
        ContentValues row=new ContentValues();
        row.put("title",s.name);row.put("artist",artist);row.put("album",s.album.isEmpty()?"Unknown album":s.album);
        row.put("extras",data.toString());
        db.update("tracks",row,"id=?",new String[]{id});
        link(s,id);
    }
    void favorite(String item,String track,boolean on){
        SQLiteDatabase db=getWritableDatabase();
        db.execSQL("UPDATE tracks SET favorite=? WHERE id=?",new Object[]{on?1:0,track});
        db.execSQL("UPDATE links SET favorite=? WHERE item=?",new Object[]{on?1:0,item});
    }
    void playlists(String json) throws IOException {
        File temp=file("playlists.part");
        try(FileOutputStream out=new FileOutputStream(temp)){out.write(json.getBytes("UTF-8"));}
        if(!temp.renameTo(file("playlists.json")))throw new IOException();
    }
    String playlists() throws IOException {
        File saved=file("playlists.json");
        if(!saved.isFile())return "";
        try(InputStream in=new FileInputStream(saved)){
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))>0)out.write(buf,0,n);
            return out.toString("UTF-8");
        }
    }

    String mime(String id) throws Exception {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT extras FROM tracks WHERE id=?",new String[]{id})){
            if(c.moveToFirst()&&!c.isNull(0)){
                String type=new org.json.JSONObject(c.getString(0)).optString("Mime");
                if(type.contains("/"))return type;
            }
        }
        return "audio/mpeg";
    }

    String catalog() throws Exception {
        org.json.JSONArray list=new org.json.JSONArray();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,title,artist,album,ms,favorite,kind,extras FROM tracks ORDER BY rowid DESC",null)){
            while(c.moveToNext()){
                org.json.JSONObject row=new org.json.JSONObject(c.isNull(7)?"{}":c.getString(7));
                row.put("Id",c.getString(0)).put("Name",c.getString(1)).put("Artist",c.getString(2))
                    .put("Album",c.getString(3)).put("RunTimeTicks",c.getLong(4)*10000L)
                    .put("Favorite",c.getInt(5)==1).put("Type",c.isNull(6)?"Audio":c.getString(6));
                list.put(row);
            }
        }
        return list.toString();
    }
}
