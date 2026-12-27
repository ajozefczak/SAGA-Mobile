package pl.saga.mobile;
import org.junit.*;
import static org.junit.Assert.*;

public class UpdaterTest {
    private static final String BASE="https://github.com/ajozefczak/SAGA-Mobile/releases/download/";
    private static final String HASH="sha256:"+"ab".repeat(32);
    private static String release(String tag,String url,String digest){
        return "{\"tag_name\":\""+tag+"\",\"assets\":[{\"name\":\"notes.txt\"},{\"name\":\"SAGA-Mobile.apk\",\"size\":1000,"+
            "\"browser_download_url\":\""+url+"\",\"digest\":\""+digest+"\"}]}";
    }
    @Test public void readsOwnBuild() throws Exception {
        Updater.Release r=Updater.parse(release("build-123",BASE+"build-123/SAGA-Mobile.apk",HASH));
        assertEquals(123,r.build);
        assertEquals(1000,r.size);
        assertEquals("ab".repeat(32),r.sha256);
    }
    @Test public void refusesForeignOrUnverifiableFiles(){
        for(String json:new String[]{
            release("v1",BASE+"v1/SAGA-Mobile.apk",HASH),
            release("build-123","https://example.com/SAGA-Mobile.apk",HASH),
            release("build-123",BASE+"build-122/SAGA-Mobile.apk",HASH),
            release("build-123",BASE+"build-123/SAGA-Mobile.apk",""),
            "{\"tag_name\":\"build-1\",\"assets\":[]}"})
            assertThrows(Exception.class,()->Updater.parse(json));
    }
}
