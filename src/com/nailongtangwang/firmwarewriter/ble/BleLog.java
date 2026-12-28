package com.nailongtangwang.firmwarewriter.ble;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.os.ParcelUuid;
import android.os.SystemClock;
import android.util.Log;
import android.util.SparseArray;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.crypto.SecretKey;








public final class BleLog {
    private static final String TAG = "AmpereBleLog";
    private static final int MAX_EVENTS = 4000;
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();
    private static final List<Entry> EVENTS = new ArrayList<>();
    private static final long START_REALTIME = nowRealtime();
    private static int nextSeq = 1;
    private static int dropped = 0;
    private static File file;
    private static SecretKey logKey;
    private static int corruptLines = 0;
    private static boolean loaded = false;

    private BleLog() {}

    public static final class Entry {
        public int seq;
        public long elapsedMs;
        public String time;
        public String type;
        public String message;

        public String toDisplayLine() {
            return String.format(Locale.US, "#%05d  +%7d ms  %-17s  %s",
                    seq, elapsedMs, type, message);
        }
    }

    public static synchronized void init(Context context) {
        if (loaded) return;
        loaded = true;
        file = new File(context.getApplicationContext().getFilesDir(), "ble_log_v1.tsv");
        try {
            logKey = BleLogCipher.deriveKey(context.getPackageName());
        } catch (Exception e) {
            safeLog("log key derivation failed: " + e.getMessage());
        }
        if (!file.isFile()) return;
        boolean legacyPlaintext = false;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                Entry parsed = null;
                if (logKey != null) {
                    try {
                        parsed = parseDiskLine(BleLogCipher.decryptLine(logKey, line));
                    } catch (Exception ignored) {
                    }
                }
                if (parsed == null) {
                    Entry plain = parseDiskLine(line);
                    if (plain != null) {
                        parsed = plain;
                        legacyPlaintext = true;
                    }
                }
                if (parsed == null) {
                    corruptLines++;
                    continue;
                }
                EVENTS.add(parsed);
                if (parsed.seq >= nextSeq) nextSeq = parsed.seq + 1;
            }
            while (EVENTS.size() > MAX_EVENTS) {
                EVENTS.remove(0);
            }
            if (legacyPlaintext && logKey != null) rewriteEncrypted();
        } catch (Exception e) {
            Log.w(TAG, "load failed: " + e.getMessage());
        }
    }

    private static Entry parseDiskLine(String line) {
        if (line == null) return null;
        String[] p = line.split("\t", -1);
        if (p.length != 5) return null;
        try {
            Entry e = new Entry();
            e.seq = Integer.parseInt(p[0]);
            e.elapsedMs = Long.parseLong(p[1]);
            e.time = p[2];
            e.type = p[3];
            e.message = p[4];
            return e;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String diskLine(Entry e) {
        return e.seq + "\t" + e.elapsedMs + "\t" + e.time + "\t"
                + clean(e.type) + "\t" + clean(e.message) + "\n";
    }

    private static void rewriteEncrypted() {
        if (file == null || logKey == null) return;
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp, false)) {
            for (Entry e : EVENTS) {
                String token = BleLogCipher.encryptLine(logKey, diskLine(e));
                out.write(token.getBytes(StandardCharsets.UTF_8));
                out.write('\n');
            }
        } catch (Exception e) {
            safeLog("log re-encryption failed: " + e.getMessage());
            
            tmp.delete();
            return;
        }
        if (file.exists() && !file.delete()) {
            
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(file)) {
            safeLog("log re-encryption rename failed");
        }
    }

    public static synchronized void add(String type, String message) {
        Entry e = new Entry();
        e.seq = nextSeq++;
        e.elapsedMs = nowRealtime() - START_REALTIME;
        e.time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
        e.type = type == null ? "LOG" : type;
        e.message = message == null ? "" : message;
        EVENTS.add(e);
        if (EVENTS.size() > MAX_EVENTS) {
            EVENTS.remove(0);
            dropped++;
        }
        safeLog(e.type + ": " + e.message);
        appendToFile(e);
    }

    private static long nowRealtime() {
        try {
            return SystemClock.elapsedRealtime();
        } catch (Throwable ignored) {
            
            return System.nanoTime() / 1_000_000L;
        }
    }

    private static void safeLog(String message) {
        try {
            Log.i(TAG, message);
        } catch (Throwable ignored) {
            
        }
    }

    private static void appendToFile(Entry e) {
        if (file == null || logKey == null) return;
        try (FileOutputStream out = new FileOutputStream(file, true)) {
            String token = BleLogCipher.encryptLine(logKey, diskLine(e));
            out.write(token.getBytes(StandardCharsets.UTF_8));
            out.write('\n');
        } catch (Exception ignored) {
        }
    }

    private static String clean(String value) {
        return value.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
    }

    public static synchronized List<Entry> snapshot() {
        return new ArrayList<>(EVENTS);
    }

    public static synchronized int droppedCount() {
        return dropped;
    }

    public static synchronized int corruptCount() {
        return corruptLines;
    }

    public static synchronized void clear() {
        EVENTS.clear();
        nextSeq = 1;
        dropped = 0;
        corruptLines = 0;
        if (file != null) {
            
            file.delete();
        }
    }

    public static String hex(byte[] data) {
        if (data == null) return "";
        StringBuilder sb = new StringBuilder(data.length * 2);
        for (byte b : data) {
            sb.append(HEX[(b >>> 4) & 0x0F]);
            sb.append(HEX[b & 0x0F]);
        }
        return sb.toString();
    }

    public static String describeScan(ScanResult result) {
        if (result == null) return "null ScanResult";
        BluetoothDevice device = result.getDevice();
        String address = "?";
        String systemName = "";
        if (device != null) {
            try {
                address = device.getAddress();
            } catch (SecurityException ignored) {
            }
            try {
                systemName = device.getName() == null ? "" : device.getName();
            } catch (SecurityException ignored) {
            }
        }
        ScanRecord record = result.getScanRecord();
        String scanName = record != null && record.getDeviceName() != null
                ? record.getDeviceName() : "";
        StringBuilder sb = new StringBuilder();
        sb.append("scanName=").append(scanName)
                .append("; systemName=").append(systemName)
                .append("; address=").append(address)
                .append("; rssi=").append(result.getRssi());
        if (record != null) {
            List<ParcelUuid> uuids = record.getServiceUuids();
            if (uuids != null) {
                StringBuilder u = new StringBuilder();
                for (ParcelUuid p : uuids) {
                    if (u.length() > 0) u.append(',');
                    u.append(p.toString());
                }
                sb.append("; serviceUuids=").append(u);
            }
            SparseArray<byte[]> manufacturer = record.getManufacturerSpecificData();
            if (manufacturer != null) {
                StringBuilder m = new StringBuilder();
                for (int i = 0; i < manufacturer.size(); i++) {
                    if (m.length() > 0) m.append(';');
                    m.append("0x").append(Integer.toHexString(manufacturer.keyAt(i)))
                            .append(':').append(hex(manufacturer.valueAt(i)));
                }
                sb.append("; manufacturer=").append(m);
            }
            Map<ParcelUuid, byte[]> serviceData = record.getServiceData();
            if (serviceData != null) {
                StringBuilder d = new StringBuilder();
                for (Map.Entry<ParcelUuid, byte[]> entry : serviceData.entrySet()) {
                    if (d.length() > 0) d.append(';');
                    d.append(entry.getKey()).append(':').append(hex(entry.getValue()));
                }
                sb.append("; serviceData=").append(d);
            }
            sb.append("; txPower=").append(record.getTxPowerLevel())
                    .append("; advFlags=").append(record.getAdvertiseFlags());
        }
        return sb.toString();
    }
}
