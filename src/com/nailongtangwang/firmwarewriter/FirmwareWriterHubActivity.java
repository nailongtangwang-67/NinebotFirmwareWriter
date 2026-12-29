package com.nailongtangwang.firmwarewriter;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nailongtangwang.firmwarewriter.security.IntegrityGuard;
import com.nailongtangwang.firmwarewriter.ui.Dialogs;
import com.nailongtangwang.firmwarewriter.ui.Ui;





public final class FirmwareWriterHubActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.styleActivityWindow(this);
        if (!IntegrityGuard.isTrustedRun(this)) {
            Dialogs.alert(this, "完整性校验失败", "已拒绝进入固件写入器。");
            finish();
            return;
        }
        buildUi();
    }

    private void buildUi() {
        LinearLayout content = Ui.screen(this);
        LinearLayout top = Ui.row(this);
        TextView back = Ui.compact(Ui.button(this, "‹ 返回", Ui.QUIET));
        back.setOnClickListener(v -> finish());
        top.addView(back);
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(Ui.badge(this, "DEVELOPER · FW WRITER", Ui.WARN));
        content.addView(top, Ui.matchWrap());
        content.addView(Ui.header(this, "九号固件写入器",
                "FIRMWARE IAP  /  DEVELOPER TEST ONLY", 26f),
                Ui.withTop(Ui.matchWrap(), this, 16));

        LinearLayout warning = Ui.card(this);
        warning.addView(Ui.text(this, "开发者测试使用", 15.5f, Ui.TEXT, true));
        warning.addView(Ui.divider(this, 12, 11));
        TextView wb = Ui.text(this,
                "本软件不是九号官方工具，不验证固件签名、真伪或车型适配性。"
                        + "写入未确认固件可能让仪表/彩屏/电机控制器/中控 ECU 变砖，甚至让车辆失去动力或安全功能。"
                        + "仅限本人车辆、封闭场地和可恢复的开发测试。每次写入都需要两次独立确认。",
                12f, Ui.SOFT_TEXT, true);
        wb.setLineSpacing(Ui.dp(this, 2), 1.06f);
        warning.addView(wb);
        content.addView(warning, Ui.withTop(Ui.matchWrap(), this, 20));

        addSection(content, "内置原厂固件 / 救砖回退（免导入 .bin）");
        addEntry(content, "救砖：NinebotDebug 全车型原厂回退（内置 · 免 .bin）",
                "已内置 15 车型方案：DIS 原厂 / 有包的 TFT 原厂 / F2z 110 兼容救砖；选择车型直接写，不需选择 .bin",
                () -> startActivity(new Intent(this, RescueActivity.class)));
        addEntry(content, "MZ3 30 闪骑 MCU 原厂回滚（内置 · 免 .bin）",
                "Version 1811 · PN Z0JKB1926GFA0799 · board 2 trans_mode=2 · 仅 4LDB 闪骑 · 两次确认",
                () -> startActivity(new Intent(this, McuStockActivity.class)));

        addSection(content, "自定义固件写入（需要导入 .bin）");
        addSection(content, "电机控制器 · MCU");
        addEntry(content, "MCU 电机控制器（自定义 .bin）",
                "board 2 · trans_mode=2 · 官方 checkCode/CRC 自算 · 128B 包 · 二次确认",
                () -> startActivity(new Intent(this, FlashActivity.class)));

        addSection(content, "仪表控制器 · DIS");
        addEntry(content, "DIS 自定义 .bin 固件",
                "board 1 · trans_mode=1 · 128B 逐包 ACK · 二次确认",
                () -> startActivity(new Intent(this, BoardFirmwareActivity.class)
                        .putExtra(BoardFirmwareActivity.EXTRA_TARGET, BoardFirmwareActivity.TARGET_DIS)));

        addSection(content, "彩屏控制器 · TFT");
        addEntry(content, "TFT 自定义 .bin 固件",
                "board 0x23 · trans_mode=5 · MD5 BEGIN · 批量 ACK / 128B 包 · 二次确认",
                () -> startActivity(new Intent(this, BoardFirmwareActivity.class)
                        .putExtra(BoardFirmwareActivity.EXTRA_TARGET, BoardFirmwareActivity.TARGET_TFT)));

        addSection(content, "中控 / VCU · ECU");
        addEntry(content, "ECU 自定义 .bin 固件",
                "board 0x09 · trans_mode=2 · 128B 补零 · CRC 后不 reset · 官方配置推导，未实车验证",
                () -> startActivity(new Intent(this, EcuFirmwareActivity.class)));

        TextView footer = Ui.text(this,
                "板级边界：MCU=0x02 trans_mode2 · DIS=0x01 trans_mode1 · TFT=0x23 trans_mode5 · "
                        + "ECU=0x09 trans_mode2（reset=false，官方配置推导，未实车验证）。"
                        + "深砖若不再广播 BLE，本 APP 无法救。",
                10.5f, Ui.DIM);
        footer.setLineSpacing(Ui.dp(this, 2), 1.05f);
        content.addView(footer, Ui.withTop(Ui.matchWrap(), this, 14));
    }

    private void addSection(LinearLayout parent, String title) {
        parent.addView(Ui.text(this, title, 14.5f, Ui.TEXT, true),
                Ui.withTop(Ui.matchWrap(), this, 18));
    }

    private void addEntry(LinearLayout parent, String title, String subtitle, Runnable action) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, title, 15f, Ui.TEXT, true));
        TextView sub = Ui.text(this, subtitle, 11f, Ui.SOFT_TEXT);
        sub.setLineSpacing(Ui.dp(this, 2), 1.05f);
        card.addView(sub, Ui.withTop(Ui.matchWrap(), this, 5));
        TextView button = Ui.button(this, "打开", Ui.SECONDARY);
        button.setOnClickListener(v -> action.run());
        card.addView(button, Ui.withTop(Ui.matchWrap(), this, 8));
        parent.addView(card, Ui.withTop(Ui.matchWrap(), this, 10));
    }
}
