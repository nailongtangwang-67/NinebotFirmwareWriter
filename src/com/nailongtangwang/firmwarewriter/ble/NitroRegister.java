package com.nailongtangwang.firmwarewriter.ble;








public final class NitroRegister {
    
    public static final int DIS_TARGET = 1;
    public static final int DIS_RESPONSE_ID = 1;
    public static final int CTL_BOOL_INDEX = 132;
    public static final int NITROGEN_MODE_MASK = 0x2000;

    
    public static final int MCU_TARGET = 2;
    public static final int MCU_RESPONSE_ID = 2;
    public static final int GEAR1_INDEX = 34;
    public static final int GEAR2_INDEX = 58;
    public static final int GEAR_LENGTH = 32;
    public static final int GEAR_NITRO_OFFSET = 28;
    public static final int GEAR_NITRO_VALUE = 1;

    
    public static final int FL_APL_TARGET = 34;
    public static final int FL_APL_RESPONSE_ID = 34;
    public static final int FL_APL_STATUS_INDEX = 121;
    public static final int FL_APL_VERSION_INDEX = 4;
    public static final int LIGHT_EFFECT_NITRO_MASK = 0x0008;

    
    public static final int FUN_APP_BOOL_INDEX = 138;
    public static final int NITRO_SUPPORT_MASK = 0x2000;

    
    private static final byte[] LIGHT_EFFECT_NITRO_ON = {
            0x08, 0x00, 0x08, 0x00
    };
    private static final byte[] LIGHT_EFFECT_NITRO_OFF = {
            0x08, 0x00, 0x00, 0x00
    };

    private NitroRegister() {}

    private static byte[] readFrame(int target, int index, int length) {
        if (length < 0 || length > 255) throw new IllegalArgumentException("读长度无效");
        return new byte[] {
                0x5A, (byte) 0xA5, 0x01, 0x3E,
                (byte) target, 0x01, (byte) index, (byte) length
        };
    }

    private static byte[] writeFrame(int target, int command, int index, byte[] data) {
        if (data == null || data.length > 255) throw new IllegalArgumentException("写数据长度无效");
        byte[] out = new byte[7 + data.length];
        out[0] = 0x5A;
        out[1] = (byte) 0xA5;
        out[2] = (byte) data.length;
        out[3] = 0x3E;
        out[4] = (byte) target;
        out[5] = (byte) command;
        out[6] = (byte) index;
        System.arraycopy(data, 0, out, 7, data.length);
        return out;
    }

    public static byte[] readCtlBool() {
        return readFrame(DIS_TARGET, CTL_BOOL_INDEX, 2);
    }

    public static byte[] readFunAppBool() {
        return readFrame(DIS_TARGET, FUN_APP_BOOL_INDEX, 2);
    }

    public static byte[] readFlAplStatus() {
        return readFrame(FL_APL_TARGET, FL_APL_STATUS_INDEX, 18);
    }

    
    public static byte[] readFlAplStatusShort() {
        return readFrame(FL_APL_TARGET, FL_APL_STATUS_INDEX, 2);
    }

    public static byte[] readFlAplVersion() {
        return readFrame(FL_APL_TARGET, FL_APL_VERSION_INDEX, 2);
    }

    public static byte[] readGear(int mode) {
        return readFrame(MCU_TARGET, gearIndex(mode), GEAR_LENGTH);
    }

    public static byte[] writeCtlBool(int rawValue) {
        if (rawValue < 0 || rawValue > 0xFFFF) throw new IllegalArgumentException("CTL 值超出 16 位");
        return writeFrame(DIS_TARGET, 0x03, CTL_BOOL_INDEX, new byte[] {
                (byte) rawValue, (byte) (rawValue >>> 8)
        });
    }

    public static byte[] writeGear(int mode, byte[] gearBlock) {
        if (gearBlock == null || gearBlock.length != GEAR_LENGTH) {
            throw new IllegalArgumentException("档位参数块必须为 32 字节");
        }
        return writeFrame(MCU_TARGET, 0x02, gearIndex(mode), gearBlock);
    }

    public static byte[] writeLightEffectNitro(boolean on) {
        return writeFrame(FL_APL_TARGET, 0x06, FL_APL_STATUS_INDEX,
                on ? LIGHT_EFFECT_NITRO_ON : LIGHT_EFFECT_NITRO_OFF);
    }

    private static int gearIndex(int mode) {
        if (mode == 1) return GEAR1_INDEX;
        if (mode == 2) return GEAR2_INDEX;
        throw new IllegalArgumentException("mode 必须是 1 或 2");
    }

    
    public static Integer parseCtlBool(byte[] frame) {
        return parseDisWord(frame, CTL_BOOL_INDEX);
    }

    
    public static Integer parseFunAppBool(byte[] frame) {
        return parseDisWord(frame, FUN_APP_BOOL_INDEX);
    }

    private static Integer parseDisWord(byte[] frame, int index) {
        if (frame == null || frame.length < 8 || frame.length > 9) return null;
        if ((frame[2] & 255) != frame.length - 7) return null;
        if ((frame[3] & 255) != DIS_RESPONSE_ID || (frame[4] & 255) != 0x3E
                || (frame[5] & 255) != 4 || (frame[6] & 255) != index) return null;
        int value = frame[7] & 255;
        if (frame.length == 9) value |= (frame[8] & 255) << 8;
        return value;
    }

    
    public static byte[] parseGearBlock(byte[] frame, int mode) {
        if (frame == null || frame.length != 7 + GEAR_LENGTH) return null;
        if ((frame[2] & 255) != GEAR_LENGTH) return null;
        int index = gearIndex(mode);
        if ((frame[3] & 255) != MCU_RESPONSE_ID || (frame[4] & 255) != 0x3E
                || (frame[5] & 255) != 4 || (frame[6] & 255) != index) return null;
        byte[] block = new byte[GEAR_LENGTH];
        System.arraycopy(frame, 7, block, 0, GEAR_LENGTH);
        return block;
    }

    
    public static Boolean parseLightEffectNitro(byte[] frame) {
        if (frame == null || frame.length < 9) return null;
        if ((frame[2] & 255) != frame.length - 7) return null;
        if ((frame[3] & 255) != FL_APL_RESPONSE_ID || (frame[4] & 255) != 0x3E
                || (frame[5] & 255) != 4 || (frame[6] & 255) != FL_APL_STATUS_INDEX) return null;
        return ((frame[7] & 255) & LIGHT_EFFECT_NITRO_MASK) != 0;
    }

    
    public static Integer parseFlAplVersion(byte[] frame) {
        if (frame == null || frame.length != 9) return null;
        if ((frame[2] & 255) != 2
                || (frame[3] & 255) != FL_APL_RESPONSE_ID
                || (frame[4] & 255) != 0x3E
                || (frame[5] & 255) != 4
                || (frame[6] & 255) != FL_APL_VERSION_INDEX) return null;
        return (frame[7] & 255) | ((frame[8] & 255) << 8);
    }

    public static boolean isNitrogenModeOn(int ctlWord) {
        return (ctlWord & NITROGEN_MODE_MASK) != 0;
    }

    public static int setNitrogenMode(int ctlWord, boolean on) {
        if (on) return ctlWord | NITROGEN_MODE_MASK;
        return ctlWord & (~NITROGEN_MODE_MASK & 0xFFFF);
    }

    public static boolean isGearNitroOn(byte[] block) {
        if (block == null || block.length != GEAR_LENGTH) return false;
        return ((block[GEAR_NITRO_OFFSET] & 255)
                | ((block[GEAR_NITRO_OFFSET + 1] & 255) << 8)) != 0;
    }

    
    public static byte[] withGearNitro(byte[] block, boolean on) {
        if (block == null || block.length != GEAR_LENGTH) {
            throw new IllegalArgumentException("档位参数块必须为 32 字节");
        }
        byte[] out = block.clone();
        int value = on ? GEAR_NITRO_VALUE : 0;
        out[GEAR_NITRO_OFFSET] = (byte) (value & 255);
        out[GEAR_NITRO_OFFSET + 1] = (byte) ((value >>> 8) & 255);
        return out;
    }
}
