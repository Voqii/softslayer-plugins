package com.voqii.slayercup.core;

import java.util.UUID;

/**
 * One finish offered to the Cup. {@code setAt} is epoch seconds on the Cup clock (live) or the TimingSystem finish
 * date (backfill); {@code tsDate} is always the TimingSystem date when known. {@code guild} may be null (unguilded).
 */
public record RunRecord(int trackId, UUID uuid, String name, long timeMs, long setAt, Long tsDate,
                        GuildRef guild, Integer tsFinishId, Source source) {
}
