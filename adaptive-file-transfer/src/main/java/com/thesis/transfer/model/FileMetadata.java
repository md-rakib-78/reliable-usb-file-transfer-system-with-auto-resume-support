package com.thesis.transfer.model;

import java.nio.file.Path;

public record FileMetadata(Path path, String name, long size, long lastModified) {}
