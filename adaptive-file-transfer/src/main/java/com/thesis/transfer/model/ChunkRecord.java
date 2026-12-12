package com.thesis.transfer.model;

public record ChunkRecord(Chunk chunk, ChunkStatus status, String actualHash,
                          int attempts, int failures, String lastError) {

    public ChunkRecord with(ChunkStatus s, String hash, int newAttempts, int newFailures, String error) {
        return new ChunkRecord(chunk, s, hash, newAttempts, newFailures, error);
    }
}
