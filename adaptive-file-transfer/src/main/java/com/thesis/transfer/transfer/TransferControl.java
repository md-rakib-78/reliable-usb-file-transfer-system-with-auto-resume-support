package com.thesis.transfer.transfer;

/** Cooperative pause/cancel. Threads are never interrupted, so file channels are not closed underneath them. */
public class TransferControl {

    private volatile boolean paused;
    private volatile boolean cancelled;
    private volatile boolean shutdown;
    private long pausedTotal;
    private long pausedSince;

    public synchronized void pause() {
        if (!paused && !cancelled) {
            paused = true;
            pausedSince = System.nanoTime();
        }
    }

    public synchronized void resume() {
        if (paused) {
            paused = false;
            pausedTotal += System.nanoTime() - pausedSince;
            notifyAll();
        }
    }

    public synchronized void cancel(boolean applicationShutdown) {
        resume();
        shutdown = applicationShutdown;
        cancelled = true;
        notifyAll();
    }

    public boolean isPaused() { return paused; }
    public boolean isShutdown() { return shutdown; }

    /** Monotonic clock that stands still while paused. */
    public synchronized long activeNanos() {
        return (paused ? pausedSince : System.nanoTime()) - pausedTotal;
    }

    public void checkpoint() {
        if (paused) {
            synchronized (this) {
                while (paused) {
                    try {
                        wait();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new TransferCancelledException();
                    }
                }
            }
        }
        if (cancelled) throw new TransferCancelledException();
    }
}
