package com.thesis.transfer.transfer;

import com.thesis.transfer.model.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReferenceArray;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Thread-safe live state of the current run, polled by any front end. No UI dependency. */
public class TransferMonitor {

    private static final Logger LOG = LoggerFactory.getLogger(TransferMonitor.class);

    public final AtomicLong bytesWritten = new AtomicLong();
    public final AtomicLong hashedBytes = new AtomicLong();
    private final AtomicLong verifiedBytes = new AtomicLong();
    private final AtomicLong version = new AtomicLong();
    private final Map<String, String> workers = new ConcurrentHashMap<>();
    private final Queue<String> events = new ConcurrentLinkedQueue<>();
    private volatile AtomicReferenceArray<ChunkRecord> chunks = new AtomicReferenceArray<>(0);

    private volatile TransferStatus status = TransferStatus.CREATED;
    private volatile long totalBytes;
    private volatile String configuration = "";
    private volatile String recoveryStatus = "No recovery needed";
    private volatile String integrity = "NOT VERIFIED";
    private volatile String message = "";
    private volatile PerformanceMetrics metrics;

    public record Snapshot(TransferStatus status, long totalBytes, long verifiedBytes, long hashedBytes,
                           long bytesWritten, long chunkVersion, String configuration, String recoveryStatus,
                           String integrity, String message, PerformanceMetrics metrics, Map<String, String> workers) {}

    public Snapshot snapshot() {
        return new Snapshot(status, totalBytes, verifiedBytes.get(), hashedBytes.get(), bytesWritten.get(),
                version.get(), configuration, recoveryStatus, integrity, message, metrics, new TreeMap<>(workers));
    }

    public void reset() {
        bytesWritten.set(0);
        hashedBytes.set(0);
        verifiedBytes.set(0);
        workers.clear();
        chunks = new AtomicReferenceArray<>(0);
        version.incrementAndGet();
        status = TransferStatus.CREATED;
        totalBytes = 0;
        configuration = "";
        recoveryStatus = "No recovery needed";
        integrity = "NOT VERIFIED";
        message = "";
        metrics = null;
    }

    public void describe(long total, String config) { totalBytes = total; configuration = config; }
    public void status(TransferStatus s, String text) { status = s; message = text == null ? "" : text; }
    public void recovery(String text) { recoveryStatus = text; log("Recovery: " + text); }
    public void integrity(String text) { integrity = text; }
    public void metrics(PerformanceMetrics m) { metrics = m; }
    public void worker(String thread, String activity) { workers.put(thread, activity); }

    public void log(String text) {
        LOG.info(text);
        events.add(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss.SSS")) + "  " + text);
    }

    public String pollEvent() { return events.poll(); }

    public void chunkPlan(List<ChunkRecord> records) {
        var array = new AtomicReferenceArray<ChunkRecord>(records.size());
        long verified = 0;
        for (int i = 0; i < records.size(); i++) {
            array.set(i, records.get(i));
            if (records.get(i).status() == ChunkStatus.VERIFIED) verified += records.get(i).chunk().length();
        }
        chunks = array;
        verifiedBytes.set(verified);
        version.incrementAndGet();
    }

    /** Called by the coordinating thread only. */
    public void chunk(ChunkRecord record) {
        var array = chunks;
        int i = record.chunk().index();
        if (i >= array.length()) return;
        ChunkRecord old = array.getAndSet(i, record);
        boolean was = old != null && old.status() == ChunkStatus.VERIFIED;
        boolean is = record.status() == ChunkStatus.VERIFIED;
        if (was != is) verifiedBytes.addAndGet(is ? record.chunk().length() : -record.chunk().length());
        version.incrementAndGet();
    }

    public List<ChunkRecord> chunks() {
        var array = chunks;
        List<ChunkRecord> out = new ArrayList<>(array.length());
        for (int i = 0; i < array.length(); i++) out.add(array.get(i));
        return out;
    }
}
