package com.thesis.transfer.transfer;

/** Accumulates the union of time intervals in which any recovery work is active (pauses excluded). */
public class RecoveryClock {

    private final TransferControl control;
    private int active;
    private long since;
    private long total;

    public RecoveryClock(TransferControl control) { this.control = control; }

    public synchronized void begin() {
        if (active++ == 0) since = control.activeNanos();
    }

    public synchronized void end() {
        if (active > 0 && --active == 0) total += control.activeNanos() - since;
    }

    public synchronized long nanos() {
        return total + (active > 0 ? control.activeNanos() - since : 0);
    }
}
