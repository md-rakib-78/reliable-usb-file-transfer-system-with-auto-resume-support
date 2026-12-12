package com.thesis.transfer.model;

public interface Settings {
    String text(String key);
    int number(String key, int fallback);
}
