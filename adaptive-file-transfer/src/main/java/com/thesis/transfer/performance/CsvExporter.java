package com.thesis.transfer.performance;

import com.thesis.transfer.model.PerformanceMetrics;
import com.thesis.transfer.model.TransferRecord;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

public class CsvExporter {

    private final PerformanceEvaluator evaluator;

    public CsvExporter(PerformanceEvaluator evaluator) { this.evaluator = evaluator; }

    public void export(List<TransferRecord> transfers, Path target) throws IOException {
        try (BufferedWriter w = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            w.write("transfer_id,created_at,file_name,file_size_bytes,chunk_size_bytes,threads,storage_type,status,"
                    + "failure_type,transfer_time_s,recovery_time_s,recovery_overhead_pct,throughput_mib_s,"
                    + "retransmitted_bytes,integrity\n");
            for (TransferRecord t : transfers) {
                PerformanceMetrics m = evaluator.evaluate(t);
                w.write(String.format(Locale.ROOT, "%s,%s,%s,%d,%d,%d,%s,%s,%s,%.3f,%.3f,%.2f,%.2f,%d,%s%n",
                        t.id, Instant.ofEpochMilli(t.createdAt), quote(String.valueOf(t.source.getFileName())),
                        t.fileSize, t.chunkSize, t.threads, t.storageType, t.status, t.failureType,
                        m.transferSeconds(), m.recoverySeconds(), m.recoveryOverheadPercent(), m.throughputMiBps(),
                        m.retransmittedBytes(), m.integrity()));
            }
        }
    }

    private String quote(String value) {
        // Prefix formula characters so spreadsheet programs treat the name as text.
        if (!value.isEmpty() && "=+-@".indexOf(value.charAt(0)) >= 0) value = "'" + value;
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
