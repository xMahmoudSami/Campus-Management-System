package com.university.server.service;

import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class CourseCapacityPolicyTest {
    @Test
    void permitsCapacityAtOrAboveActiveEnrollmentCount() throws SQLException {
        CourseCapacityPolicy.ensureCapacityCanBeSet(5, 5);
        CourseCapacityPolicy.ensureCapacityCanBeSet(6, 5);
    }

    @Test
    void rejectsCapacityBelowActiveEnrollmentCount() {
        SQLException error = assertThrows(SQLException.class,
                () -> CourseCapacityPolicy.ensureCapacityCanBeSet(4, 5));
        assertTrue(error.getMessage().contains("active enrollments"));
    }

    @Test
    void rejectsNonPositiveCapacity() {
        SQLException error = assertThrows(SQLException.class, () -> CourseCapacityPolicy.ensureCapacityCanBeSet(0, 0));
        assertTrue(error.getMessage().contains("positive"));
    }

    @Test
    void concurrentRegistrationsForLastSeatAllowOnlyOneSuccess() throws Exception {
        int courseId = 981_247;
        AtomicInteger enrolled = new AtomicInteger(0);
        AtomicInteger successes = new AtomicInteger(0);
        AtomicInteger rejected = new AtomicInteger(0);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = pool.submit(() -> attemptRegistration(courseId, enrolled, successes, rejected, ready, start));
            Future<?> second = pool.submit(() -> attemptRegistration(courseId, enrolled, successes, rejected, ready, start));
            ready.await();
            start.countDown();
            first.get();
            second.get();
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, successes.get());
        assertEquals(1, rejected.get());
        assertEquals(1, enrolled.get());
    }

    private static void attemptRegistration(int courseId, AtomicInteger enrolled,
                                            AtomicInteger successes, AtomicInteger rejected,
                                            CountDownLatch ready, CountDownLatch start) {
        try {
            ready.countDown();
            start.await();
            EnrollmentService.withCourseLock(courseId, () -> {
                if (enrolled.get() >= 1) throw new SQLException("Course is full");
                enrolled.incrementAndGet();
            });
            successes.incrementAndGet();
        } catch (SQLException expected) {
            rejected.incrementAndGet();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(interrupted);
        }
    }
}
