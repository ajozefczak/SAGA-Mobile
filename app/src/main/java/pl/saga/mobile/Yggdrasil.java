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

    Yggdrasil(Context context) {
        super(context, "Yggdrasil.db", null, 2);
        resolver = context.getContentResolver();
        root = new File(context.getNoBackupFilesDir(), "Yggdrasil");
        root.mkdirs();
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE tracks(id TEXT PRIMARY KEY NOT NULL,title TEXT NOT NULL," +
            "artist TEXT,album TEXT,ms INTEGER NOT NULL,favorite INTEGER NOT NULL DEFAULT 0,kind TEXT,extras TEXT)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.execSQL("ALTER TABLE tracks ADD COLUMN kind TEXT");
        db.execSQL("ALTER TABLE tracks ADD COLUMN extras TEXT");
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

    void remove(String id) {
        if (getWritableDatabase().delete("tracks","id=?",new String[]{id}) == 1)
            { file(id).delete(); file(id+".jpg").delete(); }
    }

    File file(String id) { return new File(root,id); }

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
