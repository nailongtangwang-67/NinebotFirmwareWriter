package com.nailongtangwang.firmwarewriter.data;





public final class KeyVault {
    private static String keyHex;

    private KeyVault() {}

    public static boolean isValidHex(String value) {
        return value != null && value.matches("(?i)([0-9a-f]{32}){1,2}");
    }

    public static boolean set(String value) {
        if (!isValidHex(value)) return false;
        keyHex = value.toLowerCase();
        return true;
    }

    public static String getHex() {
        return keyHex;
    }

    public static boolean has() {
        return keyHex != null;
    }

    public static void clear() {
        keyHex = null;
    }

    public static byte[] getBytes() {
        return keyHex == null ? null : hexToBytes(keyHex);
    }

    public static byte[] hexToBytes(String value) {
        int n = value.length();
        byte[] out = new byte[n / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}
