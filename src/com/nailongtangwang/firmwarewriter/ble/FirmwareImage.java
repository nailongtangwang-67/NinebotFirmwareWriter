package com.nailongtangwang.firmwarewriter.ble;

import java.security.MessageDigest;
import java.util.Locale;









public final class FirmwareImage {
    private FirmwareImage() {}

    public static int checkCode(byte[] data) {
        long sum = 0;
        for (byte b : data) sum += b & 255;
        long value = (~sum) * 17L;
        if (value < 0) value = -value;
        return (int) (value % 100000000L);
    }

    public static int crc(byte[] data) {
        int sum = 0;
        for (byte b : data) sum += b & 255;
        return ~sum;
    }

    public static String crcHex(int crc) {
        return String.format(Locale.US, "%08X", crc);
    }

    public static String sha256Hex(byte[] data) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder out = new StringBuilder(digest.length * 2);
            for (byte b : digest) out.append(String.format(Locale.US, "%02X", b & 255));
            return out.toString();
        } catch (Exception e) {
            return "(SHA-256 不可用)";
        }
    }
}
