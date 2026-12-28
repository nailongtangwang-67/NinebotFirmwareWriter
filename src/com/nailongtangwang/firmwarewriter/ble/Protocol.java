package com.nailongtangwang.firmwarewriter.ble;

import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;





public final class Protocol {
    public final byte[] identity;
    private static final byte[] FIXED = hex("97CFB802844143DE56002B3B34780A5D");
    private final Cipher aes;
    private byte[] challenge = new byte[16];
    private int next = 2;
    private int lastReceived = -1;

    public Protocol(String name) {
        byte[] n = name.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        identity = Arrays.copyOf(n, 16);
        try {
            aes = Cipher.getInstance("AES/ECB/NoPadding");
        } catch (Exception e) {
            throw new IllegalStateException("AES unavailable", e);
        }
    }

    public static byte[] hex(String value) {
        byte[] out = new byte[value.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static int u(byte b) {
        return b & 255;
    }

    private void key(byte[] a, byte[] b) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-1");
            sha.update(Arrays.copyOf(a, 16));
            sha.update(b);
            byte[] digest = sha.digest();
            aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(Arrays.copyOf(digest, 16), "AES"));
        } catch (Exception e) {
            throw new IllegalStateException("Key derivation failed", e);
        }
    }

    private byte[] initial(byte[] body) {
        try {
            key(identity, FIXED);
            byte[] mask = aes.doFinal(FIXED);
            byte[] out = new byte[body.length];
            for (int i = 0; i < body.length; i++) out[i] = (byte) (body[i] ^ mask[i % 16]);
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("Initial transform failed", e);
        }
    }

    public byte[] hello() {
        byte[] body = hex("3E045B00");
        int sum = 0;
        for (byte b : body) sum += u(b);
        int inv = ~sum;
        ByteArrayOutputStream out = new ByteArrayOutputStream(13);
        out.write(0x5A);
        out.write(0xA5);
        out.write(0);
        byte[] encrypted = initial(body);
        out.write(encrypted, 0, encrypted.length);
        out.write(0);
        out.write(0);
        out.write(inv);
        out.write((inv >>> 8) & 255);
        out.write(0);
        out.write(0);
        return out.toByteArray();
    }

    public byte[] identify(byte[] packet) {
        if (packet.length < 43) throw new IllegalArgumentException("短握手帧");
        byte[] body = initial(Arrays.copyOfRange(packet, 3, packet.length - 6));
        if (body.length < 34 || body[0] != 0x04 || body[1] != 0x3E || body[2] != 0x5B) {
            throw new IllegalStateException("握手响应无效");
        }
        challenge = Arrays.copyOfRange(body, 4, 20);
        return Arrays.copyOfRange(body, 20, 34);
    }

    public void session(byte[] password) {
        key(password, challenge);
    }

    private byte[] block(int flag, int counter, int suffix) {
        byte[] b = new byte[16];
        b[0] = (byte) flag;
        b[3] = (byte) (counter >>> 8);
        b[4] = (byte) counter;
        System.arraycopy(challenge, 0, b, 5, 8);
        b[13] = 0;
        b[14] = (byte) (suffix >>> 8);
        b[15] = (byte) suffix;
        return b;
    }

    private byte[] transform(byte[] frame, int counter) throws Exception {
        byte[] result = frame.clone();
        for (int start = 3; start < frame.length; start += 16) {
            byte[] mask = aes.doFinal(block(1, counter, 1 + (start - 3) / 16));
            int n = Math.min(16, frame.length - start);
            for (int i = 0; i < n; i++) result[start + i] = (byte) (frame[start + i] ^ mask[i]);
        }
        return result;
    }

    private byte[] tag(byte[] frame, int counter) throws Exception {
        byte[] state = aes.doFinal(block(89, counter, frame.length - 3));
        state = absorb(state, frame, 0, 3);
        for (int start = 3; start < frame.length; start += 16) {
            state = absorb(state, frame, start, Math.min(16, frame.length - start));
        }
        byte[] mask = aes.doFinal(block(1, counter, 0));
        byte[] out = new byte[4];
        for (int i = 0; i < 4; i++) out[i] = (byte) (state[i] ^ mask[i]);
        return out;
    }

    private byte[] absorb(byte[] state, byte[] frame, int start, int count) throws Exception {
        for (int i = 0; i < count; i++) state[i] = (byte) (state[i] ^ frame[start + i]);
        return aes.doFinal(state);
    }

    public byte[] seal(byte[] frame) {
        if (next > 65535) throw new IllegalStateException("会话计数器耗尽");
        int counter = next++;
        try {
            byte[] transformed = transform(frame, counter);
            byte[] tag = tag(frame, counter);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(transformed, 0, transformed.length);
            out.write(tag, 0, 4);
            out.write((counter >>> 8) & 255);
            out.write(counter & 255);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("封包失败", e);
        }
    }

    public byte[] open(byte[] packet) {
        int end = packet.length - 6;
        if (end < 7 || u(packet[2]) != end - 7) return null;
        int counter = u(packet[end + 4]) * 256 + u(packet[packet.length - 1]);
        if (counter <= lastReceived) return null;
        try {
            byte[] plain = transform(Arrays.copyOf(packet, end), counter);
            byte[] expected = tag(plain, counter);
            byte[] actual = Arrays.copyOfRange(packet, end, end + 4);
            if (!MessageDigest.isEqual(expected, actual)) return null;
            lastReceived = counter;
            next = Math.max(next, counter + 1);
            return plain;
        } catch (Exception e) {
            return null;
        }
    }
}
