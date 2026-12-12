package com.thesis.transfer.initialization;

import com.thesis.transfer.model.Settings;
import com.thesis.transfer.model.StorageType;

public class ThreadNumberSelector {

    private final Settings config;

    public ThreadNumberSelector(Settings config) { this.config = config; }

    /** @param manual requested worker count, or 0 for automatic selection */
    public int select(int manual, StorageType type, long chunkCount) {
        if (manual > 0) return Math.min(manual, 64);
        int preferred = switch (type) {
            case SSD -> config.number("threads.ssd", 8);
            case HDD -> config.number("threads.hdd", 2);
            case PORTABLE -> config.number("threads.portable", 2);
            default -> config.number("threads.other", 4);
        };
        int cores = Runtime.getRuntime().availableProcessors();
        return (int) Math.max(1, Math.min(Math.min(preferred, cores), chunkCount));
    }
}
