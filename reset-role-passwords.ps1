$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$m2 = Join-Path $env:USERPROFILE '.m2\repository'
$serverClasses = Join-Path $projectRoot 'server\target\classes'
$bcryptJar = Join-Path $m2 'org\mindrot\jbcrypt\0.4\jbcrypt-0.4.jar'
$mysqlJar = Join-Path $m2 'com\mysql\mysql-connector-j\8.4.0\mysql-connector-j-8.4.0.jar'
$javac = (Get-Command javac.exe -ErrorAction Stop).Source
$java = (Get-Command java.exe -ErrorAction Stop).Source
foreach ($path in @($serverClasses,$bcryptJar,$mysqlJar)) {
    if (-not (Test-Path -LiteralPath $path)) { throw "Required project build output or dependency is missing: $path. Run mvn clean verify first." }
}

$tempDir = Join-Path $env:TEMP ('campus-role-password-reset-' + [guid]::NewGuid().ToString('N'))
$packageDir = Join-Path $tempDir 'com\university\server\dao'
New-Item -ItemType Directory -Path $packageDir -Force | Out-Null
$sourcePath = Join-Path $packageDir 'RolePasswordResetTool.java'
$source = @'
package com.university.server.dao;

import java.io.Console;
import java.sql.*;
import java.util.*;

public final class RolePasswordResetTool {
    private static final String URL = "jdbc:mysql://127.0.0.1:3306/university_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    private static final class Account {
        final int id;
        final String role;
        final String hash;
        Account(int id, String role, String hash) { this.id = id; this.role = role; this.hash = hash; }
    }

    public static void main(String[] args) throws Exception {
        Console console = System.console();
        java.io.BufferedReader stdin = console == null
                ? new java.io.BufferedReader(new java.io.InputStreamReader(System.in, java.nio.charset.StandardCharsets.UTF_8))
                : null;
        char[] mysqlSecret = null, studentSecret = null, instructorSecret = null, adminSecret = null;
        String dbPassword = null;
        String studentPassword = null, instructorPassword = null, adminPassword = null;
        try {
            mysqlSecret = readSecret(console, stdin, "MySQL root password (hidden): ");
            studentSecret = readSecret(console, stdin, "STUDENT password from your request (hidden): ");
            instructorSecret = readSecret(console, stdin, "INSTRUCTOR password from your request (hidden): ");
            adminSecret = readSecret(console, stdin, "ADMIN password from your request (hidden): ");
            studentPassword = new String(studentSecret);
            instructorPassword = new String(instructorSecret);
            adminPassword = new String(adminSecret);
            PasswordHasher.validateForHashing(studentPassword);
            PasswordHasher.validateForHashing(instructorPassword);
            PasswordHasher.validateForHashing(adminPassword);
            dbPassword = new String(mysqlSecret);
            Properties properties = new Properties();
            properties.setProperty("user", "root");
            properties.setProperty("password", dbPassword);

            try (Connection connection = DriverManager.getConnection(URL, properties)) {
                connection.setAutoCommit(false);
                try {
                    List<Account> before = new ArrayList<>();
                    try (PreparedStatement query = connection.prepareStatement(
                            "SELECT user_id, role FROM university_db.Users ORDER BY user_id FOR UPDATE");
                         ResultSet result = query.executeQuery()) {
                        while (result.next()) before.add(new Account(result.getInt("user_id"), result.getString("role"), null));
                    }
                    if (before.isEmpty()) throw new SQLException("university_db.Users contains no accounts; nothing was changed.");

                    Map<Integer,String> expectedHashes = new HashMap<>();
                    Map<String,Integer> counts = new TreeMap<>();
                    for (Account account : before) {
                        String password = passwordFor(account.role, studentPassword, instructorPassword, adminPassword);
                        String hash = PasswordHasher.hash(password);
                        if (!PasswordHasher.verify(password, hash)) throw new SQLException("Application verifier rejected a generated BCrypt hash; no changes committed.");
                        expectedHashes.put(account.id, hash);
                        counts.put(account.role, counts.getOrDefault(account.role, 0) + 1);
                    }

                    try (PreparedStatement update = connection.prepareStatement(
                            "UPDATE university_db.Users SET password_hash=? WHERE user_id=? AND role=?")) {
                        for (Account account : before) {
                            update.setString(1, expectedHashes.get(account.id));
                            update.setInt(2, account.id);
                            update.setString(3, account.role);
                            if (update.executeUpdate() != 1) throw new SQLException("An account changed during reset; transaction rolled back.");
                        }
                    }

                    int verified = 0;
                    try (PreparedStatement query = connection.prepareStatement(
                            "SELECT user_id, role, password_hash FROM university_db.Users ORDER BY user_id");
                         ResultSet result = query.executeQuery()) {
                        for (Account expected : before) {
                            if (!result.next()) throw new SQLException("An account is missing after update; transaction rolled back.");
                            int id = result.getInt("user_id");
                            String role = result.getString("role");
                            String hash = result.getString("password_hash");
                            String password = passwordFor(role, studentPassword, instructorPassword, adminPassword);
                            if (id != expected.id || !role.equals(expected.role) || !PasswordHasher.verify(password, hash))
                                throw new SQLException("Post-update application password verification failed; transaction rolled back.");
                            verified++;
                        }
                        if (result.next()) throw new SQLException("The account count changed during reset; transaction rolled back.");
                    }
                    connection.commit();
                    System.out.printf("Updated and verified %d existing accounts. Counts by role: %s%n", verified, counts);
                    System.out.printf("Only Users.password_hash was changed; IDs, roles, and related records were preserved.%n");
                } catch (Exception failure) {
                    connection.rollback();
                    throw failure;
                }
            }
        } finally {
            clear(mysqlSecret); clear(studentSecret); clear(instructorSecret); clear(adminSecret);
            dbPassword = null;
            studentPassword = null; instructorPassword = null; adminPassword = null;
        }
    }

    private static String passwordFor(String role, String student, String instructor, String admin) throws SQLException {
        if ("STUDENT".equals(role)) return student;
        if ("INSTRUCTOR".equals(role)) return instructor;
        if ("ADMIN".equals(role)) return admin;
        throw new SQLException("Unexpected user role found; transaction rolled back.");
    }
    private static char[] readSecret(Console console, java.io.BufferedReader stdin, String prompt) throws java.io.IOException {
        if (console != null) {
            char[] value = console.readPassword(prompt);
            if (value == null) throw new IllegalStateException("Secure input was canceled; no database update was attempted.");
            return value;
        }
        String line = stdin.readLine();
        if (line == null) throw new IllegalStateException("Secure input was canceled; no database update was attempted.");
        return line.toCharArray();
    }
    private static void clear(char[] value) { if (value != null) Arrays.fill(value, '\0'); }
}
'@

try {
    [IO.File]::WriteAllText($sourcePath, $source, [Text.UTF8Encoding]::new($false))
    $classPath = @($serverClasses,$bcryptJar,$mysqlJar) -join ';'
    & $javac -encoding UTF-8 -cp $classPath -d $tempDir $sourcePath
    if ($LASTEXITCODE -ne 0) { throw "Java helper compilation failed with exit code $LASTEXITCODE." }
    & $java -cp (@($tempDir,$classPath) -join ';') 'com.university.server.dao.RolePasswordResetTool'
    if ($LASTEXITCODE -ne 0) { throw "Role password reset failed with exit code $LASTEXITCODE. No password was logged." }
} finally {
    Remove-Item -LiteralPath $tempDir -Recurse -Force -ErrorAction SilentlyContinue
}
