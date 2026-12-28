package com.nailongtangwang.firmwarewriter;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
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









public final class FlashActivity extends Activity {
    private static final int REQUEST_BIN = 0x5A42;
    private static final long MAX_FIRMWARE_BYTES = 16L * 1024 * 1024;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean resumed;

    private byte[] firmwareBytes;
    private String firmwareName = "";
    private String firmwareSha256 = "";
    private int firmwareCheckCode;
    private int firmwareCrc;

    private TextView tvFile;
    private TextView tvStatus;
    private TextView tvProgress;
    private TextView btnPick;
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
        buildUi();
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
        top.addView(Ui.badge(this, "CONTROLLER", Ui.MUTED));
        content.addView(top, Ui.matchWrap());
        content.addView(Ui.header(this, "刷写控制器", "FIRMWARE IAP  /  CUSTOM BIN  /  DANGER", 26f),
                Ui.withTop(Ui.matchWrap(), this, 16));

        LinearLayout warning = Ui.card(this);
        LinearLayout warningTitle = Ui.row(this);
        warningTitle.addView(Ui.text(this, "高危操作：未确认的非官方固件", 15.5f, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        warningTitle.addView(Ui.badge(this, "可能变砖", Ui.WARN));
        warning.addView(warningTitle);
        warning.addView(Ui.divider(this, 12, 11));
        TextView warningBody = Ui.text(this,
                "本页按官方 App 的 IAP transMode=2 流程写入你自己选择的 .bin。"
                        + "文件未经九号官方确认；若板号、版本、固件内容不匹配，或写入中断，"
                        + "可能造成控制器变砖、车辆失去动力或制动/安全功能异常。"
                        + "仅限本人车辆、封闭赛道/授权场地，并请先准备好恢复方案。",
                12.5f, Ui.SOFT_TEXT, true);
        warningBody.setLineSpacing(Ui.dp(this, 2), 1.08f);
        warning.addView(warningBody);
        content.addView(warning, Ui.withTop(Ui.matchWrap(), this, 21));

        LinearLayout file = Ui.card(this);
        file.addView(Ui.text(this, "自定义控制器固件（.bin）", 15.5f, Ui.TEXT, true));
        file.addView(Ui.divider(this, 12, 11));
        tvFile = Ui.text(this,
                "尚未选择文件。\n只支持 .bin；本地读取，不上传。", 11.5f, Ui.SOFT_TEXT);
        tvFile.setLineSpacing(Ui.dp(this, 2), 1.06f);
        file.addView(tvFile);
        btnPick = Ui.button(this, "导入自定义 .bin 固件", Ui.SECONDARY);
        btnPick.setOnClickListener(v -> pickBin());
        file.addView(btnPick, Ui.withTop(Ui.matchWrap(), this, 12));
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
                "流程：iapBegin(7) → iapWrite(8) × 128B 包 → iapCRC(9) → reset(10)。"
                        + "每包等 ACK 的 successIndex，不符合会停止；ACK 不是绝对成功保证。"
                        + "\n写入期间请保持车辆供电、手机蓝牙连接和屏幕常亮，不要操作车辆、断开蓝牙或退出 App。",
                10.5f, Ui.DIM), Ui.withTop(Ui.matchWrap(), this, 10));
        content.addView(status, Ui.withTop(Ui.matchWrap(), this, 12));

        btnWrite = Ui.button(this, "写入控制器（未确认固件，危险）", Ui.DANGER_BUTTON);
        btnWrite.setOnClickListener(v -> confirmFirst());
        Ui.enableButton(btnWrite, false);
        content.addView(btnWrite, Ui.withTop(Ui.matchWrap(), this, 15));

        TextView footer = Ui.text(this,
                "本应用不是九号官方应用，无法验证固件的签名/真伪/适配性。"
                        + "写入未确认的非官方控制器固件有变砖风险，请谨慎；如不了解后果，请立即停止。",
                10.5f, Ui.DIM);
        footer.setLineSpacing(Ui.dp(this, 2), 1.05f);
        content.addView(footer, Ui.withTop(Ui.matchWrap(), this, 12));
    }

    private void pickBin() {
        if (isFlashing()) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQUEST_BIN);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_BIN || resultCode != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri != null) loadBin(uri);
    }

    private void loadBin(Uri uri) {
        String name = null;
        long advertisedSize = -1;
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(uri, null, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (nameIndex >= 0) name = cursor.getString(nameIndex);
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) advertisedSize = cursor.getLong(sizeIndex);
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        if (name == null) name = uri.getLastPathSegment();
        if (name == null) name = "custom.bin";
        if (!name.toLowerCase(Locale.ROOT).endsWith(".bin")) {
            Toast.makeText(this, "只支持导入 .bin 文件", Toast.LENGTH_LONG).show();
            return;
        }
        if (advertisedSize > MAX_FIRMWARE_BYTES) {
            Toast.makeText(this, "文件大于 16MB，已拒绝", Toast.LENGTH_LONG).show();
            return;
        }
        byte[] bytes;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("无法打开文件");
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] part = new byte[8192];
            int total = 0;
            int read;
            while ((read = in.read(part)) > 0) {
                total += read;
                if (total > MAX_FIRMWARE_BYTES) throw new IllegalStateException("文件大于 16MB");
                buffer.write(part, 0, read);
            }
            bytes = buffer.toByteArray();
            if (bytes.length == 0) throw new IllegalStateException("文件为空");
        } catch (Exception e) {
            Toast.makeText(this, "读取失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        firmwareBytes = bytes;
        firmwareName = name;
        firmwareSha256 = FirmwareImage.sha256Hex(bytes);
        firmwareCheckCode = FirmwareImage.checkCode(bytes);
        firmwareCrc = FirmwareImage.crc(bytes);
        render();
    }

    private boolean isFlashing() {
        VehicleSession session = SessionHolder.get();
        return session != null && session.isFlashing();
    }

    private void confirmFirst() {
        VehicleSession session = SessionHolder.get();
        if (firmwareBytes == null) {
            Toast.makeText(this, "请先选择 .bin 文件", Toast.LENGTH_SHORT).show();
            return;
        }
        if (session == null || !session.isReady() || session.isFlashing()) {
            Toast.makeText(this, "请返回主页连接并认证车辆，且保持连接", Toast.LENGTH_LONG).show();
            return;
        }
        if (!IntegrityGuard.isTrustedRun(this)) {
            Dialogs.alert(this, "完整性校验失败", "已拒绝进入写入确认。");
            return;
        }
        String message = "文件：" + firmwareName + "\n"
                + "大小：" + firmwareBytes.length + " 字节\n"
                + "SHA-256：" + firmwareSha256 + "\n"
                + "官方 checkCode 公式自算值：" + firmwareCheckCode + "\n"
                + "官方 CRC 公式自算值：0x" + FirmwareImage.crcHex(firmwareCrc) + "\n\n"
                + "警告：这是用户选择的、未经过九号官方确认的控制器固件。"
                + "若固件与控制器板号/版本不匹配或文件损坏，可能导致控制器变砖、车辆失去动力、"
                + "制动/安全功能异常，可能无法恢复，并可能造成人身伤害。\n\n"
                + "自算 checkCode/CRC 只用于满足官方本地检查公式，不是签名或安全认证。\n"
                + "继续将进入第二次确认，不会立即写入。";
        Dialogs.confirmChecked(this, "第一次确认：未确认的非官方控制器固件", message,
                "继续：第二次确认", true,
                "我已了解该 .bin 未经官方确认，写入可能导致控制器变砖或车辆安全功能异常",
                this::confirmSecond);
    }

    private void confirmSecond() {
        final VehicleSession session = SessionHolder.get();
        if (firmwareBytes == null) return;
        if (session == null || !session.isReady() || session.isFlashing()) {
            Toast.makeText(this, "车辆连接已断开或忙碌，请返回主页重新连接", Toast.LENGTH_LONG).show();
            return;
        }
        String message = "即将写入控制器固件：\n" + firmwareName + "\n"
                + "大小：" + firmwareBytes.length + " 字节\n"
                + "SHA-256 前 16 位：" + firmwareSha256.substring(0, 16) + "…\n\n"
                + "将执行官方 App 的 IAP 流程：\n"
                + "iapBegin(7) → iapWrite(8) × 128B 包 → iapCRC(9) → reset(10)\n\n"
                + "开始后不可撤回。写入期间请保持车辆供电和蓝牙连接、手机亮屏，"
                + "不要操作车辆、断开蓝牙或退出 App。\n\n"
                + "再次提醒：未确认的非官方控制器固件有变砖风险。"
                + "请确认仅在本人车辆和封闭赛道/授权场地使用。";
        Dialogs.confirmChecked(this, "第二次确认：现在开始 IAP 写入", message,
                "开始写入（不可撤回）", true,
                "我再次确认：我自行承担控制器变砖及安全风险，当前仅在封闭赛道使用",
                () -> {
                    VehicleSession current = SessionHolder.get();
                    if (current == null || !current.isReady() || current.isFlashing()
                            || firmwareBytes == null) {
                        Toast.makeText(this, "连接状态已变化，未开始写入", Toast.LENGTH_LONG).show();
                        return;
                    }
                    BleLog.add("ACTION", "custom bin flash confirmed; file=" + firmwareName
                            + "; bytes=" + firmwareBytes.length
                            + "; sha256=" + firmwareSha256
                            + "; checkCode=" + firmwareCheckCode
                            + "; crc=" + FirmwareImage.crcHex(firmwareCrc));
                    current.startFirmwareFlash(firmwareBytes);
                    render();
                });
    }

    private void render() {
        VehicleSession session = SessionHolder.get();
        boolean flashing = session != null && session.isFlashing();
        boolean ready = session != null && session.isReady();

        if (firmwareBytes == null) {
            tvFile.setText("尚未选择文件。\n只支持 .bin；本地读取，不上传。");
            tvFile.setTextColor(Ui.SOFT_TEXT);
        } else {
            tvFile.setText(
                    "文件：" + firmwareName + "\n"
                            + "大小：" + firmwareBytes.length + " 字节\n"
                            + "SHA-256：" + firmwareSha256 + "\n"
                            + "checkCode 自算：" + firmwareCheckCode
                            + "  ·  CRC 自算：0x" + FirmwareImage.crcHex(firmwareCrc)
                            + "\n（自算公式不等于官方签名/认证）");
            tvFile.setTextColor(Ui.SOFT_TEXT);
        }
        Ui.enableButton(btnPick, !flashing);
        Ui.enableButton(btnWrite, ready && !flashing && firmwareBytes != null);

        if (session == null) {
            tvStatus.setText("未连接。请返回主页连接并认证车辆后再进入本页。");
            tvStatus.setTextColor(Ui.SOFT_TEXT);
            progress.setProgress(0);
            tvProgress.setText("");
            return;
        }
        tvStatus.setText(session.getMessage());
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
