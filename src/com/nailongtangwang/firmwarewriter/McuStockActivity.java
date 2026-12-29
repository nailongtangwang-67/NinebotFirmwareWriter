package com.nailongtangwang.firmwarewriter;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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





public final class McuStockActivity extends Activity {
    static final String ASSET = "mcu/MZ3_30_Flash_MCU_1811_Z0JKB1926GFA0799.bin";
    static final String EXPECTED_SHA =
            "FE5A5083B8CB8BCE5095073B1DBD0D09E0988A7EF2CD4D034FC8A6BAE1404144";
    static final int EXPECTED_SIZE = 121920;
    static final int EXPECTED_CHECK_CODE = 63623641;
    static final String MCU_PN = "Z0JKB1926GFA0799";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean resumed;

    private byte[] firmwareBytes;
    private String firmwareSha256 = "";
    private int firmwareCheckCode;
    private int firmwareCrc;
    private boolean assetValid;
    private String assetError = "";

    private TextView tvStatus;
    private TextView tvProgress;
    private TextView btnWrite;
    private ProgressBar progress;

    private final Runnable poller = new Runnable() {
        @Override
        public void run() {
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
            Dialogs.alert(this, "完整性校验失败", "此 APK 未通过完整性校验，已拒绝进入固件写入页。");
            finish();
            return;
        }
        loadBuiltin();
        buildUi();
    }

    private void loadBuiltin() {
        try (InputStream in = getAssets().open(ASSET);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            firmwareBytes = out.toByteArray();
        } catch (Exception e) {
            assetError = "内置 MCU 回滚包读取失败：" + e.getMessage();
            assetValid = false;
            return;
        }
        firmwareSha256 = FirmwareImage.sha256Hex(firmwareBytes);
        firmwareCheckCode = FirmwareImage.checkCode(firmwareBytes);
        firmwareCrc = FirmwareImage.crc(firmwareBytes);
        assetValid = firmwareBytes.length == EXPECTED_SIZE
                && firmwareSha256.equalsIgnoreCase(EXPECTED_SHA)
                && firmwareCheckCode == EXPECTED_CHECK_CODE;
        if (!assetValid) {
            assetError = "内置 MCU 回滚包校验失败，已禁用写入。"
                    + "\n大小：" + firmwareBytes.length
                    + "\nSHA-256：" + firmwareSha256
                    + "\ncheckCode：" + firmwareCheckCode;
        }
    }

    private void buildUi() {
        LinearLayout content = Ui.screen(this);

        LinearLayout top = Ui.row(this);
        TextView back = Ui.compact(Ui.button(this, "‹ 返回", Ui.QUIET));
        back.setOnClickListener(v -> {
            if (isFlashing()) {
                Toast.makeText(this, "固件写入中不能返回，请等待结束", Toast.LENGTH_SHORT).show();
                return;
            }
            finish();
        });
        top.addView(back);
        top.addView(new android.view.View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(Ui.badge(this, "内置 · MCU 回滚", Ui.MUTED));
        content.addView(top, Ui.matchWrap());
        content.addView(Ui.header(this, "MZ3 30 闪骑 MCU 原厂回滚",
                "OFFICIAL STOCK FW  /  BOARD 2  /  TRANSMODE 2", 26f),
                Ui.withTop(Ui.matchWrap(), this, 16));

        LinearLayout warning = Ui.card(this);
        LinearLayout warningTitle = Ui.row(this);
        warningTitle.addView(Ui.text(this, "仅适用于 MZ3 30 闪骑（4LDB）", 15.5f, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        warningTitle.addView(Ui.badge(this, "MCU 高风险", Ui.WARN));
        warning.addView(warningTitle);
        warning.addView(Ui.divider(this, 12, 11));
        TextView warn = Ui.text(this,
                "内置包为闪骑版 MCU 原厂固件（Version 1811，PN " + MCU_PN + "）。"
                        + "只允许 SN 前缀为 4LDB 的 MZ3 30 闪骑写入；不适用于 4LDA 标准版。\n\n"
                        + "写入 MCU 可能导致控制器变砖、车辆失去动力或制动/安全功能异常。"
                        + "本包未经实车写入验证；仅限本人车辆、封闭场地、可恢复的开发测试。"
                        + "写入前请确认能接受不可恢复的风险。",
                12.5f, Ui.SOFT_TEXT, true);
        warn.setLineSpacing(Ui.dp(this, 2), 1.08f);
        warning.addView(warn);
        content.addView(warning, Ui.withTop(Ui.matchWrap(), this, 21));

        LinearLayout file = Ui.card(this);
        file.addView(Ui.text(this, "内置官方 MCU 固件（无需导入 .bin）", 15.5f, Ui.TEXT, true));
        file.addView(Ui.divider(this, 12, 11));
        String info = "目标：电机控制器 MCU · board 2 · trans_mode=2\n"
                + "名称：MZ3 30 闪骑 MCU 原厂固件\n"
                + "版本字段：1811（Version）\n"
                + "机型：Mz3 30 闪骑（4LDB）；PN：" + MCU_PN + "\n"
                + "大小：121,920 字节\n"
                + "SHA-256：" + (firmwareSha256.isEmpty() ? "(未读取)" : firmwareSha256) + "\n"
                + "checkCode 自算：" + firmwareCheckCode + "（导出 VerifyCode：63623641）\n"
                + "CRC 自算：0x" + FirmwareImage.crcHex(firmwareCrc) + "\n"
                + "更新说明：1.修复颠簸路段偶然触发陡坡缓降功能的问题";
        if (!assetError.isEmpty()) info += "\n\n" + assetError;
        TextView tvInfo = Ui.text(this, info, 11.5f, assetValid ? Ui.SOFT_TEXT : Ui.DANGER, true);
        tvInfo.setLineSpacing(Ui.dp(this, 2), 1.06f);
        file.addView(tvInfo);
        content.addView(file, Ui.withTop(Ui.matchWrap(), this, 12));

        LinearLayout status = Ui.card(this);
        status.addView(Ui.text(this, "IAP 写入状态", 15.5f, Ui.TEXT, true));
        status.addView(Ui.divider(this, 12, 11));
        tvStatus = Ui.text(this, "请在主页先连接并认证车辆。", 12f, Ui.SOFT_TEXT);
        tvStatus.setLineSpacing(Ui.dp(this, 2), 1.06f);
        status.addView(tvStatus);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgress(0);
        progress.setProgressTintList(ColorStateList.valueOf(Ui.ACCENT));
        progress.setIndeterminate(false);
        status.addView(progress, Ui.withTop(Ui.matchWrap(), this, 12));
        tvProgress = Ui.text(this, "", 10.5f, Ui.DIM, true);
        status.addView(tvProgress, Ui.withTop(Ui.matchWrap(), this, 5));
        status.addView(Ui.text(this,
                "流程：iapBegin(7) → iapWrite(8) × 128B 补零块 → iapCRC(9) → reset(10)。"
                        + "每包等待 ACK 的 successIndex，不符合会停止；ACK 不是绝对成功保证。"
                        + "\n写入期间请保持车辆供电、手机蓝牙连接和屏幕常亮，不要操作车辆、断开蓝牙或退出 App。",
                10.5f, Ui.DIM), Ui.withTop(Ui.matchWrap(), this, 10));
        content.addView(status, Ui.withTop(Ui.matchWrap(), this, 12));

        btnWrite = Ui.button(this, "写入内置 MCU 原厂回滚包（仅 4LDB 闪骑）", Ui.DANGER_BUTTON);
        btnWrite.setOnClickListener(v -> confirmFirst());
        Ui.enableButton(btnWrite, false);
        content.addView(btnWrite, Ui.withTop(Ui.matchWrap(), this, 15));

        TextView footer = Ui.text(this,
                "来源：官方 App OTA 6.10.11 的 Mz3 30 闪骑（4LDB）导出包；未修改固件内容。"
                        + "它不是深砖/BootROM 救砖：设备不再广播或无法认证时不能通过蓝牙恢复。",
                10.5f, Ui.DIM);
        footer.setLineSpacing(Ui.dp(this, 2), 1.05f);
        content.addView(footer, Ui.withTop(Ui.matchWrap(), this, 12));
    }

    private VehicleSession session() {
        return SessionHolder.get();
    }

    private boolean isFlashing() {
        VehicleSession session = session();
        return session != null && session.isFlashing();
    }

    private boolean isFlashRideSn(VehicleSession session) {
        String name = session == null ? null : session.getName();
        return name != null && name.toUpperCase(Locale.US).startsWith("4LDB");
    }

    private void refuseWrongVehicle(VehicleSession session) {
        String name = session == null ? "(无)" : session.getName();
        Dialogs.alert(this, "仅限 MZ3 30 闪骑（4LDB）",
                "当前车辆 SN：" + (name == null ? "(未知)" : name) + "\n\n"
                        + "本内置 MCU 固件固定为 MZ3 30 闪骑（4LDB）的原厂包。"
                        + "它不是 4LDA 标准版的通用固件；为避免跨硬件/标定写入，已拒绝开始写入。");
    }

    private void confirmFirst() {
        VehicleSession session = session();
        if (!assetValid || firmwareBytes == null) {
            Dialogs.alert(this, "内置固件校验失败", assetError.isEmpty() ? "内置 MCU 固件不可用。" : assetError);
            return;
        }
        if (session == null || !session.isReady() || session.isFlashing()) {
            Toast.makeText(this, "请返回主页连接并认证车辆，且保持连接", Toast.LENGTH_LONG).show();
            return;
        }
        if (!isFlashRideSn(session)) {
            refuseWrongVehicle(session);
            return;
        }
        if (!IntegrityGuard.isTrustedRun(this)) {
            Dialogs.alert(this, "完整性校验失败", "已拒绝进入写入确认。");
            return;
        }
        String message = "固件：MZ3 30 闪骑 MCU 原厂回滚\n"
                + "版本字段：1811\n"
                + "PN：" + MCU_PN + "\n"
                + "目标：MCU board 2 · trans_mode=2 · 128B 补零\n"
                + "大小：" + firmwareBytes.length + " 字节\n"
                + "SHA-256：" + firmwareSha256 + "\n"
                + "checkCode 自算：" + firmwareCheckCode + "（与导出 VerifyCode 63623641 一致）\n"
                + "CRC 自算：0x" + FirmwareImage.crcHex(firmwareCrc) + "\n"
                + "当前车辆 SN：" + session.getName() + "\n\n"
                + "警告：写入 MCU 可能导致控制器变砖、车辆失去动力或制动/安全功能异常。"
                + "内置包未经实车写入验证；不适用于 4LDA 标准版。\n"
                + "继续将进入第二次确认，不会立即写入。";
        Dialogs.confirmChecked(this, "第一次确认：内置 MCU 原厂回滚",
                message, "继续：第二次确认", true,
                "我确认这是 MZ3 30 闪骑（4LDB），并了解 MCU 写入可能导致变砖及安全风险",
                this::confirmSecond);
    }

    private void confirmSecond() {
        final VehicleSession session = session();
        if (!assetValid || firmwareBytes == null) return;
        if (session == null || !session.isReady() || session.isFlashing()) {
            Toast.makeText(this, "车辆连接已断开或繁忙，请返回主页重新连接", Toast.LENGTH_LONG).show();
            return;
        }
        if (!isFlashRideSn(session)) {
            refuseWrongVehicle(session);
            return;
        }
        String message = "即将写入内置 MCU 固件：\nMZ3 30 闪骑原厂回滚（Version 1811）\n"
                + "PN：" + MCU_PN + " · board 2 · trans_mode=2\n"
                + "大小：" + firmwareBytes.length + " 字节\n"
                + "SHA-256 前16位：" + firmwareSha256.substring(0, 16) + "…\n\n"
                + "将执行官方 IAP 流程：iapBegin(7) → iapWrite(8) × 128B 补零包 → iapCRC(9) → reset(10)\n\n"
                + "开始后不可撤回。写入期间请保持车辆供电、手机蓝牙连接和屏幕常亮；"
                + "不要操作车辆、断开蓝牙或退出 App。\n\n"
                + "再次提醒：仅限 MZ3 30 闪骑（4LDB）；未实车验证，MCU 写入有变砖及安全风险。";
        Dialogs.confirmChecked(this, "第二次确认：现在开始 MCU 回滚 iap 写入",
                message, "开始写入（不可撤回）", true,
                "我再次确认：仅限 MZ3 30 闪骑（4LDB），自担控制器变砖及安全风险",
                () -> {
                    VehicleSession current = session();
                    if (current == null || !current.isReady() || current.isFlashing()
                            || !isFlashRideSn(current) || firmwareBytes == null) {
                        Toast.makeText(this, "连接状态已变化，未开始写入", Toast.LENGTH_LONG).show();
                        return;
                    }
                    BleLog.add("ACTION", "built-in MCU stock rollback confirmed; pn=" + MCU_PN
                            + "; version=1811; bytes=" + firmwareBytes.length
                            + "; sha256=" + firmwareSha256
                            + "; checkCode=" + firmwareCheckCode
                            + "; crc=" + FirmwareImage.crcHex(firmwareCrc));
                    current.startFirmwareFlash(firmwareBytes);
                    render();
                });
    }

    private void render() {
        VehicleSession session = session();
        boolean flashing = session != null && session.isFlashing();
        boolean ready = session != null && session.isReady();
        boolean flashRide = isFlashRideSn(session);

        Ui.enableButton(btnWrite, assetValid && ready && !flashing && flashRide);

        if (session == null) {
            tvStatus.setText("未连接。请返回主页连接并认证车辆后再进入本页。");
            tvStatus.setTextColor(Ui.SOFT_TEXT);
            progress.setProgress(0);
            tvProgress.setText("");
            return;
        }
        if (!flashRide) {
            tvStatus.setText("当前车辆 SN 前缀不是 4LDB（MZ3 30 闪骑）。此内置 MCU 包不适用于 4LDA 标准版，已禁用写入。\n当前 SN：" + session.getName());
            tvStatus.setTextColor(Ui.DANGER);
        } else {
            tvStatus.setText(session.getMessage());
            tvStatus.setTextColor(Ui.SOFT_TEXT);
        }
        if (flashing) {
            int total = session.getFlashTotal();
            int sent = session.getFlashBytesSent();
            int percent = total > 0 ? Math.min(100, (int) ((long) sent * 100L / total)) : 0;
            progress.setProgress(percent);
            tvProgress.setText("IAP 已发送 " + sent + " / " + total + " 字节 (" + percent + "%)");
        } else {
            int total = session.getFlashTotal();
            int sent = session.getFlashBytesSent();
            progress.setProgress(total > 0 && sent >= total ? 100 : 0);
            tvProgress.setText(total > 0
                    ? "最近一次：已发送 " + sent + " / " + total + " 字节" : "");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        handler.post(poller);
        if (!IntegrityGuard.isTrustedRun(this)) {
            Dialogs.alert(this, "完整性校验失败", "已拒绝固件写入页。");
            finish();
        }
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
            Toast.makeText(this, "固件写入中不能退出，请等待结束", Toast.LENGTH_LONG).show();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        resumed = false;
        handler.removeCallbacks(poller);
        super.onDestroy();
    }
}
