package com.university.server.service;
import com.university.server.dao.*;import java.sql.*;import java.util.*;import java.util.concurrent.*;
public class AuthService {
 private final UserDAO users=new UserDAO();private final Map<String,Map<String,Object>> sessions=new ConcurrentHashMap<>();
 public Map<String,Object> login(String username,String password)throws SQLException{Map<String,Object> u=users.authenticate(username,password);if(u==null)throw new SQLException("Invalid username or password");String token=UUID.randomUUID().toString();sessions.put(token,u);return Map.of("token",token,"user",u);}
 public Map<String,Object> session(String token){return token==null?null:sessions.get(token);}public void logout(String token){if(token!=null)sessions.remove(token);}
}
