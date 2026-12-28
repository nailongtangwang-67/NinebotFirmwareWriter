package com.nailongtangwang.firmwarewriter;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.nailongtangwang.firmwarewriter.ble.BleLog;
import com.nailongtangwang.firmwarewriter.ble.FirmwareImage;
import com.nailongtangwang.firmwarewriter.ble.SessionHolder;
import com.nailongtangwang.firmwarewriter.ble.VehicleSession;
import com.nailongtangwang.firmwarewriter.security.IntegrityGuard;
import com.nailongtangwang.firmwarewriter.ui.Dialogs;
import com.nailongtangwang.firmwarewriter.ui.Ui;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Locale;





public final class RescueActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean resumed;
    private boolean loading;
    private int selected = 0;

    private TextView tvModel;
    private TextView tvAssetInfo;
    private TextView tvStatus;
    private TextView tvProgress;
    private ProgressBar progress;
    private TextView btnChoose;
    private TextView btnDis;
    private TextView btnTft;
    private TextView btnRescue;

    private final Runnable poller = new Runnable() {
        @Override public void run() {
            if (!resumed) return;
            render();
            handler.postDelayed(this, 250L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.styleActivityWindow(this);
        if (!IntegrityGuard.isTrustedRun(this)) {
            Dialogs.alert(this, "完整性校验失败", "已拒绝进入救砖页。");
            finish();
            return;
        }
        buildUi();
    }

    private void buildUi() {
        LinearLayout content = Ui.screen(this);
        LinearLayout top = Ui.row(this);
        TextView back = Ui.compact(Ui.button(this, "‹ 返回", Ui.QUIET));
        back.setOnClickListener(v -> {
            if (isFlashing()) {
                Toast.makeText(this, "固件写入中不能退出", Toast.LENGTH_SHORT).show();
                return;
            }
            finish();
        });
        top.addView(back);
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(Ui.badge(this, "BLE IAP · ROLLBACK", Ui.MUTED));
        content.addView(top, Ui.matchWrap());
        content.addView(Ui.header(this, "救砖 / 全车型原厂回退",
                "NINEDEBUG STOCK IMAGES  /  DIS + TFT", 23f),
                Ui.withTop(Ui.matchWrap(), this, 16));

        LinearLayout warning = Ui.card(this);
        warning.addView(Ui.text(this, "BLE 原厂回退，不是深砖救砖", 15.5f, Ui.TEXT, true));
        warning.addView(Ui.divider(this, 12, 11));
        TextView wb = Ui.text(this,
                "本页只用 EVWD1337/NinebotDebug v2.9.2 随仓库提供的原厂/兼容回退文件，通过 BLE IAP 写入。"
                        + "它要求仪表/彩屏仍会广播、能建立 BLE、能完成 Encryption2 认证。"
                        + "如果显示/中控/引导程序已损坏、不再广播或无法认证，本页不能通过蓝牙救回来。\n\n"
                        + "先选对车型和板（DIS 0x01 / TFT 0x23）；写错车型、断电或蓝牙断开仍可能变砖。"
                        + "恢复前请确认车辆供电稳定；写入失败后返回主页重新扫描、连接和认证，再回来写原厂包。",
                12f, Ui.SOFT_TEXT, true);
        wb.setLineSpacing(Ui.dp(this, 2), 1.06f);
        warning.addView(wb);
        content.addView(warning, Ui.withTop(Ui.matchWrap(), this, 20));

        LinearLayout model = Ui.card(this);
        model.addView(Ui.text(this, "选择车型方案", 15.5f, Ui.TEXT, true));
        model.addView(Ui.divider(this, 12, 11));
        tvModel = Ui.text(this, "", 13f, Ui.TEXT, true);
        model.addView(tvModel);
        tvAssetInfo = Ui.text(this, "", 10.5f, Ui.SOFT_TEXT);
        tvAssetInfo.setLineSpacing(Ui.dp(this, 2), 1.06f);
        model.addView(tvAssetInfo, Ui.withTop(Ui.matchWrap(), this, 6));
        btnChoose = Ui.button(this, "选择车型（" + RescueCatalog.MODELS.length + " 个方案）", Ui.SECONDARY);
        btnChoose.setOnClickListener(v -> chooseModel());
        model.addView(btnChoose, Ui.withTop(Ui.matchWrap(), this, 10));
        content.addView(model, Ui.withTop(Ui.matchWrap(), this, 12));

        btnDis = Ui.button(this, "写入 DIS 原厂", Ui.DANGER_BUTTON);
        btnTft = Ui.button(this, "写入 TFT 原厂", Ui.DANGER_BUTTON);
        btnRescue = Ui.button(this, "写入 F2z 110 兼容救砖包", Ui.DANGER_BUTTON);
        btnDis.setOnClickListener(v -> onAssetButton(false, false));
        btnTft.setOnClickListener(v -> onAssetButton(true, false));
        btnRescue.setOnClickListener(v -> onAssetButton(false, true));
        content.addView(btnDis, Ui.withTop(Ui.matchWrap(), this, 14));
        content.addView(btnTft, Ui.withTop(Ui.matchWrap(), this, 8));
        content.addView(btnRescue, Ui.withTop(Ui.matchWrap(), this, 8));

        LinearLayout status = Ui.card(this);
        status.addView(Ui.text(this, "DIS / TFT IAP 状态", 15.5f, Ui.TEXT, true));
        status.addView(Ui.divider(this, 12, 11));
        tvStatus = Ui.text(this, "请在主页先连接并认证车辆。", 12f, Ui.SOFT_TEXT);
        tvStatus.setLineSpacing(Ui.dp(this, 2), 1.06f);
        status.addView(tvStatus);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
        status.addView(progress, Ui.withTop(Ui.matchWrap(), this, 10));
        tvProgress = Ui.text(this, "", 10.5f, Ui.DIM, true);
        status.addView(tvProgress, Ui.withTop(Ui.matchWrap(), this, 5));
        content.addView(status, Ui.withTop(Ui.matchWrap(), this, 12));

        TextView reconnect = Ui.button(this, "回主页重新扫描 / 连接车辆", Ui.SECONDARY);
        reconnect.setOnClickListener(v -> {
            if (isFlashing()) return;
            startActivity(new Intent(this, WriterHomeActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        });
        content.addView(reconnect, Ui.withTop(Ui.matchWrap(), this, 12));

        TextView footer = Ui.text(this,
                "来源：EVWD1337/NinebotDebug。仅包含该仓库 v2.9.2 有原厂包的 15 个车型方案；"
                        + "不含该仓库未提供的其他 ECUs/MCU 固件，不支持未确认的中控/VCU 协议。",
                10.5f, Ui.DIM);
        footer.setLineSpacing(Ui.dp(this, 2), 1.05f);
        content.addView(footer, Ui.withTop(Ui.matchWrap(), this, 12));

        autoSelect();
        render();
    }

    private void autoSelect() {
        VehicleSession s = SessionHolder.get();
        if (s == null || s.getName() == null) return;
        String sn = s.getName().trim().toUpperCase(Locale.ROOT);
        if (sn.length() < 4) return;
        String prefix = sn.substring(0, 4);
        int matches = 0, found = -1;
        for (int i = 0; i < RescueCatalog.MODELS.length; i++) {
            String[] parts = RescueCatalog.MODELS[i].codeHint.toUpperCase(Locale.ROOT).split("[^A-Z0-9]+");
            for (String p : parts) {
                if (p.length() == 4 && p.equals(prefix)) {
                    matches++;
                    found = i;
                    break;
                }
            }
        }
        if (matches == 1) selected = found;
    }

    private void chooseModel() {
        if (isFlashing()) return;
        String[] names = new String[RescueCatalog.MODELS.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = RescueCatalog.MODELS[i].model + "  [" + RescueCatalog.MODELS[i].codeHint + "]";
        }
        new AlertDialog.Builder(this)
                .setTitle("选择车型方案（写错会变砖）")
                .setSingleChoiceItems(names, selected, (d, which) -> {
                    selected = which;
                    d.dismiss();
                    render();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private RescueCatalog.Entry entry() {
        return RescueCatalog.MODELS[selected];
    }

    private boolean isFlashing() {
        VehicleSession s = SessionHolder.get();
        return s != null && (s.isDisFlashing() || s.isTftFlashing() || s.isFlashing());
    }

    private void onAssetButton(boolean tft, boolean rescue) {
        RescueCatalog.Entry e = entry();
        if (!tft && !rescue) {
            confirmAsset(e.disAsset, e.disSha, false, e.model + " DIS 原厂");
        } else if (tft) {
            if (!e.hasTft()) return;
            confirmAsset(e.tftAsset, e.tftSha, true, e.model + " TFT 原厂");
        } else {
            if (!e.hasRescue()) return;
            confirmAsset(e.rescueAsset, e.rescueSha, false, e.model + " 兼容救砖 DIS");
        }
    }

    private String assetPath(String name) { return "rescue/" + name; }

    private void confirmAsset(final String asset, final String sha, final boolean tft, final String label) {
        VehicleSession s = SessionHolder.get();
        if (s == null || !s.isReady()) {
            Toast.makeText(this, "请先在主页连接、认证并等待操作结束", Toast.LENGTH_LONG).show();
            return;
        }
        if (loading) return;
        loading = true;
        new Thread(() -> {
            try {
                byte[] data = readAsset(assetPath(asset));
                String got = FirmwareImage.sha256Hex(data);
                if (!sha.equalsIgnoreCase(got)) throw new SecurityException("内置原厂文件 SHA-256 校验失败");
                handler.post(() -> {
                    loading = false;
                    if (destroyed()) return;
                    confirmFirst(data, asset, got, tft, label);
                });
            } catch (Exception ex) {
                handler.post(() -> {
                    loading = false;
                    Toast.makeText(this, "读取原厂文件失败：" + ex.getMessage(), Toast.LENGTH_LONG).show();
                    render();
                });
            }
        }, "xc-rescue-load").start();
    }

    private boolean destroyed;

    private void confirmFirst(byte[] data, String asset, String sha, boolean tft, String label) {
        VehicleSession s = SessionHolder.get();
        if (s == null || !s.isReady()) {
            Toast.makeText(this, "车辆连接已断开，请回到主页重连", Toast.LENGTH_LONG).show();
            return;
        }
        String msg = "目标：" + label + "\n板：" + (tft ? "TFT 0x23（trans_mode=5）" : "DIS 0x01（trans_mode=1）")
                + "\n文件：" + asset + "\n大小：" + data.length + " 字节\nSHA-256：" + sha + "\n\n"
                + "这是 NinebotDebug 提供的原厂/兼容回退镜像。"
                + "请确认车型、代号与板类型完全对应；写错仍可能导致设备变砖。\n"
                + "继续将进入第二次确认，不会立即写入。";
        Dialogs.confirmChecked(this, "第一次确认：写入 " + label, msg,
                "继续：第二次确认", true,
                "我已核对车型与板类型：" + label + "（" + (tft ? "TFT" : "DIS") + "）",
                () -> confirmSecond(data, asset, sha, tft, label));
    }

    private void confirmSecond(byte[] data, String asset, String sha, boolean tft, String label) {
        VehicleSession s = SessionHolder.get();
        if (s == null || !s.isReady()) {
            Toast.makeText(this, "车辆连接已断开，请回到主页重连", Toast.LENGTH_LONG).show();
            return;
        }
        String msg = "即将写入 " + label + "\n" + asset + " · " + data.length + " 字节\n"
                + "SHA-256：" + sha + "\n\n"
                + "将使用 " + (tft ? "TFT（0x23）" : "DIS（0x01）") + " IAP。"
                + "开始后不可撤回。保持车辆供电/蓝牙连接/手机亮屏，不要退出 App。\n\n"
                + "如果写入失败或断连：本 APP 不会丢失回退文件；返回主页重新扫描、连接、认证后，"
                + "可再次进入本页写回原厂。但设备若不再广播 BLE，则无法通过本 APP 救援。";
        Dialogs.confirmChecked(this, "第二次确认：" + label + " 写入", msg,
                "开始写入（不可撤回）", true,
                "我确认车型/版本核对无误，并知悉写入中断或写错仍可能变砖",
                () -> {
                    VehicleSession current = SessionHolder.get();
                    if (current == null || !current.isReady()) {
                        Toast.makeText(this, "连接状态已变化，未开始写入", Toast.LENGTH_LONG).show();
                        return;
                    }
                    BleLog.add("ACTION", "RESCUE " + label + "; asset=" + asset
                            + "; board=" + (tft ? "0x23" : "0x01") + "; sha256=" + sha);
                    if (tft) current.startTftFirmware(data);
                    else current.startDisFirmware(data);
                    render();
                });
    }

    private byte[] readAsset(String path) throws Exception {
        try (InputStream in = getAssets().open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private boolean destroyed() { return destroyed; }

    private void render() {
        RescueCatalog.Entry e = entry();
        VehicleSession s = SessionHolder.get();
        boolean flashing = isFlashing();
        boolean ready = s != null && s.isReady();
        boolean can = ready && !flashing && !loading;
        btnChoose.setText("选择车型：" + e.model + "  [" + e.codeHint + "]");
        tvModel.setText(e.model + "  ·  " + e.codeHint);
        StringBuilder sb = new StringBuilder();
        sb.append("DIS 原厂：").append(e.disAsset).append('\n').append("  ").append(e.disSha);
        if (e.hasTft()) sb.append("\nTFT 原厂：").append(e.tftAsset).append('\n').append("  ").append(e.tftSha);
        else sb.append("\nTFT 原厂：该方案暂无 NinebotDebug 内置 TFT 原厂包");
        if (e.hasRescue()) sb.append("\n兼容救砖：").append(e.rescueAsset).append('\n').append("  ").append(e.rescueSha);
        tvAssetInfo.setText(sb.toString());
        Ui.enableButton(btnChoose, can);
        Ui.enableButton(btnDis, can);
        btnTft.setVisibility(e.hasTft() ? View.VISIBLE : View.GONE);
        btnRescue.setVisibility(e.hasRescue() ? View.VISIBLE : View.GONE);
        Ui.enableButton(btnTft, can && e.hasTft());
        Ui.enableButton(btnRescue, can && e.hasRescue());
        tvStatus.setText(s == null ? "请在主页先连接并认证车辆。" : s.getMessage());
        int total = s == null ? 0 : (s.isTftFlashing() ? s.getTftTotal() : s.getDisTotal());
        int sent = s == null ? 0 : (s.isTftFlashing() ? s.getTftSent() : s.getDisSent());
        if (flashing) {
            int pct = total > 0 ? Math.min(100, (int) ((long) sent * 100L / total)) : 0;
            progress.setProgress(pct);
            tvProgress.setText("已确认 " + sent + " / " + total + " 字节 (" + pct + "%)");
        } else {
            progress.setProgress(total > 0 && sent >= total ? 100 : 0);
            tvProgress.setText(total > 0 ? "最近一次 IAP：" + sent + " / " + total + " 字节" : "");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        handler.post(poller);
    }

    @Override
    protected void onPause() {
        resumed = false;
        handler.removeCallbacks(poller);
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (isFlashing()) {
            Toast.makeText(this, "固件写入中不能退出", Toast.LENGTH_LONG).show();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        resumed = false;
        handler.removeCallbacks(poller);
        super.onDestroy();
    }
}
