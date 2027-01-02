package pl.saga.mobile;
import android.app.*;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="pl-w400dp-h800dp-night-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PlayerPanelTest {
    private final Context context=RuntimeEnvironment.getApplication();

    private PlayerPanel.Song song(){
        PlayerPanel.Song s=new PlayerPanel.Song();
        s.title="I Want My Tears Back";s.artist="Nightwish";s.album="Imaginaerum";
        s.position=83_000;s.duration=307_000;s.playing=s.favorite=true;
        Bitmap art=Bitmap.createBitmap(300,200,Bitmap.Config.ARGB_8888);
        new Canvas(art).drawPaint(new Paint(){{setShader(new LinearGradient(0,0,300,200,0xff274a63,0xffd9a441,Shader.TileMode.CLAMP));}});
        s.cover=PlayerPanel.rounded(context,art);
        return s;
    }

    /** Draws it at phone width and keeps the picture in build/panel. */
    private View draw(RemoteViews views,String name) throws IOException {
        View view=views.apply(context,new FrameLayout(context));
        view.measure(View.MeasureSpec.makeMeasureSpec(1128,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        view.layout(0,0,view.getMeasuredWidth(),view.getMeasuredHeight());
        Bitmap picture=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(picture));
        File folder=new File("build/panel");folder.mkdirs();
        try(FileOutputStream out=new FileOutputStream(new File(folder,name+".png"))){picture.compress(Bitmap.CompressFormat.PNG,100,out);}
        return view;
    }
    private static String text(View view,int id){return ((TextView)view.findViewById(id)).getText().toString();}

    @Test public void showsTheSong() throws Exception {
        PlayerPanel.Song s=song();
        View big=draw(PlayerPanel.big(context,s),"big");
        assertEquals("I Want My Tears Back",text(big,R.id.title));
        assertEquals("Imaginaerum",text(big,R.id.album));
        assertEquals("01:23",text(big,R.id.position));assertEquals("05:07",text(big,R.id.duration));
        assertEquals(270,((ProgressBar)big.findViewById(R.id.progress)).getProgress());
        assertEquals("Pause",big.findViewById(R.id.play).getContentDescription());
        assertEquals("Remove from favorites",big.findViewById(R.id.favorite).getContentDescription());
        assertEquals("Nightwish",text(draw(PlayerPanel.small(context,s),"small"),R.id.artist));

        s=new PlayerPanel.Song();s.title="Untitled";s.cover=PlayerPanel.rounded(context,null);s.duration=Long.MIN_VALUE+1;s.repeat=true;
        big=draw(PlayerPanel.big(context,s),"big-paused");
        assertEquals("",text(big,R.id.duration));assertEquals("Play",big.findViewById(R.id.play).getContentDescription());
    }

    /** Android replaces anything it takes for a media notification with its own card. */
    @Test public void isNotReplacedByTheSystemCard() throws Exception {
        PlayerPanel.Song s=song();
        Notification n=PlayerPanel.notification(context,s,PlayerPanel.small(context,s),PlayerPanel.big(context,s)).build();
        n.extras.putParcelable(Notification.EXTRA_MEDIA_SESSION,new android.media.session.MediaSession(context,"test").getSessionToken());
        assertFalse((boolean)Notification.class.getMethod("isMediaNotification").invoke(n));
        n.flags|=Notification.FLAG_FOREGROUND_SERVICE;
        assertTrue((boolean)Notification.class.getMethod("isColorized").invoke(n));
        Notification.Builder b=Notification.Builder.recoverBuilder(context,n);
        draw(b.createContentView(),"system-small");
        draw(b.createBigContentView(),"system-big");
    }
}
