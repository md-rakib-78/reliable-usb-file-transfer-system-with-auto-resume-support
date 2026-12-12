package com.thesis.transfer.chunking;

import com.thesis.transfer.model.Chunk;
import com.thesis.transfer.transfer.TransferControl;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.function.LongConsumer;

/** Streaming SHA-256 for whole files and file regions, with a fixed-size buffer. */
public class SHA256Generator {

    public record Hashes(String fileHash, List<Chunk> chunks) {}

    private final int bufferSize;

    public SHA256Generator(int bufferSize) { this.bufferSize = bufferSize; }

    public static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    public static String hex(MessageDigest digest) { return HexFormat.of().formatHex(digest.digest()); }

    /** One sequential pass over the source produces every chunk hash and the full-file hash. */
    public Hashes generate(Path file, List<Chunk> plan, TransferControl control, LongConsumer progress) throws IOException {
        MessageDigest whole = newDigest();
        List<Chunk> hashed = new ArrayList<>(plan.size());
        ByteBuffer buffer = ByteBuffer.allocate(bufferSize);
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            for (Chunk c : plan) {
                MessageDigest part = newDigest();
                readRegion(channel, c.offset(), c.length(), buffer, control, data -> {
                    whole.update(data.duplicate());
                    part.update(data);
                    progress.accept(data.limit());
                });
                hashed.add(new Chunk(c.index(), c.id(), c.offset(), c.length(), hex(part)));
            }
        }
        return new Hashes(hex(whole), hashed);
    }

    public String hashRegion(FileChannel channel, long offset, long length, TransferControl control) throws IOException {
        MessageDigest digest = newDigest();
        readRegion(channel, offset, length, ByteBuffer.allocate(bufferSize), control, digest::update);
        return hex(digest);
    }

    public String hashFile(Path file, TransferControl control) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            return hashRegion(channel, 0, channel.size(), control);
        }
    }

    private interface Sink { void accept(ByteBuffer data); }

    private void readRegion(FileChannel channel, long offset, long length, ByteBuffer buffer,
                            TransferControl control, Sink sink) throws IOException {
        long done = 0;
        while (done < length) {
            control.checkpoint();
            buffer.clear().limit((int) Math.min(buffer.capacity(), length - done));
            int read = channel.read(buffer, offset + done);
            if (read < 0) throw new EOFException("File is shorter than expected");
            buffer.flip();
            sink.accept(buffer);
            done += read;
        }
    }
}
