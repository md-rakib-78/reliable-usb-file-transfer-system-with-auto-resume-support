package com.thesis.transfer.model;

public record PerformanceMetrics(double transferSeconds, double recoverySeconds, double recoveryOverheadPercent,
                                 double throughputMiBps, long retransmittedBytes, String integrity) {}
