package com.routemindai.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class DBConnection {

    private static final String URL =
        "jdbc:postgresql://localhost:5432/routemindai";

    private static final String USER =
        "routemind_user";

    public static Connection getConnection()
            throws SQLException {
        try {

            Class.forName("org.postgresql.Driver");

        } catch (ClassNotFoundException e) {

            throw new SQLException(
                "PostgreSQL JDBC Driver not found!", e
            );
        }

        String password = System.getenv("DB_PASSWORD");

        if (password == null || password.isBlank()) {

            throw new SQLException(
                "Database password is missing."
            );
        }

        return DriverManager.getConnection(
            URL, USER, password
        );
    }
}