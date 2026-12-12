package com.thesis.transfer.metadata;

import com.thesis.transfer.model.*;
import java.util.List;
import java.util.Optional;

public interface MetadataRepository {
    void saveTransfer(TransferRecord transfer);
    Optional<TransferRecord> findTransfer(String id);
    List<TransferRecord> listTransfers();
    /** Stores the full-file hash and the complete chunk plan in one transaction. */
    void saveChunkPlan(TransferRecord transfer, List<Chunk> chunks);
    List<ChunkRecord> loadChunks(String transferId);
    void enqueue(MetadataOperation op);
    List<MetadataOperation> pendingOperations(String transferId);
    /** Applies an operation and removes it from the queue atomically; safe to call repeatedly. */
    void apply(MetadataOperation op);
    void resetFailureCounts(String transferId);
    int markRunningAsInterrupted();
}
