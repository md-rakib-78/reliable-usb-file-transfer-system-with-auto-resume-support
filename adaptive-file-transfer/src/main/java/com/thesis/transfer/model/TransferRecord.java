package com.thesis.transfer.model;

import java.nio.file.Path;

/** Persistent state of one transfer. Mutable; only the coordinating thread changes it. */
public class TransferRecord {
    public String id;
    public Path source;
    public Path destination;
    public Path staging;
    public long fileSize;
    public long sourceMtime;
    public long chunkSize;
    public int threads;
    public int maxRetries;
    public boolean overwrite;
    public StorageType storageType = StorageType.UNKNOWN;
    public String fileHash;
    public TransferStatus status = TransferStatus.CREATED;
    public FailureType failureType = FailureType.NONE;
    public String message = "";
    public long transferNanos;
    public long recoveryNanos;
    public long retransmittedBytes;
    public String integrity = "NOT VERIFIED";
    public long createdAt;
}
