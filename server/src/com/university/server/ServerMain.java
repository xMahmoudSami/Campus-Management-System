package com.university.server;
import com.university.server.dao.DatabaseConnection;import com.university.server.network.ClientHandler;import com.university.server.service.AuthService;import java.net.*;import java.sql.*;import java.util.concurrent.*;
public class ServerMain {
 public static void main(String[] args)throws Exception{int port=Integer.parseInt(System.getenv().getOrDefault("UNIVERSITY_PORT","5050"));try(Connection ignored=DatabaseConnection.open()){System.out.println("Database connection ready.");}ExecutorService pool=new ThreadPoolExecutor(4,32,60,TimeUnit.SECONDS,new ArrayBlockingQueue<>(256),new ThreadPoolExecutor.CallerRunsPolicy());AuthService auth=new AuthService();try(ServerSocket server=new ServerSocket(port)){System.out.println("University server listening on port "+port);while(true){Socket client=server.accept();client.setSoTimeout(0);pool.execute(new ClientHandler(client,auth));}}finally{pool.shutdown();}}
}
