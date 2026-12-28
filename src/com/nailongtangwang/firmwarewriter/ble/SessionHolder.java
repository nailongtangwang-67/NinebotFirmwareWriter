package com.nailongtangwang.firmwarewriter.ble;


public final class SessionHolder {
    private static VehicleSession active;
    private SessionHolder() {}

    public static void set(VehicleSession session) { active = session; }
    public static VehicleSession get() { return active; }

    public static void clear(VehicleSession ifThis) {
        if (active == ifThis) active = null;
    }
}
