package com.thesis.transfer.model;

public record Chunk(int index, String id, long offset, long length, String expectedHash) {}
