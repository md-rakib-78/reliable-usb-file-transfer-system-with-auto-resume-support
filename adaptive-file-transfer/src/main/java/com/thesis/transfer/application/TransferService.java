package com.thesis.transfer.application;

import com.thesis.transfer.initialization.*;
import com.thesis.transfer.metadata.MetadataRepository;
import com.thesis.transfer.model.*;
import com.thesis.transfer.performance.CsvExporter;
import com.thesis.transfer.transfer.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

/** UI-independent facade. Runs one transfer at a time on a background thread. */
public class TransferService implements AutoCloseable {

    private final MetadataRepository repository;
    private final TransferCoordinator coordinator;
    private final FileMetadataExtractor extractor;
    private final StorageDeviceDetector detector;
    private final DynamicChunkSizeSelector chunkSelector;
    private final ThreadNumberSelector threadSelector;
    private final CsvExporter exporter;
    private final TransferMonitor monitor = new TransferMonitor();
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> new Thread(r, "transfer-coordinator"));
    private volatile TransferControl control;
    private volatile boolean busy;

    public TransferService(MetadataRepository repository, TransferCoordinator coordinator,
                           FileMetadataExtractor extractor, StorageDeviceDetector detector,
                           DynamicChunkSizeSelector chunkSelector, ThreadNumberSelector threadSelector,
                           CsvExporter exporter) {
        this.repository = repository;
        this.coordinator = coordinator;
        this.extractor = extractor;
        this.detector = detector;
        this.chunkSelector = chunkSelector;
        this.threadSelector = threadSelector;
        this.exporter = exporter;
    }

    public CompletableFuture<TransferRecord> start(TransferConfig config) {
        return submit(false, () -> initialize(config));
    }

    CompletableFuture<TransferRecord> resumeStored(String id) {
        return submit(true, () -> {
            TransferRecord t = repository.findTransfer(id)
                    .orElseThrow(() -> new IOException("Unknown transfer: " + id));
            if (!t.status.isResumable()) throw new IOException("A " + t.status + " transfer cannot be recovered");
            return t;
        });
    }

    private interface Loader { TransferRecord load() throws IOException; }

    private synchronized CompletableFuture<TransferRecord> submit(boolean resuming, Loader loader) {
        if (busy) return CompletableFuture.failedFuture(new IllegalStateException("A transfer is already running"));
        busy = true;
        TransferControl c = new TransferControl();
        control = c;
        monitor.reset();
        return CompletableFuture.supplyAsync(() -> {
            try {
                return coordinator.execute(loader.load(), c, monitor, resuming);
            } catch (IOException | RuntimeException e) {
                monitor.status(TransferStatus.FAILED, e.getMessage());
                monitor.log("Could not start: " + e.getMessage());
                throw new CompletionException(e);
            } finally {
                busy = false;
            }
        }, runner);
    }

    /** Module 1: extract metadata, detect the device, choose chunk size and thread count. */
    private TransferRecord initialize(TransferConfig config) throws IOException {
        FileMetadata file = extractor.extract(config.source());
        if (config.destinationDir() == null) throw new IOException("Choose a destination directory");
        StorageInfo storage = detector.detect(config.destinationDir());
        Path dir = config.destinationDir().toRealPath();
        Path destination = dir.resolve(file.name());
        if (Files.exists(destination)) {
            if (Files.isSameFile(destination, file.path())) {
                throw new IOException("Source and destination are the same file");
            }
            if (Files.isDirectory(destination)) throw new IOException("A directory has the destination file name");
            if (!config.overwrite()) throw new IOException("Destination file exists. Enable overwrite to replace it.");
        }
        // Proves the directory is writable; removes only the probe file it just created.
        Files.delete(Files.createTempFile(dir, ".probe", ".tmp"));
        if (storage.usableSpace() < file.size()) throw new IOException("Not enough space on the destination device");
        if (storage.fileSystem().equalsIgnoreCase("FAT32") && file.size() > 0xFFFF_FFFFL) {
            throw new IOException("FAT32 cannot store files of 4 GiB or larger");
        }

        TransferRecord t = new TransferRecord();
        t.id = UUID.randomUUID().toString();
        t.source = file.path();
        t.destination = destination;
        t.staging = dir.resolve(file.name() + "." + t.id.substring(0, 8) + ".part");
        t.fileSize = file.size();
        t.sourceMtime = file.lastModified();
        t.storageType = config.storageOverride() != null ? config.storageOverride() : storage.type();
        t.chunkSize = chunkSelector.select(file.size(), t.storageType, config.chunkSize());
        long chunkCount = (file.size() + t.chunkSize - 1) / t.chunkSize;
        t.threads = threadSelector.select(config.threads(), t.storageType, chunkCount);
        t.maxRetries = Math.max(0, config.maxRetries());
        t.overwrite = config.overwrite();
        t.createdAt = System.currentTimeMillis();
        repository.saveTransfer(t);
        monitor.log("Initialized: " + file.name() + ", " + file.size() + " bytes; " + storage.fileSystem()
                + " on " + storage.storeName() + " (" + t.storageType + "; " + storage.note() + ")");
        return t;
    }

    public void pause() {
        TransferControl c = control;
        if (busy && c != null) {
            c.pause();
            monitor.log("Paused");
        }
    }

    public void resume() {
        TransferControl c = control;
        if (busy && c != null) {
            c.resume();
            monitor.log("Resumed");
        }
    }

    public void cancel() {
        TransferControl c = control;
        if (busy && c != null) c.cancel(false);
    }

    public boolean isBusy() { return busy; }
    public boolean isPaused() { return busy && control != null && control.isPaused(); }
    public TransferMonitor monitor() { return monitor; }
    public List<TransferRecord> history() { return repository.listTransfers(); }
    public void exportCsv(Path target) throws IOException { exporter.export(repository.listTransfers(), target); }

    /** Stops cooperatively so that the run is recorded as INTERRUPTED and can be recovered later. */
    @Override
    public void close() {
        TransferControl c = control;
        if (busy && c != null) c.cancel(true);
        runner.shutdown();
        try {
            if (!runner.awaitTermination(30, TimeUnit.SECONDS)) runner.shutdownNow();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
