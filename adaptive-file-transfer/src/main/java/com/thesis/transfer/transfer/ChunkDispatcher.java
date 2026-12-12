package com.thesis.transfer.transfer;

import com.thesis.transfer.model.*;
import com.thesis.transfer.recovery.SelectiveChunkRetransmitter;
import com.thesis.transfer.verification.ChunkValidator;
import java.util.*;
import java.util.concurrent.*;

/**
 * Runs a set of chunks on the thread pool and applies the "Valid?" decision to each result:
 * valid chunks go to metadata management, invalid ones are selectively retransmitted through the pool.
 */
public class ChunkDispatcher {

    private final ChunkValidator validator;
    private final SelectiveChunkRetransmitter retransmitter;
    private final int bufferSize;

    public ChunkDispatcher(ChunkValidator validator, SelectiveChunkRetransmitter retransmitter, int bufferSize) {
        this.validator = validator;
        this.retransmitter = retransmitter;
        this.bufferSize = bufferSize;
    }

    /** @return the last failure seen, or NONE */
    public FailureType run(TransferSession s, List<Integer> indexes) {
        Deque<Integer> waiting = new ArrayDeque<>(indexes);
        CompletionService<ChunkTransferWorker.Result> completion = s.pool.completionService();
        int inFlight = 0;
        FailureType last = FailureType.NONE;
        boolean stop = false;
        try {
            while (!waiting.isEmpty() || inFlight > 0) {
                while (!stop && !waiting.isEmpty() && inFlight < s.pool.size()) {
                    s.control.checkpoint();
                    dispatch(s, completion, waiting.poll());
                    inFlight++;
                }
                if (inFlight == 0) break;
                Future<ChunkTransferWorker.Result> future = completion.take();
                inFlight--;
                ChunkTransferWorker.Result result = future.get();
                ChunkRecord current = s.chunk(result.chunk().index());
                boolean retransmission = current.attempts() > 1;
                if (retransmission) s.recoveryClock.end();
                long resent = retransmission ? result.bytesWritten() : 0;
                if (result.failure() == FailureType.NONE) {
                    s.update(current.with(ChunkStatus.VERIFIED, result.actualHash(), current.attempts(), 0, null), resent);
                } else {
                    last = result.failure();
                    // A missing device or changed source is not the chunk's fault: no retry is consumed.
                    int failures = current.failures() + (last.isEnvironmental() ? 0 : 1);
                    ChunkStatus status = last == FailureType.HASH_MISMATCH ? ChunkStatus.INVALID : ChunkStatus.FAILED;
                    ChunkRecord failed = current.with(status, result.actualHash(), current.attempts(), failures,
                            last + ": " + result.error());
                    s.update(failed, resent);
                    s.monitor.log("Chunk " + result.chunk().index() + " rejected: " + failed.lastError());
                    if (last.isEnvironmental()) {
                        stop = true;
                    } else if (retransmitter.mayRetransmit(failed, s.transfer.maxRetries)) {
                        s.monitor.log("Selective retransmission of chunk " + result.chunk().index());
                        waiting.addFirst(result.chunk().index());
                    }
                }
                s.save();
            }
            return last;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TransferCancelledException();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException r) throw r;
            if (e.getCause() instanceof Error err) throw err;
            throw new IllegalStateException(e.getCause());
        } finally {
            drain(completion, inFlight);
        }
    }

    private void dispatch(TransferSession s, CompletionService<ChunkTransferWorker.Result> completion, int index) {
        ChunkRecord r = s.chunk(index);
        ChunkRecord running = r.with(ChunkStatus.IN_PROGRESS, null, r.attempts() + 1, r.failures(), r.lastError());
        s.update(running, 0);
        if (running.attempts() > 1) s.recoveryClock.begin();
        completion.submit(new ChunkTransferWorker(r.chunk(), s.transfer, bufferSize, validator, s.control, s.monitor));
    }

    /** Never leave workers running after the round has ended abnormally. */
    private void drain(CompletionService<?> completion, int remaining) {
        boolean interrupted = false;
        while (remaining > 0) {
            try {
                completion.take();
                remaining--;
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }
}
