package pl.saga.mobile;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.CommandButton;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;
import androidx.media3.session.SessionCommand;
import androidx.media3.session.SessionResult;
import com.google.common.collect.ImmutableList;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;

public final class Playback extends MediaSessionService {
    interface Listener { void changed(String id,boolean on); }
    static final String FAVORITE="pl.saga.mobile.FAVORITE",REPEAT="pl.saga.mobile.REPEAT";
    /** The open page, which keeps its own copy of the favorites. */
    static Listener favorites;
    private static final SessionCommand favorite=new SessionCommand(FAVORITE,Bundle.EMPTY),repeat=new SessionCommand(REPEAT,Bundle.EMPTY);
    private final Handler handler=new Handler(Looper.getMainLooper());
    private MediaSession session;
    private Player player;
    private PlayerPanel panel;

    @Override public void onCreate() {
        super.onCreate();
        ExoPlayer exo = new ExoPlayer.Builder(this).build();
        player = exo;
        exo.setAudioAttributes(AudioAttributes.DEFAULT, true);
        exo.setHandleAudioBecomingNoisy(true);
        exo.setWakeMode(C.WAKE_MODE_LOCAL);
        panel = new PlayerPanel(this);
        setMediaNotificationProvider(panel);
        session = new MediaSession.Builder(this, exo)
            .setSessionActivity(PendingIntent.getActivity(this, 0,
                new Intent(this, LibraryActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE))
            .setCallback(new Buttons())
            .setMediaButtonPreferences(buttons()).build();
        player.addListener(new Player.Listener() {
            @Override public void onMediaItemTransition(MediaItem item, int reason) { refresh(); }
            @Override public void onRepeatModeChanged(int mode) { refresh(); }
            @Override public void onPositionDiscontinuity(Player.PositionInfo from, Player.PositionInfo to, int reason) { panel.refresh(); }
            @Override public void onIsPlayingChanged(boolean playing) {
                handler.removeCallbacks(tick);
                if (playing) handler.postDelayed(tick, 5000);
            }
        });
    }

    /** Moves the progress bar. The clock next to it runs by itself. */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (getSystemService(PowerManager.class).isInteractive()) panel.refresh();
            handler.postDelayed(this, 5000);
        }
    };

    private boolean isFavorite() {
        MediaItem item = player.getCurrentMediaItem();
        return item != null && Yggdrasil.get(this).isFavorite(item.mediaId);
    }

    /** Also what Android's own media card, watches and cars show. */
    private ImmutableList<CommandButton> buttons() {
        boolean loved = isFavorite(), again = player.getRepeatMode() == Player.REPEAT_MODE_ONE;
        return ImmutableList.of(
            new CommandButton.Builder(loved ? CommandButton.ICON_HEART_FILLED : CommandButton.ICON_HEART_UNFILLED)
                .setDisplayName("Favorite").setSessionCommand(favorite).build(),
            new CommandButton.Builder(again ? CommandButton.ICON_REPEAT_ONE : CommandButton.ICON_REPEAT_OFF)
                .setDisplayName("Repeat song").setSessionCommand(repeat).build());
    }

    private void refresh() {
        session.setMediaButtonPreferences(buttons());
        panel.refresh();
    }

    private void press(String action) {
        MediaItem item = player.getCurrentMediaItem();
        if (item == null) return;
        if (action.equals(FAVORITE)) {
            Yggdrasil db = Yggdrasil.get(this);
            db.favorite(item.mediaId);
            if (favorites != null) favorites.changed(item.mediaId, db.isFavorite(item.mediaId));
            refresh();
        } else if (action.equals(REPEAT)) {
            player.setRepeatMode(player.getRepeatMode() == Player.REPEAT_MODE_ONE ? Player.REPEAT_MODE_OFF : Player.REPEAT_MODE_ONE);
        }
    }

    private final class Buttons implements MediaSession.Callback {
        @Override public MediaSession.ConnectionResult onConnect(MediaSession session, MediaSession.ControllerInfo info) {
            return new MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(favorite).add(repeat).build()).build();
        }
        @Override public ListenableFuture<SessionResult> onCustomCommand(MediaSession session, MediaSession.ControllerInfo info, SessionCommand command, Bundle args) {
            press(command.customAction);
            return Futures.immediateFuture(new SessionResult(SessionResult.RESULT_SUCCESS));
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && (FAVORITE.equals(intent.getAction()) || REPEAT.equals(intent.getAction()))) press(intent.getAction());
        return super.onStartCommand(intent, flags, startId);
    }

    @Override public MediaSession onGetSession(MediaSession.ControllerInfo info) {
        return session;
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(tick);
        panel.close();
        player.release();
        session.release();
        super.onDestroy();
    }
}
