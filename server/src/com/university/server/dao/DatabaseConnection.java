package com.university.server.dao;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Properties;

/**
 * Provides JDBC connections to the MySQL university_db database.
 * Configuration precedence: environment variables (UNIVERSITY_DB_URL,
 * UNIVERSITY_DB_USER, UNIVERSITY_DB_PASSWORD) -> gitignored application.properties -> defaults.
 */
public final class DatabaseConnection {
    private static final String DEFAULT_URL =
            "jdbc:mysql://localhost:3306/university_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    private static final String DEFAULT_USER = "root";

    private DatabaseConnection() {}

    // Open a new MySQL connection using resolved configuration
    public static Connection open() throws SQLException {
        Properties fileProps = loadPropertiesFile();
        String url = resolve("UNIVERSITY_DB_URL", "db.url", fileProps, DEFAULT_URL);
        String user = resolve("UNIVERSITY_DB_USER", "db.user", fileProps, DEFAULT_USER);
        String pass = resolve("UNIVERSITY_DB_PASSWORD", "db.password", fileProps, "");
        if (!url.startsWith("jdbc:mysql://")) {
            throw new SQLException("UNIVERSITY_DB_URL must be a MySQL JDBC URL");
        }
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            throw new SQLException(
                    "MySQL Connector/J is missing from the server runtime classpath. Build/run the server with its Maven dependencies.",
                    e);
        }
        return DriverManager.getConnection(url, user, pass);
    }

    // Resolve setting from env var, then properties file, then default
    private static String resolve(String envKey, String propKey, Properties fileProps, String fallback) {
        String envVal = System.getenv(envKey);
        if (envVal != null && !envVal.isBlank()) {
            return envVal.trim();
        }
        String propVal = fileProps.getProperty(propKey);
        if (propVal != null && !propVal.isBlank()) {
            return propVal.trim();
        }
        return fallback;
    }

    // Load application.properties from working directory or server/
    private static Properties loadPropertiesFile() {
        Properties props = new Properties();
        for (Path candidate : List.of(Path.of("application.properties"), Path.of("server", "application.properties"))) {
            if (Files.isRegularFile(candidate)) {
                try (InputStream in = Files.newInputStream(candidate)) {
                    props.load(in);
                    return props;
                } catch (IOException ignored) {
                    // Fall back to environment variables / defaults if unreadable.
                }
            }
        }
        return props;
    }
}
