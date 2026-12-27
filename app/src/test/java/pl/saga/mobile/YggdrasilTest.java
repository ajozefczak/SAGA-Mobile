package pl.saga.mobile;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.media.MediaMetadataRetriever;
import java.io.*;
import java.util.Map;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowMediaMetadataRetriever;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,manifest=Config.NONE)
public class YggdrasilTest {
    private static final String ITEM="a".repeat(32);
    private final Context context=RuntimeEnvironment.getApplication();

    private static JSONObject item() throws JSONException {
        return new JSONObject().put("id",ITEM).put("name","Ember").put("artists",new JSONArray().put("One").put("Two")).put("albumArtist","One")
            .put("album","Saga").put("albumId","b".repeat(32)).put("track",2).put("disc",1).put("year",2020).put("ms",1000).put("size",4).put("image",JSONObject.NULL);
    }
    private static File part(Yggdrasil db,String text) throws IOException {
        File part=db.part("x");
        try(FileOutputStream out=new FileOutputStream(part)){out.write(text.getBytes());}
        ShadowMediaMetadataRetriever.addMetadata(part.getPath(),MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO,"yes");
        ShadowMediaMetadataRetriever.addMetadata(part.getPath(),MediaMetadataRetriever.METADATA_KEY_DURATION,"1000");
        return part;
    }

    @Before public void freshDatabase(){if(Yggdrasil.shared!=null)Yggdrasil.shared.close();Yggdrasil.shared=null;}

    @Test public void upgradesStoresUpdatesAndRemoves() throws Exception {
        // The schema of the first release.
        File path=context.getDatabasePath("Yggdrasil.db");
        path.getParentFile().mkdirs();
        try(SQLiteDatabase old=SQLiteDatabase.openOrCreateDatabase(path,null)){
            old.execSQL("CREATE TABLE tracks(id TEXT PRIMARY KEY NOT NULL,title TEXT NOT NULL,artist TEXT NOT NULL,album TEXT NOT NULL,ms INTEGER NOT NULL,favorite INTEGER NOT NULL DEFAULT 0)");
            old.execSQL("INSERT INTO tracks VALUES('old','Mine','Me','Demo',5,1)");
            old.setVersion(1);
        }
        Yggdrasil db=Yggdrasil.get(context);
        assertEquals("Mine",new JSONArray(db.catalog()).getJSONObject(0).getString("Name"));

        SyncSource.Song song=new SyncSource.Song(item());
        assertTrue(db.store(song,part(db,"song"),new byte[]{1,2}));
        Yggdrasil.Link link=db.links().get(ITEM);
        assertTrue(link.present);assertNull(link.favorite);assertEquals(song.stamp(),link.stamp);
        assertEquals(4,db.file(link.track).length());assertEquals(2,db.file(link.track+".jpg").length());
        JSONObject row=new JSONArray(db.catalog()).getJSONObject(0);
        assertEquals("One, Two",row.getString("Artist"));assertEquals("One",row.getString("AlbumArtist"));
        assertEquals("2",row.getString("Track"));assertEquals("Audio",row.getString("Type"));

        db.favorite(ITEM,link.track,true);
        SyncSource.Song renamed=new SyncSource.Song(item().put("name","Ember II"));
        assertNotEquals(song.stamp(),renamed.stamp());
        db.describe(renamed,link.track,null);
        row=new JSONArray(db.catalog()).getJSONObject(0);
        assertEquals("Ember II",row.getString("Name"));assertTrue(row.getBoolean("Cover"));assertTrue(row.getBoolean("Favorite"));

        // A replaced file takes over the favorite and removes the previous copy.
        String previous=link.track;
        assertTrue(db.store(renamed,part(db,"better song"),null));
        link=db.links().get(ITEM);
        assertNotEquals(previous,link.track);assertTrue(link.phone);assertTrue(link.favorite);
        assertFalse(db.file(previous).exists());
        assertEquals(2,new JSONArray(db.catalog()).length());

        db.remove(link.track);
        assertFalse(db.links().get(ITEM).present);
        assertTrue(db.linked().isEmpty());
        db.playlists("{\"stamp\":1}");
        assertEquals("{\"stamp\":1}",db.playlists());
    }

    @Test public void songsAndroidCannotReadAreRemembered() throws Exception {
        Yggdrasil db=Yggdrasil.get(context);
        String id="c".repeat(32);
        File part=db.part("bad");
        try(FileOutputStream out=new FileOutputStream(part)){out.write(1);}
        assertFalse(db.store(new SyncSource.Song(item().put("id",id)),part,null));
        assertFalse(part.exists());
        Map<String,Yggdrasil.Link> links=db.links();
        assertTrue(links.get(id).unplayable);
    }
}
