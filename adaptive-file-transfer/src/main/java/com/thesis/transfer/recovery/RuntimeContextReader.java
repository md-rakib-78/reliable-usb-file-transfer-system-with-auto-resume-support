package com.thesis.transfer.recovery;

import com.thesis.transfer.metadata.MetadataRepository;
import com.thesis.transfer.metadata.PersistentMetadataQueue;
import com.thesis.transfer.model.FailureType;
import com.thesis.transfer.model.TransferRecord;
import java.io.IOException;
import java.nio.file.Files;

/** Reads SQLite state, the pending queue, source/destination validity and device availability. */
public class RuntimeContextReader {

    private final MetadataRepository repository;
    private final PersistentMetadataQueue queue;

    public RuntimeContextReader(MetadataRepository repository, PersistentMetadataQueue queue) {
        this.repository = repository;
        this.queue = queue;
    }

    public RuntimeContext read(TransferRecord t, FailureType failure) {
        boolean source = Files.isRegularFile(t.source) && Files.isReadable(t.source);
        boolean changed = false;
        if (source) {
            try {
                changed = Files.size(t.source) != t.fileSize
                        || Files.getLastModifiedTime(t.source).toMillis() != t.sourceMtime;
            } catch (IOException e) {
                source = false;
            }
        }
        boolean device = false;
        long space = 0;
        var dir = t.staging.getParent();
        if (Files.isDirectory(dir) && Files.isWritable(dir)) {
            try {
                space = Files.getFileStore(dir).getUsableSpace();
                device = true;
            } catch (IOException e) {
                device = false;
            }
        }
        return new RuntimeContext(repository.loadChunks(t.id), queue.pending(t.id).size(), source, changed,
                Files.isRegularFile(t.staging), device, space, failure);
    }
}
