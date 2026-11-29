package com.voqii.slayercup.store;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Owns the single SQLite connection and the single writer thread {@code SlayerCup-DB}. Every DB access goes
 * through {@link #submit}/{@link #call}, so statements never run concurrently and never on the main thread.
 */
public final class CupStore {

    @FunctionalInterface
    public interface SqlTask {
        void run(Connection c) throws Exception;
    }

    @FunctionalInterface
    public interface SqlFn<T> {
        T apply(Connection c) throws Exception;
    }

    private final File file;
    private final Logger log;
    private final AtomicInteger depth = new AtomicInteger();
    private final ExecutorService executor;
    private Connection conn;

    public CupStore(File file, Logger log) {
        this.file = file;
        this.log = log;
        this.executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(), r -> {
            Thread t = new Thread(r, "SlayerCup-DB");
            t.setDaemon(true);
            return t;
        });
    }

    /** Opens the connection and creates the schema, on the DB thread; waits up to 10 s. */
    public void open() throws Exception {
        call(c -> null).get(10, TimeUnit.SECONDS); // ensure the executor thread exists
        executor.submit(() -> {
            try {
                try {
                    Class.forName("org.sqlite.JDBC");
                } catch (ClassNotFoundException ignored) {
                    // DriverManager may still find it via the service loader
                }
                File parent = file.getAbsoluteFile().getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                conn = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
                try (Statement st = conn.createStatement()) {
                    st.execute("PRAGMA journal_mode=WAL");
                    st.execute("PRAGMA synchronous=NORMAL");
                    st.execute("PRAGMA busy_timeout=5000");
                    st.execute("PRAGMA foreign_keys=ON");
                }
                Schema.create(conn);
                return null;
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        }).get(10, TimeUnit.SECONDS);
    }

    public CompletableFuture<Void> submit(SqlTask task) {
        return call(c -> {
            task.run(c);
            return null;
        });
    }

    public <T> CompletableFuture<T> call(SqlFn<T> fn) {
        CompletableFuture<T> f = new CompletableFuture<>();
        depth.incrementAndGet();
        try {
            executor.execute(() -> {
                try {
                    f.complete(fn.apply(conn));
                } catch (Throwable t) {
                    log.log(Level.SEVERE, "Database task failed", t);
                    f.completeExceptionally(t);
                } finally {
                    depth.decrementAndGet();
                }
            });
        } catch (RuntimeException rejected) {
            depth.decrementAndGet();
            f.completeExceptionally(rejected);
        }
        return f;
    }

    /** Runs {@code task} in one transaction. Call from inside a DB task. */
    public static void tx(Connection c, SqlTask task) throws Exception {
        boolean auto = c.getAutoCommit();
        c.setAutoCommit(false);
        try {
            task.run(c);
            c.commit();
        } catch (Throwable t) {
            c.rollback();
            throw t;
        } finally {
            c.setAutoCommit(auto);
        }
    }

    public int queueDepth() {
        return depth.get();
    }

    /** Waits until everything queued so far has run (tests, shutdown, debug). */
    public void flush() throws Exception {
        call(c -> null).get(30, TimeUnit.SECONDS);
    }

    /** Stops accepting work, waits up to {@code seconds} for the queue, then closes the connection. */
    public int close(int seconds) {
        int dropped = 0;
        executor.shutdown();
        try {
            if (!executor.awaitTermination(seconds, TimeUnit.SECONDS)) {
                List<Runnable> rest = executor.shutdownNow();
                dropped = rest.size();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try {
            if (conn != null) {
                conn.close();
            }
        } catch (SQLException e) {
            log.log(Level.WARNING, "Closing the database failed", e);
        }
        return dropped;
    }

    public <T> T await(CompletableFuture<T> f, int seconds) throws Exception {
        try {
            return f.get(seconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new IllegalStateException("database did not answer within " + seconds + " s", e);
        }
    }
}
