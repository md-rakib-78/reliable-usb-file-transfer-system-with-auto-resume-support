package com.thesis.transfer.model;

/** One pending chunk-state change. retransmitted is the number of bytes sent again by this attempt. */
public record MetadataOperation(long seq, String transferId, int chunkIndex, ChunkStatus status, String actualHash,
                                int attempts, int failures, String lastError, long retransmitted) {

    public static MetadataOperation of(String transferId, ChunkRecord r, long retransmitted) {
        return new MetadataOperation(0, transferId, r.chunk().index(), r.status(), r.actualHash(),
                r.attempts(), r.failures(), r.lastError(), retransmitted);
    }
}
