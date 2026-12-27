package pl.saga.mobile;
import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import org.junit.*;
import static org.junit.Assert.*;

public class SyncSourceTest {
    private static String id(int n){return String.format("%032x",n);}
    private static SyncSource.Song song(int n,int album,boolean favorite) throws JSONException {
        return new SyncSource.Song(new JSONObject().put("id",id(n)).put("name","Song "+n).put("artists",new JSONArray().put("A").put(" "))
            .put("albumId",id(album)).put("ms",1000).put("size",5000).put("favorite",favorite).put("image",JSONObject.NULL));
    }
    private static RemoteClient.Response response(String text) throws IOException {
        return new RemoteClient.Response(new Socket(),new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }
    @Test public void selectsFavoritesPlaylistsAndAlbums() throws Exception {
        List<SyncSource.Song> songs=Arrays.asList(song(1,10,true),song(2,10,false),song(3,11,false),song(4,12,false));
        List<SyncSource.Playlist> lists=Collections.singletonList(new SyncSource.Playlist(
            new JSONObject().put("id",id(20)).put("name","Road").put("items",new JSONArray().put(id(3)).put(id(99)))));
        assertEquals(4,SyncSource.select(songs,lists,new JSONObject("{\"mode\":\"all\"}")).size());
        assertEquals(1,SyncSource.select(songs,lists,new JSONObject("{\"mode\":\"favorites\"}")).size());
        assertEquals(0,SyncSource.select(songs,lists,new JSONObject("{\"mode\":\"pick\"}")).size());
        List<SyncSource.Song> picked=SyncSource.select(songs,lists,new JSONObject().put("mode","pick")
            .put("albums",new JSONArray().put(id(10))).put("playlists",new JSONArray().put(id(20))));
        assertEquals(Arrays.asList(songs.get(0),songs.get(1),songs.get(2)),picked);
        assertEquals(Collections.singletonList("A"),songs.get(0).artists);
    }
    @Test public void changedSideWinsForFavorites(){
        assertTrue(SyncSource.mergeFavorite(true,false,null));
        assertTrue(SyncSource.mergeFavorite(true,false,false));
        assertFalse(SyncSource.mergeFavorite(false,true,true));
        assertTrue(SyncSource.mergeFavorite(false,true,false));
        assertFalse(SyncSource.mergeFavorite(true,false,true));
    }
    @Test public void readsResponsesAndNoticesCutOnes() throws Exception {
        RemoteClient.Response r=response("HTTP/1.0 206 Partial Content\r\nContent-Length: 3\r\nContent-Range: bytes 5-7/8\r\n\r\nabc");
        assertEquals(206,r.status);
        assertEquals("bytes 5-7/8",r.headers.get("content-range"));
        assertEquals("abc",new String(r.bytes(10),StandardCharsets.UTF_8));
        assertThrows(EOFException.class,()->response("HTTP/1.0 200 OK\r\nContent-Length: 9\r\n\r\nabc").bytes(10));
        assertThrows(IOException.class,()->response("nonsense\r\n\r\n"));
        assertThrows(IOException.class,()->RemoteClient.open("8.8.8.8:80","12345678","GET","/","",0,100));
    }
}
