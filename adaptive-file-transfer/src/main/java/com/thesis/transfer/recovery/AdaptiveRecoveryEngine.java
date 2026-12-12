package com.thesis.transfer.recovery;

import com.thesis.transfer.model.*;
import com.thesis.transfer.reconstruction.FileReconstructor;
import com.thesis.transfer.transfer.TransferSession;
import java.io.IOException;
import java.util.List;

/**
 * Module 5: read runtime context, decide, replay pending metadata, generate tasks, schedule recovery.
 */
public class AdaptiveRecoveryEngine {

    private final RuntimeContextReader reader;
    private final PendingMetadataReplayer replayer;
    private final RecoveryTaskGenerator generator;
    private final ParallelRecoveryScheduler scheduler;
    private final SelectiveChunkRetransmitter retransmitter;
    private final FileReconstructor reconstructor;
    private final Settings settings;

    public AdaptiveRecoveryEngine(RuntimeContextReader reader, PendingMetadataReplayer replayer,
                                  RecoveryTaskGenerator generator, ParallelRecoveryScheduler scheduler,
                                  SelectiveChunkRetransmitter retransmitter, FileReconstructor reconstructor,
                                  Settings settings) {
        this.reader = reader;
        this.replayer = replayer;
        this.generator = generator;
        this.scheduler = scheduler;
        this.retransmitter = retransmitter;
        this.reconstructor = reconstructor;
        this.settings = settings;
    }

    public FailureType recover(TransferSession s, FailureType failure) throws IOException {
        TransferRecord t = s.transfer;
        List<ChunkRecord> tasks;
        s.recoveryClock.begin();
        try {
            s.status(TransferStatus.RECOVERING, "Failure type: " + failure);
            RuntimeContext context = awaitEnvironment(s, failure);
            s.monitor.recovery("Context: " + context.pendingOperations() + " pending update(s), destination file "
                    + (context.destinationFilePresent() ? "present" : "missing") + ", failure " + failure);
            int replayed = replayer.replay(t.id);
            s.monitor.recovery("Replayed " + replayed + " pending metadata update(s)");
            s.reload();
            reconstructor.prepareStaging(t);
            tasks = generator.generate(s);
            for (ChunkRecord r : tasks) {
                if (!retransmitter.mayRetransmit(r, t.maxRetries)) {
                    throw new UnrecoverableTransferException(FailureType.RETRY_LIMIT,
                            "Chunk " + r.chunk().index() + " exceeded the retry limit (" + r.lastError() + ")");
                }
            }
            s.monitor.recovery((s.chunkCount() - tasks.size()) + " verified chunk(s) preserved, "
                    + tasks.size() + " to transfer");
        } finally {
            s.recoveryClock.end();
        }
        // The dispatcher times retransmissions itself; chunks never sent before are not recovery work.
        return tasks.isEmpty() ? FailureType.NONE : scheduler.schedule(s, tasks, failure);
    }

    private RuntimeContext awaitEnvironment(TransferSession s, FailureType failure) {
        int attempts = settings.number("recovery.waitAttempts", 10);
        long waitMillis = settings.number("recovery.waitSeconds", 3) * 1000L;
        for (int i = 0; ; i++) {
            s.control.checkpoint();
            RuntimeContext c = reader.read(s.transfer, failure);
            if (c.sourceChanged()) {
                throw new UnrecoverableTransferException(FailureType.SOURCE_CHANGED,
                        "The source file changed since hashing. Start a new transfer.");
            }
            if (c.sourceAvailable() && c.deviceAvailable()) return c;
            FailureType missing = c.sourceAvailable()
                    ? FailureType.DESTINATION_UNAVAILABLE : FailureType.SOURCE_UNAVAILABLE;
            if (i >= attempts) {
                throw new UnrecoverableTransferException(missing, missing + ". Reconnect it, then use Recover.");
            }
            s.monitor.recovery("Waiting: " + missing + " (check " + (i + 1) + " of " + attempts + ")");
            try {
                Thread.sleep(waitMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new com.thesis.transfer.transfer.TransferCancelledException();
            }
        }
    }
}
