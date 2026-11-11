package com.kotsasmin.netbar;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/** Per-admin settings in plugins/NetBar/settings.yml: bar on/off (default off) and display mode. */
final class Settings {
    private static final class Entry {
        boolean enabled;
        BarFormatter.Mode mode = BarFormatter.Mode.CLASSIC;
    }

    private final File file;
    private final File legacyFile;
    private final Logger log;
    private final Map<UUID, Entry> admins = new ConcurrentHashMap<UUID, Entry>();

    Settings(File dataFolder, Logger log) {
        this.file = new File(dataFolder, "settings.yml");
        this.legacyFile = new File(dataFolder, "toggles.yml");
        this.log = log;
        load();
    }

    boolean isOn(UUID id) {
        Entry e = admins.get(id);
        return e != null && e.enabled;
    }

    BarFormatter.Mode mode(UUID id) {
        Entry e = admins.get(id);
        return e == null ? BarFormatter.Mode.CLASSIC : e.mode;
    }

    /** @return the new state */
    boolean toggle(UUID id) {
        Entry e = entry(id);
        e.enabled = !e.enabled;
        save();
        return e.enabled;
    }

    /** Sets the mode and turns the bar on: picking a mode means you want to see it. */
    void setMode(UUID id, BarFormatter.Mode mode) {
        Entry e = entry(id);
        e.mode = mode;
        e.enabled = true;
        save();
    }

    void turnOn(UUID id) {
        Entry e = entry(id);
        if (e.enabled) return;
        e.enabled = true;
        save();
    }

    private Entry entry(UUID id) {
        Entry e = admins.get(id);
        if (e == null) {
            e = new Entry();
            admins.put(id, e);
        }
        return e;
    }

    private void load() {
        if (file.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
            ConfigurationSection sec = y.getConfigurationSection("admins");
            if (sec == null) return;
            for (String key : sec.getKeys(false)) {
                try {
                    Entry e = new Entry();
                    e.enabled = sec.getBoolean(key + ".enabled", false);
                    e.mode = BarFormatter.Mode.parse(sec.getString(key + ".mode", "classic"));
                    if (e.mode == null) e.mode = BarFormatter.Mode.CLASSIC;
                    admins.put(UUID.fromString(key), e);
                } catch (IllegalArgumentException ignored) {
                }
            }
        } else if (legacyFile.exists()) {
            // NetBar 1.0 stored only a list of admins with the bar on.
            YamlConfiguration y = YamlConfiguration.loadConfiguration(legacyFile);
            for (String s : y.getStringList("enabled")) {
                try {
                    entry(UUID.fromString(s)).enabled = true;
                } catch (IllegalArgumentException ignored) {
                }
            }
            save();
        }
    }

    private synchronized void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, Entry> e : admins.entrySet()) {
            String k = "admins." + e.getKey();
            y.set(k + ".enabled", e.getValue().enabled);
            y.set(k + ".mode", e.getValue().mode.name().toLowerCase());
        }
        try {
            if (!file.getParentFile().exists()) file.getParentFile().mkdirs();
            y.save(file);
        } catch (IOException e) {
            log.warning("Could not save " + file + ": " + e.getMessage());
        }
    }
}
