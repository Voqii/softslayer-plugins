package com.voqii.slayercup.config;

import org.bukkit.configuration.ConfigurationSection;

import java.util.List;

/** Validates config.yml; every error message starts with the key it's about. */
public final class ConfigValidator {
    private ConfigValidator() {
    }

    public static List<String> validate(ConfigurationSection config) {
        return CupConfig.parse(config).errors();
    }
}
