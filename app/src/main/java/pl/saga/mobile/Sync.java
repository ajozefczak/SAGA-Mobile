package pl.saga.mobile;

import android.content.Context;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** One sync at a time for the whole app. The page reads state() while SyncService keeps the process alive. */
final class Sync {
    private static final long RESERVE=300L<<20;
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static volatile SyncSource source;
    private static volatile List<SyncSource.Song> songs=Collections.emptyList();
    private static volatile List<SyncSource.Playlist> playlists=Collections.emptyList();
    private static volatile Set<String> present=Collections.emptySet();
    private static volatile String phase="idle",reason="",title="";
    private static volatile int done,total,added,updated,failed;
    private static volatile long bytes,totalBytes;
    /** Tells an open page that the library changed. */
    static volatile Runnable changed;

    static boolean busy(){return phase.equals("scanning")||phase.equals("running");}
    static String title(){return title;}
    static int done(){return done;}
    static int total(){return total;}

    static String state() throws JSONException {
        return new JSONObject().put("phase",phase).put("reason",reason).put("title",title).put("done",done).put("total",total)
            .put("added",added).put("updated",updated).put("failed",failed).put("bytes",bytes).put("totalBytes",totalBytes).toString();
    }
    static synchronized void stop(){SyncSource s=source;if(s!=null)s.stop();}

    private static void end(String next,String why){title="";reason=why;phase=next;}

    static synchronized void scan(Context context,String address,String pin){
        if(busy())return;
        Yggdrasil db=Yggdrasil.get(context);
        SyncSource from=source=new SyncSource(address,pin);
        reason="";done=0;phase="scanning";
        worker.execute(()->{
            try{
                List<SyncSource.Song> found=from.songs(n->done=(int)n);
                playlists=from.playlists();
                present=db.linked();songs=found;
                end("ready","");
            }catch(SyncSource.Stopped e){end("idle","");}
            catch(Exception e){end("idle",e instanceof SyncSource.Lost?e.getMessage():"lost");}
        });
    }

    /** Albums and playlists to choose from. */
    static String summary() throws JSONException {
        Map<String,JSONObject> albums=new LinkedHashMap<>();
        Map<String,SyncSource.Song> byId=new HashMap<>();
        for(SyncSource.Song s:songs){
            byId.put(s.id,s);
            if(s.albumId.isEmpty())continue;
            JSONObject a=albums.get(s.albumId);
            if(a==null)albums.put(s.albumId,a=new JSONObject().put("id",s.albumId).put("name",s.album)
                .put("by",s.albumArtist.isEmpty()&&!s.artists.isEmpty()?s.artists.get(0):s.albumArtist));
            a.put("songs",a.optInt("songs")+1).put("bytes",a.optLong("bytes")+s.bytes());
        }
        JSONArray lists=new JSONArray();
        for(SyncSource.Playlist p:playlists){
            long size=0;int count=0;
            for(String id:p.songs){SyncSource.Song s=byId.get(id);if(s!=null){count++;size+=s.bytes();}}
            if(count>0)lists.put(new JSONObject().put("id",p.id).put("name",p.name).put("songs",count).put("bytes",size));
        }
        return new JSONObject().put("songs",songs.size()).put("playlists",lists).put("albums",new JSONArray(albums.values())).toString();
    }

    static String estimate(Context context,String choice) throws JSONException {
        long size=0;int missing=0;
        List<SyncSource.Song> wanted=SyncSource.select(songs,playlists,new JSONObject(choice));
        for(SyncSource.Song s:wanted)if(!present.contains(s.id)){missing++;size+=s.bytes();}
        long free=Math.max(0,Yggdrasil.get(context).free()-RESERVE);
        return new JSONObject().put("songs",wanted.size()).put("missing",missing).put("bytes",size).put("free",free).toString();
    }

    /** Called by SyncService once it runs in the foreground. */
    static synchronized boolean run(Context context,String address,String pin,String choice,Runnable finished){
        if(busy()||songs.isEmpty())return false;
        Yggdrasil db=Yggdrasil.get(context);
        SyncSource from=source=new SyncSource(address,pin);
        reason="";done=added=updated=failed=0;bytes=totalBytes=0;phase="running";
        worker.execute(()->{
            String next="done",why="";
            try{transfer(db,from,new JSONObject(choice));}
            catch(SyncSource.Stopped e){why="stopped";}
            catch(SyncSource.Lost e){why=e.getMessage();}
            catch(Exception e){why=String.valueOf(e.getMessage()).equals("space")?"space":"failed";}
            try{present=db.linked();}catch(RuntimeException ignored){}
            end(next,why);
            Runnable page=changed;if(page!=null)page.run();
            finished.run();
        });
        return true;
    }

    private static void transfer(Yggdrasil db,SyncSource from,JSONObject choice) throws Exception {
        List<SyncSource.Song> wanted=SyncSource.select(songs,playlists,choice);
        Map<String,Yggdrasil.Link> links=db.links();
        List<SyncSource.Song> missing=new ArrayList<>();
        for(SyncSource.Song s:wanted){
            Yggdrasil.Link link=links.get(s.id);
            if(link==null||link.size!=s.size||!link.unplayable&&!link.present)missing.add(s);
        }
        for(SyncSource.Song s:missing)totalBytes+=s.bytes();
        total=missing.size();

        // Covers repeat for a whole album, so keep the last one.
        String[] lastImage={null};byte[][] lastCover={null};
        Fetch cover=s->{
            if(s.image==null)return null;
            if(!s.image.equals(lastImage[0])){lastCover[0]=from.image(s.image);lastImage[0]=s.image;}
            return lastCover[0];
        };
        long finished=0;
        for(SyncSource.Song s:missing){
            if(from.stopped)throw new SyncSource.Stopped();
            title=s.name;
            File part=db.part(s.id+"-"+s.size);
            if(db.free()-(s.bytes()-part.length())<RESERVE)throw new IOException("space");
            long before=finished;
            try{
                from.audio(s,part,n->bytes=before+Math.min(n,s.bytes()));
                if(db.store(s,part,cover.get(s)))added++;else failed++;
            }catch(SyncSource.Unavailable e){failed++;}
            finished+=s.bytes();bytes=finished;done++;
        }

        // Names, tags and covers that were edited in Jellyfin.
        links=db.links();
        for(SyncSource.Song s:songs){
            Yggdrasil.Link link=links.get(s.id);
            if(link==null||!link.present||link.stamp.equals(s.stamp()))continue;
            if(from.stopped)throw new SyncSource.Stopped();
            title=s.name;db.describe(s,link.track,cover.get(s));updated++;
        }
        // Favorites of every synced song, in both directions.
        // Two Jellyfin items can share one identical file; only the first may decide for the phone track.
        Set<String> decided=new HashSet<>();
        for(SyncSource.Song s:songs){
            Yggdrasil.Link link=links.get(s.id);
            if(link==null||!link.present||!decided.add(link.track))continue;
            boolean result=SyncSource.mergeFavorite(link.phone,s.favorite,link.favorite);
            if(result!=s.favorite){
                try{from.favorite(s.id,result);}catch(SyncSource.Unavailable e){failed++;continue;}
            }
            if(result!=link.phone||link.favorite==null||link.favorite!=result)db.favorite(s.id,link.track,result);
        }
        savePlaylists(db,choice,links);
        db.clearParts();
    }
    private interface Fetch { byte[] get(SyncSource.Song s) throws IOException; }

    private static void savePlaylists(Yggdrasil db,JSONObject choice,Map<String,Yggdrasil.Link> links) throws Exception {
        boolean pick=choice.optString("mode").equals("pick");
        Set<String> chosen=SyncSource.strings(choice.optJSONArray("playlists"));
        JSONArray lists=new JSONArray();
        for(SyncSource.Playlist p:playlists){
            if(pick&&!chosen.contains(p.id))continue;
            JSONArray entries=new JSONArray();
            for(String id:p.songs){
                Yggdrasil.Link link=links.get(id);
                if(link!=null&&link.present)entries.put(link.track);
            }
            if(entries.length()>0)lists.put(new JSONObject().put("id","jf-"+p.id).put("name",p.name).put("ids",entries));
        }
        db.playlists(new JSONObject().put("stamp",System.currentTimeMillis()).put("items",lists).toString());
    }
}
