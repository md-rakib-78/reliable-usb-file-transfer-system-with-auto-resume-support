package com.thesis.transfer.infrastructure;

import com.thesis.transfer.metadata.MetadataRepository;
import com.thesis.transfer.model.*;
import java.nio.file.Path;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class SQLiteMetadataRepository implements MetadataRepository {

    private final Database db;

    public SQLiteMetadataRepository(Database db) { this.db = db; }

    private static PreparedStatement prepare(Connection c, String sql, Object... args) throws SQLException {
        PreparedStatement p = c.prepareStatement(sql);
        for (int i = 0; i < args.length; i++) p.setObject(i + 1, args[i]);
        return p;
    }

    private static int update(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement p = prepare(c, sql, args)) { return p.executeUpdate(); }
    }

    @Override
    public void saveTransfer(TransferRecord t) {
        db.inTransaction(c -> upsert(c, t));
    }

    private int upsert(Connection c, TransferRecord t) throws SQLException {
        // retransmitted_bytes is owned by apply() and deliberately not overwritten here.
        return update(c, """
            INSERT INTO transfers(id,source,destination,staging,file_size,source_mtime,chunk_size,threads,max_retries,
              overwrite,storage_type,file_hash,status,failure_type,message,transfer_ns,recovery_ns,integrity,created_at)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            ON CONFLICT(id) DO UPDATE SET file_hash=excluded.file_hash, status=excluded.status,
              failure_type=excluded.failure_type, message=excluded.message, transfer_ns=excluded.transfer_ns,
              recovery_ns=excluded.recovery_ns, integrity=excluded.integrity, threads=excluded.threads""",
                t.id, t.source.toString(), t.destination.toString(), t.staging.toString(), t.fileSize, t.sourceMtime,
                t.chunkSize, t.threads, t.maxRetries, t.overwrite ? 1 : 0, t.storageType.name(), t.fileHash,
                t.status.name(), t.failureType.name(), t.message, t.transferNanos, t.recoveryNanos, t.integrity, t.createdAt);
    }

    private static TransferRecord read(ResultSet r) throws SQLException {
        TransferRecord t = new TransferRecord();
        t.id = r.getString("id");
        t.source = Path.of(r.getString("source"));
        t.destination = Path.of(r.getString("destination"));
        t.staging = Path.of(r.getString("staging"));
        t.fileSize = r.getLong("file_size");
        t.sourceMtime = r.getLong("source_mtime");
        t.chunkSize = r.getLong("chunk_size");
        t.threads = r.getInt("threads");
        t.maxRetries = r.getInt("max_retries");
        t.overwrite = r.getInt("overwrite") == 1;
        t.storageType = StorageType.valueOf(r.getString("storage_type"));
        t.fileHash = r.getString("file_hash");
        t.status = TransferStatus.valueOf(r.getString("status"));
        t.failureType = FailureType.valueOf(r.getString("failure_type"));
        t.message = r.getString("message");
        t.transferNanos = r.getLong("transfer_ns");
        t.recoveryNanos = r.getLong("recovery_ns");
        t.retransmittedBytes = r.getLong("retransmitted_bytes");
        t.integrity = r.getString("integrity");
        t.createdAt = r.getLong("created_at");
        return t;
    }

    private List<TransferRecord> query(String sql, Object... args) {
        return db.inTransaction(c -> {
            List<TransferRecord> out = new ArrayList<>();
            try (PreparedStatement p = prepare(c, sql, args); ResultSet r = p.executeQuery()) {
                while (r.next()) out.add(read(r));
            }
            return out;
        });
    }

    @Override
    public Optional<TransferRecord> findTransfer(String id) {
        return query("SELECT * FROM transfers WHERE id=?", id).stream().findFirst();
    }

    @Override
    public List<TransferRecord> listTransfers() {
        return query("SELECT * FROM transfers ORDER BY created_at DESC");
    }

    @Override
    public void saveChunkPlan(TransferRecord t, List<Chunk> chunks) {
        db.inTransaction(c -> {
            upsert(c, t);
            update(c, "DELETE FROM chunks WHERE transfer_id=?", t.id);
            try (PreparedStatement p = c.prepareStatement("INSERT INTO chunks(transfer_id,chunk_index,chunk_id,"
                    + "byte_offset,length,expected_hash,status) VALUES(?,?,?,?,?,?,'PENDING')")) {
                for (Chunk k : chunks) {
                    p.setString(1, t.id);
                    p.setInt(2, k.index());
                    p.setString(3, k.id());
                    p.setLong(4, k.offset());
                    p.setLong(5, k.length());
                    p.setString(6, k.expectedHash());
                    p.addBatch();
                }
                p.executeBatch();
            }
            return null;
        });
    }

    @Override
    public List<ChunkRecord> loadChunks(String transferId) {
        return db.inTransaction(c -> {
            List<ChunkRecord> out = new ArrayList<>();
            try (PreparedStatement p = prepare(c, "SELECT * FROM chunks WHERE transfer_id=? ORDER BY chunk_index", transferId);
                 ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    Chunk k = new Chunk(r.getInt("chunk_index"), r.getString("chunk_id"), r.getLong("byte_offset"),
                            r.getLong("length"), r.getString("expected_hash"));
                    out.add(new ChunkRecord(k, ChunkStatus.valueOf(r.getString("status")), r.getString("actual_hash"),
                            r.getInt("attempts"), r.getInt("failures"), r.getString("last_error")));
                }
            }
            return out;
        });
    }

    @Override
    public void enqueue(MetadataOperation o) {
        db.inTransaction(c -> update(c, "INSERT INTO pending_metadata(transfer_id,chunk_index,status,actual_hash,"
                        + "attempts,failures,last_error,retransmitted) VALUES(?,?,?,?,?,?,?,?)",
                o.transferId(), o.chunkIndex(), o.status().name(), o.actualHash(), o.attempts(), o.failures(),
                o.lastError(), o.retransmitted()));
    }

    @Override
    public List<MetadataOperation> pendingOperations(String transferId) {
        return db.inTransaction(c -> {
            List<MetadataOperation> out = new ArrayList<>();
            try (PreparedStatement p = prepare(c, "SELECT * FROM pending_metadata WHERE transfer_id=? ORDER BY seq", transferId);
                 ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    out.add(new MetadataOperation(r.getLong("seq"), transferId, r.getInt("chunk_index"),
                            ChunkStatus.valueOf(r.getString("status")), r.getString("actual_hash"), r.getInt("attempts"),
                            r.getInt("failures"), r.getString("last_error"), r.getLong("retransmitted")));
                }
            }
            return out;
        });
    }

    @Override
    public void apply(MetadataOperation o) {
        db.inTransaction(c -> {
            // Deleting first means an already applied operation changes nothing.
            if (update(c, "DELETE FROM pending_metadata WHERE seq=?", o.seq()) == 0) return null;
            // The attempts guard rejects stale operations from an older attempt.
            int changed = update(c, "UPDATE chunks SET status=?,actual_hash=?,attempts=?,failures=?,last_error=? "
                            + "WHERE transfer_id=? AND chunk_index=? AND attempts<=?",
                    o.status().name(), o.actualHash(), o.attempts(), o.failures(), o.lastError(),
                    o.transferId(), o.chunkIndex(), o.attempts());
            if (changed == 1 && o.retransmitted() > 0) {
                update(c, "UPDATE transfers SET retransmitted_bytes=retransmitted_bytes+? WHERE id=?",
                        o.retransmitted(), o.transferId());
            }
            return null;
        });
    }

    @Override
    public void resetFailureCounts(String transferId) {
        db.inTransaction(c -> {
            update(c, "UPDATE pending_metadata SET failures=0 WHERE transfer_id=?", transferId);
            return update(c, "UPDATE chunks SET failures=0 WHERE transfer_id=?", transferId);
        });
    }

    @Override
    public int markRunningAsInterrupted() {
        return db.inTransaction(c -> update(c, "UPDATE transfers SET status='INTERRUPTED', failure_type='INTERRUPTED', "
                + "message='Application stopped during the transfer' "
                + "WHERE status IN ('CREATED','HASHING','TRANSFERRING','RECOVERING','RECONSTRUCTING')"));
    }
}
