package com.thesis.transfer.verification;

import com.thesis.transfer.chunking.SHA256Generator;
import com.thesis.transfer.model.Chunk;
import com.thesis.transfer.transfer.TransferControl;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Checks offset, size, completeness and SHA-256 of a chunk as it exists in the destination file. */
public class ChunkValidator {

    public record Result(boolean valid, String actualHash, String problem) {}

    private final SHA256Generator generator;
    private final SHA256Verifier verifier;

    public ChunkValidator(SHA256Generator generator, SHA256Verifier verifier) {
        this.generator = generator;
        this.verifier = verifier;
    }

    public Result validate(Path destination, Chunk chunk, long fileSize, TransferControl control) throws IOException {
        if (chunk.offset() < 0 || chunk.length() <= 0 || chunk.offset() + chunk.length() > fileSize) {
            return new Result(false, null, "Chunk offset or size is outside the file");
        }
        try (FileChannel channel = FileChannel.open(destination, StandardOpenOption.READ)) {
            if (channel.size() < chunk.offset() + chunk.length()) return new Result(false, null, "Chunk is incomplete");
            String actual = generator.hashRegion(channel, chunk.offset(), chunk.length(), control);
            return verifier.matches(chunk.expectedHash(), actual)
                    ? new Result(true, actual, null)
                    : new Result(false, actual, "SHA-256 mismatch");
        }
    }
}
