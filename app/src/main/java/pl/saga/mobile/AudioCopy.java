package pl.saga.mobile;

import java.io.*;
import java.security.*;
import java.math.BigInteger;
import java.util.Locale;

final class AudioCopy {
    static String hash(File file) throws Exception {
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(file)){
            byte[] buf=new byte[65536];int n;
            while((n=in.read(buf))!=-1)digest.update(buf,0,n);
        }
        return String.format(Locale.ROOT,"%064x",new BigInteger(1,digest.digest()));
    }

    static String copy(InputStream input, File target) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (FileOutputStream out = new FileOutputStream(target)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = input.read(buf)) != -1) {
                out.write(buf, 0, n);
                digest.update(buf, 0, n);
            }
            if (out.getChannel().size() == 0) throw new IOException("Empty audio");
        }
        return String.format(Locale.ROOT, "%064x", new BigInteger(1, digest.digest()));
    }
}
