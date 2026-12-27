package pl.saga.mobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** The desktop's /sync endpoints. No Android classes, so it can be tested against the real desktop server. */
final class SyncSource {
    static final class Song {
        final String id,name,albumArtist,album,albumId,genre,image,imageTag;
        final List<String> artists=new ArrayList<>();
        final int track,disc,year;final long ms,size;final boolean convert,favorite;
        Song(JSONObject o) throws JSONException {
            id=id(o.getString("id"));name=o.getString("name");
            JSONArray list=o.getJSONArray("artists");
            for(int i=0;i<list.length();i++)if(!list.getString(i).trim().isEmpty())artists.add(list.getString(i).trim());
            albumArtist=o.optString("albumArtist");album=o.optString("album");albumId=o.optString("albumId");genre=o.optString("genre");
            image=o.isNull("image")?null:id(o.getString("image"));imageTag=o.optString("imageTag");
            track=o.optInt("track");disc=o.optInt("disc");year=o.optInt("year");
            ms=o.optLong("ms");size=o.optLong("size");convert=o.optBoolean("convert");favorite=o.optBoolean("favorite");
        }
        /** What the download will take; converted songs are 320 kbps, or 40 bytes per millisecond. */
        long bytes(){return convert?ms*40:size;}
        /** Changes when anything the phone copies, apart from the audio, changes. */
        String stamp(){return Integer.toHexString(Arrays.asList(name,artists,albumArtist,album,genre,image,imageTag,track,disc,year).hashCode());}
    }
    static final class Playlist {
        final String id,name;final List<String> songs=new ArrayList<>();
        Playlist(JSONObject o) throws JSONException {
            id=id(o.getString("id"));name=o.getString("name");
            JSONArray list=o.getJSONArray("items");
            for(int i=0;i<list.length();i++)songs.add(list.getString(i));
        }
    }
    /** The pairing is gone or the computer cannot be reached: stop instead of trying every song. */
    static final class Lost extends IOException { Lost(String reason){super(reason);} }
    static final class Stopped extends IOException {}
    static final class Unavailable extends IOException {}

    interface Progress { void at(long bytes); }

    private static String id(String value) throws JSONException {
        if(!value.matches("[0-9a-fA-F-]{32,36}"))throw new JSONException("id");
        return value;
    }

    private final String address,pin;
    private volatile RemoteClient.Response open;
    volatile boolean stopped;
    int pause=2000;
    SyncSource(String address,String pin){this.address=address;this.pin=pin;}

    void stop(){stopped=true;RemoteClient.Response r=open;if(r!=null)r.close();}

    private RemoteClient.Response request(String method,String path,long from,int timeout) throws IOException {
        if(stopped)throw new Stopped();
        RemoteClient.Response r=RemoteClient.open(address,pin,method,path,"",from,timeout);
        open=r;
        if(r.status==403){r.close();throw new Lost("code");}
        return r;
    }
    private interface Call<T>{T run() throws IOException;}
    /** Short Wi-Fi drops are normal during a long sync, so everything is tried a few times. */
    private <T> T retry(Call<T> call) throws IOException {
        for(int attempt=1;;attempt++){
            try{return call.run();}
            catch(Lost|Stopped|Unavailable e){throw e;}
            catch(IOException e){
                if(stopped)throw new Stopped();
                if(attempt==4)throw new Lost("lost");
                try{Thread.sleep((long)pause*attempt);}catch(InterruptedException i){throw new Stopped();}
            }
        }
    }
    private JSONObject json(String path) throws Exception {
        byte[] data=retry(()->{
            // Jellyfin may need a while for a large page.
            try(RemoteClient.Response r=request("GET",path,0,120000)){
                if(r.status==404)throw new Lost("notallowed");
                if(r.status==502)throw new Lost("jellyfin");
                if(r.status!=200)throw new IOException();
                return r.bytes(32<<20);
            }
        });
        return new JSONObject(new String(data,StandardCharsets.UTF_8));
    }

    List<Song> songs(Progress progress) throws Exception {
        Map<String,Song> found=new LinkedHashMap<>();
        for(int start=0;;){
            JSONObject page=json("/sync/tracks/"+start);
            JSONArray items=page.getJSONArray("items");
            for(int i=0;i<items.length();i++){Song s=new Song(items.getJSONObject(i));found.put(s.id,s);}
            progress.at(found.size());
            int next=page.getInt("next");
            if(items.length()==0||next<=start||next>=page.getInt("total"))return new ArrayList<>(found.values());
            start=next;
        }
    }
    List<Playlist> playlists() throws Exception {
        List<Playlist> found=new ArrayList<>();
        JSONArray items=json("/sync/playlists").getJSONArray("items");
        for(int i=0;i<items.length();i++)found.add(new Playlist(items.getJSONObject(i)));
        return found;
    }

    /** Downloads into part, continuing where an earlier attempt or sync stopped. */
    void audio(Song song,File part,Progress progress) throws IOException {
        int[] refused={0};
        retry(()->{
            if(song.convert)part.delete();
            long have=part.length();
            if(!song.convert&&song.size>0&&have==song.size)return null;
            if(have>song.size&&!song.convert){part.delete();have=0;}
            try(RemoteClient.Response r=request("GET","/sync/"+(song.convert?"convert/":"audio/")+song.id,have,60000)){
                if(r.status==404)throw new Unavailable();
                if(r.status==416){part.delete();throw new IOException();}
                if(r.status!=200&&r.status!=206){if(++refused[0]==2)throw new Unavailable();throw new IOException();}
                boolean resume=r.status==206&&have>0;
                if(resume&&!String.valueOf(r.headers.get("content-range")).startsWith("bytes "+have+"-")){part.delete();throw new IOException();}
                long got=0,base=resume?have:0;
                try(OutputStream out=new FileOutputStream(part,resume)){
                    byte[] buf=new byte[1<<16];int n;
                    while((r.length<0||got<r.length)&&(n=r.body.read(buf))>0){
                        if(stopped)throw new Stopped();
                        out.write(buf,0,n);got+=n;progress.at(base+got);
                    }
                }
                if(got==0||r.length>=0&&got!=r.length)throw new EOFException();
            }
            return null;
        });
    }
    byte[] image(String id) throws IOException {
        return retry(()->{
            try(RemoteClient.Response r=request("GET","/sync/image/"+id,0,60000)){
                return r.status==200?r.bytes(8<<20):null;
            }
        });
    }
    void favorite(String id,boolean on) throws IOException {
        retry(()->{
            try(RemoteClient.Response r=request("POST","/sync/"+(on?"favorite/":"unfavorite/")+id,0,30000)){
                if(r.status!=204)throw new Unavailable();
                return null;
            }
        });
    }

    /** Resolves {"mode":"all|favorites|pick","playlists":[ids],"albums":[ids]} to the songs to keep on the phone. */
    static List<Song> select(List<Song> songs,List<Playlist> playlists,JSONObject choice){
        String mode=choice.optString("mode");
        if(mode.equals("all"))return songs;
        Set<String> albums=strings(choice.optJSONArray("albums")),lists=strings(choice.optJSONArray("playlists")),wanted=new HashSet<>();
        for(Playlist p:playlists)if(lists.contains(p.id))wanted.addAll(p.songs);
        List<Song> found=new ArrayList<>();
        for(Song s:songs)
            if(mode.equals("favorites")?s.favorite:mode.equals("pick")&&(wanted.contains(s.id)||albums.contains(s.albumId)&&!s.albumId.isEmpty()))found.add(s);
        return found;
    }
    static Set<String> strings(JSONArray list){
        Set<String> found=new HashSet<>();
        if(list!=null)for(int i=0;i<list.length();i++)found.add(list.optString(i));
        return found;
    }
    /** Three-way merge of a favorite: the side that changed since the last sync wins. */
    static boolean mergeFavorite(boolean phone,boolean desktop,Boolean last){
        if(last==null)return phone||desktop;
        return phone!=last?phone:desktop;
    }
}
