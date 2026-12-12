package com.thesis.transfer.metadata;

import com.thesis.transfer.model.MetadataOperation;
import java.util.List;

/** Durable FIFO of metadata operations, backed by the pending_metadata table. */
public class PersistentMetadataQueue {

    private final MetadataRepository repository;

    public PersistentMetadataQueue(MetadataRepository repository) { this.repository = repository; }

    public void offer(MetadataOperation op) { repository.enqueue(op); }

    public List<MetadataOperation> pending(String transferId) { return repository.pendingOperations(transferId); }
}
