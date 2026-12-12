package com.thesis.transfer.recovery;

import com.thesis.transfer.model.FailureType;

/** Automatic recovery cannot continue. The reason is reported to the user. */
public class UnrecoverableTransferException extends RuntimeException {
    private final FailureType type;

    public UnrecoverableTransferException(FailureType type, String message) {
        super(message);
        this.type = type;
    }

    public FailureType type() { return type; }
}
