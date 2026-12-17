package com.university.server.dao;

import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PasswordHasherTest {
    @Test
    void hashesAndVerifiesCorrectPasswordAndRejectsIncorrect() {
        String hash = PasswordHasher.hash("SynthPass#2026");
        assertTrue(hash.startsWith("$2a$12$"));
        assertTrue(PasswordHasher.verify("SynthPass#2026", hash));
        assertFalse(PasswordHasher.verify("WrongPass#2026", hash));
    }

    @Test
    void producesDifferentSaltedHashesForSamePassword() {
        String first = PasswordHasher.hash("SameSyntheticSecret!");
        String second = PasswordHasher.hash("SameSyntheticSecret!");
        assertNotEquals(first, second);
        assertTrue(PasswordHasher.verify("SameSyntheticSecret!", first));
        assertTrue(PasswordHasher.verify("SameSyntheticSecret!", second));
    }

    @Test
    void preservesSpacesWithoutTrimming() {
        String password = "  lead space mid  trail  ";
        String hash = PasswordHasher.hash(password);
        assertTrue(PasswordHasher.verify(password, hash));
        assertFalse(PasswordHasher.verify(password.trim(), hash));
    }

    @Test
    void supportsNonAsciiPasswordsWithin72Utf8Bytes() {
        String password = "كلمة_مرور_2026!";
        assertTrue(password.getBytes(StandardCharsets.UTF_8).length <= 72);
        String hash = PasswordHasher.hash(password);
        assertTrue(PasswordHasher.verify(password, hash));
        assertFalse(PasswordHasher.verify("كلمة_مرور_2025!", hash));
    }

    @Test
    void rejectsPasswordsExceeding72Utf8BytesWithoutTruncation() {
        String exactly72 = "a".repeat(72);
        String hash72 = PasswordHasher.hash(exactly72);
        assertTrue(PasswordHasher.verify(exactly72, hash72));

        String over72Ascii = "a".repeat(73);
        IllegalArgumentException overAsciiErr = assertThrows(IllegalArgumentException.class, () -> PasswordHasher.hash(over72Ascii));
        assertTrue(overAsciiErr.getMessage().contains("72"));
        assertFalse(PasswordHasher.verify(over72Ascii, hash72));

        // 25 3-byte UTF-8 characters = 75 bytes (> 72 bytes) even though length() == 25.
        String over72Multibyte = "أ".repeat(38);
        assertTrue(over72Multibyte.getBytes(StandardCharsets.UTF_8).length > 72);
        IllegalArgumentException overUtf8Err = assertThrows(IllegalArgumentException.class, () -> PasswordHasher.hash(over72Multibyte));
        assertTrue(overUtf8Err.getMessage().contains("72"));
    }

    @Test
    void rejectsNullAndEmptyInputsAndMalformedHashes() {
        IllegalArgumentException nullErr = assertThrows(IllegalArgumentException.class, () -> PasswordHasher.hash(null));
        IllegalArgumentException emptyErr = assertThrows(IllegalArgumentException.class, () -> PasswordHasher.hash(""));
        assertNotNull(nullErr.getMessage());
        assertNotNull(emptyErr.getMessage());

        String validHash = PasswordHasher.hash("ValidPass123");
        assertFalse(PasswordHasher.verify(null, validHash));
        assertFalse(PasswordHasher.verify("", validHash));
        assertFalse(PasswordHasher.verify("ValidPass123", null));
        assertFalse(PasswordHasher.verify("ValidPass123", ""));
        assertFalse(PasswordHasher.verify("ValidPass123", "   "));
        assertFalse(PasswordHasher.verify("ValidPass123", "not-a-hash"));
        assertFalse(PasswordHasher.verify("ValidPass123", "$2a$"));
        assertFalse(PasswordHasher.verify("ValidPass123", "$2a$12$"));
        assertFalse(PasswordHasher.verify("ValidPass123", "$2a$12$short"));
        assertFalse(PasswordHasher.verify("ValidPass123", "$2a$10$examplehashplaceholder0000000000000000000000000000"));
        assertFalse(PasswordHasher.verify("ValidPass123", "{PBKDF2}malformed"));
        assertFalse(PasswordHasher.verify("ValidPass123", "{PBKDF2}0$abc$def"));
    }

    @Test
    void verifiesLegacyPbkdf2HashesAndResetCompatibleBcryptHashes() throws Exception {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        PBEKeySpec spec = new PBEKeySpec("LegacyPass#1".toCharArray(), salt, 10_000, 256);
        byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        spec.clearPassword();
        String legacy = "{PBKDF2}10000$"
                + Base64.getEncoder().withoutPadding().encodeToString(salt) + "$"
                + Base64.getEncoder().withoutPadding().encodeToString(key);

        assertTrue(PasswordHasher.verify("LegacyPass#1", legacy));
        assertFalse(PasswordHasher.verify("WrongLegacy", legacy));

        String bcryptDirect = BCrypt.hashpw("ResetToolSynth!1", BCrypt.gensalt(PasswordHasher.BCRYPT_COST));
        assertTrue(PasswordHasher.verify("ResetToolSynth!1", bcryptDirect));
    }

    @Test
    void verifiesRolePasswordsAndUserDaoValidationAcrossAllThreeRoles() {
        for (String role : List.of("STUDENT", "INSTRUCTOR", "ADMIN")) {
            String syntheticPassword = "Role_" + role + "_Pass!9";
            String hash = PasswordHasher.hash(syntheticPassword);
            assertTrue(PasswordHasher.verify(syntheticPassword, hash), "Failed verification for role " + role);
        }

        UserDAO dao = new UserDAO();
        SQLException tooShort = assertThrows(SQLException.class, () -> dao.manage("ADD", Map.of(
                "role", "STUDENT",
                "username", "synth_student",
                "fullName", "Synthetic Student",
                "email", "synth@university.edu",
                "department", "CS",
                "academicYear", 1,
                "password", "short7"
        )));
        assertTrue(tooShort.getMessage().contains("eight characters"));

        SQLException tooLong = assertThrows(SQLException.class, () -> dao.manage("ADD", Map.of(
                "role", "INSTRUCTOR",
                "username", "synth_inst",
                "fullName", "Synthetic Instructor",
                "email", "inst_synth@university.edu",
                "department", "CS",
                "password", "p".repeat(73)
        )));
        assertTrue(tooLong.getMessage().contains("72 UTF-8 bytes"));
    }
}
