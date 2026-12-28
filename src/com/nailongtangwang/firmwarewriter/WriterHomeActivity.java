package com.nailongtangwang.firmwarewriter;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.nailongtangwang.firmwarewriter.ble.BleLog;
import com.nailongtangwang.firmwarewriter.ble.GattTransport;
import com.nailongtangwang.firmwarewriter.ble.MainTimer;
import com.nailongtangwang.firmwarewriter.ble.SessionHolder;
import com.nailongtangwang.firmwarewriter.ble.VehicleSession;
import com.nailongtangwang.firmwarewriter.data.AppMeta;
import com.nailongtangwang.firmwarewriter.data.KeyVault;
import com.nailongtangwang.firmwarewriter.security.IntegrityGuard;
import com.nailongtangwang.firmwarewriter.ui.Ui;

import java.util.LinkedHashMap;
import java.util.Map;





public final class WriterHomeActivity extends Activity implements VehicleSession.Callback {
    private static final int REQUEST_BLE_PERMISSIONS = 7201;
    private static final int SCAN_MILLIS = 12000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, BluetoothDevice> seenDevices = new LinkedHashMap<>();
    private final Runnable scanTimeout = () -> stopScan(true);

    private BluetoothAdapter adapter;
    private BluetoothLeScanner leScanner;
    private boolean scanning;
    private boolean destroyed;
    private boolean pendingScanAfterPermission;
    private VehicleSession session;
    private BluetoothDevice lastDevice;
    private String lastName;

    private TextView tvStatus;
    private TextView tvConnectionBadge;
    private TextView tvDeviceHeader;
    private TextView btnScan;
    private TextView btnReconnect;
    private TextView btnDisconnect;
    private TextView btnOpenWriter;
    private LinearLayout deviceList;
    private TextView tvDeviceHint;

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override public void onScanResult(int callbackType, ScanResult result) {
            handler.post(() -> {
                if (!scanning || destroyed) return;
                try {
                    BluetoothDevice device = result.getDevice();
                    if (device == null) return;
                    String name = result.getScanRecord() == null ? null
                            : result.getScanRecord().getDeviceName();
                    if (name == null) name = device.getName();
                    String address = device.getAddress();
                    if (address == null || name == null || name.length() != 14) return;
                    if (seenDevices.containsKey(address)) return;
                    seenDevices.put(address, device);
                    showDeviceRow(device, name);
                    tvDeviceHeader.setText("发现 " + seenDevices.size() + " 个 Ninebot 车辆");
                } catch (SecurityException e) {
                    stopScan(false);
                    tvStatus.setText("请重新授予蓝牙权限");
                }
            });
        }

        @Override public void onScanFailed(int errorCode) {
            handler.post(() -> {
                if (!scanning || destroyed) return;
                stopScan(false);
                tvStatus.setText("蓝牙扫描失败 (" + errorCode + ")，请稍后重试");
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!IntegrityGuard.isTrustedRun(this)) {
            integrityFailure();
            return;
        }
        Ui.styleActivityWindow(this);
        BleLog.init(this);
        BleLog.add("APP_START", "version=" + AppMeta.VERSION_NAME + "; androidSdk=" + Build.VERSION.SDK_INT);
        buildUi();
        BluetoothManager manager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = manager == null ? null : manager.getAdapter();
        render();
    }

    private void integrityFailure() {
        LinearLayout root = Ui.screen(this);
        root.addView(Ui.header(this, "完整性校验失败", "INTEGRITY CHECK FAILED", 24f));
        root.addView(Ui.text(this,
                "APK 签名、包名或运行环境未通过完整性校验，可能是被重新打包或修改。"
                        + "请从可信来源重新安装正式签名的九号固件写入器。",
                13f, Ui.SOFT_TEXT, true), Ui.withTop(Ui.matchWrap(), this, 20));
        setContentView(root);
    }

    private void buildUi() {
        LinearLayout content = Ui.screen(this);

        LinearLayout brand = Ui.row(this);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_writer_logo);
        brand.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 66), Ui.dp(this, 66)));
        LinearLayout names = Ui.column(this);
        names.addView(Ui.text(this, "九号固件写入器", 25f, Ui.TEXT, true));
        TextView sub = Ui.text(this, "NINBOT FIRMWARE WRITER  /  DEVELOPER", 9f, Ui.ACCENT, true);
        sub.setLetterSpacing(0.12f);
        names.addView(sub, Ui.withTop(Ui.wrapWrap(), this, 5));
        names.addView(Ui.text(this, "v" + AppMeta.VERSION_NAME + "  ·  BLE IAP", 10f, Ui.DIM, true),
                Ui.withTop(Ui.wrapWrap(), this, 4));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nlp.leftMargin = Ui.dp(this, 12);
        brand.addView(names, nlp);
        content.addView(brand, Ui.withTop(Ui.matchWrap(), this, 10));

        LinearLayout hero = Ui.card(this);
        TextView brandLine = Ui.text(this, "为新固件而生", 15.5f, Ui.TEXT, true);
        hero.addView(brandLine);
        TextView desc = Ui.text(this,
                "扫描并认证车辆后，进入固件中心：MCU / DIS / TFT / ECU 自定义写入，"
                        + "以及 NinebotDebug 15 车型原厂回退。仅供开发者测试。",
                11.5f, Ui.SOFT_TEXT);
        desc.setLineSpacing(Ui.dp(this, 2), 1.08f);
        hero.addView(desc, Ui.withTop(Ui.matchWrap(), this, 7));
        content.addView(hero, Ui.withTop(Ui.matchWrap(), this, 18));

        LinearLayout conn = Ui.card(this);
        LinearLayout titleRow = Ui.row(this);
        titleRow.addView(Ui.text(this, "连接车辆", 15.5f, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tvConnectionBadge = Ui.badge(this, "未连接", Ui.MUTED);
        titleRow.addView(tvConnectionBadge);
        conn.addView(titleRow);
        conn.addView(Ui.divider(this, 12, 11));
        tvStatus = Ui.text(this, "点“扫描车辆”，选择 14 位序列号的 Ninebot 设备。", 12f, Ui.SOFT_TEXT);
        tvStatus.setLineSpacing(Ui.dp(this, 2), 1.06f);
        conn.addView(tvStatus);

        LinearLayout scanRow = Ui.row(this);
        btnScan = Ui.button(this, "扫描车辆", Ui.PRIMARY);
        scanRow.addView(btnScan, Ui.weightWrap(1f));
        btnReconnect = Ui.button(this, "重新连接", Ui.SECONDARY);
        LinearLayout.LayoutParams rlp = Ui.weightWrap(1f);
        rlp.leftMargin = Ui.dp(this, 8);
        scanRow.addView(btnReconnect, rlp);
        conn.addView(scanRow, Ui.withTop(Ui.matchWrap(), this, 12));
        btnDisconnect = Ui.button(this, "断开连接", Ui.QUIET);
        conn.addView(btnDisconnect, Ui.withTop(Ui.matchWrap(), this, 8));
        content.addView(conn, Ui.withTop(Ui.matchWrap(), this, 12));

        LinearLayout list = Ui.card(this);
        tvDeviceHeader = Ui.text(this, "附近车辆", 14f, Ui.TEXT, true);
        list.addView(tvDeviceHeader);
        list.addView(Ui.divider(this, 10, 9));
        deviceList = Ui.column(this);
        tvDeviceHint = Ui.text(this, "尚未扫描。", 11f, Ui.DIM);
        deviceList.addView(tvDeviceHint);
        list.addView(deviceList);
        content.addView(list, Ui.withTop(Ui.matchWrap(), this, 12));

        btnOpenWriter = Ui.button(this, "打开固件中心  →", Ui.DANGER_BUTTON);
        content.addView(btnOpenWriter, Ui.withTop(Ui.matchWrap(), this, 14));
        content.addView(Ui.text(this,
                "新 UI · 新 Logo · 独立包。开发者测试版：固件写入有变砖风险；每次写入两次确认。"
                        + "ECU 0x09 协议由官方配置推导，未实车验证；深砖若不再广播 BLE 无法回退。",
                10.5f, Ui.DIM), Ui.withTop(Ui.matchWrap(), this, 12));

        btnScan.setOnClickListener(v -> scanRequested());
        btnReconnect.setOnClickListener(v -> {
            if (session == null && lastDevice != null) connectTo(lastDevice, lastName);
        });
        btnDisconnect.setOnClickListener(v -> {
            if (session != null) session.close("已断开连接");
        });
        btnOpenWriter.setOnClickListener(v -> startActivity(new Intent(this, FirmwareWriterHubActivity.class)));
    }

    private void scanRequested() {
        if (session != null) return;
        if (!hasBlePermissions()) {
            pendingScanAfterPermission = true;
            requestBlePermissions();
            return;
        }
        startScan();
    }

    private boolean hasBlePermissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestBlePermissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            requestPermissions(new String[] {
                    Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT
            }, REQUEST_BLE_PERMISSIONS);
        } else {
            requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION}, REQUEST_BLE_PERMISSIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_BLE_PERMISSIONS) return;
        boolean allGranted = grantResults.length > 0;
        for (int r : grantResults) if (r != PackageManager.PERMISSION_GRANTED) allGranted = false;
        if (allGranted && pendingScanAfterPermission) {
            pendingScanAfterPermission = false;
            startScan();
        } else if (!allGranted) {
            pendingScanAfterPermission = false;
            tvStatus.setText("需要蓝牙权限（附近的设备 / 定位）才能扫描车辆。");
        }
    }

    private void startScan() {
        if (destroyed || session != null) return;
        if (adapter == null || !adapter.isEnabled()) {
            tvStatus.setText("此设备不支持蓝牙，或系统蓝牙未开启。");
            return;
        }
        if (Build.VERSION.SDK_INT < 31) {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            boolean enabled = lm != null && (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
                    || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER));
            if (!enabled) {
                tvStatus.setText("Android 11 及以下扫描需要开启系统定位。");
                return;
            }
        }
        try {
            leScanner = adapter.getBluetoothLeScanner();
        } catch (SecurityException e) {
            tvStatus.setText("请授予蓝牙权限后再试");
            return;
        }
        if (leScanner == null) {
            tvStatus.setText("蓝牙扫描不可用，请确认系统蓝牙已开启");
            return;
        }
        stopScan(false);
        seenDevices.clear();
        deviceList.removeAllViews();
        tvDeviceHint = Ui.text(this, "扫描中… 请靠近并唤醒车辆", 11f, Ui.DIM);
        deviceList.addView(tvDeviceHint);
        tvDeviceHeader.setText("扫描中 · 12 秒");
        scanning = true;
        tvStatus.setText("正在扫描车辆…");
        render();
        try {
            leScanner.startScan(null,
                    new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
                    scanCallback);
            handler.postDelayed(scanTimeout, SCAN_MILLIS);
        } catch (Exception e) {
            stopScan(false);
            tvStatus.setText("无法开始扫描：" + e.getMessage());
        }
    }

    private void stopScan(boolean updateText) {
        handler.removeCallbacks(scanTimeout);
        if (!scanning) return;
        scanning = false;
        try {
            if (leScanner != null) leScanner.stopScan(scanCallback);
        } catch (Exception ignored) {
        }
        leScanner = null;
        if (!destroyed) {
            if (updateText) {
                tvStatus.setText(seenDevices.isEmpty()
                        ? "未发现车辆。请唤醒车辆并靠近后重试。"
                        : "发现 " + seenDevices.size() + " 个车辆 · 点击序列号连接");
            }
            render();
        }
    }

    private void showDeviceRow(BluetoothDevice device, String name) {
        if (tvDeviceHint != null && deviceList.indexOfChild(tvDeviceHint) >= 0) {
            deviceList.removeView(tvDeviceHint);
        }
        LinearLayout row = Ui.tile(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = Ui.matchWrap();
        rowLp.topMargin = Ui.dp(this, 8);
        row.setClickable(true);
        row.setFocusable(true);
        LinearLayout labels = Ui.column(this);
        TextView sn = Ui.text(this, name, 14f, Ui.TEXT, true);
        sn.setTypeface(Typeface.MONOSPACE);
        labels.addView(sn);
        labels.addView(Ui.text(this, "BLE  ·  " + (device.getAddress() == null ? "" : device.getAddress()),
                9.5f, Ui.DIM), Ui.withTop(Ui.wrapWrap(), this, 5));
        row.addView(labels, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView connect = Ui.text(this, "连接 →", 12f, Ui.ACCENT, true);
        connect.setPadding(Ui.dp(this, 10), 0, 0, 0);
        row.addView(connect);
        row.setOnClickListener(v -> connectTo(device, name));
        deviceList.addView(row, rowLp);
    }

    private void connectTo(BluetoothDevice device, String name) {
        if (session != null || device == null || name == null) return;
        stopScan(false);
        lastDevice = device;
        lastName = name;
        seenDevices.clear();
        deviceList.removeAllViews();
        GattTransport transport = new GattTransport(this, device);
        VehicleSession created = new VehicleSession(name, KeyVault.getBytes(),
                transport, new MainTimer(), this);
        session = created;
        SessionHolder.set(created);
        render();
        created.connect();
    }

    private void render() {
        boolean ready = session != null && session.isReady();
        tvConnectionBadge.setText(ready ? "已认证" : (session == null ? "未连接" : "连接中"));
        tvConnectionBadge.setTextColor(ready ? Ui.LIME : (session == null ? Ui.MUTED : Ui.WARN));
        if (session != null) tvStatus.setText(session.getMessage());
        Ui.enableButton(btnScan, !scanning && session == null);
        Ui.enableButton(btnReconnect, !scanning && session == null && lastDevice != null);
        Ui.enableButton(btnDisconnect, session != null);
        Ui.enableButton(btnOpenWriter, true);
        if (session == null && !scanning && seenDevices.isEmpty()
                && tvStatus.getText().length() == 0) {
            tvStatus.setText("点“扫描车辆”，选择 14 位序列号的 Ninebot 设备。");
        }
    }

    @Override public void onSessionUpdate(VehicleSession updated) {
        if (destroyed || updated != session) return;
        runOnUiThread(() -> {
            if (!destroyed && updated == session) render();
        });
    }

    @Override public void onSessionClosed(String message) {
        if (destroyed) return;
        runOnUiThread(() -> {
            if (session != null) SessionHolder.clear(session);
            session = null;
            tvStatus.setText(message == null ? "连接已关闭" : message);
            render();
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (!IntegrityGuard.isTrustedRun(this)) {
            if (session != null) session.close("完整性校验失败");
            integrityFailure();
            return;
        }
        render();
    }

    @Override protected void onDestroy() {
        destroyed = true;
        handler.removeCallbacks(scanTimeout);
        if (scanning) {
            scanning = false;
            try { if (leScanner != null) leScanner.stopScan(scanCallback); } catch (Exception ignored) {}
            leScanner = null;
        }
        VehicleSession old = session;
        SessionHolder.clear(old);
        session = null;
        if (old != null) old.close("已断开连接");
        super.onDestroy();
    }
}
