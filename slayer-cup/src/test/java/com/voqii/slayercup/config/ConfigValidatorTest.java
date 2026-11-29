package com.voqii.slayercup.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConfigValidatorTest {
    private static YamlConfiguration defaults() throws Exception {
        try (var in = ConfigValidatorTest.class.getResourceAsStream("/config.yml")) {
            assertNotNull(in, "config.yml resource");
            return YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    private static boolean names(List<String> errors, String key) {
        return errors.stream().anyMatch(e -> e.startsWith(key));
    }

    @Test
    void shippedDefaultsAreValid() throws Exception {
        assertEquals(List.of(), ConfigValidator.validate(defaults()));
    }

    @Test
    void badTimezone() throws Exception {
        YamlConfiguration c = defaults();
        c.set("week.timezone", "Mars/Base");
        List<String> e = ConfigValidator.validate(c);
        assertTrue(names(e, "week.timezone"), e.toString());
    }

    @Test
    void anchorNotOnResetDay() throws Exception {
        YamlConfiguration c = defaults();
        c.set("season.anchor", "2026-11-03"); // a Tuesday
        List<String> e = ConfigValidator.validate(c);
        assertTrue(names(e, "season.anchor"), e.toString());
        c.set("season.anchor", "2026-11-02"); // a Monday
        assertEquals(List.of(), ConfigValidator.validate(c));
    }

    @Test
    void economyRewardRefused() throws Exception {
        YamlConfiguration c = defaults();
        c.set("rewards.weekly.drivers.1", List.of("eco give {player} 100"));
        List<String> e = ConfigValidator.validate(c);
        assertTrue(names(e, "rewards.weekly.drivers.1"), e.toString());
        assertTrue(CupConfig.parse(c).config().weeklyRewards.drivers().getOrDefault(1, List.of()).isEmpty());
        c.set("rewards.allow-economy", true);
        assertFalse(names(ConfigValidator.validate(c), "rewards.weekly.drivers.1"));
    }

    @Test
    void otherKeys() throws Exception {
        YamlConfiguration c = defaults();
        c.set("week.reset-day", "FUNDAY");
        c.set("week.freeze-time", "25:99");
        c.set("tracks.count", 9);
        c.set("scoring.points", List.of());
        c.set("scoring.guild-top-drivers", 0);
        c.set("discord.enabled", true);
        c.set("discord.webhook-url", "http://example.invalid/hook");
        List<String> e = ConfigValidator.validate(c);
        for (String k : List.of("week.reset-day", "week.freeze-time", "tracks.count", "scoring.points",
                "scoring.guild-top-drivers", "discord.webhook-url")) {
            assertTrue(names(e, k), k + " in " + e);
        }
        CupConfig parsed = CupConfig.parse(c).config();
        assertEquals(3, parsed.trackCount, "bad keys fall back to defaults");
        assertEquals(26, new com.voqii.slayercup.core.PointsTable(parsed.points, parsed.finisherPoint).pointsFor(1));
    }
}
