package com.kotsasmin.netbar;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/** Remembers which admins turned the bar on (plugins/NetBar/toggles.yml). Default is off. */
final class ToggleStore {
    private final File file;
    private final Logger log;
    private final Set<UUID> enabled = ConcurrentHashMap.newKeySet();

    ToggleStore(File dataFolder, Logger log) {
        this.file = new File(dataFolder, "toggles.yml");
        this.log = log;
        load();
    }

    boolean isOn(UUID id) {
        return enabled.contains(id);
    }

    /** @return the new state */
    boolean toggle(UUID id) {
        boolean on = enabled.add(id) || !enabled.remove(id);
        save();
        return on;
    }

    private void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String s : y.getStringList("enabled")) {
            try {
                enabled.add(UUID.fromString(s));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("enabled", enabled.stream().map(UUID::toString).sorted().toList());
        try {
            file.getParentFile().mkdirs();
            y.save(file);
        } catch (IOException e) {
            log.warning("Could not save " + file + ": " + e.getMessage());
        }
    }
}
