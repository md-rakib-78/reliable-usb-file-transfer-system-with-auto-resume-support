package com.thesis.transfer.recovery;

import com.thesis.transfer.model.ChunkRecord;
import com.thesis.transfer.model.ChunkStatus;
import com.thesis.transfer.transfer.TransferSession;
import com.thesis.transfer.verification.ChunkValidator;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

/** Reconciles SQLite with the actual destination bytes, then lists the chunks that still need transfer. */
public class RecoveryTaskGenerator {

    private final ChunkValidator validator;

    public RecoveryTaskGenerator(ChunkValidator validator) { this.validator = validator; }

    public List<ChunkRecord> generate(TransferSession s) throws IOException {
        var t = s.transfer;
        List<ChunkRecord> candidates = new ArrayList<>();
        List<Future<ChunkValidator.Result>> checks = new ArrayList<>();
        for (ChunkRecord r : s.chunks()) {
            if (r.status() == ChunkStatus.VERIFIED || r.attempts() > 0) {
                candidates.add(r);
                checks.add(s.pool.submit(() -> {
                    s.monitor.worker(Thread.currentThread().getName(), "Reconciling chunk " + r.chunk().index());
                    try {
                        return validator.validate(t.staging, r.chunk(), t.fileSize, s.control);
                    } finally {
                        s.monitor.worker(Thread.currentThread().getName(), "Idle");
                    }
                }));
            }
        }
        Throwable failure = null;
        for (int i = 0; i < checks.size(); i++) {
            // Every future is awaited, even after an error, so no check is left running.
            try {
                var result = checks.get(i).get();
                if (failure != null) continue;
                ChunkRecord r = candidates.get(i);
                if (result.valid()) {
                    if (r.status() != ChunkStatus.VERIFIED) {
                        s.update(r.with(ChunkStatus.VERIFIED, result.actualHash(), r.attempts(), 0, null), 0);
                    }
                } else if (r.status() == ChunkStatus.VERIFIED || r.status() == ChunkStatus.IN_PROGRESS) {
                    s.update(r.with(ChunkStatus.INVALID, result.actualHash(), r.attempts(), r.failures(),
                            result.problem()), 0);
                    s.monitor.log("Reconciliation: chunk " + r.chunk().index() + " is invalid (" + result.problem() + ")");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new com.thesis.transfer.transfer.TransferCancelledException();
            } catch (ExecutionException e) {
                failure = e.getCause();
            }
        }
        if (failure instanceof IOException io) throw io;
        if (failure instanceof RuntimeException re) throw re;
        if (failure != null) throw new IllegalStateException(failure);
        return s.chunks().stream().filter(r -> r.status() != ChunkStatus.VERIFIED).toList();
    }
}
