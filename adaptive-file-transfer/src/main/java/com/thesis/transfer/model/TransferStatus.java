package com.thesis.transfer.model;

public enum TransferStatus {
    CREATED, HASHING, TRANSFERRING, RECOVERING, RECONSTRUCTING, COMPLETED, FAILED, CANCELLED, INTERRUPTED;

    public boolean isResumable() { return this == FAILED || this == CANCELLED || this == INTERRUPTED; }
}
