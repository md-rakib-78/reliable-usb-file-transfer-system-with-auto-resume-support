package com.thesis.transfer.infrastructure;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Application data lives in the user's home directory, never on the destination device. */
public record AppPaths(Path dataDir) {

    public static AppPaths createDefault() throws IOException {
        String custom = System.getProperty("transfer.dataDir");
        Path dir = custom != null ? Path.of(custom) : Path.of(System.getProperty("user.home"), ".adaptive-transfer");
        Files.createDirectories(dir);
        return new AppPaths(dir);
    }

    public Path database() { return dataDir.resolve("metadata.db"); }
    public Path userConfig() { return dataDir.resolve("transfer.properties"); }
    public Path lockFile() { return dataDir.resolve("app.lock"); }
}
