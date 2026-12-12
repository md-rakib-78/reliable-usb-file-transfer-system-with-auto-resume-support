package com.thesis.transfer.performance;

import com.thesis.transfer.model.PerformanceMetrics;
import com.thesis.transfer.model.TransferRecord;
import com.thesis.transfer.model.TransferStatus;

/**
 * transfer time = active time (hashing to final verification, pauses excluded; summed over sessions);
 * recovery overhead = recovery time / transfer time; throughput = file size / transfer time.
 */
public class PerformanceEvaluator {

    public PerformanceMetrics evaluate(TransferRecord t) {
        double total = t.transferNanos / 1e9;
        double recovery = t.recoveryNanos / 1e9;
        double throughput = t.status == TransferStatus.COMPLETED && total > 0 ? t.fileSize / 1048576.0 / total : 0;
        return new PerformanceMetrics(total, recovery, total > 0 ? 100 * recovery / total : 0, throughput,
                t.retransmittedBytes, t.integrity);
    }
}
