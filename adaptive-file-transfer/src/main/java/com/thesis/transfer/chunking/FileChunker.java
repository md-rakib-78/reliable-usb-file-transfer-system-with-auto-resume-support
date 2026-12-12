package com.thesis.transfer.chunking;

import com.thesis.transfer.model.Chunk;
import java.util.ArrayList;
import java.util.List;

public class FileChunker {

    /** Builds the chunk layout; hashes are filled in by {@link SHA256Generator}. */
    public List<Chunk> plan(String transferId, long fileSize, long chunkSize) {
        if (fileSize < 0 || chunkSize <= 0) throw new IllegalArgumentException("Invalid file or chunk size");
        List<Chunk> chunks = new ArrayList<>();
        long offset = 0;
        for (int index = 0; offset < fileSize; index++) {
            long length = Math.min(chunkSize, fileSize - offset);
            chunks.add(new Chunk(index, transferId + "-" + index, offset, length, null));
            offset += length;
        }
        return chunks;
    }
}
