package com.nailongtangwang.firmwarewriter.ble;

public interface Timer {
    void schedule(long delayMillis, Runnable action);
    void clear();
}
