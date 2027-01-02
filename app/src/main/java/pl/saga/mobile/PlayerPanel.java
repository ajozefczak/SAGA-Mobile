package pl.saga.mobile;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.text.format.DateUtils;
import android.view.View;
import android.widget.RemoteViews;
import androidx.media3.common.*;
import androidx.media3.session.*;
import com.google.common.collect.ImmutableList;
import java.io.File;
import java.util.concurrent.*;

/**
 * The player in the notification panel, drawn by SAGA. Android draws its media card itself and takes only the cover,
 * the texts and the buttons from an app, so this is an ordinary notification without MediaStyle.
 */
final class PlayerPanel implements MediaNotification.Provider {
    private static final int ID=DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID;
    private static final String CHANNEL="player";

    static final class Song {
        String title="",artist="",album="";
        long position,duration;
        boolean playing,ticking,favorite,repeat;
        Bitmap cover;
    }

    private final Service service;
    private final DefaultMediaNotificationProvider card;
    private final ExecutorService covers=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private MediaSession session;
    private MediaNotification.ActionFactory actions;
    private String coverOf;
    private Bitmap cover;
    private boolean closed;

    PlayerPanel(Service service){
        this.service=service;
        card=new DefaultMediaNotificationProvider.Builder(service).build();
        card.setSmallIcon(R.drawable.rune_mark);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"Player",NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        service.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    /** Only media cards may appear without the notification permission. */
    private boolean allowed(){
        NotificationManager manager=service.getSystemService(NotificationManager.class);
        NotificationChannel channel=manager.getNotificationChannel(CHANNEL);
        return manager.areNotificationsEnabled()&&(channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE);
    }

    @Override public MediaNotification createNotification(MediaSession session,ImmutableList<CommandButton> buttons,MediaNotification.ActionFactory actions,Callback callback){
        if(!allowed()){
            this.session=null;
            return card.createNotification(session,buttons,actions,callback);
        }
        this.session=session;this.actions=actions;
        return new MediaNotification(ID,build());
    }

    @Override public boolean handleCustomCommand(MediaSession session,String action,Bundle extras){return false;}

    /** Redraws the panel if it is showing. Media3 alone decides when the service enters or leaves the foreground. */
    void refresh(){
        if(closed||session==null)return;
        Player player=session.getPlayer();
        if(player.getCurrentTimeline().isEmpty()||player.getPlaybackState()==Player.STATE_IDLE)return;
        service.getSystemService(NotificationManager.class).notify(ID,build());
    }

    void close(){
        closed=true;covers.shutdownNow();
        service.getSystemService(NotificationManager.class).cancel(ID);
    }

    private Notification build(){
        Player player=session.getPlayer();
        MediaItem item=player.getCurrentMediaItem();
        Song song=new Song();
        if(item!=null){
            MediaMetadata tags=item.mediaMetadata;
            if(tags.title!=null)song.title=tags.title.toString();
            if(tags.artist!=null)song.artist=tags.artist.toString();
            if(tags.albumTitle!=null)song.album=tags.albumTitle.toString();
            song.favorite=Yggdrasil.get(service).isFavorite(item.mediaId);
            song.cover=cover(item.mediaId);
        }
        song.position=player.getCurrentPosition();
        song.duration=player.getDuration();
        song.ticking=player.isPlaying();
        song.playing=player.getPlayWhenReady()&&player.getPlaybackState()!=Player.STATE_ENDED;
        song.repeat=player.getRepeatMode()==Player.REPEAT_MODE_ONE;

        RemoteViews small=small(service,song),big=big(service,song);
        for(RemoteViews view:new RemoteViews[]{small,big}){
            view.setOnClickPendingIntent(R.id.previous,actions.createMediaActionPendingIntent(session,Player.COMMAND_SEEK_TO_PREVIOUS));
            view.setOnClickPendingIntent(R.id.play,actions.createMediaActionPendingIntent(session,Player.COMMAND_PLAY_PAUSE));
            view.setOnClickPendingIntent(R.id.next,actions.createMediaActionPendingIntent(session,Player.COMMAND_SEEK_TO_NEXT));
        }
        big.setOnClickPendingIntent(R.id.repeat,press(Playback.REPEAT));
        big.setOnClickPendingIntent(R.id.favorite,press(Playback.FAVORITE));
        return notification(service,song,small,big).setContentIntent(session.getSessionActivity())
            .setDeleteIntent(actions.createNotificationDismissalIntent(session)).build();
    }

    private PendingIntent press(String action){
        return PendingIntent.getService(service,0,new Intent(service,Playback.class).setAction(action),PendingIntent.FLAG_IMMUTABLE);
    }

    static Notification.Builder notification(Context context,Song song,RemoteViews small,RemoteViews big){
        Notification.Builder b=new Notification.Builder(context,CHANNEL).setSmallIcon(R.drawable.rune_mark)
            .setContentTitle(song.title).setContentText(song.artist).setStyle(new Notification.DecoratedCustomViewStyle())
            .setCustomContentView(small).setCustomBigContentView(big)
            // Android fills the whole notification with this colour while the music keeps the service in the foreground.
            .setColorized(true).setColor(context.getColor(R.color.saga_night))
            .setCategory(Notification.CATEGORY_TRANSPORT).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(song.playing).setOnlyAlertOnce(true).setShowWhen(false);
        if(Build.VERSION.SDK_INT>=31)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b;
    }

    private static RemoteViews common(Context context,int layout,Song song){
        RemoteViews view=new RemoteViews(context.getPackageName(),layout);
        view.setTextViewText(R.id.title,song.title);
        view.setTextViewText(R.id.artist,song.artist);
        view.setImageViewBitmap(R.id.cover,song.cover);
        view.setImageViewResource(R.id.play,song.playing?R.drawable.panel_pause:R.drawable.panel_play);
        view.setContentDescription(R.id.play,song.playing?"Pause":"Play");
        return view;
    }

    static RemoteViews small(Context context,Song song){return common(context,R.layout.panel_small,song);}

    static RemoteViews big(Context context,Song song){
        RemoteViews view=common(context,R.layout.panel_big,song);
        view.setTextViewText(R.id.album,song.album);
        view.setViewVisibility(R.id.album,song.album.isEmpty()?View.GONE:View.VISIBLE);
        boolean timed=song.duration>0;
        view.setProgressBar(R.id.progress,1000,timed?(int)Math.min(1000,song.position*1000/song.duration):0,false);
        view.setTextViewText(R.id.duration,timed?DateUtils.formatElapsedTime(song.duration/1000):"");
        view.setTextViewText(R.id.position,DateUtils.formatElapsedTime(song.position/1000));
        // A stopped Chronometer would show a wrong time when Android draws it again later.
        view.setViewVisibility(R.id.position,song.ticking?View.GONE:View.VISIBLE);
        view.setViewVisibility(R.id.clock,song.ticking?View.VISIBLE:View.GONE);
        view.setChronometer(R.id.clock,SystemClock.elapsedRealtime()-song.position,null,song.ticking);
        int on=context.getColor(R.color.saga_green),off=context.getColor(R.color.saga_muted);
        view.setInt(R.id.repeat,"setColorFilter",song.repeat?on:off);
        view.setContentDescription(R.id.repeat,song.repeat?"Stop repeating":"Repeat song");
        view.setImageViewResource(R.id.favorite,song.favorite?R.drawable.panel_heart_on:R.drawable.panel_heart);
        view.setInt(R.id.favorite,"setColorFilter",song.favorite?on:off);
        view.setContentDescription(R.id.favorite,song.favorite?"Remove from favorites":"Add to favorites");
        return view;
    }

    /** The cover of this song, or the rune until it is loaded. */
    private Bitmap cover(String id){
        if(id.equals(coverOf))return cover;
        coverOf=id;cover=rounded(service,null);
        File file=Yggdrasil.get(service).file(id+".jpg");
        if(!closed&&file.isFile())covers.execute(()->{
            Bitmap picture=load(file);
            if(picture!=null)handler.post(()->{if(id.equals(coverOf)){cover=picture;refresh();}});
        });
        return cover;
    }

    private Bitmap load(File file){
        try{
            BitmapFactory.Options options=new BitmapFactory.Options();
            options.inJustDecodeBounds=true;BitmapFactory.decodeFile(file.getPath(),options);
            options.inSampleSize=Math.max(1,Integer.highestOneBit(Math.max(1,Math.min(options.outWidth,options.outHeight)/256)));
            options.inJustDecodeBounds=false;
            Bitmap picture=BitmapFactory.decodeFile(file.getPath(),options);
            return picture==null?null:rounded(service,picture);
        }catch(RuntimeException|OutOfMemoryError e){return null;}
    }

    /** A square picture with round corners; without a picture, the rune on its green tile. */
    static Bitmap rounded(Context context,Bitmap picture){
        int size=256;
        Bitmap out=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(out);
        Path corners=new Path();
        corners.addRoundRect(0,0,size,size,36,36,Path.Direction.CW);
        if(picture==null){
            canvas.clipPath(corners);
            Drawable rune=context.getDrawable(R.drawable.rune);
            rune.setBounds(0,0,size,size);rune.draw(canvas);
            return out;
        }
        int side=Math.min(picture.getWidth(),picture.getHeight()),x=(picture.getWidth()-side)/2,y=(picture.getHeight()-side)/2;
        // A shader keeps the corners smooth, which clipping does not.
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        BitmapShader shader=new BitmapShader(picture,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
        Matrix fit=new Matrix();
        fit.setTranslate(-x,-y);fit.postScale((float)size/side,(float)size/side);
        shader.setLocalMatrix(fit);paint.setShader(shader);
        canvas.drawPath(corners,paint);
        return out;
    }
}
