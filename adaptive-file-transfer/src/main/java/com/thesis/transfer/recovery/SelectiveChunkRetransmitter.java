package com.thesis.transfer.recovery;

import com.thesis.transfer.model.ChunkRecord;
import com.thesis.transfer.model.ChunkStatus;

/** Decides which chunks may be sent again. Verified chunks are never selected. */
public class SelectiveChunkRetransmitter {

    /** failures counts unsuccessful attempts; the first attempt is not a retry. */
    public boolean mayRetransmit(ChunkRecord record, int maxRetries) {
        return record.status() != ChunkStatus.VERIFIED && record.failures() <= maxRetries;
    }
}
