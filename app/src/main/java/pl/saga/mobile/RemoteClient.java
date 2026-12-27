package pl.saga.mobile;

import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Minimal HTTP/1.0 client for the paired desktop. Only private IPv4 addresses are ever contacted. */
final class RemoteClient {
    static final class Response implements Closeable {
        final Socket socket;final InputStream body;final int status;final Map<String,String> headers=new HashMap<>();
        /** Body length, or -1 when the desktop closes the connection to mark the end. */
        final long length;
        Response(Socket socket,InputStream in) throws IOException {
            this.socket=socket;body=in;
            String first=line(in);
            if(!first.matches("HTTP/1\\.[01] [0-9]{3}( .*)?"))throw new IOException("status");
            status=Integer.parseInt(first.substring(9,12));
            String row;
            while(!(row=line(in)).isEmpty()){
                int at=row.indexOf(':');
                if(at<1||headers.size()>50)throw new IOException("header");
                headers.put(row.substring(0,at).toLowerCase(Locale.ROOT),row.substring(at+1).trim());
            }
            String size=headers.get("content-length");
            length=size!=null&&size.matches("[0-9]{1,15}")?Long.parseLong(size):-1;
        }
        private static String line(InputStream in) throws IOException {
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            int c;
            while((c=in.read())!='\n'){
                if(c<0||out.size()>8192)throw new EOFException();
                if(c!='\r')out.write(c);
            }
            return out.toString("UTF-8");
        }
        byte[] bytes(int max) throws IOException {
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buf=new byte[16384];int n;
            while((length<0||out.size()<length)&&(n=body.read(buf))>0){
                out.write(buf,0,n);if(out.size()>max)throw new IOException("too large");
            }
            if(length>=0&&out.size()!=length)throw new EOFException();
            return out.toByteArray();
        }
        @Override public void close(){try{socket.close();}catch(IOException ignored){}}
    }

    static Response open(String address,String pin,String method,String path,String content,long from,int timeout) throws IOException {
        if(!address.matches("[0-9.]+:[0-9]{1,5}")||!pin.matches("[0-9]{8}")||!path.matches("/[a-zA-Z0-9/-]*"))throw new IOException();
        String[] parts=address.split(":");
        InetAddress ip=InetAddress.getByName(parts[0]);
        int port=Integer.parseInt(parts[1]);
        if(!(ip instanceof Inet4Address)||!ip.isSiteLocalAddress()||!ip.getHostAddress().equals(parts[0])||port>65535)throw new IOException();
        Socket client=new Socket();
        try{
            client.connect(new InetSocketAddress(ip,port),2500);
            client.setSoTimeout(timeout);
            String req=method+" "+path+" HTTP/1.0\r\nHost: "+address+"\r\nOrigin: http://"+address+"\r\nX-Pair: "+pin+
                (from>0?"\r\nRange: bytes="+from+"-":"")+"\r\nContent-Length: "+content.length()+"\r\n\r\n"+content;
            client.getOutputStream().write(req.getBytes(StandardCharsets.US_ASCII));
            return new Response(client,new BufferedInputStream(client.getInputStream(),65536));
        }catch(IOException|RuntimeException e){client.close();throw e;}
    }

    static String send(String address,String pin,String command) throws Exception {
        if(!command.matches("status|pause|prev|next|start|live|retro|shuffle|repeat|volume:[0-9]{1,3}|seek:[0-9]{1,3}"))throw new IOException();
        try(Response r=open(address,pin,"POST","/",command,0,3000)){
            if(r.status!=200&&r.status!=204)throw new IOException();
            return r.status==204?"":new String(r.bytes(16384),StandardCharsets.UTF_8);
        }
    }
}
