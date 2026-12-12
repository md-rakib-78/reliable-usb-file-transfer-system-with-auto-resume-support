package com.thesis.transfer.verification;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

public class SHA256Verifier {

    public boolean matches(String expected, String actual) {
        if (expected == null || actual == null) return false;
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                actual.getBytes(StandardCharsets.US_ASCII));
    }
}
