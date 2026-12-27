package pl.saga.mobile;

import android.content.Context;
import android.net.Uri;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.ffmpeg.FFmpeg;
import java.io.*;
import java.util.*;

final class Online {
    static boolean get(Context ctx,Yggdrasil db,String url,String kind) throws Exception {
        Uri uri=Uri.parse(url);
        if(!"https".equals(uri.getScheme())||!Arrays.asList("youtu.be","youtube.com","www.youtube.com",
             "m.youtube.com","music.youtube.com").contains(uri.getHost()))throw new IOException();
        File dir=new File(ctx.getCacheDir(),UUID.randomUUID().toString());
        if(!dir.mkdir())throw new IOException();
        try {
            YoutubeDL.getInstance().init(ctx);
            FFmpeg.getInstance().init(ctx);
            YoutubeDLRequest req=new YoutubeDLRequest(url);
            req.addOption("--no-playlist");
            req.addOption("--embed-metadata");
            req.addOption("-o",new File(dir,"%(title).100s.%(ext)s").getAbsolutePath());
            if(kind.equals("Audio")){
                req.addOption("-x");
                req.addOption("--audio-format","m4a");
            }else req.addOption("-f","best[ext=mp4]/best");
            YoutubeDL.getInstance().execute(req);
            File[] files=dir.listFiles();
            if(files==null||files.length!=1)throw new IOException();
            return db.add(Uri.fromFile(files[0]),kind,files[0].getName());
        } finally {
            File[] files=dir.listFiles();
            if(files!=null)for(File file:files)file.delete();
            dir.delete();
        }
    }
}