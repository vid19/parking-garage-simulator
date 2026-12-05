package io.github.vid19.garage.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A tiny fixed-size JDBC connection pool built on a {@link BlockingQueue}: borrowing takes a connection
 * (blocking if all are in use) and returning puts it back. Every connection has auto-commit off.
 */
public final class ConnectionPool implements AutoCloseable {

    /** Derby SQLStates that mean "retry the whole transaction": deadlock and lock timeout. */
    private static final String DEADLOCK = "40001";
    private static final String LOCK_TIMEOUT = "40XL1";
    private static final int MAX_ATTEMPTS = 6;

    private final BlockingQueue<Connection> idle;
    private final List<Connection> all = new ArrayList<>();

    public ConnectionPool(String url, int size) throws SQLException {
        this.idle = new ArrayBlockingQueue<>(size);
        for (int i = 0; i < size; i++) {
            Connection c = DriverManager.getConnection(url);
            c.setAutoCommit(false);
            c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            all.add(c);
            idle.add(c);
        }
    }

    @FunctionalInterface
    public interface SqlWork<T> {
        T apply(Connection c) throws SQLException;
    }

    /**
     * Runs {@code work} as one transaction: commit if it returns normally, roll back if it throws.
     * Deadlocks and lock timeouts are retried a few times, because Derby picks a victim and expects a retry.
     */
    public <T> T inTransaction(SqlWork<T> work) {
        for (int attempt = 1; ; attempt++) {
            Connection c = borrow();
            try {
                T result = work.apply(c);
                c.commit();
                return result;
            } catch (SQLException e) {
                rollbackQuietly(c);
                boolean retryable = DEADLOCK.equals(e.getSQLState()) || LOCK_TIMEOUT.equals(e.getSQLState());
                if (!retryable || attempt == MAX_ATTEMPTS) {
                    throw new DataAccessException("Transaction failed: " + e.getMessage(), e);
                }
                backOff(attempt);
            } catch (RuntimeException e) {
                rollbackQuietly(c);
                throw e;
            } finally {
                idle.offer(c);
            }
        }
    }

    /** Random, growing pause before a retry, so threads that collided do not collide again in lockstep. */
    private static void backOff(int attempt) {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextLong(1, 5L * attempt + 2));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DataAccessException("Interrupted while retrying a transaction", e);
        }
    }

    private Connection borrow() {
        try {
            return idle.take();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DataAccessException("Interrupted while waiting for a database connection", e);
        }
    }

    private static void rollbackQuietly(Connection c) {
        try {
            c.rollback();
        } catch (SQLException ignored) {
            // The original failure is the one worth reporting.
        }
    }

    @Override
    public void close() {
        for (Connection c : all) {
            try {
                c.close();
            } catch (SQLException ignored) {
                // Closing on shutdown; nothing useful to do.
            }
        }
    }
}
