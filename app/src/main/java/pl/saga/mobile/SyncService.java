package pl.saga.mobile;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.*;

/** Keeps the phone awake and the process alive while songs are copied from the computer. */
public final class SyncService extends Service {
    private static final int ID=41;
    private static final String CHANNEL="sync",STOP="stop";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifi;
    private boolean running;

    static void start(Context context,String address,String pin,String choice){
        context.startForegroundService(new Intent(context,SyncService.class)
            .putExtra("address",address).putExtra("pin",pin).putExtra("choice",choice));
    }

    @Override public IBinder onBind(Intent intent){return null;}

    @SuppressWarnings("deprecation")
    @Override public void onCreate(){
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel(CHANNEL,"Music sync",NotificationManager.IMPORTANCE_LOW));
        wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"saga:sync");
        wifi=((WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF,"saga:sync");
        wake.setReferenceCounted(false);wifi.setReferenceCounted(false);
    }

    private Notification notification(){
        int flags=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        Notification.Builder b=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.rune).setOngoing(true).setOnlyAlertOnce(true)
            .setContentTitle("Syncing music from your computer").setContentText(Sync.title())
            .setContentIntent(PendingIntent.getActivity(this,0,new Intent(this,LibraryActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),flags))
            .addAction(new Notification.Action.Builder(null,"Stop",
                PendingIntent.getService(this,1,new Intent(this,SyncService.class).setAction(STOP),flags)).build());
        return b.setProgress(Sync.total(),Sync.done(),Sync.total()==0).build();
    }
    private final Runnable refresh=new Runnable(){
        @Override public void run(){
            getSystemService(NotificationManager.class).notify(ID,notification());
            handler.postDelayed(this,1500);
        }
    };

    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null&&STOP.equals(intent.getAction())){
            Sync.stop();
            if(!running)stopSelf();
            return START_NOT_STICKY;
        }
        if(Build.VERSION.SDK_INT>=29)startForeground(ID,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(ID,notification());
        if(running)return START_NOT_STICKY;
        running=intent!=null&&Sync.run(this,intent.getStringExtra("address"),intent.getStringExtra("pin"),intent.getStringExtra("choice"),
            ()->handler.post(this::finish));
        if(!running){finish();return START_NOT_STICKY;}
        wake.acquire(6*3600_000L);wifi.acquire();
        handler.postDelayed(refresh,1000);
        return START_NOT_STICKY;
    }
    private void finish(){
        running=false;handler.removeCallbacks(refresh);
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    /** Android 15 limits data sync services to six hours a day; the next sync continues from here. */
    @Override public void onTimeout(int startId,int type){Sync.stop();finish();}
    @Override public void onDestroy(){
        Sync.stop();handler.removeCallbacks(refresh);
        if(wake.isHeld())wake.release();
        if(wifi.isHeld())wifi.release();
        super.onDestroy();
    }
}
