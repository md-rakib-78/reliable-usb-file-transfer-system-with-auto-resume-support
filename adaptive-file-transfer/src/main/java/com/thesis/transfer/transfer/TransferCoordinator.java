package com.thesis.transfer.transfer;

import com.thesis.transfer.chunking.FileChunker;
import com.thesis.transfer.chunking.SHA256Generator;
import com.thesis.transfer.infrastructure.MetadataException;
import com.thesis.transfer.metadata.MetadataRepository;
import com.thesis.transfer.metadata.MetadataSynchronizer;
import com.thesis.transfer.model.*;
import com.thesis.transfer.performance.PerformanceEvaluator;
import com.thesis.transfer.reconstruction.FileReconstructor;
import com.thesis.transfer.reconstruction.FinalSHA256Verifier;
import com.thesis.transfer.recovery.AdaptiveRecoveryEngine;
import com.thesis.transfer.recovery.UnrecoverableTransferException;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Drives one transfer through the architecture: chunk, hash, transfer, verify, recover, reconstruct. */
public class TransferCoordinator {

    private static final Logger LOG = LoggerFactory.getLogger(TransferCoordinator.class);

    private final MetadataRepository repository;
    private final MetadataSynchronizer synchronizer;
    private final FileChunker chunker;
    private final SHA256Generator generator;
    private final ChunkDispatcher dispatcher;
    private final AdaptiveRecoveryEngine recovery;
    private final FileReconstructor reconstructor;
    private final FinalSHA256Verifier finalVerifier;
    private final PerformanceEvaluator evaluator;

    public TransferCoordinator(MetadataRepository repository, MetadataSynchronizer synchronizer, FileChunker chunker,
                               SHA256Generator generator, ChunkDispatcher dispatcher, AdaptiveRecoveryEngine recovery,
                               FileReconstructor reconstructor, FinalSHA256Verifier finalVerifier,
                               PerformanceEvaluator evaluator) {
        this.repository = repository;
        this.synchronizer = synchronizer;
        this.chunker = chunker;
        this.generator = generator;
        this.dispatcher = dispatcher;
        this.recovery = recovery;
        this.reconstructor = reconstructor;
        this.finalVerifier = finalVerifier;
        this.evaluator = evaluator;
    }

    public TransferRecord execute(TransferRecord t, TransferControl control, TransferMonitor monitor, boolean resuming) {
        monitor.describe(t.fileSize, "Storage " + t.storageType + " | chunk " + t.chunkSize / 1024 + " KiB | "
                + t.threads + " thread(s) | " + t.source.getFileName());
        try (ParallelThreadPool pool = new ParallelThreadPool(t.threads)) {
            TransferSession s = new TransferSession(t, control, monitor, pool, repository, synchronizer);
            t.failureType = FailureType.NONE;
            t.integrity = "NOT VERIFIED";
            monitor.integrity(t.integrity);
            try {
                run(s, resuming);
            } catch (TransferCancelledException e) {
                t.failureType = FailureType.INTERRUPTED;
                s.status(control.isShutdown() ? TransferStatus.INTERRUPTED : TransferStatus.CANCELLED,
                        "Stopped; verified chunks are kept for recovery");
            } catch (UnrecoverableTransferException e) {
                fail(s, e.type(), e.getMessage());
            } catch (MetadataException e) {
                LOG.error("Metadata failure", e);
                fail(s, FailureType.METADATA_ERROR, e.getMessage());
            } catch (IOException e) {
                LOG.error("I/O failure", e);
                fail(s, FailureClassifier.classify(e, t.source, t.staging), e.getMessage());
            } catch (RuntimeException e) {
                LOG.error("Unexpected failure", e);
                fail(s, FailureType.IO_ERROR, e.toString());
            }
            try {
                // Includes amounts applied by replaying queued operations.
                repository.findTransfer(t.id).ifPresent(stored -> t.retransmittedBytes = stored.retransmittedBytes);
            } catch (MetadataException e) {
                LOG.error("Could not reload metrics", e);
            }
            monitor.metrics(evaluator.evaluate(t));
        }
        return t;
    }

    private void fail(TransferSession s, FailureType type, String message) {
        s.transfer.failureType = type;
        try {
            s.status(TransferStatus.FAILED, String.valueOf(message));
        } catch (MetadataException e) {
            // The database itself is failing; still tell the user.
            LOG.error("Could not record failure", e);
            s.monitor.status(TransferStatus.FAILED, message);
        }
    }

    private void run(TransferSession s, boolean resuming) throws IOException {
        TransferRecord t = s.transfer;
        boolean fresh = !resuming || t.fileHash == null;
        FailureType failure = FailureType.NONE;
        if (resuming) repository.resetFailureCounts(t.id);
        if (t.fileHash == null) prepare(s);
        s.reload();

        if (fresh) {
            reconstructor.prepareStaging(t);
            s.status(TransferStatus.TRANSFERRING, s.chunkCount() + " chunks");
            failure = dispatcher.run(s, IntStream.range(0, s.chunkCount()).boxed().toList());
        } else {
            failure = FailureType.INTERRUPTED;
        }

        int cycles = 0;
        boolean recoverFirst = !fresh;
        while (true) {
            s.control.checkpoint();
            if (!recoverFirst && s.allVerified()) {
                if (finish(s)) return;
                failure = FailureType.FINAL_HASH_MISMATCH;
            } else if (alreadyPublished(s)) {
                complete(s);
                return;
            }
            if (cycles++ > t.maxRetries) {
                throw new UnrecoverableTransferException(failure,
                        "Recovery did not succeed after " + (cycles - 1) + " cycle(s)");
            }
            recoverFirst = false;
            try {
                FailureType result = recovery.recover(s, failure);
                if (result != FailureType.NONE) failure = result;
            } catch (IOException e) {
                failure = FailureClassifier.classify(e, t.source, t.staging);
                s.monitor.recovery("Cycle failed: " + e.getMessage());
                recoverFirst = true;
            }
        }
    }

    /** Module 2: plan chunks and hash the source in a single pass. */
    private void prepare(TransferSession s) throws IOException {
        TransferRecord t = s.transfer;
        requireUnchangedSource(t);
        s.status(TransferStatus.HASHING, "Generating SHA-256 hashes");
        var plan = chunker.plan(t.id, t.fileSize, t.chunkSize);
        var hashes = generator.generate(t.source, plan, s.control, s.monitor.hashedBytes::addAndGet);
        requireUnchangedSource(t);
        t.fileHash = hashes.fileHash();
        repository.saveChunkPlan(t, hashes.chunks());
        s.monitor.log("Original SHA-256: " + t.fileHash);
    }

    private void requireUnchangedSource(TransferRecord t) throws IOException {
        if (Files.size(t.source) != t.fileSize || Files.getLastModifiedTime(t.source).toMillis() != t.sourceMtime) {
            throw new UnrecoverableTransferException(FailureType.SOURCE_CHANGED,
                    "The source file changed. Start a new transfer.");
        }
    }

    private boolean finish(TransferSession s) throws IOException {
        TransferRecord t = s.transfer;
        s.status(TransferStatus.RECONSTRUCTING, "Reconstructing and verifying the file");
        var rebuilt = reconstructor.reconstruct(t, s.chunks());
        if (!finalVerifier.verify(rebuilt, t.fileHash, s.control)) {
            t.integrity = "FAIL";
            s.monitor.integrity(t.integrity);
            s.monitor.log("Final SHA-256 mismatch; reconciling chunks");
            return false;
        }
        reconstructor.publish(t);
        complete(s);
        return true;
    }

    /** Covers a crash between publishing the file and recording completion. */
    private boolean alreadyPublished(TransferSession s) throws IOException {
        TransferRecord t = s.transfer;
        return !Files.exists(t.staging) && s.allVerified() && Files.isRegularFile(t.destination)
                && Files.size(t.destination) == t.fileSize
                && finalVerifier.verify(t.destination, t.fileHash, s.control);
    }

    private void complete(TransferSession s) {
        s.transfer.integrity = "PASS";
        s.transfer.failureType = FailureType.NONE;
        s.monitor.integrity("PASS");
        s.status(TransferStatus.COMPLETED, "SHA-256 verified: " + s.transfer.destination);
    }
}
