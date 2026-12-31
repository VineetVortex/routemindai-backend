package com.routemindai.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Locale;

public class DBConnection {

    private static final String DEFAULT_URL =
        "jdbc:postgresql://localhost:5432/routemindai";

    private static final String DEFAULT_USER =
        "routemind_user";

    record Config(String url, String user, String password) {}

    private static String env(String... names) {
        for (String name : names) {
            String value = System.getenv(name);
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    private static boolean hasParam(String query, String key) {
        if (query == null || query.isBlank()) {
            return false;
        }
        String needle = key.toLowerCase(Locale.ROOT) + "=";
        for (String part : query.split("&")) {
            if (part.toLowerCase(Locale.ROOT).startsWith(needle)) {
                return true;
            }
        }
        return false;
    }

    private static String appendParam(String url, String key, String value) {
        int q = url.indexOf('?');
        String query = q >= 0 ? url.substring(q + 1) : null;
        if (hasParam(query, key)) {
            return url;
        }
        return url + (q >= 0 ? (query.isEmpty() ? "" : "&") : "?") + key + "=" + value;
    }

    static Config resolve(String rawUrl, String rawUser, String rawPassword)
            throws SQLException {
        return resolve(rawUrl, rawUser, rawPassword, null, null, null);
    }

    static Config resolve(
            String rawUrl,
            String rawUser,
            String rawPassword,
            String pgHost,
            String pgPort,
            String pgDatabase)
            throws SQLException {

        String url = rawUrl == null || rawUrl.isBlank() ? null : rawUrl.trim();
        if (url == null && pgHost != null && !pgHost.isBlank()) {
            String host = pgHost.trim();
            String port = pgPort == null || pgPort.isBlank() ? "5432" : pgPort.trim();
            String db = pgDatabase == null || pgDatabase.isBlank() ? "routemindai" : pgDatabase.trim();
            url = "jdbc:postgresql://" + host + ":" + port + "/" + db;
        }
        if (url == null) {
            url = DEFAULT_URL;
        }
        String user = rawUser == null || rawUser.isBlank() ? null : rawUser.trim();
        String password = rawPassword == null || rawPassword.isBlank() ? null : rawPassword;

        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.startsWith("postgresql://") || lower.startsWith("postgres://")) {
            URI uri;
            try {
                uri = URI.create(url);
            } catch (IllegalArgumentException e) {
                throw new SQLException("Invalid database URI configuration.");
            }
            String host = uri.getHost();
            String path = uri.getRawPath();
            if (host == null || host.isBlank() || path == null || path.length() < 2) {
                throw new SQLException("Database URI must include host and database name.");
            }
            String userInfo = uri.getRawUserInfo();
            if (userInfo != null && !userInfo.isEmpty()) {
                int split = userInfo.indexOf(':');
                String uriUser = split >= 0 ? userInfo.substring(0, split) : userInfo;
                if (user == null && !uriUser.isBlank()) {
                    user = URLDecoder.decode(uriUser, StandardCharsets.UTF_8);
                }
                if (password == null && split >= 0 && split + 1 < userInfo.length()) {
                    password = URLDecoder.decode(
                        userInfo.substring(split + 1),
                        StandardCharsets.UTF_8
                    );
                }
            }
            int port = uri.getPort();
            String query = uri.getRawQuery();
            url = "jdbc:postgresql://"
                + host
                + (port > 0 ? ":" + port : "")
                + path
                + (query != null && !query.isBlank() ? "?" + query : "");
        } else if (!lower.startsWith("jdbc:postgresql://")) {
            throw new SQLException(
                "DB_URL must start with jdbc:postgresql:// or postgresql://."
            );
        }

        boolean isNeon = url.toLowerCase(Locale.ROOT).contains(".neon.tech");
        if (isNeon) {
            url = appendParam(url, "sslmode", "require");
            url = appendParam(url, "connectTimeout", "12");
            url = appendParam(url, "socketTimeout", "30");
        }

        if (user == null) {
            if (url.toLowerCase(Locale.ROOT).contains("localhost")
                    || url.contains("127.0.0.1")) {
                user = DEFAULT_USER;
            } else {
                throw new SQLException("Database username is missing (set DB_USER).");
            }
        }

        if (password == null) {
            throw new SQLException("Database password is missing (set DB_PASSWORD).");
        }

        return new Config(url, user, password);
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

        Config cfg = resolve(
            env("DB_URL", "NEON_DATABASE_URL", "DATABASE_URL"),
            env("DB_USER", "DB_USERNAME", "PGUSER"),
            env("DB_PASSWORD", "DB_Password", "PGPASSWORD"),
            env("PGHOST"),
            env("PGPORT"),
            env("PGDATABASE")
        );

        return DriverManager.getConnection(
            cfg.url(), cfg.user(), cfg.password()
        );
    }
}
