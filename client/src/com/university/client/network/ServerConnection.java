package com.university.client.network;
import com.university.shared.protocol.*;import java.io.*;import java.net.*;import java.util.*;
public class ServerConnection implements AutoCloseable {
 private final Socket socket;private final DataInputStream in;private final DataOutputStream out;private String token;private int userId;
 public ServerConnection()throws IOException{this(System.getenv().getOrDefault("UNIVERSITY_HOST","localhost"),Integer.parseInt(System.getenv().getOrDefault("UNIVERSITY_PORT","5050")));}
 public ServerConnection(String host,int port)throws IOException{socket=new Socket();socket.connect(new InetSocketAddress(host,port),4000);socket.setSoTimeout(15000);in=new DataInputStream(new BufferedInputStream(socket.getInputStream()));out=new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));}
 public synchronized Response send(ActionType action,Map<String,Object> payload)throws IOException{ProtocolCodec.write(out,new Request(action,userId,token,payload));Response r=ProtocolCodec.read(in,Response.class);if(!r.success())throw new IOException(r.message());if(action==ActionType.LOGIN){@SuppressWarnings("unchecked")Map<String,Object> data=(Map<String,Object>)r.data();token=String.valueOf(data.get("token"));@SuppressWarnings("unchecked")Map<String,Object> user=(Map<String,Object>)data.get("user");userId=((Number)user.get("user_id")).intValue();}return r;}
 public int userId(){return userId;}@Override public void close(){try{socket.close();}catch(IOException ignored){}}
}
