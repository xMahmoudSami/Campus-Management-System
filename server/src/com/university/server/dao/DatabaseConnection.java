package com.university.server.dao;
import java.sql.*;
public final class DatabaseConnection {
 private DatabaseConnection(){}
 public static Connection open() throws SQLException {
  String url=System.getenv().getOrDefault("UNIVERSITY_DB_URL","jdbc:mysql://localhost:3306/university_db?useSSL=false&serverTimezone=UTC");
  String user=System.getenv().getOrDefault("UNIVERSITY_DB_USER","root"), pass=System.getenv().getOrDefault("UNIVERSITY_DB_PASSWORD","");
  if(!url.startsWith("jdbc:mysql://"))throw new SQLException("UNIVERSITY_DB_URL must be a MySQL JDBC URL");
  try{Class.forName("com.mysql.cj.jdbc.Driver");}catch(ClassNotFoundException e){throw new SQLException("MySQL Connector/J is missing from the server runtime classpath. Build/run the server with its Maven dependencies.",e);}
  return DriverManager.getConnection(url,user,pass);
 }
}
