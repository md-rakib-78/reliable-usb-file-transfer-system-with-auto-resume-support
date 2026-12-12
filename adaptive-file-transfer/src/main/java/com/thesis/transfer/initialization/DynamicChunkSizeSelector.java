package com.thesis.transfer.initialization;

import com.thesis.transfer.model.Settings;
import com.thesis.transfer.model.StorageType;

public class DynamicChunkSizeSelector {

    private static final long MIN = 64 * 1024L;
    private static final long MAX = 256 * 1024L * 1024L;
    private static final long HARD_COUNT_LIMIT = 100_000;

    private final Settings config;

    public DynamicChunkSizeSelector(Settings config) { this.config = config; }

    /** @param manual chunk size in bytes, or 0 for automatic selection */
    public long select(long fileSize, StorageType type, long manual) {
        if (manual > 0) {
            long size = Math.max(MIN, Math.min(MAX, manual));
            if (fileSize / size > HARD_COUNT_LIMIT) {
                throw new IllegalArgumentException("Chunk size is too small for this file; choose a larger one");
            }
            return size;
        }
        long size = fromTable(fileSize);
        if (type == StorageType.HDD) size *= 2;                              // fewer seeks
        if (type == StorageType.PORTABLE) size = Math.min(size, 4L << 20);  // cheaper recovery after unplugging
        // Low-memory JVMs keep chunks small; copying itself uses a fixed buffer.
        if (Runtime.getRuntime().maxMemory() < (512L << 20)) size = Math.min(size, 4L << 20);
        long maxCount = Math.max(1, config.number("chunk.maxCount", 20_000));
        while (fileSize / size > maxCount && size < MAX) size *= 2;
        return Math.max(MIN, Math.min(MAX, size));
    }

    private long fromTable(long fileSize) {
        for (String entry : config.text("chunk.table").split(",")) {
            String[] parts = entry.split(":");
            if (parts.length != 2) continue;
            long upToMiB = Long.parseLong(parts[0].trim());
            long chunkKiB = Long.parseLong(parts[1].trim());
            if (upToMiB == 0 || fileSize <= (upToMiB << 20)) return chunkKiB << 10;
        }
        return 4L << 20;
    }
}
