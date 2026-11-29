package com.voqii.slayercup.store;

/** One {@code cup_week} row. Times are epoch seconds. */
public record WeekRow(long weekId, long calendarIndex, int attempt, String label, int season, int weekInSeason,
                      String zone, long startsAt, Long freezeAt, long endsAt, String rulesJson, String status,
                      Long frozenAt, Long closedAt, String closeReason) {
    public WeekRow withId(long id) {
        return new WeekRow(id, calendarIndex, attempt, label, season, weekInSeason, zone, startsAt, freezeAt, endsAt,
                rulesJson, status, frozenAt, closedAt, closeReason);
    }

    public WeekRow withStatus(String s, Long closed, String reason) {
        return new WeekRow(weekId, calendarIndex, attempt, label, season, weekInSeason, zone, startsAt, freezeAt, endsAt,
                rulesJson, s, frozenAt, closed, reason);
    }

    public WeekRow withFrozenAt(Long f) {
        return new WeekRow(weekId, calendarIndex, attempt, label, season, weekInSeason, zone, startsAt, freezeAt, endsAt,
                rulesJson, status, f, closedAt, closeReason);
    }
}
