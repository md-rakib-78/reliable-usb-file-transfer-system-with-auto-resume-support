package com.thesis.transfer.application;

import com.thesis.transfer.model.Settings;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Packaged defaults, optionally overridden by transfer.properties in the application data directory. */
public class ConfigurationService implements Settings {

    private final Properties properties = new Properties();

    public ConfigurationService(Path userFile) throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/config/transfer.properties")) {
            if (in == null) throw new IOException("Default transfer.properties is missing");
            properties.load(in);
        }
        if (Files.isRegularFile(userFile)) {
            try (Reader r = Files.newBufferedReader(userFile)) { properties.load(r); }
        }
    }

    public String text(String key) { return properties.getProperty(key, "").trim(); }

    public int number(String key, int fallback) {
        try {
            return Integer.parseInt(text(key));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public int maxRetries() { return number("retry.max", 3); }
    public int ioBuffer() { return Math.max(4096, number("io.buffer", 262_144)); }
}
