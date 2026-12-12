package com.thesis.transfer.transfer;

import com.thesis.transfer.chunking.SHA256Generator;
import com.thesis.transfer.model.Chunk;
import com.thesis.transfer.model.FailureType;
import com.thesis.transfer.model.TransferRecord;
import com.thesis.transfer.verification.ChunkValidator;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.concurrent.Callable;

/** Copies one chunk with positional NIO I/O, forces it to storage, then verifies it by reading it back. */
public class ChunkTransferWorker implements Callable<ChunkTransferWorker.Result> {

    public record Result(Chunk chunk, FailureType failure, String actualHash, String error, long bytesWritten) {}

    private final Chunk chunk;
    private final Path source;
    private final Path staging;
    private final long fileSize;
    private final int bufferSize;
    private final ChunkValidator validator;
    private final TransferControl control;
    private final TransferMonitor monitor;

    public ChunkTransferWorker(Chunk chunk, TransferRecord t, int bufferSize, ChunkValidator validator,
                               TransferControl control, TransferMonitor monitor) {
        this.chunk = chunk;
        this.source = t.source;
        this.staging = t.staging;
        this.fileSize = t.fileSize;
        this.bufferSize = bufferSize;
        this.validator = validator;
        this.control = control;
        this.monitor = monitor;
    }

    @Override
    public Result call() {
        String thread = Thread.currentThread().getName();
        long written = 0;
        try {
            control.checkpoint();
            monitor.worker(thread, "Writing chunk " + chunk.index());
            MessageDigest sourceDigest = SHA256Generator.newDigest();
            // No CREATE option: a vanished device or staging file must surface as a failure.
            try (FileChannel in = FileChannel.open(source, StandardOpenOption.READ);
                 FileChannel out = FileChannel.open(staging, StandardOpenOption.WRITE)) {
                ByteBuffer buffer = ByteBuffer.allocate(bufferSize);
                long done = 0;
                while (done < chunk.length()) {
                    control.checkpoint();
                    buffer.clear().limit((int) Math.min(bufferSize, chunk.length() - done));
                    int read = in.read(buffer, chunk.offset() + done);
                    if (read < 0) return fail(FailureType.SOURCE_CHANGED, null, "Source file became shorter", written);
                    buffer.flip();
                    sourceDigest.update(buffer.duplicate());
                    long position = chunk.offset() + done;
                    while (buffer.hasRemaining()) position += out.write(buffer, position);
                    done += read;
                    written += read;
                    monitor.bytesWritten.addAndGet(read);
                }
                out.force(false);
            }
            if (!SHA256Generator.hex(sourceDigest).equals(chunk.expectedHash())) {
                return fail(FailureType.SOURCE_CHANGED, null, "Source content changed after hashing", written);
            }
            monitor.worker(thread, "Verifying chunk " + chunk.index());
            var check = validator.validate(staging, chunk, fileSize, control);
            return check.valid()
                    ? new Result(chunk, FailureType.NONE, check.actualHash(), null, written)
                    : fail(FailureType.HASH_MISMATCH, check.actualHash(), check.problem(), written);
        } catch (IOException e) {
            return fail(FailureClassifier.classify(e, source, staging), null, e.toString(), written);
        } finally {
            monitor.worker(thread, "Idle");
        }
    }

    private Result fail(FailureType type, String hash, String error, long written) {
        return new Result(chunk, type, hash, error, written);
    }
}
