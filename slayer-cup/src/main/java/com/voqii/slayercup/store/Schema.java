package com.voqii.slayercup.store;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** The §6 schema. Every statement is idempotent, so {@link #create} can run on every enable. */
public final class Schema {
    public static final int VERSION = 1;

    private Schema() {
    }

    private static final String[] DDL = {
            "CREATE TABLE IF NOT EXISTS cup_meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)",
            """
            CREATE TABLE IF NOT EXISTS cup_week (
              week_id         INTEGER PRIMARY KEY AUTOINCREMENT,
              calendar_index  INTEGER NOT NULL,
              attempt         INTEGER NOT NULL DEFAULT 0,
              label           TEXT    NOT NULL,
              season          INTEGER NOT NULL,
              week_in_season  INTEGER NOT NULL,
              zone            TEXT    NOT NULL,
              starts_at       INTEGER NOT NULL,
              freeze_at       INTEGER,
              ends_at         INTEGER NOT NULL,
              rules_json      TEXT    NOT NULL,
              status          TEXT    NOT NULL CHECK (status IN ('OPEN','CLOSING','CLOSED')),
              frozen_at       INTEGER,
              closed_at       INTEGER,
              close_reason    TEXT
            )""",
            "CREATE UNIQUE INDEX IF NOT EXISTS one_open_week ON cup_week(status) WHERE status IN ('OPEN','CLOSING')",
            """
            CREATE TABLE IF NOT EXISTS cup_week_track (
              week_id INTEGER NOT NULL REFERENCES cup_week(week_id), slot INTEGER NOT NULL,
              track_id INTEGER NOT NULL, command_name TEXT NOT NULL, display_name TEXT NOT NULL,
              easy INTEGER NOT NULL DEFAULT 0, source TEXT NOT NULL,
              PRIMARY KEY (week_id, slot))""",
            """
            CREATE TABLE IF NOT EXISTS cup_best (
              week_id INTEGER NOT NULL, track_id INTEGER NOT NULL, uuid TEXT NOT NULL,
              name TEXT NOT NULL, time_ms INTEGER NOT NULL, set_at INTEGER NOT NULL, ts_date INTEGER,
              guild_tag TEXT, guild_display TEXT, ts_finish_id INTEGER, source TEXT NOT NULL,
              voided INTEGER NOT NULL DEFAULT 0,
              PRIMARY KEY (week_id, track_id, uuid))""",
            """
            CREATE TABLE IF NOT EXISTS cup_run_log (
              id INTEGER PRIMARY KEY AUTOINCREMENT, week_id INTEGER NOT NULL, track_id INTEGER NOT NULL,
              uuid TEXT NOT NULL, name TEXT NOT NULL, time_ms INTEGER NOT NULL, at INTEGER NOT NULL,
              guild_tag TEXT, ts_finish_id INTEGER, source TEXT NOT NULL,
              result TEXT NOT NULL)""",
            "CREATE INDEX IF NOT EXISTS run_log_player ON cup_run_log(uuid, week_id)",
            """
            CREATE TABLE IF NOT EXISTS cup_guild_snapshot (
              week_id INTEGER NOT NULL, uuid TEXT NOT NULL, guild_tag TEXT NOT NULL, guild_display TEXT NOT NULL,
              join_date_ms INTEGER NOT NULL, verified INTEGER NOT NULL, PRIMARY KEY (week_id, uuid))""",
            """
            CREATE TABLE IF NOT EXISTS cup_void (
              week_id INTEGER NOT NULL, uuid TEXT NOT NULL, track_id INTEGER NOT NULL,
              by_name TEXT NOT NULL, reason TEXT, at INTEGER NOT NULL, PRIMARY KEY (week_id, uuid, track_id))""",
            """
            CREATE TABLE IF NOT EXISTS cup_result (
              week_id INTEGER NOT NULL, kind TEXT NOT NULL,
              track_id INTEGER NOT NULL DEFAULT 0, position INTEGER NOT NULL,
              subject TEXT NOT NULL, name TEXT NOT NULL, points INTEGER NOT NULL, time_ms INTEGER,
              PRIMARY KEY (week_id, kind, track_id, position))""",
            "CREATE TABLE IF NOT EXISTS cup_season (season INTEGER PRIMARY KEY, status TEXT NOT NULL, closed_at INTEGER)",
            """
            CREATE TABLE IF NOT EXISTS cup_season_points (
              season INTEGER NOT NULL, kind TEXT NOT NULL, subject TEXT NOT NULL, name TEXT NOT NULL,
              points INTEGER NOT NULL, wins INTEGER NOT NULL, weeks INTEGER NOT NULL, PRIMARY KEY (season, kind, subject))""",
            """
            CREATE TABLE IF NOT EXISTS cup_reward_log (
              scope TEXT NOT NULL, kind TEXT NOT NULL, position INTEGER NOT NULL, uuid TEXT NOT NULL,
              command TEXT NOT NULL, status TEXT NOT NULL, at INTEGER NOT NULL,
              PRIMARY KEY (scope, kind, uuid, command))""",
            """
            CREATE TABLE IF NOT EXISTS cup_notice (
              uuid TEXT NOT NULL, week_id INTEGER NOT NULL, track_id INTEGER NOT NULL,
              payload TEXT NOT NULL, created_at INTEGER NOT NULL, delivered INTEGER NOT NULL DEFAULT 0,
              PRIMARY KEY (uuid, week_id, track_id))""",
            """
            CREATE TABLE IF NOT EXISTS cup_player (
              uuid TEXT PRIMARY KEY, name TEXT NOT NULL, notify INTEGER NOT NULL DEFAULT 1, last_seen_week INTEGER)""",
            "INSERT OR IGNORE INTO cup_meta(key, value) VALUES ('schema_version', '" + VERSION + "')",
    };

    public static void create(Connection c) throws SQLException {
        try (Statement st = c.createStatement()) {
            for (String sql : DDL) {
                st.execute(sql);
            }
        }
    }
}
