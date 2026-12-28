package com.reawork.tftpatcher;

import java.nio.file.Files;
import java.nio.file.Paths;

/** JVM check for the in-app custom-color MZ3 30 lighting firmware maker. */
public final class LightingMakerJvmTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        byte[] base = Files.readAllBytes(Paths.get(args[0]));
        check(base.length == 420128, "lighting_v1 base size");
        F2zLightingFirmwareBuilder.ModelSpec spec =
                F2zLightingFirmwareBuilder.specForProfile("MZ3 30");
        check(spec != null, "MZ3 30 profile");

        byte[] solid = Mz3LightingMaker.build(base, false,
                Mz3LightingMaker.DEFAULT_BAR_RGB,
                Mz3LightingMaker.DEFAULT_RIDE_RGB,
                Mz3LightingMaker.DEFAULT_NITRO_RGB);
        check(solid.length == 420128, "solid output length");
        F2zLightingConfig c = F2zLightingFirmwareBuilder.readConfigFromEncrypted(spec, solid);
        check(c.park.mode == F2zLightingConfig.MODE_SOLID, "unchecked breathing = solid park");
        check(c.park.primaryRgb == 0xFF0000FF, "default standby = original blue #0000FF");
        check(c.ride.primaryRgb == 0xFF87CEFA && c.ride.secondRgb == 0xFF87CEFA,
                "default ride color");
        check(c.nitro.primaryRgb == 0xFFFA00D9, "default nitro color");
        check(c.nitroSource == F2zLightingConfig.SOURCE_CUSTOM_ONLY,
                "nitro source must stay custom-only");
        check(c.customTriggerType == F2zLightingConfig.TRIGGER_PEAK_PCT,
                "custom trigger = peak percent");
        check(c.peakPercent == 90, "peak percent 90");
        check(c.minSpeedMkmh == 5000, "min speed 5.0 km/h");
        check(!c.unlockSpeedDisplay25, "speed display stays stock");

        byte[] breathing = Mz3LightingMaker.build(base, true,
                0xFF112233, 0xFF445566, 0xFF778899);
        check(breathing.length == 420128, "breathing output length");
        F2zLightingConfig b = F2zLightingFirmwareBuilder.readConfigFromEncrypted(spec, breathing);
        check(b.park.mode == F2zLightingConfig.MODE_BREATH, "checked breathing = breath park");
        check(b.park.primaryRgb == 0xFF112233, "custom standby color");
        check(b.ride.primaryRgb == 0xFF445566 && b.ride.secondRgb == 0xFF445566,
                "custom ride color");
        check(b.nitro.primaryRgb == 0xFF778899, "custom nitro color");
        check(b.nitroSource == F2zLightingConfig.SOURCE_CUSTOM_ONLY
                && b.customTriggerType == F2zLightingConfig.TRIGGER_PEAK_PCT
                && b.peakPercent == 90 && b.minSpeedMkmh == 5000
                && !b.unlockSpeedDisplay25, "fixed trigger config in breathing output");
        check(!java.util.Arrays.equals(java.util.Arrays.copyOf(solid, 64),
                java.util.Arrays.copyOf(breathing, 64)), "color selection changes ciphertext");
        System.out.println("ALL LIGHTING MAKER JVM TESTS PASSED");
    }
}
