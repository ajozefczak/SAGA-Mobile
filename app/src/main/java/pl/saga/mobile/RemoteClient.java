package pl.saga.mobile;

import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

final class RemoteClient {
    static String send(String address,String pin,String command) throws Exception {
        if(!address.matches("[0-9.]+:[0-9]{1,5}")||!pin.matches("[0-9]{8}")||
            !command.matches("status|pause|prev|next|start|live|retro|shuffle|repeat|volume:[0-9]{1,3}|seek:[0-9]{1,3}"))throw new IOException();
        String[] parts=address.split(":");
        InetAddress ip=InetAddress.getByName(parts[0]);
        if(!(ip instanceof Inet4Address)||!ip.isSiteLocalAddress()||!ip.getHostAddress().equals(parts[0]))throw new IOException();
        try(Socket client=new Socket()){
            client.connect(new InetSocketAddress(ip,Integer.parseInt(parts[1])),2500);
            client.setSoTimeout(3000);
            String req="POST / HTTP/1.0\r\nHost: "+address+"\r\nOrigin: http://"+address+
              "\r\nX-Pair: "+pin+"\r\nContent-Length: "+command.length()+"\r\n\r\n"+command;
            client.getOutputStream().write(req.getBytes(StandardCharsets.US_ASCII));
            byte[] buf=new byte[16384];
            int n=0,k;
            while(n<buf.length&&(k=client.getInputStream().read(buf,n,buf.length-n))>0)n+=k;
            String response=new String(buf,0,n,StandardCharsets.UTF_8);
            if(!response.startsWith("HTTP/1.0 200 ")&&!response.startsWith("HTTP/1.0 204 "))throw new IOException();
            return response.substring(response.indexOf("\r\n\r\n")+4);
        }
    }
}