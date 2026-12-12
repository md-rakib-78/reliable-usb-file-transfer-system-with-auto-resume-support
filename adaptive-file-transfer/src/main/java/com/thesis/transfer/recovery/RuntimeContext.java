package com.thesis.transfer.recovery;

import com.thesis.transfer.model.ChunkRecord;
import com.thesis.transfer.model.FailureType;
import java.util.List;

public record RuntimeContext(List<ChunkRecord> storedChunks, int pendingOperations, boolean sourceAvailable,
                             boolean sourceChanged, boolean destinationFilePresent, boolean deviceAvailable,
                             long usableSpace, FailureType failureType) {}
