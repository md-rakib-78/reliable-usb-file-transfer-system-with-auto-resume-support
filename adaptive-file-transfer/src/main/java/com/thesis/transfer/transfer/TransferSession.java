package com.thesis.transfer.transfer;

import com.thesis.transfer.metadata.MetadataRepository;
import com.thesis.transfer.metadata.MetadataSynchronizer;
import com.thesis.transfer.model.*;
import java.util.List;

/** In-memory state of one run. Chunk changes and saves are made only by the coordinating thread. */
public class TransferSession {

    public final TransferRecord transfer;
    public final TransferControl control;
    public final TransferMonitor monitor;
    public final ParallelThreadPool pool;
    public final RecoveryClock recoveryClock;
    private final MetadataRepository repository;
    private final MetadataSynchronizer synchronizer;
    private final long baseTransfer;
    private final long baseRecovery;
    private final long started;
    private ChunkRecord[] chunks = new ChunkRecord[0];

    public TransferSession(TransferRecord transfer, TransferControl control, TransferMonitor monitor,
                           ParallelThreadPool pool, MetadataRepository repository, MetadataSynchronizer synchronizer) {
        this.transfer = transfer;
        this.control = control;
        this.monitor = monitor;
        this.pool = pool;
        this.repository = repository;
        this.synchronizer = synchronizer;
        this.recoveryClock = new RecoveryClock(control);
        this.baseTransfer = transfer.transferNanos;
        this.baseRecovery = transfer.recoveryNanos;
        this.started = control.activeNanos();
    }

    public void reload() {
        List<ChunkRecord> list = repository.loadChunks(transfer.id);
        chunks = list.toArray(ChunkRecord[]::new);
        monitor.chunkPlan(list);
    }

    public ChunkRecord chunk(int index) { return chunks[index]; }
    public List<ChunkRecord> chunks() { return List.of(chunks); }
    public int chunkCount() { return chunks.length; }

    public boolean allVerified() {
        for (ChunkRecord r : chunks) if (r.status() != ChunkStatus.VERIFIED) return false;
        return true;
    }

    /** Persist through the queue first, then expose the new state to observers. */
    public void update(ChunkRecord record, long retransmitted) {
        synchronizer.submit(MetadataOperation.of(transfer.id, record, retransmitted));
        chunks[record.chunk().index()] = record;
        transfer.retransmittedBytes += retransmitted;
        monitor.chunk(record);
    }

    public void save() {
        transfer.transferNanos = baseTransfer + control.activeNanos() - started;
        transfer.recoveryNanos = baseRecovery + recoveryClock.nanos();
        repository.saveTransfer(transfer);
    }

    public void status(TransferStatus status, String message) {
        transfer.status = status;
        transfer.message = message;
        monitor.status(status, message);
        monitor.log(status + (message.isEmpty() ? "" : ": " + message));
        save();
    }
}
