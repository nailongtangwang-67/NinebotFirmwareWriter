package com.nailongtangwang.firmwarewriter.ble;








public final class DisFirmwareIap {
    public static final int BOARD_ID = 1;
    public static final int PACKET_SIZE = 128;
    public static final int CMD_BEGIN = 7;
    public static final int CMD_WRITE = 8;
    public static final int CMD_CRC = 9;
    public static final int CMD_RESET = 10;
    public static final int CMD_ACK = 11;
    
    public static final int STATUS_OK = 0;
    public static final int STATUS_RESEND = 5;

    private DisFirmwareIap() {}

    private static byte[] frame(int command, int index, byte[] data) {
        if (data == null || data.length > 255) throw new IllegalArgumentException("DIS IAP 数据长度无效");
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

    public static byte[] begin(int totalLength) {
        if (totalLength <= 0) throw new IllegalArgumentException("DIS 固件长度无效");
        return frame(CMD_BEGIN, 0, le32(totalLength));
    }

    public static byte[] write(int packetIndex, byte[] packet) {
        if (packet == null || packet.length != PACKET_SIZE) {
            throw new IllegalArgumentException("DIS IAP 写包必须为 128 字节");
        }
        return frame(CMD_WRITE, packetIndex & 0xFF, packet);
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

    public static byte[] packet(byte[] firmware, int packetIndex) {
        byte[] packet = new byte[PACKET_SIZE];
        int start = packetIndex * PACKET_SIZE;
        if (start >= 0 && start < firmware.length) {
            System.arraycopy(firmware, start, packet, 0,
                    Math.min(PACKET_SIZE, firmware.length - start));
        }
        return packet;
    }

    public static final class Ack {
        public final int status;
        Ack(int status) { this.status = status; }
    }

    



    public static Ack parseAck(byte[] frame) {
        if (frame == null || frame.length < 7) return null;
        if ((frame[0] & 255) != 0x5A || (frame[1] & 255) != 0xA5) return null;
        if ((frame[2] & 255) != frame.length - 7) return null;
        if ((frame[3] & 255) != BOARD_ID || (frame[4] & 255) != 0x3E) return null;
        int command = frame[5] & 255;
        if (command < CMD_BEGIN || command > CMD_ACK) return null;
        return new Ack(frame[6] & 255);
    }
}
