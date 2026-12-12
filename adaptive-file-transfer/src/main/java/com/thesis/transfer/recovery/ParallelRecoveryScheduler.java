package com.thesis.transfer.recovery;

import com.thesis.transfer.model.*;
import com.thesis.transfer.transfer.ChunkDispatcher;
import com.thesis.transfer.transfer.TransferSession;
import java.util.Comparator;
import java.util.List;

/** Orders recovery tasks, adapts concurrency to the failure type and runs them on the pool. */
public class ParallelRecoveryScheduler {

    private final ChunkDispatcher dispatcher;

    public ParallelRecoveryScheduler(ChunkDispatcher dispatcher) { this.dispatcher = dispatcher; }

    public FailureType schedule(TransferSession s, List<ChunkRecord> tasks, FailureType failure) {
        if (failure == FailureType.IO_ERROR || failure == FailureType.DESTINATION_UNAVAILABLE) {
            s.pool.resize(Math.max(1, s.pool.size() / 2));
        }
        List<Integer> order = tasks.stream()
                .sorted(Comparator.comparingInt((ChunkRecord r) -> priority(r.status()))
                        .thenComparingLong(r -> r.chunk().offset()))
                .map(r -> r.chunk().index())
                .toList();
        s.monitor.recovery("Scheduling " + order.size() + " chunk task(s) on " + s.pool.size() + " worker(s)");
        return dispatcher.run(s, order);
    }

    private int priority(ChunkStatus status) {
        return switch (status) {
            case INVALID -> 0;
            case FAILED, IN_PROGRESS -> 1;
            default -> 2;
        };
    }
}
