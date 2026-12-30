package com.routemindai.config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class DBConnection {

    private static final String URL =
        "jdbc:postgresql://localhost:5432/routemindai";

    private static final String USER =
        "routemind_user";

    private static String required(String key) throws SQLException {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) throw new SQLException("Missing " + key);
        return value;
    }

    public static Connection getConnection()
            throws SQLException {
        try {

            Class.forName("org.postgresql.Driver");

        } catch (ClassNotFoundException e) {

            throw new SQLException(
                "PostgreSQL JDBC Driver not found!", e
            );
        }

        boolean cloud = Boolean.parseBoolean(System.getenv("ROUTEMIND_CLOUD"));
        String url = URL;
        String user = USER;
        if (cloud) {
            String host = required("PGHOST");
            String port = required("PGPORT");
            String database = required("PGDATABASE");
            if (!host.matches("[a-zA-Z0-9.-]+") || !port.matches("[0-9]{1,5}")
                    || !database.matches("[a-zA-Z0-9_-]+")) {
                throw new SQLException("Invalid database endpoint");
            }
            url = "jdbc:postgresql://" + host + ":" + port + "/" + database + "?connectTimeout=5";
            user = required("PGUSER");
        }
        String password = System.getenv(cloud ? "PGPASSWORD" : "DB_PASSWORD");

        if (password == null || password.isBlank()) {

            throw new SQLException(
                "Database password is missing."
            );
        }

        return DriverManager.getConnection(
            url, user, password
        );
    }
}