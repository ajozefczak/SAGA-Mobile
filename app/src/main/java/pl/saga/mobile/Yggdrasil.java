package pl.saga.mobile;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;
import androidx.media3.common.*;
import java.io.*;
import java.util.*;
import static android.media.MediaMetadataRetriever.*;

final class Yggdrasil extends SQLiteOpenHelper {
    private final ContentResolver resolver;
    private final File root;

    Yggdrasil(Context context) {
        super(context, "Yggdrasil.db", null, 1);
        resolver = context.getContentResolver();
        root = new File(context.getNoBackupFilesDir(), "Yggdrasil");
        root.mkdirs();
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE tracks(id TEXT PRIMARY KEY NOT NULL,title TEXT NOT NULL," +
            "artist TEXT,album TEXT,ms INTEGER NOT NULL,favorite INTEGER NOT NULL DEFAULT 0)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Unsupported Yggdrasil version");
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

    boolean add(Uri uri) throws Exception {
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
                row.put("id", id);
                row.put("title", tag(m, METADATA_KEY_TITLE, filename(uri)));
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
            new File(root,id).delete();
    }

    static final class Track {
        final MediaItem item;
        final String title, artist, album;
        final boolean favorite;
        final long ms;

        Track(Cursor c, File root) {
            String id = c.getString(0);
            title = c.getString(1);
            artist = c.getString(2);
            album = c.getString(3);
            ms = c.getLong(4);
            favorite = c.getInt(5) == 1;
            item = new MediaItem.Builder().setMediaId(id).setUri(Uri.fromFile(new File(root,id)))
                .setMediaMetadata(new MediaMetadata.Builder().setTitle(title).setArtist(artist)
                    .setAlbumTitle(album).build()).build();
        }
    }

    List<Track> tracks() {
        List<Track> tracks = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id,title,artist,album,ms,favorite FROM tracks ORDER BY rowid DESC", null)) {
            while (c.moveToNext()) tracks.add(new Track(c, root));
        }
        return tracks;
    }
}
