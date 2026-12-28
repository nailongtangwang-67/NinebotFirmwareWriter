package com.nailongtangwang.firmwarewriter.ble;


public final class CurrentRegister {
    public static final int VERIFIED_MIN = 40;
    public static final int VERIFIED_MAX = 85;
    public static final int BASIC_MAX = 120;

    private CurrentRegister() {}

    public static byte[] read() {
        return Protocol.hex("5AA5013E0101A602");
    }

    public static byte[] write(int amps) {
        if (amps < VERIFIED_MIN || amps > BASIC_MAX) {
            throw new IllegalArgumentException("电流范围 40–120 A");
        }
        byte[] prefix = Protocol.hex("5AA5023E0102A6");
        return new byte[] {
                prefix[0], prefix[1], prefix[2], prefix[3], prefix[4], prefix[5], prefix[6],
                (byte) amps, 0
        };
    }

    public static Integer parse(byte[] frame) {
        if (frame == null || frame.length < 8 || frame.length > 9) return null;
        if ((frame[2] & 255) != frame.length - 7) return null;
        if (frame[3] != 0x01 || frame[4] != 0x3E || frame[5] != 0x04 || frame[6] != (byte) 0xA6) return null;
        int value = frame[7] & 255;
        if (frame.length == 9) value |= (frame[8] & 255) << 8;
        return value;
    }
}
