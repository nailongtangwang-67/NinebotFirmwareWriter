package com.nailongtangwang.firmwarewriter.ble;

import android.os.Handler;
import android.os.Looper;

public final class MainTimer implements Timer {
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    public void schedule(long delayMillis, Runnable action) {
        handler.postDelayed(action, delayMillis);
    }

    @Override
    public void clear() {
        handler.removeCallbacksAndMessages(null);
    }
}
