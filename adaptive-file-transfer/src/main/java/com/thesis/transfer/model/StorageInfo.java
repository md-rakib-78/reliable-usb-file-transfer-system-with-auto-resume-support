package com.thesis.transfer.model;

public record StorageInfo(StorageType type, String storeName, String fileSystem, long usableSpace, String note) {}
