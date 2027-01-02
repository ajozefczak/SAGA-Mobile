package pl.saga.mobile;

import android.annotation.SuppressLint;
import android.app.*;
import android.content.*;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.*;
import android.webkit.*;
import android.widget.FrameLayout;
import android.widget.Toast;
import androidx.media3.common.*;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public final class LibraryActivity extends Activity {
    static final String ORIGIN="https://saga.invalid";
    static final ExecutorService io=Executors.newSingleThreadExecutor();
    WebView web;
    FrameLayout frame;
    Yggdrasil db;
    private final Runnable librarySynced=()->js("Ygg.synced()");
    private final Playback.Listener songFavorite=(id,on)->js("Ygg.favorite('"+id+"',"+on+")");
    ValueCallback<Uri[]> picks;
    String kind;
    MediaController controller;
    ListenableFuture<MediaController> pending;
    boolean background;
    private Updater.Release update;
    private final ExecutorService updates=Executors.newSingleThreadExecutor();
    private final BroadcastReceiver installStatus=new BroadcastReceiver(){
        @SuppressWarnings("deprecation")
        @Override public void onReceive(Context c,Intent i){
            if(!Updater.TOKEN.equals(i.getStringExtra("token")))return;
            int status=i.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
            if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
                Intent confirm=i.getParcelableExtra(Intent.EXTRA_INTENT);
                if(confirm==null){updateFailed("install");return;}
                js("window.sagaUpdate?.({type:'confirm'})");
                startActivity(confirm);
            }else if(status==PackageInstaller.STATUS_FAILURE_ABORTED)updateFailed("cancelled");
            else if(status==PackageInstaller.STATUS_FAILURE_CONFLICT||status==PackageInstaller.STATUS_FAILURE_INCOMPATIBLE)updateFailed("conflict");
            else if(status!=PackageInstaller.STATUS_SUCCESS)updateFailed("install");
        }
    };

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        db=Yggdrasil.get(this);
        Sync.changed=librarySynced;
        Playback.favorites=songFavorite;
        // Without it Android hides the SAGA player in the notification panel, and its own media card is shown instead.
        if(Build.VERSION.SDK_INT>=33&&state==null&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},4);
        IntentFilter filter=new IntentFilter(Updater.ACTION);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(installStatus,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerUnprotected(filter);
        web=new WebView(this);
        web.setBackgroundColor(0xff111513);
        // WebView ignores its own padding, so the bars and the keyboard are kept clear by a frame around it.
        frame=new FrameLayout(this);
        frame.setBackgroundColor(0xff111513);
        frame.addView(web,new FrameLayout.LayoutParams(-1,-1));
        frame.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i.consumeSystemWindowInsets();
        });
        setContentView(frame);
        paintBars(0xff111513);
        WebSettings settings=web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        web.addJavascriptInterface(new Bridge(),"Vault");
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){ return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest req){
                try {return resource(req);}
                catch(Exception e){return new WebResourceResponse("text/plain","utf-8",404,"Not found",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
            }
        });
        web.setWebChromeClient(new WebChromeClient(){
            @Override public boolean onShowFileChooser(WebView w,ValueCallback<Uri[]> cb,FileChooserParams params){
                if(picks!=null)picks.onReceiveValue(null);
                picks=cb;
                Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_LOCAL_ONLY,true).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,params.getMode()==FileChooserParams.MODE_OPEN_MULTIPLE);
                startActivityForResult(i,2);return true;
            }
        });
        pending=new MediaController.Builder(this,new SessionToken(this,new ComponentName(this,Playback.class))).buildAsync();
        pending.addListener(()->{
            try{controller=pending.get();}catch(Exception ignored){}
            // After Android closed this screen, the music may still be playing from before.
            if(controller!=null&&!background)js("Ygg.wake()");
        },this::runOnUiThread);
        web.loadUrl(ORIGIN+"/index.html");
    }

    private WebResourceResponse resource(WebResourceRequest req) throws Exception {
        Uri uri=req.getUrl();
        if(!"saga.invalid".equals(uri.getHost())||!"https".equals(uri.getScheme()))throw new IOException();
        String path=uri.getPath().substring(1);
        if(path.equals("catalog"))return new WebResourceResponse("application/json","UTF-8",
            new ByteArrayInputStream(db.catalog().getBytes("UTF-8")));
        if(path.matches("(Audio|Videos)/[a-f0-9]{64}/.*")||path.matches("Items/[a-zA-Z0-9-]{1,90}/Images/.*")){
            String id=path.split("/")[1];
            boolean image=path.startsWith("Items/");
            File file=db.file(id+(image?".jpg":""));
            FileInputStream stream=new FileInputStream(file);
            long size=file.length(),start=0,end=size-1;
            String range=req.getRequestHeaders().get("Range");
            if(range==null)range=req.getRequestHeaders().get("range");
            boolean partial=range!=null&&range.matches("bytes=[0-9]+-[0-9]*");
            if(partial){
                String[] spans=range.substring(6).split("-");
                start=Long.parseLong(spans[0]);
                if(spans.length>1)end=Math.min(end,Long.parseLong(spans[1]));
                if(start>end){stream.close();throw new IOException();}
                stream.getChannel().position(start);
            }
            Map<String,String> headers=new HashMap<>();
            headers.put("Accept-Ranges","bytes");
            headers.put("Content-Length",Long.toString(end-start+1));
            if(partial)headers.put("Content-Range","bytes "+start+"-"+end+"/"+size);
            return new WebResourceResponse(image?"image/jpeg":db.mime(id),null,partial?206:200,partial?"Partial Content":"OK",headers,stream);
        }
        if(!path.matches("[A-Za-z0-9_-]+[.](html|js|css|svg|woff2)"))throw new IOException();
        String mime=path.endsWith(".js")?"application/javascript":path.endsWith(".css")?"text/css":path.endsWith(".svg")?"image/svg+xml":path.endsWith(".woff2")?"font/woff2":"text/html";
        return new WebResourceResponse(mime,path.endsWith(".woff2")?null:"UTF-8",getAssets().open(path));
    }

    /** All Saga themes are dark, so the system icons stay light. */
    private void paintBars(int color){
        frame.setBackgroundColor(color);web.setBackgroundColor(color);
        getWindow().setStatusBarColor(color);getWindow().setNavigationBarColor(color);
    }

    private void js(String script){
        runOnUiThread(()->{if(!isDestroyed())web.evaluateJavascript(script,null);});
    }
    /** Before Android 13 any app can reach this receiver, which is why it checks Updater.TOKEN. */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerUnprotected(IntentFilter filter){
        registerReceiver(installStatus,filter);
    }
    private void updateFailed(String reason){js("window.sagaUpdate?.({type:'failed',reason:'"+reason+"'})");}
    void notice(String text){
        runOnUiThread(()->Toast.makeText(this,text,Toast.LENGTH_LONG).show());
    }
    private final ExecutorService remote=Executors.newSingleThreadExecutor();
    private final class Bridge {
        @JavascriptInterface public void send(String addr,String code,String cmd,int seq){
            remote.execute(()->{
                String data;
                try{data=JSONObject.quote(RemoteClient.send(addr,code,cmd));}
                catch(Exception e){data="null";}
                js("window.pairResult?.("+seq+","+data+")");
            });
        }
        @JavascriptInterface public void pick(String type){
            if(!Arrays.asList("Audio","MusicVideo","Video").contains(type))return;
            runOnUiThread(()->{
                kind=type;
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .setType(type.equals("Audio")?"audio/*":"video/*")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true),1);
            });
        }
        @JavascriptInterface public void download(String url,String type){
            if(!Arrays.asList("Audio","MusicVideo","Video").contains(type))return;
            runOnUiThread(()->new AlertDialog.Builder(LibraryActivity.this).setTitle("Import · Yggdrasil")
                .setMessage(url+"\n"+type).setNegativeButton("Anuluj",null)
                .setPositiveButton("Importuj",(d,w)->{
                    notice("Importowanie…");
                    io.execute(()->{
                        try{
                            boolean added=Online.get(LibraryActivity.this,db,url,type);
                            notice(added?"Dodano do Yggdrasil":"Plik już istnieje");
                            js("Ygg.reload()");
                        }catch(Exception e){notice("Nie udało się zaimportować. Sprawdź adres i połączenie.");}
                    });
                }).show());
        }
        @JavascriptInterface public void remove(String id){
            if(!id.matches("[0-9a-f]{64}"))return;
            runOnUiThread(()->new AlertDialog.Builder(LibraryActivity.this).setTitle("Usunąć kopię z Yggdrasil?")
                .setMessage("Oryginał pozostanie na miejscu.").setNegativeButton("Anuluj",null)
                .setPositiveButton("Usuń",(d,w)->io.execute(()->{db.remove(id);js("location.reload()");})).show());
        }
        @JavascriptInterface public void fav(String id){db.favorite(id);}
        @JavascriptInterface public boolean cover(String id,String data){
            if(!id.matches("[a-zA-Z0-9-]{1,90}")||data.length()>7500000)return false;
            try(FileOutputStream file=new FileOutputStream(db.file(id+".jpg"))){
                file.write(android.util.Base64.decode(data,0));return true;
            }catch(Exception e){return false;}
        }
        @JavascriptInterface public void syncScan(String address,String code){Sync.scan(LibraryActivity.this,address,code);}
        @JavascriptInterface public String syncState() throws JSONException {return Sync.state();}
        @JavascriptInterface public String syncSummary() throws JSONException {return Sync.summary();}
        @JavascriptInterface public String syncEstimate(String choice) throws JSONException {return Sync.estimate(LibraryActivity.this,choice);}
        @JavascriptInterface public String syncedPlaylists() throws IOException {return db.playlists();}
        @JavascriptInterface public void syncStop(){Sync.stop();}
        @JavascriptInterface public void syncStart(String address,String code,String choice){
            runOnUiThread(()->{
                // Only the progress notification depends on this; the sync runs either way.
                if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},3);
                SyncService.start(LibraryActivity.this,address,code,choice);
            });
        }
        @JavascriptInterface public String version(){
            try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "";}
        }
        @JavascriptInterface public void checkUpdate(){
            updates.execute(()->{
                try{
                    Updater.Release found=Updater.latest();
                    boolean available=found.build>Updater.installed(LibraryActivity.this);
                    update=available?found:null;
                    js("window.sagaUpdate?.({type:'checked',available:"+available+",latest:'0.3."+found.build+"',mb:"+((found.size+(1<<19))>>20)+"})");
                }catch(Exception e){updateFailed("check");}
            });
        }
        @JavascriptInterface public void installUpdate(){
            updates.execute(()->{
                Updater.Release target=update;
                if(target==null){updateFailed("check");return;}
                if(!Updater.allowed(LibraryActivity.this)){
                    updateFailed("permission");
                    runOnUiThread(()->startActivity(Updater.permission(LibraryActivity.this)));
                    return;
                }
                File file;
                try{file=Updater.download(LibraryActivity.this,target,n->js("window.sagaUpdate?.({type:'progress',percent:"+n+"})"));}
                catch(Exception e){updateFailed("download");return;}
                try{Updater.install(LibraryActivity.this,file);}catch(Exception e){updateFailed("install");}
            });
        }
        @JavascriptInterface public void bars(String color){
            if(color==null||!color.matches("#[0-9a-fA-F]{6}"))return;
            runOnUiThread(()->{if(!isDestroyed())paintBars(android.graphics.Color.parseColor(color));});
        }
        @JavascriptInterface public void quit(){runOnUiThread(()->moveTaskToBack(true));}
        @JavascriptInterface public void handoff(String queue,int index,long position,boolean repeat){
            runOnUiThread(()->{
                if(controller==null)return;
                try{
                    JSONArray list=new JSONArray(queue);
                    List<MediaItem> items=new ArrayList<>();
                    for(int i=0;i<list.length();i++){
                        JSONObject t=list.getJSONObject(i);
                        String id=t.getString("Id");
                        if(!id.matches("[a-f0-9]{64}"))return;
                        File cover=db.file(id+".jpg");
                        items.add(new MediaItem.Builder().setMediaId(id).setUri(Uri.fromFile(db.file(id)))
                            .setMediaMetadata(new MediaMetadata.Builder().setTitle(t.optString("Name")).setArtist(t.optString("Artist"))
                                .setAlbumTitle(t.optString("Album")).setArtworkUri(cover.isFile()?Uri.fromFile(cover):null).build()).build());
                    }
                    controller.setMediaItems(items,index,position);
                    controller.setRepeatMode(repeat?Player.REPEAT_MODE_ONE:Player.REPEAT_MODE_OFF);
                    controller.prepare();controller.play();
                }catch(Exception e){notice("Błąd odtwarzania w tle");}
            });
        }
        /** What the background player is playing, or empty. The page reads it while it gets ready to take over. */
        @JavascriptInterface public String background(){
            return onUi(()->{
                if(background||controller==null||controller.getCurrentMediaItem()==null)return "";
                // Swiping the player away stops it without clearing the queue.
                int state=controller.getPlaybackState();
                boolean stopped=state==Player.STATE_ENDED||state==Player.STATE_IDLE&&controller.getPlayerError()==null;
                return new JSONObject().put("id",controller.getCurrentMediaItem().mediaId)
                    .put("index",controller.getCurrentMediaItemIndex()).put("ms",controller.getCurrentPosition())
                    .put("playing",controller.getPlayWhenReady()&&!stopped)
                    .put("repeat",controller.getRepeatMode()==Player.REPEAT_MODE_ONE).toString();
            });
        }
        @JavascriptInterface public String backgroundQueue(){
            return onUi(()->{
                JSONArray ids=new JSONArray();
                if(controller!=null)for(int i=0;i<controller.getMediaItemCount();i++)ids.put(controller.getMediaItemAt(i).mediaId);
                return ids.toString();
            });
        }
        @JavascriptInterface public void release(){
            runOnUiThread(()->{if(controller!=null){controller.pause();controller.clearMediaItems();}});
        }
        /** The media controller may only be used on the main thread, which never waits for the page. */
        private String onUi(Callable<String> read){
            FutureTask<String> task=new FutureTask<>(read);
            runOnUiThread(task);
            try{return task.get(2,TimeUnit.SECONDS);}catch(Exception e){return "";}
        }
    }

    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==2&&picks!=null){
            picks.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result,data));picks=null;return;
        }
        if(request!=1||result!=RESULT_OK||data==null||kind==null)return;
        Set<Uri> uris=new LinkedHashSet<>();
        if(data.getData()!=null)uris.add(data.getData());
        ClipData clips=data.getClipData();
        if(clips!=null)for(int i=0;i<clips.getItemCount();i++)uris.add(clips.getItemAt(i).getUri());
        String type=kind;
        io.execute(()->{
            int ok=0,duplicate=0,bad=0;
            for(Uri uri:uris){
                if(!"content".equals(uri.getScheme())){bad++;continue;}
                js("Ygg.progress("+(ok+duplicate+bad+1)+","+uris.size()+")");
                try{if(db.add(uri,type))ok++;else duplicate++;}catch(Exception e){bad++;}
            }
            notice("Dodano: "+ok+" · Duplikaty: "+duplicate+" · Błędy: "+bad);
            js("Ygg.reload()");
        });
    }

    @Override public void onBackPressed(){js("Ygg.back()");}
    @Override protected void onPause(){
        background=true;
        if(controller!=null)js("Ygg.sleep()");
        super.onPause();
    }
    @Override protected void onResume(){
        super.onResume();background=false;
        if(controller!=null)js("Ygg.wake()");
    }
    @Override protected void onDestroy(){
        if(pending!=null)MediaController.releaseFuture(pending);
        unregisterReceiver(installStatus);
        updates.shutdownNow();remote.shutdownNow();web.destroy();if(Sync.changed==librarySynced)Sync.changed=null;if(Playback.favorites==songFavorite)Playback.favorites=null;
        super.onDestroy();
    }
}
