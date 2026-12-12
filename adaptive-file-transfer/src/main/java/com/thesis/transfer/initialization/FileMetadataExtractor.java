package com.thesis.transfer.initialization;

import com.thesis.transfer.model.FileMetadata;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

public class FileMetadataExtractor {

    public FileMetadata extract(Path source) throws IOException {
        if (source == null || !Files.exists(source)) throw new IOException("Source file does not exist: " + source);
        Path path = source.toRealPath();
        BasicFileAttributes a = Files.readAttributes(path, BasicFileAttributes.class);
        if (!a.isRegularFile()) throw new IOException("Source must be a regular file: " + path);
        if (!Files.isReadable(path)) throw new IOException("Source file is not readable: " + path);
        return new FileMetadata(path, path.getFileName().toString(), a.size(), a.lastModifiedTime().toMillis());
    }
}
