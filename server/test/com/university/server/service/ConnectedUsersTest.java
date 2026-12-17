package com.university.server.service;

import com.university.server.dao.UserDAO;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectedUsersTest {

    private static UserDAO stubUserDao() {
        return new UserDAO() {
            @Override
            public Map<String, Object> authenticate(String username, String password) throws SQLException {
                if ("student1".equals(username) && "Student123!".equals(password)) {
                    return Map.of(
                            "user_id", 10,
                            "username", "student1",
                            "full_name", "Sara Tarek",
                            "role", "STUDENT"
                    );
                }
                if ("admin1".equals(username) && "Admin123!".equals(password)) {
                    return Map.of(
                            "user_id", 1,
                            "username", "admin1",
                            "full_name", "Nadia Hassan",
                            "role", "ADMIN"
                    );
                }
                throw new SQLException("Invalid username or password.");
            }
        };
    }

    @Test
    void loginLogoutAndUnexpectedDisconnectLifecycle() throws SQLException {
        AuthService auth = new AuthService(stubUserDao());
        AtomicBoolean studentSocketAlive = new AtomicBoolean(true);

        Map<String, Object> s1 = auth.login("student1", "Student123!", studentSocketAlive::get);
        Map<String, Object> a1 = auth.login("admin1", "Admin123!", () -> true);

        List<Map<String, Object>> active = auth.connectedUsers();
        assertEquals(2, active.size());
        assertTrue(active.stream().anyMatch(u -> "student1".equals(u.get("username")) && "Connected".equals(u.get("status"))));
        assertTrue(active.stream().anyMatch(u -> "admin1".equals(u.get("username")) && "Connected".equals(u.get("status"))));

        // Unexpected socket drop removes student1 automatically
        studentSocketAlive.set(false);
        active = auth.connectedUsers();
        assertEquals(1, active.size());
        assertEquals("admin1", active.get(0).get("username"));

        // Explicit logout removes admin1
        auth.logout((String) a1.get("token"));
        assertTrue(auth.connectedUsers().isEmpty());
        assertNull(auth.session((String) s1.get("token")));
    }

    @Test
    void duplicateAccountConnectionsTrackCountWithoutPrematureRemoval() throws SQLException {
        AuthService auth = new AuthService(stubUserDao());
        Map<String, Object> first = auth.login("student1", "Student123!", () -> true);
        Map<String, Object> second = auth.login("student1", "Student123!", () -> true);

        List<Map<String, Object>> active = auth.connectedUsers();
        assertEquals(1, active.size());
        assertEquals(2, active.get(0).get("active_connections"));

        auth.logout((String) first.get("token"));
        active = auth.connectedUsers();
        assertEquals(1, active.size());
        assertEquals(1, active.get(0).get("active_connections"));

        auth.logout((String) second.get("token"));
        assertTrue(auth.connectedUsers().isEmpty());
    }

    @Test
    void concurrentLoginsAndLogoutsAreThreadSafe() throws InterruptedException {
        AuthService auth = new AuthService(stubUserDao());
        int workers = 8;
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        CountDownLatch latch = new CountDownLatch(workers);

        for (int i = 0; i < workers; i++) {
            pool.submit(() -> {
                try {
                    Map<String, Object> res = auth.login("student1", "Student123!", () -> true);
                    auth.connectedUsers();
                    auth.logout((String) res.get("token"));
                } catch (SQLException ignored) {
                    // test verifies thread safety
                } finally {
                    latch.countDown();
                }
            });
        }

        assertTrue(latch.await(15, TimeUnit.SECONDS));
        pool.shutdown();
        assertTrue(auth.connectedUsers().isEmpty());
    }
}
