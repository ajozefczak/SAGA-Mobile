package pl.saga.mobile;

import android.app.PendingIntent;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.UUID;
import org.json.*;

/** Installs APKs that the main branch workflow published to this repository's GitHub releases. */
final class Updater {
    static final String ACTION="pl.saga.mobile.INSTALL_STATUS";
    /** Random per process, so other apps cannot fake an installer reply. */
    static final String TOKEN=UUID.randomUUID().toString();
    private static final String REPO="ajozefczak/SAGA-Mobile";
    private static final String LATEST="https://api.github.com/repos/"+REPO+"/releases/latest";
    private static final String FILES="https://github.com/"+REPO+"/releases/download/";
    private static final long MAX=600L<<20;

    interface Progress { void at(int percent); }

    static final class Release {
        long build,size;
        String url,sha256;
    }

    /** Reads a GitHub release; anything that is not one of our signed builds is refused. */
    static Release parse(String json) throws Exception {
        JSONObject data=new JSONObject(json);
        String tag=data.getString("tag_name");
        if(!tag.matches("build-[0-9]{1,9}"))throw new IOException("tag");
        JSONArray assets=data.getJSONArray("assets");
        for(int i=0;i<assets.length();i++){
            JSONObject asset=assets.getJSONObject(i);
            if(!"SAGA-Mobile.apk".equals(asset.getString("name")))continue;
            Release r=new Release();
            r.build=Long.parseLong(tag.substring(6));
            r.size=asset.getLong("size");
            r.url=asset.getString("browser_download_url");
            String digest=asset.optString("digest");
            if(!r.url.equals(FILES+tag+"/SAGA-Mobile.apk")||r.size<=0||r.size>MAX||
                !digest.matches("sha256:[0-9a-f]{64}"))throw new IOException("asset");
            r.sha256=digest.substring(7);
            return r;
        }
        throw new IOException("asset");
    }

    static Release latest() throws Exception {
        HttpURLConnection c=open(LATEST);
        c.setRequestProperty("Accept","application/vnd.github+json");
        try(InputStream in=c.getInputStream()){
            if(c.getResponseCode()!=200)throw new IOException();
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))>0){out.write(buf,0,n);if(out.size()>1<<20)throw new IOException();}
            return parse(out.toString("UTF-8"));
        }finally{c.disconnect();}
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(10000);c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent","SAGA-Mobile");
        return c;
    }

    static long installed(Context ctx) throws PackageManager.NameNotFoundException {
        return code(ctx.getPackageManager().getPackageInfo(ctx.getPackageName(),0));
    }
    @SuppressWarnings("deprecation")
    private static long code(PackageInfo info){
        return Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;
    }

    static File download(Context ctx,Release r,Progress progress) throws Exception {
        File file=new File(ctx.getCacheDir(),"update.apk");
        boolean done=false;
        HttpURLConnection c=open(r.url);
        try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(file)){
            if(c.getResponseCode()!=200||!"https".equals(c.getURL().getProtocol()))throw new IOException();
            MessageDigest hash=MessageDigest.getInstance("SHA-256");
            byte[] buf=new byte[1<<16];int n,last=-1;long total=0;
            while((n=in.read(buf))>0){
                total+=n;
                if(total>r.size)throw new IOException("size");
                out.write(buf,0,n);hash.update(buf,0,n);
                int percent=(int)(100*total/r.size);
                if(percent!=last)progress.at(last=percent);
            }
            StringBuilder hex=new StringBuilder();
            for(byte b:hash.digest())hex.append(String.format("%02x",b));
            if(total!=r.size||!hex.toString().equals(r.sha256))throw new IOException("hash");
            done=true;
        }finally{c.disconnect();if(!done)file.delete();}
        PackageInfo info=ctx.getPackageManager().getPackageArchiveInfo(file.getPath(),0);
        if(info==null||!ctx.getPackageName().equals(info.packageName)||code(info)!=r.build){
            file.delete();throw new IOException("package");
        }
        return file;
    }

    static boolean allowed(Context ctx){return ctx.getPackageManager().canRequestPackageInstalls();}
    static Intent permission(Context ctx){
        return new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+ctx.getPackageName()));
    }

    /** Hands the file to Android, which checks the signature and asks the person to confirm. */
    static void install(Context ctx,File file) throws IOException {
        PackageInstaller installer=ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(ctx.getPackageName());
        params.setSize(file.length());
        int id=installer.createSession(params);
        boolean sent=false;
        try(PackageInstaller.Session session=installer.openSession(id)){
            try(InputStream in=new FileInputStream(file);OutputStream out=session.openWrite("saga",0,file.length())){
                byte[] buf=new byte[1<<16];int n;
                while((n=in.read(buf))>0)out.write(buf,0,n);
                session.fsync(out);
            }
            int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0);
            session.commit(PendingIntent.getBroadcast(ctx,id,new Intent(ACTION).setPackage(ctx.getPackageName()).putExtra("token",TOKEN),flags).getIntentSender());
            sent=true;
        }finally{file.delete();if(!sent)installer.abandonSession(id);}
    }
}
