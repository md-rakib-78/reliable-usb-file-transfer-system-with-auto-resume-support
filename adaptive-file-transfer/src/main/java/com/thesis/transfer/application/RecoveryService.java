package com.thesis.transfer.application;

import com.thesis.transfer.metadata.MetadataRepository;
import com.thesis.transfer.model.TransferRecord;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Recovery of interrupted, cancelled or failed transfers, including after an application restart. */
public class RecoveryService {

    private final MetadataRepository repository;
    private final TransferService transfers;

    public RecoveryService(MetadataRepository repository, TransferService transfers) {
        this.repository = repository;
        this.transfers = transfers;
    }

    /** Call once at startup, while holding the single-instance lock. */
    public int detectInterrupted() { return repository.markRunningAsInterrupted(); }

    public List<TransferRecord> recoverable() {
        return repository.listTransfers().stream().filter(t -> t.status.isResumable()).toList();
    }

    public CompletableFuture<TransferRecord> recover(String transferId) { return transfers.resumeStored(transferId); }
}
