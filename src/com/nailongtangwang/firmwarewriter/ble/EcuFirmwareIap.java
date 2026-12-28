package com.nailongtangwang.firmwarewriter.ble;












public final class EcuFirmwareIap {
    public static final int BOARD_ID = 9;
    public static final int CHUNK_SIZE = 128;
    public static final int CMD_BEGIN = 7;
    public static final int CMD_WRITE = 8;
    public static final int CMD_CRC = 9;
    public static final int CMD_RESET = 10;
    public static final int CMD_ACK = 11;

    private EcuFirmwareIap() {}

    private static byte[] frame(int command, int index, byte[] data) {
        if (data == null || data.length > 255) throw new IllegalArgumentException("ECU IAP 数据长度无效");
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
        if (totalLength <= 0) throw new IllegalArgumentException("ECU 固件长度无效");
        return frame(CMD_BEGIN, 0, le32(totalLength));
    }

    
    public static byte[] writeChunk(int chunkIndex, byte[] chunk) {
        if (chunk == null || chunk.length != CHUNK_SIZE) {
            throw new IllegalArgumentException("ECU IAP 写块必须为 128 字节");
        }
        return frame(CMD_WRITE, chunkIndex & 255, chunk);
    }

    
    public static byte[] crc(int crc) {
        return frame(CMD_CRC, 0, le32(crc));
    }

    
    public static byte[] reset() {
        return frame(CMD_RESET, 0, new byte[0]);
    }

    public static int readIntLe(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16) | ((data[offset + 3] & 0xFF) << 24);
    }

    public static final class Ack {
        public final int resultCode;
        public final int successIndex;
        Ack(int resultCode, int successIndex) {
            this.resultCode = resultCode;
            this.successIndex = successIndex;
        }
    }

    
    public static Ack parseAck(byte[] frame) {
        if (frame == null || frame.length < 7) return null;
        if ((frame[0] & 255) != 0x5A || (frame[1] & 255) != 0xA5) return null;
        if ((frame[2] & 255) != frame.length - 7) return null;
        if ((frame[3] & 255) != BOARD_ID || (frame[4] & 255) != 0x3E) return null;
        int command = frame[5] & 255;
        if (command < CMD_BEGIN || command > CMD_ACK) return null;
        int index = 0;
        if (frame.length >= 9) index = (frame[7] & 255) | ((frame[8] & 255) << 8);
        return new Ack(frame[6] & 255, index);
    }
}
