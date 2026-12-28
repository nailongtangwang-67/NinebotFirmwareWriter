package com.reawork.tftpatcher;








public final class Mz3LightingMaker {
    public static final int DEFAULT_BAR_RGB = 0xFF0000FF;   
    public static final int DEFAULT_RIDE_RGB = 0xFF87CEFA;
    public static final int DEFAULT_NITRO_RGB = 0xFFFA00D9;

    private Mz3LightingMaker() {}

    






    public static byte[] build(byte[] originalLightingV1, boolean breathing,
                               int barRgb, int rideRgb, int nitroRgb) {
        F2zLightingFirmwareBuilder.ModelSpec spec =
                F2zLightingFirmwareBuilder.specForProfile("MZ3 30");
        if (spec == null) throw new IllegalStateException("缺少 MZ3 30 lighting profile");
        if (originalLightingV1 == null || originalLightingV1.length != spec.encryptedSize) {
            throw new IllegalArgumentException("MZ3 30 lighting_v1 底包大小不匹配");
        }
        barRgb = withAlpha(barRgb);
        rideRgb = withAlpha(rideRgb);
        nitroRgb = withAlpha(nitroRgb);

        F2zLightingConfig cfg = F2zLightingConfig.defaults();
        
        
        cfg.nitroSource = F2zLightingConfig.SOURCE_CUSTOM_ONLY;
        cfg.customTriggerType = F2zLightingConfig.TRIGGER_PEAK_PCT;
        cfg.powerKwWatts = 2000;
        cfg.peakPercent = 90;
        cfg.throttlePercent = 60;
        cfg.minSpeedMkmh = 5000;
        cfg.confirmDelayMs = 100;
        cfg.exitDelayMs = 250;
        cfg.followHeadlightDim = true;
        cfg.unlockSpeedDisplay25 = false;
        cfg.bootDelayMs = 5000;

        
        
        int parkMode = breathing ? F2zLightingConfig.MODE_BREATH
                : F2zLightingConfig.MODE_SOLID;
        cfg.park = new F2zLightingConfig.Zone(parkMode, 4, 3, barRgb, barRgb);
        cfg.ride = new F2zLightingConfig.Zone(
                F2zLightingConfig.MODE_DUAL_BREATH, 4, 3, rideRgb, rideRgb);
        cfg.nitro = new F2zLightingConfig.Zone(
                F2zLightingConfig.MODE_STROBE, 4, 3, nitroRgb, nitroRgb);

        byte[] encrypted = F2zLightingFirmwareBuilder.build(spec, originalLightingV1, cfg);

        
        
        F2zLightingConfig check =
                F2zLightingFirmwareBuilder.readConfigFromEncrypted(spec, encrypted);
        if (check.park.mode != parkMode || check.park.primaryRgb != barRgb
                || check.ride.primaryRgb != rideRgb || check.ride.secondRgb != rideRgb
                || check.nitro.primaryRgb != nitroRgb
                || check.nitroSource != F2zLightingConfig.SOURCE_CUSTOM_ONLY
                || check.customTriggerType != F2zLightingConfig.TRIGGER_PEAK_PCT
                || check.peakPercent != 90 || check.minSpeedMkmh != 5000
                || check.unlockSpeedDisplay25) {
            throw new IllegalStateException("自定义灯效固件回读校验失败");
        }
        return encrypted;
    }

    private static int withAlpha(int rgb) {
        return 0xFF000000 | (rgb & 0x00FFFFFF);
    }
}
