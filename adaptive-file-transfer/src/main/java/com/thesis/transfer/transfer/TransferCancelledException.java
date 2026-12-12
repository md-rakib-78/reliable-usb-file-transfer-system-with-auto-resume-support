package com.thesis.transfer.transfer;

public class TransferCancelledException extends RuntimeException {
    public TransferCancelledException() { super("Transfer cancelled"); }
}
