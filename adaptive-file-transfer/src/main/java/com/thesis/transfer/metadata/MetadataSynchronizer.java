package com.thesis.transfer.metadata;

import com.thesis.transfer.model.MetadataOperation;

/** Moves queued operations into the chunk table in order. */
public class MetadataSynchronizer {

    private final PersistentMetadataQueue queue;
    private final MetadataRepository repository;

    public MetadataSynchronizer(PersistentMetadataQueue queue, MetadataRepository repository) {
        this.queue = queue;
        this.repository = repository;
    }

    /** Durably queues the operation, then applies everything outstanding for that transfer. */
    public synchronized void submit(MetadataOperation op) {
        queue.offer(op);
        synchronize(op.transferId());
    }

    /** @return the number of operations processed */
    public synchronized int synchronize(String transferId) {
        var pending = queue.pending(transferId);
        pending.forEach(repository::apply);
        return pending.size();
    }
}
