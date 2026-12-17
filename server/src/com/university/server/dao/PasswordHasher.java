package com.university.server.dao;

import org.mindrot.jbcrypt.BCrypt;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * Centralized password hashing and verification for the server and maintenance tools.
 * Uses BCrypt (cost 12) for all new hashes and preserves legacy {PBKDF2} verification.
 */
public final class PasswordHasher {
    public static final int BCRYPT_COST = 12;
    public static final int MAX_BCRYPT_BYTES = 72;

    private PasswordHasher() {}

    // Reject empty inputs or passwords exceeding BCrypt's 72-byte UTF-8 limit
    public static void validateForHashing(String password) {
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("Password must not be empty.");
        }
        int utf8Bytes = password.getBytes(StandardCharsets.UTF_8).length;
        if (utf8Bytes > MAX_BCRYPT_BYTES) {
            throw new IllegalArgumentException(
                    "Password must be at most " + MAX_BCRYPT_BYTES + " UTF-8 bytes."
            );
        }
    }

    // Hash password with BCrypt after byte-length validation
    public static String hash(String password) {
        validateForHashing(password);
        return BCrypt.hashpw(password, BCrypt.gensalt(BCRYPT_COST));
    }

    // Verify plaintext password against stored BCrypt or legacy PBKDF2 hash
    public static boolean verify(String password, String encoded) {
        if (password == null || password.isEmpty() || encoded == null || encoded.isBlank()) {
            return false;
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BCRYPT_BYTES) {
            return false;
        }
        try {
            if (encoded.startsWith("$2a$") || encoded.startsWith("$2b$") || encoded.startsWith("$2y$")) {
                return BCrypt.checkpw(password, encoded);
            }
            if (encoded.startsWith("{PBKDF2}")) {
                String[] parts = encoded.substring(8).split("\\$");
                if (parts.length != 3) {
                    return false;
                }
                int rounds = Integer.parseInt(parts[0]);
                if (rounds < 1) {
                    return false;
                }
                byte[] expected = derivePbkdf2(
                        password,
                        Base64.getDecoder().decode(parts[1]),
                        rounds
                );
                return MessageDigest.isEqual(expected, Base64.getDecoder().decode(parts[2]));
            }
            return false;
        } catch (IllegalArgumentException | IndexOutOfBoundsException | GeneralSecurityException e) {
            return false;
        }
    }

    // Derive PBKDF2-HMAC-SHA256 key for legacy hash verification
    private static byte[] derivePbkdf2(String password, byte[] salt, int rounds)
            throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, rounds, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }
}
