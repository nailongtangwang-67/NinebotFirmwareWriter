package com.nailongtangwang.firmwarewriter.ble;

import com.nailongtangwang.firmwarewriter.security.IntegrityGuard;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;









final class BleLogCipher {
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private BleLogCipher() {
    }

    static SecretKey deriveKey(String packageName) throws Exception {
        String material = "AmpereWriter-BLELog-AES256GCM-v2|"
                + IntegrityGuard.EXPECTED_SIGNER_SHA256 + "|" + packageName;
        byte[] key = MessageDigest.getInstance("SHA-256")
                .digest(material.getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(key, "AES");
    }

    static String encryptLine(SecretKey key, String plaintext) throws Exception {
        byte[] iv = new byte[IV_BYTES];
        RANDOM.nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
        byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        byte[] combined = new byte[iv.length + encrypted.length];
        System.arraycopy(iv, 0, combined, 0, iv.length);
        System.arraycopy(encrypted, 0, combined, iv.length, encrypted.length);
        return Base64.getEncoder().encodeToString(combined);
    }

    static String decryptLine(SecretKey key, String token) throws Exception {
        byte[] combined = Base64.getDecoder().decode(token);
        if (combined.length <= IV_BYTES) throw new IllegalArgumentException("short encrypted log line");
        byte[] iv = new byte[IV_BYTES];
        byte[] encrypted = new byte[combined.length - IV_BYTES];
        System.arraycopy(combined, 0, iv, 0, IV_BYTES);
        System.arraycopy(combined, IV_BYTES, encrypted, 0, encrypted.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
        return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
    }
}
