package com.thesis.transfer.reconstruction;

import com.thesis.transfer.model.*;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.Comparator;
import java.util.List;

/**
 * Chunks are written at their stored offsets into a staging (.part) file. Reconstruction checks that the verified
 * chunks form the complete file in order, fixes its length, and (after final verification) publishes it.
 */
public class FileReconstructor {

    public void prepareStaging(TransferRecord t) throws IOException {
        Path dir = t.staging.getParent();
        if (!Files.isDirectory(dir)) throw new IOException("Destination directory is unavailable: " + dir);
        long existing = Files.exists(t.staging) ? Files.size(t.staging) : 0;
        if (Files.getFileStore(dir).getUsableSpace() < t.fileSize - existing) {
            throw new IOException("Not enough space on the destination device");
        }
        try (FileChannel c = FileChannel.open(t.staging, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            if (c.size() < t.fileSize) c.write(ByteBuffer.wrap(new byte[1]), t.fileSize - 1);
        }
    }

    public Path reconstruct(TransferRecord t, List<ChunkRecord> chunks) throws IOException {
        long expected = 0;
        var ordered = chunks.stream().sorted(Comparator.comparingLong(r -> r.chunk().offset())).toList();
        for (ChunkRecord r : ordered) {
            if (r.status() != ChunkStatus.VERIFIED || r.chunk().offset() != expected) {
                throw new IOException("Chunk layout is incomplete at offset " + expected);
            }
            expected += r.chunk().length();
        }
        if (expected != t.fileSize) throw new IOException("Chunks do not cover the whole file");
        try (FileChannel c = FileChannel.open(t.staging, StandardOpenOption.WRITE)) {
            c.truncate(t.fileSize);
            c.force(true);
        }
        return t.staging;
    }

    /** Moves the verified staging file to its final name. An existing file is replaced only with permission. */
    public void publish(TransferRecord t) throws IOException {
        if (!t.overwrite) {
            // A plain move refuses to replace; ATOMIC_MOVE would silently replace on some systems.
            Files.move(t.staging, t.destination);
            return;
        }
        try {
            Files.move(t.staging, t.destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(t.staging, t.destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
