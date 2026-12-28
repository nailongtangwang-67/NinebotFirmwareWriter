package com.nailongtangwang.firmwarewriter.ble;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayDeque;
import java.util.UUID;


@SuppressLint("MissingPermission")
@SuppressWarnings("deprecation")
public final class GattTransport extends BluetoothGattCallback implements Transport {
    private final Context context;
    private final BluetoothDevice device;
    private final Handler main = new Handler(Looper.getMainLooper());
    private BluetoothGatt gatt;
    private Listener listener;
    private BluetoothGattCharacteristic tx;
    private final ArrayDeque<byte[]> queue = new ArrayDeque<>();
    private boolean closed;

    public GattTransport(Context context, BluetoothDevice device) {
        this.context = context.getApplicationContext();
        this.device = device;
    }

    private static UUID uart(int n) {
        return UUID.fromString("6e40000" + n + "-b5a3-f393-e0a9-e50e24dcca9e");
    }

    @Override
    public void connect(Listener listener) {
        this.listener = listener;
        closed = false;
        BleLog.add("GATT_CONNECT_REQUEST", "address=" + deviceAddress() + "; transport=LE");
        gatt = device.connectGatt(context, false, this, BluetoothDevice.TRANSPORT_LE);
        if (gatt == null) {
            closed = true;
            BleLog.add("GATT_ERROR", "connectGatt returned null");
            listener.failed("无法连接车辆，请确认蓝牙已开启");
        }
    }

    @Override
    public void close() {
        closed = true;
        BluetoothGatt old = gatt;
        gatt = null;
        queue.clear();
        if (old != null) BleLog.add("GATT_CLOSE", "address=" + deviceAddress());
        try {
            if (old != null) {
                old.disconnect();
                old.close();
            }
        } catch (Exception ignored) {
        }
    }

    private interface GattAction {
        void run() throws Exception;
    }

    private void event(BluetoothGatt g, GattAction action) {
        main.post(() -> {
            if (closed || gatt != g) return;
            try {
                action.run();
            } catch (Exception e) {
                String message = e.getMessage() == null ? "蓝牙通信失败" : e.getMessage();
                BleLog.add("GATT_ERROR", message);
                if (listener != null) listener.failed(message);
            }
        });
    }

    private String deviceAddress() {
        try {
            return device.getAddress() == null ? "?" : device.getAddress();
        } catch (Exception e) {
            return "?";
        }
    }

    @Override
    public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
        event(g, () -> {
            BleLog.add("GATT_STATE", "status=" + status + "; newState=" + newState);
            if (status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) {
                throw new IllegalStateException("连接已断开 (" + status + ")");
            }
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                if (!g.requestMtu(512)) throw new IllegalStateException("协商数据长度失败");
            }
        });
    }

    @Override
    public void onMtuChanged(BluetoothGatt g, int mtu, int status) {
        event(g, () -> {
            BleLog.add("GATT_MTU", "mtu=" + mtu + "; status=" + status);
            if (status != BluetoothGatt.GATT_SUCCESS || mtu < 48) {
                throw new IllegalStateException("蓝牙数据长度或服务不兼容");
            }
            if (!g.discoverServices()) throw new IllegalStateException("无法发现车辆服务");
        });
    }

    @Override
    public void onServicesDiscovered(BluetoothGatt g, int status) {
        event(g, () -> {
            BleLog.add("GATT_SERVICES", "count=" + g.getServices().size() + "; status=" + status);
            for (BluetoothGattService service : g.getServices()) {
                BleLog.add("GATT_SERVICE", "uuid=" + service.getUuid() + "; type=" + service.getType());
                for (BluetoothGattCharacteristic c : service.getCharacteristics()) {
                    BleLog.add("GATT_CHARACTERISTIC", "service=" + service.getUuid()
                            + "; uuid=" + c.getUuid()
                            + "; properties=" + propertyNames(c.getProperties())
                            + "; permissions=" + Integer.toHexString(c.getPermissions()));
                    for (BluetoothGattDescriptor d : c.getDescriptors()) {
                        BleLog.add("GATT_DESCRIPTOR", "char=" + c.getUuid()
                                + "; uuid=" + d.getUuid()
                                + "; permissions=" + Integer.toHexString(d.getPermissions()));
                    }
                }
            }
            if (status != BluetoothGatt.GATT_SUCCESS) throw new IllegalStateException("未找到车辆服务");
            android.bluetooth.BluetoothGattService service = g.getService(uart(1));
            if (service == null) throw new IllegalStateException("未找到车辆服务");
            tx = service.getCharacteristic(uart(2));
            BluetoothGattCharacteristic rx = service.getCharacteristic(uart(3));
            if (tx == null) throw new IllegalStateException("缺少发送通道");
            if (rx == null) throw new IllegalStateException("缺少通知通道");
            BluetoothGattDescriptor cccd = rx.getDescriptor(
                    UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"));
            if (cccd == null) throw new IllegalStateException("缺少通知描述符");
            if (!g.setCharacteristicNotification(rx, true)) throw new IllegalStateException("无法开启车辆通知");
            BleLog.add("GATT_CCCD_REQUEST", "char=" + rx.getUuid() + "; value="
                    + BleLog.hex(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE));
            boolean ok;
            if (Build.VERSION.SDK_INT >= 33) {
                ok = g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                        == BluetoothStatusCodes.SUCCESS;
            } else {
                cccd.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                ok = g.writeDescriptor(cccd);
            }
            if (!ok) throw new IllegalStateException("订阅通知失败");
        });
    }

    @Override
    public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor descriptor, int status) {
        event(g, () -> {
            BleLog.add("GATT_CCCD_RESULT", "status=" + status + "; uuid=" + descriptor.getUuid());
            if (status != BluetoothGatt.GATT_SUCCESS) throw new IllegalStateException("车辆通知不可用");
            if (listener != null) listener.connected();
        });
    }

    @Override
    public void send(byte[] packet) {
        if (closed || gatt == null) throw new IllegalStateException("连接已关闭，请重新连接");
        BleLog.add("TX", "char=" + (tx == null ? "?" : tx.getUuid().toString())
                + "; bytes=" + packet.length + "; hex=" + BleLog.hex(packet));
        queue.addLast(packet.clone());
        if (queue.size() == 1) writeNext();
    }

    private void writeNext() {
        BluetoothGatt g = gatt;
        if (closed || g == null) return;
        byte[] packet = queue.peekFirst();
        if (packet == null) return;
        int type = (tx.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
        boolean ok;
        if (Build.VERSION.SDK_INT >= 33) {
            ok = g.writeCharacteristic(tx, packet, type) == BluetoothStatusCodes.SUCCESS;
        } else {
            tx.setWriteType(type);
            tx.setValue(packet);
            ok = g.writeCharacteristic(tx);
        }
        if (!ok) throw new IllegalStateException("发送失败，请重新连接");
    }

    @Override
    public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
        event(g, () -> {
            BleLog.add("TX_RESULT", "char=" + c.getUuid() + "; status=" + status);
            if (status != BluetoothGatt.GATT_SUCCESS) throw new IllegalStateException("蓝牙发送失败 (" + status + ")");
            queue.removeFirst();
            if (queue.isEmpty()) {
                if (listener != null) listener.sent();
            } else {
                writeNext();
            }
        });
    }

    
    @Override
    public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
        if (value == null) return;
        event(g, () -> {
            BleLog.add("RX", "char=" + c.getUuid() + "; bytes=" + value.length
                    + "; hex=" + BleLog.hex(value));
            if (c.getUuid().equals(uart(3)) && listener != null) listener.received(value.clone());
        });
    }

    
    @Override
    public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
        byte[] value = c.getValue();
        if (value != null) onCharacteristicChanged(g, c, value.clone());
    }

    private static String propertyNames(int p) {
        StringBuilder sb = new StringBuilder("[");
        if ((p & BluetoothGattCharacteristic.PROPERTY_READ) != 0) sb.append("READ,");
        if ((p & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) sb.append("WRITE,");
        if ((p & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) sb.append("WRITE_NO_RESPONSE,");
        if ((p & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) sb.append("NOTIFY,");
        if ((p & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) sb.append("INDICATE,");
        if ((p & BluetoothGattCharacteristic.PROPERTY_BROADCAST) != 0) sb.append("BROADCAST,");
        if (sb.length() > 1) sb.setCharAt(sb.length() - 1, ']');
        else sb.append(']');
        return sb.toString();
    }
}
