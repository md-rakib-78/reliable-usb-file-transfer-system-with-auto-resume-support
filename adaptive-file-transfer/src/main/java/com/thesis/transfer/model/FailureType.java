package com.thesis.transfer.model;

public enum FailureType {
    NONE, SOURCE_UNAVAILABLE, SOURCE_CHANGED, DESTINATION_UNAVAILABLE, INSUFFICIENT_SPACE, IO_ERROR,
    HASH_MISMATCH, METADATA_ERROR, INTERRUPTED, FINAL_HASH_MISMATCH, RETRY_LIMIT;

    /** Failures that affect the whole transfer, so further chunk dispatching must stop. */
    public boolean isEnvironmental() {
        return this == SOURCE_UNAVAILABLE || this == SOURCE_CHANGED
                || this == DESTINATION_UNAVAILABLE || this == INSUFFICIENT_SPACE;
    }
}
