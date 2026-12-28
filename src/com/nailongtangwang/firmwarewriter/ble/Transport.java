package com.nailongtangwang.firmwarewriter.ble;

public interface Transport {
    interface Listener {
        void connected();
        void received(byte[] chunk);
        void sent();
        void failed(String reason);
    }

    void connect(Listener listener);
    void send(byte[] packet);
    void close();
}
