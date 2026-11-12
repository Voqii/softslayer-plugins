package com.voqii.playertitles;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

/** Who owns and wears what. Everything is held in memory; writes go to SQLite on a single background thread. */
public class TitleStore {

    private final Map<UUID, Set<String>> owned = new ConcurrentHashMap<>();
    private final Map<UUID, String> equipped = new ConcurrentHashMap<>();
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> new Thread(r, "PlayerTitles-db"));
    private final Logger log;
    private Connection conn;

    public TitleStore(File dbFile, Logger log) throws SQLException {
        this.log = log;
        conn = DriverManager.getConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
        try (Statement s = conn.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS title_owned (uuid TEXT NOT NULL, title_id TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (uuid, title_id))");
            s.execute("CREATE TABLE IF NOT EXISTS title_equipped (uuid TEXT NOT NULL PRIMARY KEY, title_id TEXT NOT NULL)");
            try (ResultSet rs = s.executeQuery("SELECT uuid, title_id FROM title_owned")) {
                while (rs.next()) {
                    owned.computeIfAbsent(UUID.fromString(rs.getString(1)), k -> ConcurrentHashMap.newKeySet()).add(rs.getString(2));
                }
            }
            try (ResultSet rs = s.executeQuery("SELECT uuid, title_id FROM title_equipped")) {
                while (rs.next()) {
                    equipped.put(UUID.fromString(rs.getString(1)), rs.getString(2));
                }
            }
        }
    }

    public Set<String> owned(UUID id) {
        return owned.getOrDefault(id, Set.of());
    }

    public boolean has(UUID id, String title) {
        return owned(id).contains(title);
    }

    public String equipped(UUID id) {
        return equipped.get(id);
    }

    public List<UUID> holders(String title) {
        List<UUID> out = new ArrayList<>();
        owned.forEach((u, set) -> { if (set.contains(title)) out.add(u); });
        return out;
    }

    /** @return false if they already had it */
    public boolean give(UUID id, String title) {
        if (!owned.computeIfAbsent(id, k -> ConcurrentHashMap.newKeySet()).add(title)) return false;
        write("INSERT OR IGNORE INTO title_owned (uuid, title_id, at) VALUES (?, ?, ?)", id.toString(), title, System.currentTimeMillis());
        return true;
    }

    /** @return false if they did not have it. Also unequips it. */
    public boolean revoke(UUID id, String title) {
        Set<String> set = owned.get(id);
        if (set == null || !set.remove(title)) return false;
        write("DELETE FROM title_owned WHERE uuid = ? AND title_id = ?", id.toString(), title);
        if (title.equals(equipped.get(id))) unequip(id);
        return true;
    }

    public void equip(UUID id, String title) {
        equipped.put(id, title);
        write("INSERT OR REPLACE INTO title_equipped (uuid, title_id) VALUES (?, ?)", id.toString(), title);
    }

    public void unequip(UUID id) {
        if (equipped.remove(id) != null) write("DELETE FROM title_equipped WHERE uuid = ?", id.toString());
    }

    /** Removes a deleted title from everybody. */
    public void purge(String title) {
        owned.values().forEach(s -> s.remove(title));
        equipped.entrySet().removeIf(e -> e.getValue().equals(title));
        write("DELETE FROM title_owned WHERE title_id = ?", title);
        write("DELETE FROM title_equipped WHERE title_id = ?", title);
    }

    private void write(String sql, Object... args) {
        writer.execute(() -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
                ps.executeUpdate();
            } catch (SQLException e) {
                log.warning("Title database write failed: " + e.getMessage());
            }
        });
    }

    public void close() {
        writer.shutdown();
        try { writer.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        try { conn.close(); } catch (SQLException ignored) { }
    }
}
