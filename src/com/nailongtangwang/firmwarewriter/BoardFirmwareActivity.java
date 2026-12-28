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






public final class BoardFirmwareActivity extends Activity {
    public static final String EXTRA_TARGET = "fw_board_target";
    public static final String TARGET_DIS = "DIS";
    public static final String TARGET_TFT = "TFT";
    private static final int REQUEST_BIN = 0x5A44;
    private static final int MAX_BYTES = 8 * 1024 * 1024;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean resumed;
    private boolean tft;

    private byte[] firmwareBytes;
    private String firmwareName;
    private String firmwareSha;
    private TextView tvFile;
    private TextView btnPick;
    private TextView btnWrite;
    private TextView tvStatus;
    private TextView tvProgress;
    private ProgressBar progress;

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
            Dialogs.alert(this, "完整性校验失败", "已拒绝进入固件写入页。");
            finish();
            return;
        }
        tft = TARGET_TFT.equals(getIntent().getStringExtra(EXTRA_TARGET));
        buildUi();
    }

    private String targetName() { return tft ? "彩屏 TFT" : "仪表 DIS"; }
    private String boardId() { return tft ? "0x23" : "0x01"; }
    private String modeLabel() { return tft ? "trans_mode=5 · MD5 BEGIN · 128B 包" : "trans_mode=1 · 128B 包"; }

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
        top.addView(Ui.badge(this, tft ? "TFT · 0x23" : "DIS · 0x01", Ui.MUTED));
        content.addView(top, Ui.matchWrap());
        content.addView(Ui.header(this, targetName() + " 自定义固件",
                "CUSTOM .BIN  /  " + (tft ? "TFT" : "DIS") + " IAP  /  DEVELOPER", 24f),
                Ui.withTop(Ui.matchWrap(), this, 16));

        LinearLayout warning = Ui.card(this);
        warning.addView(Ui.text(this, "开发者测试用 · 非官方固件", 15.5f, Ui.TEXT, true));
        warning.addView(Ui.divider(this, 12, 11));
        TextView wb = Ui.text(this,
                "本页只写 " + targetName() + "（board " + boardId() + "，" + modeLabel() + "）。"
                        + "请确认文件确实属于这个目标板；下载包装包/外层帧/错的改版包可能不兼容。"
                        + "写入失败或中断可能导致该板变砖。"
                        + "先确认九号车能接受目标固件，并保留 NinebotDebug 原厂回退文件。",
                12f, Ui.SOFT_TEXT, true);
        wb.setLineSpacing(Ui.dp(this, 2), 1.06f);
        warning.addView(wb);
        content.addView(warning, Ui.withTop(Ui.matchWrap(), this, 20));

        LinearLayout file = Ui.card(this);
        file.addView(Ui.text(this, "自定义 " + targetName() + " 固件（.bin）", 15.5f, Ui.TEXT, true));
        file.addView(Ui.divider(this, 12, 11));
        tvFile = Ui.text(this, "尚未选择文件。\n只支持 .bin；本地读取，不上传。", 11.5f, Ui.SOFT_TEXT);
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
        status.addView(progress, Ui.withTop(Ui.matchWrap(), this, 12));
        tvProgress = Ui.text(this, "", 10.5f, Ui.DIM, true);
        status.addView(tvProgress, Ui.withTop(Ui.matchWrap(), this, 5));
        status.addView(Ui.text(this,
                tft
                        ? "TFT 流程：iapBegin(7)+MD5 → iapWrite(8) 128B 包（按设备 responsePacketCount 批量 ACK）→ iapCRC(9) → reset(10)。"
                        : "DIS 流程：iapBegin(7) → iapWrite(8) × 128B 包（逐包 ACK）→ iapCRC(9) → reset(10)。",
                10.5f, Ui.DIM), Ui.withTop(Ui.matchWrap(), this, 10));
        content.addView(status, Ui.withTop(Ui.matchWrap(), this, 12));

        btnWrite = Ui.button(this, "写入" + targetName() + "自定义固件", Ui.DANGER_BUTTON);
        btnWrite.setOnClickListener(v -> confirmFirst());
        Ui.enableButton(btnWrite, false);
        content.addView(btnWrite, Ui.withTop(Ui.matchWrap(), this, 15));

        TextView footer = Ui.text(this,
                "非九号官方工具；本页不验证固件与车型/版本的适配性。"
                        + "请保持车辆供电、蓝牙连接和屏幕常亮，不要退出 App。",
                10.5f, Ui.DIM);
        footer.setLineSpacing(Ui.dp(this, 2), 1.05f);
        content.addView(footer, Ui.withTop(Ui.matchWrap(), this, 12));
    }

    private void pickBin() {
        if (isFlashing() || isBusy()) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQUEST_BIN);
    }

    private void loadBin(Uri uri) {
        String name = null;
        long advertised = -1;
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(uri, null, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int ni = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int si = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (ni >= 0) name = cursor.getString(ni);
                if (si >= 0 && !cursor.isNull(si)) advertised = cursor.getLong(si);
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
        if (advertised > MAX_BYTES) {
            Toast.makeText(this, "文件大于 8MB，已拒绝", Toast.LENGTH_LONG).show();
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
                if (total > MAX_BYTES) throw new IllegalStateException("文件大于 8MB");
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
        firmwareSha = FirmwareImage.sha256Hex(bytes);
        render();
    }

    private boolean isFlashing() {
        VehicleSession s = SessionHolder.get();
        return s != null && (tft ? s.isTftFlashing() : s.isDisFlashing());
    }

    private boolean isBusy() {
        VehicleSession s = SessionHolder.get();
        return s == null || !s.isReady();
    }

    private void confirmFirst() {
        VehicleSession s = SessionHolder.get();
        if (firmwareBytes == null) {
            Toast.makeText(this, "请先选择 .bin 文件", Toast.LENGTH_SHORT).show();
            return;
        }
        if (s == null || !s.isReady()) {
            Toast.makeText(this, "请返回主页连接并认证车辆，且等待当前操作结束", Toast.LENGTH_LONG).show();
            return;
        }
        String msg = "目标：" + targetName() + "（board " + boardId() + "，trans_mode=" + (tft ? "5" : "1") + "）\n"
                + "文件：" + firmwareName + "\n"
                + "大小：" + firmwareBytes.length + " 字节\n"
                + "SHA-256：" + firmwareSha + "\n\n"
                + "这是用户选择的、未经九号官方确认的自定义固件。"
                + "若目标板、版本、文件内容不匹配或写入中断，可能导致该板变砖、无法启动或车辆功能异常。\n\n"
                + "继续将进入第二次确认，不会立即写入。";
        Dialogs.confirmChecked(this, "第一次确认：写入" + targetName() + "自定义固件", msg,
                "继续：第二次确认", true,
                "我已确认该 .bin 与 " + targetName() + "（board " + boardId() + "）匹配，并自担变砖风险",
                this::confirmSecond);
    }

    private void confirmSecond() {
        if (firmwareBytes == null) return;
        VehicleSession s = SessionHolder.get();
        if (s == null || !s.isReady()) {
            Toast.makeText(this, "车辆连接已断开或忙碌，请返回主页重新连接", Toast.LENGTH_LONG).show();
            return;
        }
        String msg = "即将向 " + targetName() + "（board " + boardId() + "）写入：\n"
                + firmwareName + "\n大小：" + firmwareBytes.length + " 字节\n"
                + "SHA-256 前16位：" + firmwareSha.substring(0, 16) + "…\n\n"
                + "流程：" + modeLabel() + " → CRC → reset。\n"
                + "开始后不可撤回。请保持车辆供电和蓝牙连接、手机亮屏，不要退出 App。\n\n"
                + "再次提醒：使用未确认固件可能导致目标板变砖。";
        Dialogs.confirmChecked(this, "第二次确认：现在开始 " + (tft ? "TFT" : "DIS") + " IAP 写入", msg,
                "开始写入（不可撤回）", true,
                "我再次确认：目标板和文件无误，并自担设备变砖风险",
                () -> {
                    VehicleSession current = SessionHolder.get();
                    if (current == null || !current.isReady() || firmwareBytes == null) {
                        Toast.makeText(this, "连接状态已变化，未开始写入", Toast.LENGTH_LONG).show();
                        return;
                    }
                    BleLog.add("ACTION", "custom " + (tft ? "TFT" : "DIS") + " flash confirmed; file="
                            + firmwareName + "; bytes=" + firmwareBytes.length + "; sha256=" + firmwareSha);
                    if (tft) current.startTftFirmware(firmwareBytes);
                    else current.startDisFirmware(firmwareBytes);
                    render();
                });
    }

    private void render() {
        VehicleSession s = SessionHolder.get();
        boolean flashing = isFlashing();
        boolean ready = s != null && s.isReady();
        boolean canWrite = ready && !flashing && firmwareBytes != null;
        Ui.enableButton(btnWrite, canWrite);
        Ui.enableButton(btnPick, !flashing && (s == null || s.isReady()));

        if (firmwareBytes == null) {
            tvFile.setText("尚未选择文件。\n只支持 .bin；本地读取，不上传。");
        } else {
            tvFile.setText("文件：" + firmwareName + "\n大小：" + firmwareBytes.length + " 字节\n"
                    + "SHA-256：" + firmwareSha + "\n目标：" + targetName() + "（board " + boardId() + "）");
        }
        if (s == null) {
            tvStatus.setText("请在主页先连接并认证车辆。");
            progress.setProgress(0);
            tvProgress.setText("");
            return;
        }
        tvStatus.setText(s.getMessage());
        int total = tft ? s.getTftTotal() : s.getDisTotal();
        int sent = tft ? s.getTftSent() : s.getDisSent();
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
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_BIN || resultCode != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri != null) loadBin(uri);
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
}
