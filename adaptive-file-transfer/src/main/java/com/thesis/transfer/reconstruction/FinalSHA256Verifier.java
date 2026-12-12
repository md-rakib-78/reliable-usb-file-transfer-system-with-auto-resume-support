package com.thesis.transfer.reconstruction;

import com.thesis.transfer.chunking.SHA256Generator;
import com.thesis.transfer.transfer.TransferControl;
import com.thesis.transfer.verification.SHA256Verifier;
import java.io.IOException;
import java.nio.file.Path;

public class FinalSHA256Verifier {

    private final SHA256Generator generator;
    private final SHA256Verifier verifier;

    public FinalSHA256Verifier(SHA256Generator generator, SHA256Verifier verifier) {
        this.generator = generator;
        this.verifier = verifier;
    }

    public boolean verify(Path file, String expectedHash, TransferControl control) throws IOException {
        return verifier.matches(expectedHash, generator.hashFile(file, control));
    }
}
