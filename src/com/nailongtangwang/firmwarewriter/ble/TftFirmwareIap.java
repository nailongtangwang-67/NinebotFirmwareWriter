package com.nailongtangwang.firmwarewriter.ble;

import java.util.Arrays;





public final class TftFirmwareIap {
    public static final int BOARD_ID = 0x23;
    public static final int PACKET_SIZE = 128;
    public static final int CMD_BEGIN = 7;
    public static final int CMD_WRITE = 8;
    public static final int CMD_CRC = 9;
    public static final int CMD_RESET = 10;
    public static final int CMD_ACK = 11;
    public static final int STATUS_OK = 0;
    public static final int STATUS_RESEND = 5;

    private TftFirmwareIap() {}

    private static byte[] frame(int command, int index, byte[] data) {
        if (data == null || data.length > 255) throw new IllegalArgumentException("TFT IAP 数据长度无效");
        byte[] out = new byte[7 + data.length];
        out[0] = 0x5A;
        out[1] = (byte) 0xA5;
        out[2] = (byte) data.length;
        out[3] = 0x3E;
        out[4] = (byte) BOARD_ID;
        out[5] = (byte) command;
        out[6] = (byte) index;
        System.arraycopy(data, 0, out, 7, data.length);
        return out;
    }

    private static byte[] le32(int value) {
        return new byte[] {
                (byte) value, (byte) (value >>> 8),
                (byte) (value >>> 16), (byte) (value >>> 24)
        };
    }

    
    public static byte[] begin(int totalLength, byte[] md5) {
        if (totalLength <= 0) throw new IllegalArgumentException("TFT 固件长度无效");
        if (md5 == null || md5.length != 16) throw new IllegalArgumentException("TFT MD5 必须为16字节");
        byte[] data = new byte[20];
        System.arraycopy(le32(totalLength), 0, data, 0, 4);
        System.arraycopy(md5, 0, data, 4, 16);
        return frame(CMD_BEGIN, 0, data);
    }

    public static byte[] write(int indexField, byte[] chunk) {
        if (chunk == null || chunk.length == 0 || chunk.length > PACKET_SIZE) {
            throw new IllegalArgumentException("TFT 包长度无效");
        }
        return frame(CMD_WRITE, indexField & 0xFF, chunk);
    }

    public static byte[] crc(int crc) {
        return frame(CMD_CRC, 0, le32(crc));
    }

    public static byte[] reset() {
        return frame(CMD_RESET, 0, new byte[0]);
    }

    public static int packetCount(int totalLength) {
        if (totalLength <= 0) return 0;
        return (totalLength + PACKET_SIZE - 1) / PACKET_SIZE;
    }

    public static int readU16Le(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
    }

    public static int readIntLe(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16) | ((data[offset + 3] & 0xFF) << 24);
    }

    public static final class Ack {
        public final int status;
        
        public final byte[] payload;
        Ack(int status, byte[] payload) { this.status = status; this.payload = payload; }
    }

    public static Ack parseAck(byte[] frame) {
        if (frame == null || frame.length < 7) return null;
        if ((frame[0] & 255) != 0x5A || (frame[1] & 255) != 0xA5) return null;
        if ((frame[2] & 255) != frame.length - 7) return null;
        if ((frame[3] & 255) != BOARD_ID || (frame[4] & 255) != 0x3E) return null;
        int command = frame[5] & 255;
        if (command < CMD_BEGIN || command > CMD_ACK) return null;
        return new Ack(frame[6] & 255, Arrays.copyOfRange(frame, 7, frame.length));
    }
}
