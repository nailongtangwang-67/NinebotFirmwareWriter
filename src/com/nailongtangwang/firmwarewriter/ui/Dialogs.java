package com.nailongtangwang.firmwarewriter.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;


public final class Dialogs {
    private Dialogs() {}

    public static void alert(Activity activity, String title, String message) {
        show(activity, title, message, "知道了", false, null, null, null);
    }

    public static void confirm(Activity activity, String title, String message,
                               String confirmLabel, boolean danger, Runnable onConfirm) {
        show(activity, title, message, confirmLabel, danger, null, null, onConfirm);
    }

    public static void confirmChecked(Activity activity, String title, String message,
                                      String confirmLabel, boolean danger,
                                      String checkboxLabel, Runnable onConfirm) {
        show(activity, title, message, confirmLabel, danger, checkboxLabel, null, onConfirm);
    }

    private static void show(Activity activity, String title, String message,
                             String confirmLabel, boolean danger, String checkboxLabel,
                             Runnable onCancel, Runnable onConfirm) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout panel = Ui.column(activity);
        panel.setBackground(new com.nailongtangwang.firmwarewriter.ui.GlassDrawable(activity, 28f, 48, 18, 74));
        panel.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 22), Ui.dp(activity, 22), Ui.dp(activity, 20));

        TextView heading = Ui.text(activity, title, 19f, Ui.TEXT, true);
        panel.addView(heading);
        TextView body = Ui.text(activity, message, 12.5f, Ui.SOFT_TEXT);
        body.setLineSpacing(Ui.dp(activity, 3), 1.1f);
        LinearLayout.LayoutParams bodyLp = Ui.matchWrap();
        bodyLp.topMargin = Ui.dp(activity, 13);
        panel.addView(body, bodyLp);

        final CheckBox[] check = new CheckBox[1];
        if (checkboxLabel != null) {
            check[0] = Ui.check(activity, checkboxLabel);
            LinearLayout.LayoutParams checkLp = Ui.matchWrap();
            checkLp.topMargin = Ui.dp(activity, 9);
            panel.addView(check[0], checkLp);
        }

        LinearLayout buttons = Ui.row(activity);
        LinearLayout.LayoutParams buttonsLp = Ui.matchWrap();
        buttonsLp.topMargin = Ui.dp(activity, 19);
        if (onCancel != null) {
            TextView cancel = Ui.button(activity, "取消", Ui.QUIET);
            cancel.setOnClickListener(v -> {
                dialog.dismiss();
                onCancel.run();
            });
            buttons.addView(cancel, Ui.weightWrap(1f));
        } else {
            buttons.addView(new android.view.View(activity), Ui.weightWrap(1f));
        }
        TextView ok = Ui.button(activity, confirmLabel, danger ? Ui.DANGER_BUTTON : Ui.PRIMARY);
        LinearLayout.LayoutParams okLp = Ui.weightWrap(1f);
        okLp.leftMargin = Ui.dp(activity, 10);
        buttons.addView(ok, okLp);
        panel.addView(buttons, buttonsLp);
        if (check[0] != null) {
            Ui.enableButton(ok, false);
            check[0].setOnCheckedChangeListener((button, checked) -> Ui.enableButton(ok, checked));
        }
        ok.setOnClickListener(v -> {
            dialog.dismiss();
            if (onConfirm != null) onConfirm.run();
        });
        dialog.setContentView(panel, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        Ui.dialogWindow(activity, dialog);
    }
}
