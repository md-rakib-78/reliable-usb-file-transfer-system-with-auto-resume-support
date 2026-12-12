package com.thesis.transfer.recovery;

import com.thesis.transfer.metadata.MetadataSynchronizer;

/** Replays unfinished metadata updates. Each is applied at most once, in its original order. */
public class PendingMetadataReplayer {

    private final MetadataSynchronizer synchronizer;

    public PendingMetadataReplayer(MetadataSynchronizer synchronizer) { this.synchronizer = synchronizer; }

    public int replay(String transferId) { return synchronizer.synchronize(transferId); }
}
