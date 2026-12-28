package com.nailongtangwang.firmwarewriter.ble;

import java.util.List;
import javax.crypto.SecretKey;

public final class BleLogJvmTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        BleLog.clear();
        BleLog.add("TX", "hex=5AA5");
        List<BleLog.Entry> entries = BleLog.snapshot();
        check(entries.size() == 1, "one entry");
        check("TX".equals(entries.get(0).type), "type");
        check("hex=5AA5".equals(entries.get(0).message), "message");
        check("5AA5".equals(BleLog.hex(new byte[]{0x5A, (byte) 0xA5})), "hex");
        BleLog.add("RX", "payload");
        check(BleLog.snapshot().size() == 2, "append");
        for (int i = 0; i < 4005; i++) BleLog.add("SCAN_HIT", "row " + i);
        check(BleLog.snapshot().size() <= 4000, "bounded log");
        check(BleLog.droppedCount() > 0, "dropped counter");
        BleLog.clear();
        check(BleLog.snapshot().isEmpty(), "clear");

        try {
            SecretKey key = BleLogCipher.deriveKey("com.nailongtangwang.firmwarewriter");
            String token = BleLogCipher.encryptLine(key, "seq\tTX\thello world\n");
            check(!token.contains("hello world"), "plaintext hidden from ciphertext");
            check("seq\tTX\thello world\n".equals(BleLogCipher.decryptLine(key, token)),
                    "AES-GCM round trip");
            SecretKey wrongKey = BleLogCipher.deriveKey("com.example.wrong");
            boolean wrongRejected = false;
            try {
                BleLogCipher.decryptLine(wrongKey, token);
            } catch (Exception expected) {
                wrongRejected = true;
            }
            check(wrongRejected, "wrong key rejected");
            char[] chars = token.toCharArray();
            int at = chars.length / 2;
            chars[at] = chars[at] == 'A' ? 'B' : 'A';
            boolean tamperRejected = false;
            try {
                BleLogCipher.decryptLine(key, new String(chars));
            } catch (Exception expected) {
                tamperRejected = true;
            }
            check(tamperRejected, "AES-GCM rejects modified ciphertext");
        } catch (Exception e) {
            throw new AssertionError("AES-GCM test failed: " + e, e);
        }
        System.out.println("BLE LOG JVM TESTS PASSED (append, hex, bounded ring, clear, AES-256-GCM tamper)");
    }
}
