package com.nailongtangwang.firmwarewriter.ble;


public enum TelemetryField {
    VOLTS("系统电压", 0xB1),
    BATTERY("仪表电量", 0xB5);

    public final String label;
    public final int index;

    TelemetryField(String label, int index) {
        this.label = label;
        this.index = index;
    }

    public byte[] request() {
        return new byte[] {
                0x5A, (byte) 0xA5, 0x01, 0x3E, 0x01, 0x01, (byte) index, 0x02
        };
    }

    public Integer parse(byte[] p) {
        if (p == null || p.length < 9) return null;
        if ((p[3] & 255) != 1 || (p[4] & 255) != 0x3E ||
                (p[5] & 255) != 4 || (p[6] & 255) != index) return null;
        return (p[7] & 255) | ((p[8] & 255) << 8);
    }
}
