package com.nailongtangwang.firmwarewriter.data;

import android.content.Context;
import android.content.SharedPreferences;


public final class SettingsStore {
    private final SharedPreferences prefs;

    public SettingsStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences("track_settings", Context.MODE_PRIVATE);
    }

    public VehicleModel getModel() {
        return VehicleModel.fromKey(prefs.getString("model", VehicleModel.MZ330.name()));
    }

    public void setModel(VehicleModel model) {
        prefs.edit().putString("model", model.name()).apply();
    }

    public boolean isHighCurrentEnabled() {
        return prefs.getBoolean("high_current", false);
    }

    public void setHighCurrentEnabled(boolean enabled) {
        prefs.edit().putBoolean("high_current", enabled).apply();
    }

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
