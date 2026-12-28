package com.nailongtangwang.firmwarewriter.data;

import java.util.Locale;


public enum VehicleModel {
    MZ330("Mz3 30", "Mz3 30（车辆识别码前缀 4LDA）· 需实车校验"),
    MZ330_FLASH("Mz3 30 闪骑", "Mz3 30 闪骑（车辆识别码前缀 4LDB）· 需实车校验");

    public final String label;
    public final String hint;

    VehicleModel(String label, String hint) {
        this.label = label;
        this.hint = hint;
    }

    public static VehicleModel fromKey(String key) {
        if (key == null) return MZ330;
        String normalized = key.trim().toUpperCase(Locale.ROOT);
        for (VehicleModel model : values()) {
            if (model.name().equals(normalized)) return model;
        }
        return MZ330;
    }
}
