package pl.saga.mobile;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import java.util.*;
import java.util.concurrent.*;
import pl.saga.mobile.Yggdrasil.Track;

public final class LibraryActivity extends Activity {
    private static final ExecutorService io = Executors.newSingleThreadExecutor();
    private static final int MINT=0xffc7ecac, INK=0xff101613, MUTED=0xffa4b3ad, WHITE=0xfff0f3ea;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Yggdrasil library;
    private MediaController player;
    private ListenableFuture<MediaController> pending;
    private List<Track> all = new ArrayList<>(), shown = new ArrayList<>();
    private boolean favorites;
    private TextView status, playing, toggle, elapsed, filter, add, empty;
    private EditText search;
    private SeekBar seek;
    private Rows rows;
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout box(boolean vertical) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    private void expand(LinearLayout l, View v) {
        boolean col = l.getOrientation()==LinearLayout.VERTICAL;
        l.addView(v,new LinearLayout.LayoutParams(col?-1:0,col?0:-2,1));
    }
    private TextView label(String name, int size, int color) {
        TextView t = new TextView(this);
        t.setText(name); t.setTextSize(size); t.setTextColor(color);
        t.setPadding(0,dp(4),0,dp(4));
        t.setSingleLine(); t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }
    private TextView button(String title, String hint, Runnable action) {
        TextView t=label(title,16,MINT);
        t.setContentDescription(hint);
        t.setGravity(Gravity.CENTER); t.setMinWidth(dp(48)); t.setMinHeight(dp(48));
        t.setOnClickListener(v->action.run());
        return t;
    }
    private void card(View v,int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color); bg.setCornerRadius(dp(18)); v.setBackground(bg);
        v.setPadding(dp(13),dp(6),dp(13),dp(6));
    }
    private String clock(long ms) {
        return String.format(Locale.ROOT,"%d:%02d",ms/60000,ms/1000%60);
    }
    private void toast(String msg) { Toast.makeText(this,msg,Toast.LENGTH_SHORT).show(); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        library = new Yggdrasil(getApplicationContext());
        LinearLayout page=box(true);
        page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xff223b33,INK,0xff0c100e}));
        page.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(dp(18)+i.getSystemWindowInsetLeft(),dp(12)+i.getSystemWindowInsetTop(),
                dp(18)+i.getSystemWindowInsetRight(),dp(12)+i.getSystemWindowInsetBottom());
            return i;
        });
        setContentView(page);
        page.addView(label("ᛉ   S A G A     /     Y G G D R A S I L",12,MINT));
        LinearLayout bar=box(false);
        TextView heading=label("Biblioteka",32,WHITE);
        heading.setTypeface(Typeface.SERIF);
        expand(bar,heading);
        add=button("＋ Import","Importuj muzykę",this::pick);
        card(add,MINT); add.setTextColor(INK); bar.addView(add); page.addView(bar);
        status=label("Wczytywanie…",13,MUTED); page.addView(status);
        LinearLayout tools=box(false);
        search=new EditText(this);
        search.setSingleLine();search.setTextSize(15);search.setMinHeight(dp(48));
        search.setHint("Utwór, wykonawca, album"); search.setHintTextColor(MUTED);
        search.setTextColor(WHITE);card(search,0xff17251f);
        expand(tools,search);
        filter=button("♡","Tylko ulubione",()->{
            favorites=!favorites; filter.setText(favorites?"♥":"♡"); refresh();
        });
        tools.addView(filter);page.addView(tools);
        FrameLayout body=new FrameLayout(this);
        ListView list=new ListView(this);list.setDividerHeight(0);
        rows=new Rows();list.setAdapter(rows);body.addView(list);
        empty=label("",16,MUTED);empty.setSingleLine(false);empty.setGravity(Gravity.CENTER);
        body.addView(empty);list.setEmptyView(empty);expand(page,body);
        list.setOnItemClickListener((parent,v,pos,id)->play(pos));
        list.setOnItemLongClickListener((parent,v,pos,id)->{confirmRemoval(shown.get(pos));return true;});
        search.addTextChangedListener(new TextWatcher(){
            public void afterTextChanged(Editable e){refresh();}
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
        });

        LinearLayout dock=box(true),controls=box(false);card(dock,0xff1e3028);
        playing=label("Wybierz utwór",16,WHITE);dock.addView(playing);
        seek=new SeekBar(this);seek.setMax(1000);
        seek.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));
        seek.setThumbTintList(android.content.res.ColorStateList.valueOf(MINT));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int progress,boolean user){
                if(user&&player!=null&&player.getDuration()>0)player.seekTo(player.getDuration()*progress/1000);
            }
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
        dock.addView(seek);
        elapsed=label("0:00",12,MUTED);expand(controls,elapsed);
        controls.addView(button("❮","Poprzedni",()->{if(player!=null)player.seekToPrevious();}));
        toggle=button("▶","Odtwórz lub wstrzymaj",()->{
            if(player==null)return;
            if(player.getCurrentMediaItem()==null){if(!shown.isEmpty())play(0);return;}
            if(player.isPlaying())player.pause();
            else{
                if(player.getPlaybackState()==Player.STATE_ENDED)player.seekToDefaultPosition(0);
                if(player.getPlaybackState()==Player.STATE_IDLE)player.prepare();
                player.play();
            }
        });
        card(toggle,MINT);toggle.setTextColor(INK);controls.addView(toggle);
        controls.addView(button("❯","Następny",()->{if(player!=null)player.seekToNextMediaItem();}));
        dock.addView(controls);page.addView(dock);
        reload();
    }

    private final Runnable tick=new Runnable(){
        public void run(){
            if(player==null)return;
            CharSequence title=player.getMediaMetadata().title;
            playing.setText(title==null?"Wybierz utwór":title);
            toggle.setText(player.isPlaying()?"Ⅱ":"▶");
            long pos=player.getCurrentPosition(),ms=player.getDuration();
            elapsed.setText(clock(pos)+(ms>0?" / "+clock(ms):""));
            seek.setEnabled(ms>0);
            if(!seek.isPressed())seek.setProgress(ms>0?(int)(pos*1000/ms):0);
            ui.postDelayed(this,450);
        }
    };
    @Override protected void onStart(){
        super.onStart();
        SessionToken token=new SessionToken(this,new ComponentName(this,Playback.class));
        ListenableFuture<MediaController> future=new MediaController.Builder(this,token).buildAsync();
        pending=future;
        future.addListener(()->{
            if(pending!=future)return;
            try{
                player=future.get();
                player.addListener(new Player.Listener(){
                    @Override public void onPlayerError(PlaybackException e){
                        toast("Nie można odtworzyć pliku. Sprawdź format.");
                    }
                });
                tick.run();
            }catch(Exception e){toast("Nie udało się uruchomić odtwarzacza");}
        },ui::post);
    }
    @Override protected void onStop(){
        ui.removeCallbacks(tick);
        player=null;
        if(pending!=null)MediaController.releaseFuture(pending);
        pending=null;
        super.onStop();
    }
    @Override protected void onDestroy(){
        io.execute(library::close); super.onDestroy();
    }
    private void play(int position){
        if(player==null){toast("Odtwarzacz jeszcze się uruchamia");return;}
        List<MediaItem> queue=new ArrayList<>();
        for(Track t:shown)queue.add(t.item);
        player.setMediaItems(queue,position,0);player.prepare();player.play();
    }
    private void pick(){
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
            .putExtra(Intent.EXTRA_LOCAL_ONLY,true),1);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=1||result!=RESULT_OK||data==null)return;
        Set<Uri> uris=new LinkedHashSet<>();
        if(data.getData()!=null)uris.add(data.getData());
        ClipData clips=data.getClipData();
        if(clips!=null)for(int i=0;i<clips.getItemCount();i++)uris.add(clips.getItemAt(i).getUri());
        add.setEnabled(false);
        io.execute(()->{
            int ok=0,duplicate=0,bad=0;
            for(Uri uri:uris){
                int n=ok+duplicate+bad+1;
                ui.post(()->add.setText(n+" / "+uris.size()));
                try{if(library.add(uri))ok++;else duplicate++;}
                catch(Exception e){bad++;}
            }
            String msg="Dodano: "+ok+" · Duplikaty: "+duplicate+" · Błędy: "+bad;
            ui.post(()->{
                if(isDestroyed())return;
                add.setText("＋ Import"); add.setEnabled(true);toast(msg);reload();
            });
        });
    }

    private void confirmRemoval(Track t){
        new AlertDialog.Builder(this).setTitle("Usunąć z Yggdrasil?").setMessage(t.title+"\nOryginalny plik pozostanie na telefonie.")
            .setNegativeButton("Anuluj",null).setPositiveButton("Usuń",(d,w)->{
                if(player!=null)for(int i=player.getMediaItemCount()-1;i>=0;i--)
                    if(player.getMediaItemAt(i).mediaId.equals(t.item.mediaId))player.removeMediaItem(i);
                io.execute(()->library.remove(t.item.mediaId));reload();
            }).show();
    }
    private void reload(){
        io.execute(()->{
            List<Track> data=library.tracks();
            ui.post(()->{if(!isDestroyed()){all=data;refresh();}});
        });
    }
    private void refresh(){
        String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for(Track t:all)if((!favorites||t.favorite)&&
            (t.title+" "+t.artist+" "+t.album).toLowerCase(Locale.ROOT).contains(q))shown.add(t);
        status.setText((favorites?"Ulubione":"Offline")+"  ·  "+shown.size()+" / "+all.size());
        empty.setText(all.isEmpty()?"Twoja muzyka, tylko na telefonie.\n\nWybierz ＋ Import, by dodać nagrania.\nOryginały pozostaną na miejscu.":"Brak pasujących utworów");
        rows.notifyDataSetChanged();
    }
    final class Rows extends BaseAdapter {
        public int getCount(){return shown.size();}
        public Track getItem(int i){return shown.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View old,ViewGroup parent){
            Track t=getItem(i);
            LinearLayout row=box(false),text=box(true);
            row.setPadding(0,dp(9),0,dp(9));
            text.addView(label(t.title,16,WHITE));
            text.addView(label(t.artist+"  ·  "+t.album,13,MUTED));
            expand(row,text);row.addView(label(clock(t.ms),12,MUTED));
            row.addView(button(t.favorite?"♥":"♡","Ulubione: "+t.title,()->{
                io.execute(()->library.favorite(t.item.mediaId));reload();
            }));
            return row;
        }
    }
}
