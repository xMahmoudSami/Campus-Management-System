package com.university.server.dao;

import java.sql.*;

public class DatabaseConnection {

    private static final  String url = "jdbc:mysql://localhost:3306/university_db";
    private static final  String username = "root";
    private static final  String password = "2005";

    // create DatabaseConnection
    public static Connection getConnection() throws SQLException{
        return DriverManager.getConnection(url,username,password);
    }

    // Start transaction
    public static void beginTransaction(Connection con) throws SQLException {
        con.setAutoCommit(false);
    }

    // Save changes
    public static void commitTransaction(Connection con) throws SQLException {
        con.commit();
    }

    // Undo changes if an error occurs
    public static void rollbackTransaction(Connection con) throws SQLException {
        con.rollback();
    }

}