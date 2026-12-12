package com.thesis.transfer.model;

import java.nio.file.Path;

/** chunkSize and threads of 0 mean "automatic"; storageOverride of null means "detect". */
public record TransferConfig(Path source, Path destinationDir, long chunkSize, int threads,
                             int maxRetries, boolean overwrite, StorageType storageOverride) {}
