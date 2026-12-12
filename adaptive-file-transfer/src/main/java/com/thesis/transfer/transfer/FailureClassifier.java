package com.thesis.transfer.transfer;

import com.thesis.transfer.model.FailureType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class FailureClassifier {

    private FailureClassifier() {}

    public static FailureType classify(IOException e, Path source, Path staging) {
        if (!Files.isReadable(source)) return FailureType.SOURCE_UNAVAILABLE;
        if (staging.getParent() == null || !Files.isDirectory(staging.getParent())) return FailureType.DESTINATION_UNAVAILABLE;
        String text = String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);
        if (text.contains("no space") || text.contains("not enough space") || text.contains("disk full")) {
            return FailureType.INSUFFICIENT_SPACE;
        }
        return FailureType.IO_ERROR;
    }
}
