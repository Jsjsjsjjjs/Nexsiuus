package dev.nexus.practice;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * All JDBC work runs on one background thread, so the Paper main thread never waits on MySQL.
 * Callers get a CompletableFuture and must hop back to the main thread before touching Bukkit.
 */
final class Database {

    record Stats(int rating, int wins, int losses, int streak, int best) {}
    record Row(String name, int rating) {}
    record Settle(int winnerOld, int loserOld, int winnerNew, int loserNew, int change) {}

    @FunctionalInterface
    private interface Task<T> {
        T run(Connection c) throws SQLException;
    }

    private final String url;
    private final String user;
    private final String pass;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "nexus-practice-db");
        t.setDaemon(true);
        return t;
    });
    private Connection conn;
    private boolean closed;

    Database(String url, String user, String pass) {
        this.url = url;
        this.user = user;
        this.pass = pass;
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException ex) {
            throw new IllegalStateException("MySQL driver missing (plugin.yml libraries could not be downloaded?)", ex);
        }
    }

    private synchronized <T> CompletableFuture<T> submit(Task<T> task) {
        if (closed) return CompletableFuture.failedFuture(
                new IllegalStateException("Practice database is already closed"));
        try {
            return CompletableFuture.supplyAsync(() -> {
                try {
                    return task.run(connection());
                } catch (SQLException ex) {
                    closeQuietly();
                    throw new CompletionException(ex);
                }
            }, executor);
        } catch (RejectedExecutionException ex) {
            return CompletableFuture.failedFuture(ex);
        }
    }

    private Connection connection() throws SQLException {
        if (conn == null || conn.isClosed() || !conn.isValid(2)) {
            closeQuietly();
            conn = DriverManager.getConnection(url, user, pass);
        }
        return conn;
    }

    private void closeQuietly() {
        try {
            if (conn != null) conn.close();
        } catch (SQLException ignored) {
            // already broken
        }
        conn = null;
    }

    synchronized void close() {
        if (closed) return;
        closed = true;
        // Queue connection cleanup behind any in-flight JDBC operation, then reject new work.
        try {
            executor.execute(this::closeQuietly);
        } catch (RejectedExecutionException ignored) {
            // The executor was already stopping; no new database work can be accepted.
        } finally {
            executor.shutdown();
        }
    }

    CompletableFuture<Void> init() {
        return submit(c -> {
            try (Statement s = c.createStatement()) {
                s.executeUpdate("CREATE TABLE IF NOT EXISTS ranked_stats (uuid VARCHAR(36) NOT NULL, name VARCHAR(16) NOT NULL, "
                        + "kit VARCHAR(32) NOT NULL, rating INT NOT NULL DEFAULT 1000, wins INT NOT NULL DEFAULT 0, "
                        + "losses INT NOT NULL DEFAULT 0, streak INT NOT NULL DEFAULT 0, best_streak INT NOT NULL DEFAULT 0, "
                        + "updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, "
                        + "PRIMARY KEY(uuid,kit), INDEX ladder(kit,rating)) ENGINE=InnoDB");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS ranked_matches (id BIGINT AUTO_INCREMENT PRIMARY KEY, "
                        + "kit VARCHAR(32) NOT NULL, winner_uuid VARCHAR(36) NOT NULL, loser_uuid VARCHAR(36) NOT NULL, "
                        + "winner_rating_change INT NOT NULL, loser_rating_change INT NOT NULL, "
                        + "played_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, INDEX recent(played_at), "
                        + "INDEX kit_recent(kit,played_at)) ENGINE=InnoDB");
                s.executeUpdate("CREATE TABLE IF NOT EXISTS ranked_rivalries (player_a VARCHAR(36) NOT NULL, "
                        + "player_b VARCHAR(36) NOT NULL, kit VARCHAR(32) NOT NULL, games INT NOT NULL DEFAULT 0, "
                        + "a_wins INT NOT NULL DEFAULT 0, b_wins INT NOT NULL DEFAULT 0, last_winner VARCHAR(36) NOT NULL, "
                        + "last_played TIMESTAMP DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(player_a,player_b,kit), "
                        + "INDEX rivalry_recent(kit,last_played)) ENGINE=InnoDB");
            }
            return null;
        });
    }

    private static void ensure(Connection c, String uuid, String name, String kit) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT IGNORE INTO ranked_stats(uuid,name,kit,rating) VALUES(?,?,?,1000)")) {
            ps.setString(1, uuid);
            ps.setString(2, name);
            ps.setString(3, kit);
            ps.executeUpdate();
        }
    }

    CompletableFuture<Integer> rating(String uuid, String name, String kit) {
        return submit(c -> {
            ensure(c, uuid, name, kit);
            try (PreparedStatement ps = c.prepareStatement("SELECT rating FROM ranked_stats WHERE uuid=? AND kit=?")) {
                ps.setString(1, uuid);
                ps.setString(2, kit);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 1000;
                }
            }
        });
    }

    CompletableFuture<Stats> stats(String uuid, String name, String kit) {
        return submit(c -> {
            ensure(c, uuid, name, kit);
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT rating,wins,losses,streak,best_streak FROM ranked_stats WHERE uuid=? AND kit=?")) {
                ps.setString(1, uuid);
                ps.setString(2, kit);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? new Stats(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5)) : null;
                }
            }
        });
    }

    CompletableFuture<List<Row>> top(String kit, int limit) {
        return submit(c -> {
            List<Row> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT name,rating FROM ranked_stats WHERE kit=? ORDER BY rating DESC, wins DESC LIMIT ?")) {
                ps.setString(1, kit);
                ps.setInt(2, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(new Row(rs.getString(1), rs.getInt(2)));
                }
            }
            return out;
        });
    }

    /**
     * Records one finished match in a single transaction: both ratings (read under row locks, so the Elo math
     * always uses the committed values), win/loss/streak counters, match history and the head-to-head record.
     */
    CompletableFuture<Settle> settle(String wu, String wn, String lu, String ln, String kit, int k) {
        return submit(c -> {
            c.setAutoCommit(false);
            try {
                ensure(c, wu, wn, kit);
                ensure(c, lu, ln, kit);
                int wr = 1000;
                int lr = 1000;
                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT uuid,rating FROM ranked_stats WHERE kit=? AND uuid IN (?,?) ORDER BY uuid FOR UPDATE")) {
                    ps.setString(1, kit);
                    ps.setString(2, wu);
                    ps.setString(3, lu);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            if (rs.getString(1).equals(wu)) wr = rs.getInt(2); else lr = rs.getInt(2);
                        }
                    }
                }
                double expected = 1.0 / (1.0 + Math.pow(10, (lr - wr) / 400.0));
                int gain = Math.max(1, (int) Math.round(k * (1.0 - expected)));
                int nw = wr + gain;
                int nl = Math.max(0, lr - gain);

                // best_streak is assigned before streak so it sees the old streak value.
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE ranked_stats SET name=?, rating=?, wins=wins+1, best_streak=GREATEST(best_streak,streak+1), "
                                + "streak=streak+1 WHERE uuid=? AND kit=?")) {
                    ps.setString(1, wn);
                    ps.setInt(2, nw);
                    ps.setString(3, wu);
                    ps.setString(4, kit);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE ranked_stats SET name=?, rating=?, losses=losses+1, streak=0 WHERE uuid=? AND kit=?")) {
                    ps.setString(1, ln);
                    ps.setInt(2, nl);
                    ps.setString(3, lu);
                    ps.setString(4, kit);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO ranked_matches(kit,winner_uuid,loser_uuid,winner_rating_change,loser_rating_change) VALUES(?,?,?,?,?)")) {
                    ps.setString(1, kit);
                    ps.setString(2, wu);
                    ps.setString(3, lu);
                    ps.setInt(4, nw - wr);
                    ps.setInt(5, nl - lr);
                    ps.executeUpdate();
                }
                boolean winnerIsA = wu.compareTo(lu) < 0;
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO ranked_rivalries(player_a,player_b,kit,games,a_wins,b_wins,last_winner) VALUES(?,?,?,1,?,?,?) "
                                + "ON DUPLICATE KEY UPDATE games=games+1, a_wins=a_wins+?, b_wins=b_wins+?, last_winner=?, "
                                + "last_played=CURRENT_TIMESTAMP")) {
                    int aw = winnerIsA ? 1 : 0;
                    int bw = winnerIsA ? 0 : 1;
                    ps.setString(1, winnerIsA ? wu : lu);
                    ps.setString(2, winnerIsA ? lu : wu);
                    ps.setString(3, kit);
                    ps.setInt(4, aw);
                    ps.setInt(5, bw);
                    ps.setString(6, wu);
                    ps.setInt(7, aw);
                    ps.setInt(8, bw);
                    ps.setString(9, wu);
                    ps.executeUpdate();
                }
                c.commit();
                return new Settle(wr, lr, nw, nl, gain);
            } catch (SQLException ex) {
                c.rollback();
                throw ex;
            } finally {
                c.setAutoCommit(true);
            }
        });
    }
}
