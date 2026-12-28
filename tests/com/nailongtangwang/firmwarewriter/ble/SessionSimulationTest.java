package com.nailongtangwang.firmwarewriter.ble;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Comparator;
import java.util.PriorityQueue;

/**
 * JVM-only protocol and state-machine test. No Android class is loaded here;
 * a synthetic peer speaks the same Enc2 frames as the public reference.
 */
public final class SessionSimulationTest {
    private static final String NAME = "TEST1234567890";
    private static final byte[] CHALLENGE = {
            0x10, 0x20, 0x30, 0x40, 0x50, 0x60, 0x70, 0x11,
            0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0x18, 0x19
    };

    public static void main(String[] args) throws Exception {
        testProtocolRoundTrip();
        testRegisterFrames();
        testNitroFrames();
        testFirmwareFrames();
        testSession(false, null, 65, 70);
        testSession(true, Protocol.hex("00112233445566778899AABBCCDDEEFF"), 55, 60);
        testNitroFlow();
        testNitroLightFallback();
        testFirmwareFlashFlow();
        testDisFirmwareFrames();
        testDisFirmwareFlashFlow();
        testTftFirmwareFrames();
        testTftFirmwareFlow();
        testEcuFirmwareFrames();
        testEcuFirmwareFlow();
        testWrongKeyTimesOut();
        System.out.println("ALL SESSION SIMULATION TESTS PASSED");
    }

    private static void testProtocolRoundTrip() {
        Protocol a = new Protocol(NAME);
        Protocol b = new Protocol(NAME);
        a.session(new byte[16]);
        b.session(new byte[16]);
        byte[] inner = Protocol.hex("5AA5013E0101A602");
        byte[] sealed = a.seal(inner);
        byte[] opened = b.open(sealed);
        check(Arrays.equals(inner, opened), "session open mismatch");
        byte[] reply = Protocol.hex("5AA5013E04A64100");
        byte[] sealedReply = b.seal(reply);
        check(Arrays.equals(reply, a.open(sealedReply)), "session reply mismatch");
        check(a.open(sealed) == null, "replay should be rejected");
        byte[] tampered = sealed.clone();
        tampered[5] ^= 1;
        Protocol c = new Protocol(NAME);
        c.session(new byte[16]);
        check(c.open(tampered) == null, "tamper should be rejected");
    }

    private static void testRegisterFrames() {
        byte[] write = CurrentRegister.write(65);
        check(Arrays.equals(write, Protocol.hex("5AA5023E0102A64100")), "current write frame");
        check(CurrentRegister.parse(Protocol.hex("5AA501013E04A64100")) == null,
                "malformed register frame should not parse");
        // Eight-byte response with prefix 5AA501013E04A6.
        byte[] response = new byte[] {
                0x5A, (byte) 0xA5, 0x01, 0x01, 0x3E, 0x04, (byte) 0xA6, 0x41
        };
        check(Integer.valueOf(65).equals(CurrentRegister.parse(response)), "current parse 65");
        byte[] telemetry = new byte[] {
                0x5A, (byte) 0xA5, 0x02, 0x01, 0x3E, 0x04, (byte) 0xB1, (byte) 0x84, 0x1D
        };
        check(Integer.valueOf(7556).equals(TelemetryField.VOLTS.parse(telemetry)), "voltage parse");
    }

    private static void testNitroFrames() {
        check(Arrays.equals(NitroRegister.readCtlBool(),
                Protocol.hex("5AA5013E01018402")), "rCTLBool frame");
        check(Arrays.equals(NitroRegister.readGear(1),
                Protocol.hex("5AA5013E02012220")), "rGearData1 frame");
        check(Arrays.equals(NitroRegister.readGear(2),
                Protocol.hex("5AA5013E02013A20")), "rGearData2 frame");
        check(Arrays.equals(NitroRegister.readFlAplStatus(),
                Protocol.hex("5AA5013E22017912")), "rFLAPL_Status frame");
        check(Arrays.equals(NitroRegister.writeCtlBool(0x2000),
                Protocol.hex("5AA5023E0103840020")), "setCTLBool frame");
        check(Arrays.equals(NitroRegister.writeLightEffectNitro(true),
                Protocol.hex("5AA5043E22067908000800")), "nitro light on frame");
        check(Arrays.equals(NitroRegister.writeLightEffectNitro(false),
                Protocol.hex("5AA5043E22067908000000")), "nitro light off frame");

        byte[] block = new byte[32];
        for (int i = 0; i < block.length; i++) block[i] = (byte) i;
        byte[] on = NitroRegister.withGearNitro(block, true);
        check(on[28] == 1 && on[29] == 0 && on[0] == 0 && on[31] == 31,
                "withGearNitro must only change offset 28-29");
        check(Arrays.equals(Arrays.copyOf(NitroRegister.writeGear(1, on), 7),
                Protocol.hex("5AA5203E020222")), "wGearData1 prefix");
        byte[] ctlResponse = Protocol.hex("5AA502013E04840020");
        check(Integer.valueOf(0x2000).equals(NitroRegister.parseCtlBool(ctlResponse)),
                "rCTLBool parse");
        // Real MCU response captured from the 3.7 BLE log: id=2 (not DIS id=1).
        byte[] realGearResponse = Protocol.hex(
                "5AA520023E0422640A6414641E64286432643C64466450645A6464000064000200020001006400");
        byte[] parsedGear = NitroRegister.parseGearBlock(realGearResponse, 1);
        check(parsedGear != null && parsedGear.length == 32, "real MCU block response id=2 parse");
        check(NitroRegister.isGearNitroOn(parsedGear), "real block offset28-29 is 01 00");
        byte[] wrongId = realGearResponse.clone();
        wrongId[3] = 1;
        check(NitroRegister.parseGearBlock(wrongId, 1) == null,
                "MCU response with DIS id must not parse");
        byte[] lightResponse = new byte[7 + 18];
        lightResponse[0] = 0x5A;
        lightResponse[1] = (byte) 0xA5;
        lightResponse[2] = 18;
        lightResponse[3] = (byte) NitroRegister.FL_APL_RESPONSE_ID;
        lightResponse[4] = 0x3E;
        lightResponse[5] = 4;
        lightResponse[6] = (byte) NitroRegister.FL_APL_STATUS_INDEX;
        lightResponse[7] = 8;
        check(Boolean.TRUE.equals(NitroRegister.parseLightEffectNitro(lightResponse)),
                "FL-APL response id=34 parse");
        lightResponse[3] = 1;
        check(NitroRegister.parseLightEffectNitro(lightResponse) == null,
                "FL-APL response with DIS id must not parse");
        check(NitroRegister.isNitrogenModeOn(0x2001), "nitro bit13");
        check(!NitroRegister.isNitrogenModeOn(0x0001), "other bit must not look like nitro");
        check(NitroRegister.setNitrogenMode(0x0001, true) == 0x2001, "set nitro bit preserves other bits");
        check(NitroRegister.setNitrogenMode(0x2001, false) == 0x0001, "clear nitro preserves other bits");
    }

    private static void testNitroFlow() {
        Clock clock = new Clock();
        byte[] key = Protocol.hex("00112233445566778899AABBCCDDEEFF");
        Peer peer = new Peer(clock, true, key);
        peer.ctlBool = 0x0001;
        FakeTransport link = new FakeTransport(clock, peer);
        peer.client = link;
        final String[] last = new String[] {""};
        VehicleSession session = new VehicleSession(NAME, key, link, new DisposableTimer(clock),
                new VehicleSession.Callback() {
                    @Override public void onSessionUpdate(VehicleSession s) { last[0] = s.getMessage(); }
                    @Override public void onSessionClosed(String message) { last[0] = message; }
                });
        session.connect();
        clock.run(30000);
        check(session.isReady(), "nitro test session not ready: " + last[0]);

        session.readNitroState();
        clock.run(clock.now + 30000);
        check(session.isReady(), "nitro snapshot not complete: " + last[0]);
        check(Boolean.FALSE.equals(session.getNitroCtlOn()), "initial ctl false");
        check(Boolean.FALSE.equals(session.getNitroGearOn(1)), "initial x1 false");
        check(Boolean.FALSE.equals(session.getNitroGearOn(2)), "initial x2 false");
        check(session.getNitroLightEffectOn() == null,
                "snapshot must not read the old FL-APL light effect");
        check(Integer.valueOf(0x2000).equals(session.getNitroSupportWord()),
                "app_0x8a should be read before nitro status: " + session.getNitroSupportWord());
        check(last[0].contains("已读取"), "snapshot message: " + last[0]);

        int flAplBefore = peer.flAplStatus;
        session.applyTrackNitro(1, true);
        clock.run(clock.now + 30000);
        check(session.isReady(), "nitro on not complete: " + last[0]);
        check(peer.ctlBool == 0x2001, "ctl bit13 set, other bit preserved: " + peer.ctlBool);
        check(peer.gear1[28] == 1 && peer.gear1[29] == 0, "x1 nitro offset set");
        check(peer.gear2[28] == 0, "x2 must not change when enabling x1");
        check(peer.flAplStatus == flAplBefore,
                "track nitro must not read or write the old FL-APL light");
        check(Boolean.TRUE.equals(session.getNitroCtlOn())
                && Boolean.TRUE.equals(session.getNitroGearOn(1)), "nitro state true");
        check(last[0].contains("回读通过"), "nitro on message: " + last[0]);

        session.applyTrackNitro(1, false);
        clock.run(clock.now + 30000);
        check(session.isReady(), "nitro off not complete: " + last[0]);
        check(peer.ctlBool == 0x0001, "ctl bit13 cleared, other bit preserved");
        check(peer.gear1[28] == 0, "x1 nitro cleared");
        check(peer.flAplStatus == flAplBefore,
                "closing track nitro must not touch the old FL-APL light");
        check(last[0].contains("回读通过"), "nitro off message: " + last[0]);

        session.applyTrackNitro(2, true);
        clock.run(clock.now + 30000);
        check(session.isReady(), "x2 nitro on not complete: " + last[0]);
        check(peer.gear2[28] == 1 && peer.gear2[29] == 0, "x2 nitro set");
        check(peer.gear1[28] == 0, "x1 stays off while enabling x2");
        check(session.getNitroGearOn(2) == Boolean.TRUE, "x2 readback true");

        peer.ignoreGearWrites = true;
        session.applyTrackNitro(2, false);
        clock.run(clock.now + 30000);
        check(session.isReady(), "mismatch must return to READY: " + last[0]);
        check(peer.gear2[28] == 1, "peer should keep x2 on when write ignored");
        check(last[0].contains("回读不一致"), "mismatch message expected: " + last[0]);

        // Independent light-effect switch must not touch CTL bit or gear blocks.
        boolean ctlBefore = NitroRegister.isNitrogenModeOn(peer.ctlBool);
        byte[] gear2Before = peer.gear2.clone();
        session.applyNitroLight(false);
        clock.run(clock.now + 30000);
        check(session.isReady(), "independent light off not complete: " + last[0]);
        check((peer.flAplStatus & 8) == 0, "independent light off clears bit3");
        check(NitroRegister.isNitrogenModeOn(peer.ctlBool) == ctlBefore,
                "independent light must not change CTL bit13");
        check(Arrays.equals(peer.gear2, gear2Before),
                "independent light must not change gear block");
        check(last[0].contains("氮气灯效已关闭并回读通过"), "light-only message: " + last[0]);
        session.applyNitroLight(true);
        clock.run(clock.now + 30000);
        check(session.isReady(), "independent light on not complete: " + last[0]);
        check((peer.flAplStatus & 8) != 0, "independent light on sets bit3");
        check(last[0].contains("氮气灯效已开启并回读通过"), "light-only on message: " + last[0]);
        session.close("nitro test complete");
    }

    private static void testNitroLightFallback() {
        Clock clock = new Clock();
        byte[] key = Protocol.hex("00112233445566778899AABBCCDDEEFF");
        Peer peer = new Peer(clock, true, key);
        FakeTransport link = new FakeTransport(clock, peer);
        peer.client = link;
        peer.ignoreLightStatusLong = true;
        final String[] last = new String[] {""};
        VehicleSession session = new VehicleSession(NAME, key, link, new DisposableTimer(clock),
                new VehicleSession.Callback() {
                    @Override public void onSessionUpdate(VehicleSession s) { last[0] = s.getMessage(); }
                    @Override public void onSessionClosed(String message) { last[0] = message; }
                });
        session.connect();
        clock.run(30000);
        check(session.isReady(), "fallback test session not ready: " + last[0]);
        session.applyNitroLight(true);
        clock.run(clock.now + 30000);
        check(session.isReady(), "short-status fallback did not finish: " + last[0]);
        check((peer.flAplStatus & 8) != 0, "short-status fallback should still write light bit");
        check(last[0].contains("氮气灯效已开启并回读通过"),
                "short-status fallback should succeed via 2B read: " + last[0]);
        session.close("nitro fallback test complete");

        // No 18B or 2B status replies, but the FL-APL board answers version:
        // 3.10 must still send the official setFL-APLStatus and say readback is unconfirmed.
        Clock clock2 = new Clock();
        Peer peer2 = new Peer(clock2, true, key);
        FakeTransport link2 = new FakeTransport(clock2, peer2);
        peer2.client = link2;
        peer2.ignoreLightStatusLong = true;
        peer2.ignoreLightStatusShort = true;
        peer2.respondFlAplVersion = true;
        final String[] last2 = new String[] {""};
        VehicleSession session2 = new VehicleSession(NAME, key, link2, new DisposableTimer(clock2),
                new VehicleSession.Callback() {
                    @Override public void onSessionUpdate(VehicleSession s) { last2[0] = s.getMessage(); }
                    @Override public void onSessionClosed(String message) { last2[0] = message; }
                });
        session2.connect();
        clock2.run(30000);
        check(session2.isReady(), "version fallback session not ready: " + last2[0]);
        session2.applyNitroLight(true);
        clock2.run(clock2.now + 30000);
        check(session2.isReady(), "version fallback did not finish: " + last2[0]);
        check((peer2.flAplStatus & 8) != 0, "version fallback should still send setFL-APLStatus");
        check(last2[0].contains("写入未确认，请目视确认"),
                "version fallback must not claim readback success: " + last2[0]);
        session2.close("nitro version fallback test complete");
    }

    private static void testFirmwareFrames() {
        byte[] sample = new byte[] {0x01, (byte) 0xFF};
        check(FirmwareImage.checkCode(sample) == 4369, "official checkCode formula");
        check(FirmwareImage.crc(sample) == -257, "official CRC formula");
        check("FFFFFEFF".equals(FirmwareImage.crcHex(-257)), "crc hex");
        check(Arrays.equals(FirmwareIap.begin(512),
                Protocol.hex("5AA5043E02070000020000")), "iapBegin frame");
        byte[] zeros = new byte[128];
        byte[] write0 = FirmwareIap.writeChunk(0, zeros);
        check(write0.length == 135, "iapWrite frame length");
        check(Arrays.equals(Arrays.copyOf(write0, 7),
                Protocol.hex("5AA5803E020800")), "iapWrite prefix/index0");
        check(FirmwareIap.writeChunk(257, zeros)[6] == 1, "iapWrite index masked to byte");
        check(Arrays.equals(FirmwareIap.crc(0x12345678),
                Protocol.hex("5AA5043E02090078563412")), "iapCRC frame");
        check(Arrays.equals(FirmwareIap.reset(),
                Protocol.hex("5AA5003E020A00")), "iapReset frame");
        FirmwareIap.Ack ack = FirmwareIap.parseAck(
                Protocol.hex("5AA502023E0B000100"));
        check(ack != null && ack.resultCode == 0 && ack.successIndex == 1, "IAP ACK parse");
        FirmwareIap.Ack bad = FirmwareIap.parseAck(
                Protocol.hex("5AA502023E0B030100"));
        check(bad != null && bad.resultCode == 3, "IAP error ACK result");
        FirmwareIap.Ack shortEmptyDataAck = FirmwareIap.parseAck(
                Protocol.hex("5AA500023E0B00"));
        check(shortEmptyDataAck != null && shortEmptyDataAck.resultCode == 0
                && shortEmptyDataAck.successIndex == 0,
                "short IAP ACK with empty data must parse (official getShortAt=0)");
    }

    private static void testFirmwareFlashFlow() {
        Clock clock = new Clock();
        byte[] key = Protocol.hex("00112233445566778899AABBCCDDEEFF");
        Peer peer = new Peer(clock, true, key);
        FakeTransport link = new FakeTransport(clock, peer);
        peer.client = link;
        final String[] last = new String[] {""};
        VehicleSession session = new VehicleSession(NAME, key, link, new DisposableTimer(clock),
                new VehicleSession.Callback() {
                    @Override public void onSessionUpdate(VehicleSession s) { last[0] = s.getMessage(); }
                    @Override public void onSessionClosed(String message) { last[0] = message; }
                });
        session.connect();
        clock.run(30000);
        check(session.isReady(), "flash test session not ready: " + last[0]);

        byte[] image = new byte[300];
        for (int i = 0; i < image.length; i++) image[i] = (byte) ((i * 37 + 11) & 255);
        session.startFirmwareFlash(image);
        clock.run(clock.now + 120000);
        check(session.isReady(), "firmware flash not complete: " + last[0]);
        check(peer.iapTotal == image.length, "iapBegin total length");
        check(peer.iapBytes.length == 384, "IAP writes 3 x 128B chunks");
        check(Arrays.equals(Arrays.copyOf(peer.iapBytes, image.length), image),
                "IAP received plain image exactly (after zero padding)");
        for (int i = image.length; i < peer.iapBytes.length; i++) {
            check(peer.iapBytes[i] == 0, "last chunk must be zero padded");
        }
        check(peer.iapCrc == FirmwareImage.crc(image), "IAP CRC value sent");
        check(peer.iapReset, "IAP reset command sent");
        check(session.getFlashBytesSent() == image.length, "flash progress reached total");
        check(last[0].contains("固件写入完成"), "flash completion message: " + last[0]);

        // A device error result must stop the flash and not report success.
        peer.iapFailChunk = 1;
        peer.iapFailResult = 3;
        peer.iapReset = false;
        peer.iapBytes = new byte[0];
        session.startFirmwareFlash(image);
        clock.run(clock.now + 120000);
        check(session.isReady(), "failed flash should return to READY: " + last[0]);
        check(last[0].contains("IAP 返回结果码 3"), "flash error result message: " + last[0]);
        check(peer.iapBytes.length == 128, "failed flash stopped after first chunk");
        check(!peer.iapReset, "failed flash must not send reset");
        session.close("firmware flash test complete");
    }

    private static void testDisFirmwareFrames() {
        check(DisFirmwareIap.packetCount(300) == 3, "DIS packet count");
        check(Arrays.equals(DisFirmwareIap.begin(512),
                Protocol.hex("5AA5043E01070000020000")), "DIS iapBegin frame");
        byte[] pkt = new byte[128];
        byte[] w0 = DisFirmwareIap.write(0, pkt);
        check(w0.length == 135 && Arrays.equals(Arrays.copyOf(w0, 7),
                Protocol.hex("5AA5803E010800")), "DIS iapWrite frame");
        check(DisFirmwareIap.write(257, pkt)[6] == 1, "DIS iapWrite index wraps");
        check(Arrays.equals(DisFirmwareIap.crc(0x12345678),
                Protocol.hex("5AA5043E01090078563412")), "DIS iapCRC frame");
        check(Arrays.equals(DisFirmwareIap.reset(),
                Protocol.hex("5AA5003E010A00")), "DIS iapReset frame");
        DisFirmwareIap.Ack ack = DisFirmwareIap.parseAck(Protocol.hex("5AA500013E0B00"));
        check(ack != null && ack.status == 0, "DIS ACK status0");
        DisFirmwareIap.Ack resend = DisFirmwareIap.parseAck(Protocol.hex("5AA500013E0B05"));
        check(resend != null && resend.status == 5, "DIS ACK status5");
        check(DisFirmwareIap.parseAck(Protocol.hex("5AA500023E0B00")) == null,
                "MCU board2 ACK must not parse as DIS ACK");
        byte[] image = new byte[300];
        for (int i = 0; i < image.length; i++) image[i] = (byte) (i * 7 + 1);
        byte[] last = DisFirmwareIap.packet(image, 2);
        check(Arrays.equals(Arrays.copyOf(last, 44),
                Arrays.copyOfRange(image, 256, 300)), "DIS last packet data");
        for (int i = 44; i < 128; i++) check(last[i] == 0, "DIS last packet zero padding");
    }

    private static void testDisFirmwareFlashFlow() {
        Clock clock = new Clock();
        byte[] key = Protocol.hex("00112233445566778899AABBCCDDEEFF");
        Peer peer = new Peer(clock, true, key);
        FakeTransport link = new FakeTransport(clock, peer);
        peer.client = link;
        final String[] last = new String[] {""};
        VehicleSession session = new VehicleSession(NAME, key, link, new DisposableTimer(clock),
                new VehicleSession.Callback() {
                    @Override public void onSessionUpdate(VehicleSession s) { last[0] = s.getMessage(); }
                    @Override public void onSessionClosed(String message) { last[0] = message; }
                });
        session.connect();
        clock.run(30000);
        check(session.isReady(), "DIS test session not ready: " + last[0]);
        byte[] image = new byte[300];
        for (int i = 0; i < image.length; i++) image[i] = (byte) ((i * 41 + 3) & 255);
        session.startDisFirmware(image);
        clock.run(clock.now + 120000);
        check(session.isReady(), "DIS flash not complete: " + last[0]);
        check(peer.disTotal == image.length, "DIS iapBegin length");
        check(peer.disBytes.length == 384, "DIS writes 3 x 128B packets");
        check(Arrays.equals(Arrays.copyOf(peer.disBytes, image.length), image),
                "DIS firmware payload exact");
        for (int i = image.length; i < 384; i++) check(peer.disBytes[i] == 0, "DIS trailing pad zero");
        check(peer.disCrc == FirmwareImage.crc(image), "DIS CRC value");
        check(peer.disReset, "DIS reset command sent");
        check(session.getDisSent() == image.length, "DIS progress total");
        check(last[0].contains("DIS IAP 完成"), "DIS success message: " + last[0]);

        peer.disFailPacket = 1;
        peer.disFailStatus = 2;
        peer.disReset = false;
        session.startDisFirmware(image);
        clock.run(clock.now + 120000);
        check(session.isReady(), "DIS failed flash returns READY: " + last[0]);
        check(last[0].contains("DIS IAP 写入失败 status=2"), "DIS error message: " + last[0]);
        check(peer.disBytes.length == 128, "DIS failed flash stopped after first packet");
        check(!peer.disReset, "DIS failed flash must not send reset");
        session.close("DIS flash test complete");
    }

    private static void testSession(boolean manual, byte[] key, int initial, int target) {
        Clock clock = new Clock();
        Peer peer = new Peer(clock, manual, key);
        peer.current = initial;
        FakeTransport link = new FakeTransport(clock, peer);
        peer.client = link;
        DisposableTimer timer = new DisposableTimer(clock);
        final String[] last = new String[] {""};
        VehicleSession.Callback callback = new VehicleSession.Callback() {
            @Override public void onSessionUpdate(VehicleSession session) {
                last[0] = session.getMessage();
            }

            @Override public void onSessionClosed(String message) {
                last[0] = message;
            }
        };
        VehicleSession session = new VehicleSession(NAME, key, link, timer, callback);
        session.connect();
        clock.run(30000);
        check(session.isReady(), "session not ready: " + last[0]);
        check(Integer.valueOf(initial).equals(session.getAmps()), "initial amps: " + session.getAmps());
        check(Integer.valueOf(7556).equals(session.getVolts()), "voltage: " + session.getVolts());
        check(Integer.valueOf(82).equals(session.getBattery()), "battery: " + session.getBattery());

        session.applyCurrent(target);
        clock.run(clock.now + 5000);
        check(session.isReady(), "write did not finish: " + last[0]);
        check(Integer.valueOf(target).equals(session.getAmps()), "readback not new target: " + session.getAmps());
        check(last[0].contains("回读核对"), "unexpected write result: " + last[0]);
        session.close("test complete");
        check(link.closed, "transport should close");
    }

    private static void testEcuFirmwareFrames() {
        check(Arrays.equals(EcuFirmwareIap.begin(512), Protocol.hex("5AA5043E09070000020000")),
                "ECU begin frame board9");
        byte[] chunk = new byte[128];
        check(Arrays.equals(Arrays.copyOf(EcuFirmwareIap.writeChunk(0, chunk), 7),
                Protocol.hex("5AA5803E090800")), "ECU write frame board9");
        check(EcuFirmwareIap.writeChunk(257, chunk)[6] == 1, "ECU index masks to byte");
        check(Arrays.equals(EcuFirmwareIap.crc(0x12345678),
                Protocol.hex("5AA5043E09090078563412")), "ECU CRC frame board9");
        byte[] ackFrame = new byte[9];
        ackFrame[0] = 0x5A; ackFrame[1] = (byte) 0xA5; ackFrame[2] = 2;
        ackFrame[3] = 9; ackFrame[4] = 0x3E; ackFrame[5] = 11; ackFrame[6] = 0;
        ackFrame[7] = 3; ackFrame[8] = 0;
        EcuFirmwareIap.Ack ack = EcuFirmwareIap.parseAck(ackFrame);
        check(ack != null && ack.resultCode == 0 && ack.successIndex == 3, "ECU ACK index");
        check(EcuFirmwareIap.parseAck(Protocol.hex("5AA500013E0B00")) == null,
                "DIS ACK must not parse as ECU ACK");
    }

    private static void testEcuFirmwareFlow() {
        Clock clock = new Clock();
        byte[] key = Protocol.hex("00112233445566778899AABBCCDDEEFF");
        Peer peer = new Peer(clock, true, key);
        FakeTransport link = new FakeTransport(clock, peer);
        peer.client = link;
        final String[] last = new String[] {""};
        VehicleSession session = new VehicleSession(NAME, key, link, new DisposableTimer(clock),
                new VehicleSession.Callback() {
                    @Override public void onSessionUpdate(VehicleSession s) { last[0] = s.getMessage(); }
                    @Override public void onSessionClosed(String message) { last[0] = message; }
                });
        session.connect();
        clock.run(30000);
        check(session.isReady(), "ECU test session not ready: " + last[0]);
        byte[] image = new byte[300];
        for (int i = 0; i < image.length; i++) image[i] = (byte) ((i * 53 + 11) & 255);
        session.startEcuFirmware(image);
        clock.run(clock.now + 120000);
        check(session.isReady(), "ECU flash not complete: " + last[0]);
        check(peer.ecuBytes.length == 384, "ECU writes 3 x 128B packets");
        check(Arrays.equals(Arrays.copyOf(peer.ecuBytes, image.length), image),
                "ECU firmware payload exact");
        for (int i = image.length; i < 384; i++) check(peer.ecuBytes[i] == 0, "ECU trailing pad zero");
        check(peer.ecuCrc == FirmwareImage.crc(image), "ECU CRC value");
        check(!peer.ecuReset, "ECU reset=false: must not send reset");
        check(session.getEcuSent() == image.length, "ECU progress total");
        check(last[0].contains("ECU IAP 完成"), "ECU success message: " + last[0]);
        session.close("ECU flash test complete");
    }

    private static byte[] tftAck(int status, byte[] payload) {
        byte[] out = new byte[7 + payload.length];
        out[0] = 0x5A;
        out[1] = (byte) 0xA5;
        out[2] = (byte) payload.length;
        out[3] = (byte) TftFirmwareIap.BOARD_ID;
        out[4] = 0x3E;
        out[5] = (byte) TftFirmwareIap.CMD_ACK;
        out[6] = (byte) status;
        System.arraycopy(payload, 0, out, 7, payload.length);
        return out;
    }

    private static void testTftFirmwareFrames() {
        check(TftFirmwareIap.packetCount(300) == 3, "TFT packet count");
        byte[] md5 = new byte[16];
        for (int i = 0; i < md5.length; i++) md5[i] = (byte) (0x10 + i);
        byte[] begin = TftFirmwareIap.begin(300, md5);
        check(begin.length == 27, "TFT begin length");
        check(Arrays.equals(Arrays.copyOf(begin, 7), Protocol.hex("5AA5143E230700")),
                "TFT begin header");
        check(TftFirmwareIap.readIntLe(begin, 7) == 300, "TFT begin length LE");
        check(Arrays.equals(Arrays.copyOfRange(begin, 11, 27), md5), "TFT MD5 payload");
        byte[] w = TftFirmwareIap.write(0x12, new byte[128]);
        check(w.length == 135 && Arrays.equals(Arrays.copyOf(w, 7),
                Protocol.hex("5AA5803E230812")), "TFT write frame");
        check(Arrays.equals(TftFirmwareIap.crc(0x12345678),
                Protocol.hex("5AA5043E23090078563412")), "TFT CRC frame");
        check(Arrays.equals(TftFirmwareIap.reset(), Protocol.hex("5AA5003E230A00")),
                "TFT reset frame");
        TftFirmwareIap.Ack ack = TftFirmwareIap.parseAck(
                tftAck(0, new byte[] {0x03, 0, 0, 0}));
        check(ack != null && ack.status == 0 && TftFirmwareIap.readIntLe(ack.payload, 0) == 3,
                "TFT ACK payload/index");
        check(TftFirmwareIap.parseAck(Protocol.hex("5AA500013E0B00")) == null,
                "DIS board1 ACK must not parse as TFT ACK");
    }

    private static void testTftFirmwareFlow() throws Exception {
        Clock clock = new Clock();
        byte[] key = Protocol.hex("00112233445566778899AABBCCDDEEFF");
        Peer peer = new Peer(clock, true, key);
        peer.tftResponseCount = 4;
        FakeTransport link = new FakeTransport(clock, peer);
        peer.client = link;
        final String[] last = new String[] {""};
        VehicleSession session = new VehicleSession(NAME, key, link, new DisposableTimer(clock),
                new VehicleSession.Callback() {
                    @Override public void onSessionUpdate(VehicleSession s) { last[0] = s.getMessage(); }
                    @Override public void onSessionClosed(String message) { last[0] = message; }
                });
        session.connect();
        clock.run(30000);
        check(session.isReady(), "TFT test session not ready: " + last[0]);
        byte[] image = new byte[600];
        for (int i = 0; i < image.length; i++) image[i] = (byte) ((i * 29 + 7) & 255);
        session.startTftFirmware(image);
        clock.run(clock.now + 120000);
        check(session.isReady(), "TFT flash not complete: " + last[0]);
        check(peer.tftTotal == image.length, "TFT begin length");
        check(Arrays.equals(peer.tftBytes, image), "TFT payload exact");
        check(Arrays.equals(peer.tftMd5, MessageDigest.getInstance("MD5").digest(image)),
                "TFT begin MD5");
        check(peer.tftCrc == FirmwareImage.crc(image), "TFT CRC value");
        check(peer.tftReset, "TFT reset command sent");
        check(peer.tftAckBatches == 2, "TFT batched ACK count (4 + last), got " + peer.tftAckBatches);
        check(session.getTftSent() == image.length, "TFT progress total");
        check(last[0].contains("TFT IAP 完成"), "TFT success message: " + last[0]);
        session.close("TFT flash test complete");
    }

    private static void testWrongKeyTimesOut() {
        Clock clock = new Clock();
        byte[] serverKey = Protocol.hex("00112233445566778899AABBCCDDEEFF");
        byte[] clientKey = Protocol.hex("FFEEDDCCBBAA99887766554433221100");
        Peer peer = new Peer(clock, true, serverKey);
        FakeTransport link = new FakeTransport(clock, peer);
        peer.client = link;
        final String[] last = new String[] {""};
        VehicleSession session = new VehicleSession(NAME, clientKey, link, new DisposableTimer(clock),
                new VehicleSession.Callback() {
                    @Override public void onSessionUpdate(VehicleSession s) {
                        last[0] = s.getMessage();
                    }

                    @Override public void onSessionClosed(String message) {
                        last[0] = message;
                    }
                });
        session.connect();
        clock.run(30000);
        check(!session.isReady(), "wrong key must not become ready");
        check(last[0].contains("认证超时") || last[0].contains("检查密钥"), "wrong key message: " + last[0]);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class Clock {
        private long now;
        private long seq;
        private final PriorityQueue<Task> queue = new PriorityQueue<>(
                Comparator.comparingLong((Task t) -> t.time).thenComparingLong(t -> t.seq));

        void post(long delay, Runnable runnable) {
            queue.add(new Task(now + Math.max(0, delay), seq++, runnable));
        }

        void run(long until) {
            while (!queue.isEmpty() && queue.peek().time <= until) {
                Task task = queue.poll();
                now = task.time;
                task.runnable.run();
            }
            now = Math.max(now, until);
        }
    }

    private static final class Task {
        final long time;
        final long seq;
        final Runnable runnable;

        Task(long time, long seq, Runnable runnable) {
            this.time = time;
            this.seq = seq;
            this.runnable = runnable;
        }
    }

    private static final class DisposableTimer implements Timer {
        private final Clock clock;
        private int generation;

        DisposableTimer(Clock clock) {
            this.clock = clock;
        }

        @Override
        public void schedule(long delayMillis, Runnable action) {
            final int expected = generation;
            clock.post(delayMillis, () -> {
                if (expected == generation) action.run();
            });
        }

        @Override
        public void clear() {
            generation++;
        }
    }

    private static final class FakeTransport implements Transport {
        final Clock clock;
        final Peer peer;
        Listener listener;
        boolean closed;

        FakeTransport(Clock clock, Peer peer) {
            this.clock = clock;
            this.peer = peer;
        }

        @Override
        public void connect(Listener listener) {
            this.listener = listener;
            clock.post(1, () -> {
                if (!closed) listener.connected();
            });
        }

        @Override
        public void send(byte[] packet) {
            byte[] copy = packet.clone();
            clock.post(5, () -> {
                if (!closed) listener.sent();
            });
            clock.post(10, () -> {
                if (!closed) peer.receive(copy);
            });
        }

        void deliver(byte[] packet) {
            byte[] copy = packet.clone();
            clock.post(20, () -> {
                if (!closed) listener.received(copy);
            });
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    private static final class Peer {
        final Clock clock;
        final boolean manual;
        final byte[] secret;
        final Protocol proto;
        FakeTransport client;
        boolean helloAnswered;
        boolean pairingAccepted;
        int current = 65;
        int ctlBool = 1;
        byte[] gear1 = new byte[32];
        byte[] gear2 = new byte[32];
        int flAplStatus;
        int funAppBool = 0x2000;
        boolean ignoreLightStatusLong;
        boolean ignoreLightStatusShort;
        boolean respondFlAplVersion;
        boolean ignoreGearWrites;
        int iapTotal;
        byte[] iapBytes = new byte[0];
        int iapCrc;
        boolean iapReset;
        int iapFailChunk = -1;
        int iapFailResult;
        int disTotal;
        byte[] disBytes = new byte[0];
        int disCrc;
        boolean disReset;
        int disFailPacket = -1;
        int disFailStatus;
        int tftTotal;
        byte[] tftBytes = new byte[0];
        byte[] tftMd5 = new byte[0];
        int tftCrc;
        boolean tftReset;
        int tftWriteCount;
        int tftAckBatches;
        int tftResponseCount = 4;
        byte[] ecuBytes = new byte[0];
        int ecuCrc;
        boolean ecuReset;

        Peer(Clock clock, boolean manual, byte[] suppliedSecret) {
            this.clock = clock;
            this.manual = manual;
            this.secret = suppliedSecret == null ? new byte[32] : suppliedSecret.clone();
            this.proto = new Protocol(NAME);
            try {
                Field f = Protocol.class.getDeclaredField("challenge");
                f.setAccessible(true);
                f.set(proto, CHALLENGE);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }

        void receive(byte[] packet) {
            if (!helloAnswered) {
                helloAnswered = true;
                byte[] body = new byte[34];
                body[0] = 0x04;
                body[1] = 0x3E;
                body[2] = 0x5B;
                body[3] = 0x00;
                System.arraycopy(CHALLENGE, 0, body, 4, 16);
                System.arraycopy(NAME.getBytes(StandardCharsets.US_ASCII), 0, body, 20, 14);
                byte[] encrypted;
                try {
                    Method initial = Protocol.class.getDeclaredMethod("initial", byte[].class);
                    initial.setAccessible(true);
                    encrypted = (byte[]) initial.invoke(proto, body);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                byte[] reply = new byte[43];
                reply[0] = 0x5A;
                reply[1] = (byte) 0xA5;
                reply[2] = (byte) (reply.length - 13);
                System.arraycopy(encrypted, 0, reply, 3, encrypted.length);
                client.deliver(reply);
                if (manual) {
                    proto.session(secret);
                } else {
                    proto.session(proto.identity);
                }
                return;
            }
            if (!manual && !pairingAccepted) {
                // The three preparation frames are sealed with a random key the
                // peer does not know yet; the pairing request is the 39-byte plaintext.
                if (packet.length == 45) {
                    byte[] plain = proto.open(packet);
                    if (plain != null) {
                        byte[] clientSecret = Arrays.copyOfRange(plain, 7, plain.length);
                        proto.session(clientSecret);
                        pairingAccepted = true;
                        sendSealed(reply(0x5C, 1));
                    }
                }
                return;
            }
            byte[] plain = proto.open(packet);
            if (plain == null) return;
            handle(plain);
        }

        private byte[] reply(int command, int status) {
            return new byte[] {0x5A, (byte) 0xA5, 0, 0x04, 0x3E, (byte) command, (byte) status};
        }

        private void handle(byte[] plain) {
            if (plain.length == 21 && plain[5] == 0x5D) {
                sendSealed(reply(0x5D, 1));
                return;
            }
            if (plain.length == 11 && plain[4] == FirmwareIap.MCU_TARGET
                    && plain[5] == FirmwareIap.CMD_BEGIN && plain[6] == 0) {
                iapTotal = (plain[7] & 255) | ((plain[8] & 255) << 8)
                        | ((plain[9] & 255) << 16) | ((plain[10] & 255) << 24);
                iapBytes = new byte[0];
                iapReset = false;
                sendIapAck(0, 0);
                return;
            }
            if (plain.length == 7 + FirmwareIap.CHUNK_SIZE
                    && plain[4] == FirmwareIap.MCU_TARGET
                    && plain[5] == FirmwareIap.CMD_WRITE) {
                int index = plain[6] & 255;
                if (index == iapFailChunk) {
                    sendIapAck(iapFailResult, index);
                    return;
                }
                byte[] chunk = Arrays.copyOfRange(plain, 7, plain.length);
                byte[] next = Arrays.copyOf(iapBytes, iapBytes.length + chunk.length);
                System.arraycopy(chunk, 0, next, iapBytes.length, chunk.length);
                iapBytes = next;
                sendIapAck(0, index);
                return;
            }
            if (plain.length == 11 && plain[4] == FirmwareIap.MCU_TARGET
                    && plain[5] == FirmwareIap.CMD_CRC && plain[6] == 0) {
                iapCrc = (plain[7] & 255) | ((plain[8] & 255) << 8)
                        | ((plain[9] & 255) << 16) | ((plain[10] & 255) << 24);
                sendIapAck(0, 0);
                return;
            }
            if (plain.length == 7 && plain[4] == FirmwareIap.MCU_TARGET
                    && plain[5] == FirmwareIap.CMD_RESET && plain[6] == 0) {
                iapReset = true;
                return;
            }
            if (plain.length == 11 && plain[4] == DisFirmwareIap.BOARD_ID
                    && plain[5] == DisFirmwareIap.CMD_BEGIN && plain[6] == 0) {
                disTotal = (plain[7] & 255) | ((plain[8] & 255) << 8)
                        | ((plain[9] & 255) << 16) | ((plain[10] & 255) << 24);
                disBytes = new byte[0];
                disCrc = 0;
                disReset = false;
                sendDisAck(0);
                return;
            }
            if (plain.length == 7 + DisFirmwareIap.PACKET_SIZE
                    && plain[4] == DisFirmwareIap.BOARD_ID
                    && plain[5] == DisFirmwareIap.CMD_WRITE) {
                int index = plain[6] & 255;
                if (index == disFailPacket) {
                    sendDisAck(disFailStatus);
                    return;
                }
                byte[] chunk = Arrays.copyOfRange(plain, 7, plain.length);
                byte[] next = Arrays.copyOf(disBytes, disBytes.length + chunk.length);
                System.arraycopy(chunk, 0, next, disBytes.length, chunk.length);
                disBytes = next;
                sendDisAck(0);
                return;
            }
            if (plain.length == 11 && plain[4] == DisFirmwareIap.BOARD_ID
                    && plain[5] == DisFirmwareIap.CMD_CRC && plain[6] == 0) {
                disCrc = (plain[7] & 255) | ((plain[8] & 255) << 8)
                        | ((plain[9] & 255) << 16) | ((plain[10] & 255) << 24);
                sendDisAck(0);
                return;
            }
            if (plain.length == 7 && plain[4] == DisFirmwareIap.BOARD_ID
                    && plain[5] == DisFirmwareIap.CMD_RESET && plain[6] == 0) {
                disReset = true;
                return;
            }
            if (plain.length == 27 && plain[4] == TftFirmwareIap.BOARD_ID
                    && plain[5] == TftFirmwareIap.CMD_BEGIN && plain[6] == 0) {
                tftTotal = TftFirmwareIap.readIntLe(plain, 7);
                tftMd5 = Arrays.copyOfRange(plain, 11, 27);
                tftBytes = new byte[0];
                tftCrc = 0;
                tftReset = false;
                tftWriteCount = 0;
                tftAckBatches = 0;
                byte[] p = new byte[7];
                p[1] = (byte) (tftResponseCount & 255);
                p[2] = (byte) (tftResponseCount >>> 8);
                sendTftAck(0, p);
                return;
            }
            if (plain.length > 7 && plain[4] == TftFirmwareIap.BOARD_ID
                    && plain[5] == TftFirmwareIap.CMD_WRITE) {
                byte[] chunk = Arrays.copyOfRange(plain, 7, plain.length);
                byte[] next = Arrays.copyOf(tftBytes, tftBytes.length + chunk.length);
                System.arraycopy(chunk, 0, next, tftBytes.length, chunk.length);
                tftBytes = next;
                int seq = tftWriteCount++;
                int packets = TftFirmwareIap.packetCount(tftTotal);
                if (tftResponseCount == 0 || (seq + 1) % tftResponseCount == 0
                        || seq == packets - 1) {
                    tftAckBatches++;
                    sendTftAck(0, new byte[] {(byte) seq, 0, 0, 0});
                }
                return;
            }
            if (plain.length == 11 && plain[4] == TftFirmwareIap.BOARD_ID
                    && plain[5] == TftFirmwareIap.CMD_CRC && plain[6] == 0) {
                tftCrc = TftFirmwareIap.readIntLe(plain, 7);
                sendTftAck(0, new byte[0]);
                return;
            }
            if (plain.length == 7 && plain[4] == TftFirmwareIap.BOARD_ID
                    && plain[5] == TftFirmwareIap.CMD_RESET && plain[6] == 0) {
                tftReset = true;
                return;
            }
            if (plain.length == 11 && plain[4] == EcuFirmwareIap.BOARD_ID
                    && plain[5] == EcuFirmwareIap.CMD_BEGIN && plain[6] == 0) {
                ecuBytes = new byte[0];
                ecuCrc = 0;
                ecuReset = false;
                sendEcuAck(0, 0);
                return;
            }
            if (plain.length == 7 + EcuFirmwareIap.CHUNK_SIZE
                    && plain[4] == EcuFirmwareIap.BOARD_ID
                    && plain[5] == EcuFirmwareIap.CMD_WRITE) {
                int index = plain[6] & 255;
                byte[] chunk = Arrays.copyOfRange(plain, 7, plain.length);
                byte[] next = Arrays.copyOf(ecuBytes, ecuBytes.length + chunk.length);
                System.arraycopy(chunk, 0, next, ecuBytes.length, chunk.length);
                ecuBytes = next;
                sendEcuAck(0, index);
                return;
            }
            if (plain.length == 11 && plain[4] == EcuFirmwareIap.BOARD_ID
                    && plain[5] == EcuFirmwareIap.CMD_CRC && plain[6] == 0) {
                ecuCrc = EcuFirmwareIap.readIntLe(plain, 7);
                sendEcuAck(0, 0);
                return;
            }
            if (plain.length == 7 && plain[4] == EcuFirmwareIap.BOARD_ID
                    && plain[5] == EcuFirmwareIap.CMD_RESET && plain[6] == 0) {
                ecuReset = true;
                return;
            }
            if (Arrays.equals(plain, NitroRegister.readCtlBool())) {
                sendReadResponse(NitroRegister.CTL_BOOL_INDEX, new byte[] {
                        (byte) ctlBool, (byte) (ctlBool >>> 8)
                });
                return;
            }
            if (Arrays.equals(plain, NitroRegister.readFunAppBool())) {
                sendReadResponse(NitroRegister.FUN_APP_BOOL_INDEX, new byte[] {
                        (byte) funAppBool, (byte) (funAppBool >>> 8)
                });
                return;
            }
            if (Arrays.equals(plain, NitroRegister.readGear(1))) {
                sendReadResponse(NitroRegister.GEAR1_INDEX, gear1);
                return;
            }
            if (Arrays.equals(plain, NitroRegister.readGear(2))) {
                sendReadResponse(NitroRegister.GEAR2_INDEX, gear2);
                return;
            }
            if (Arrays.equals(plain, NitroRegister.readFlAplStatus())) {
                if (ignoreLightStatusLong) return;
                byte[] status = new byte[18];
                status[0] = (byte) flAplStatus;
                status[1] = (byte) (flAplStatus >>> 8);
                sendReadResponse(NitroRegister.FL_APL_STATUS_INDEX, status);
                return;
            }
            if (Arrays.equals(plain, NitroRegister.readFlAplStatusShort())) {
                if (ignoreLightStatusShort) return;
                sendReadResponse(NitroRegister.FL_APL_STATUS_INDEX, new byte[] {
                        (byte) flAplStatus, (byte) (flAplStatus >>> 8)
                });
                return;
            }
            if (Arrays.equals(plain, NitroRegister.readFlAplVersion())) {
                if (!respondFlAplVersion) return;
                sendReadResponse(NitroRegister.FL_APL_VERSION_INDEX, new byte[] {0x34, 0x12});
                return;
            }
            if (plain.length == 9 && plain[4] == 1 && plain[5] == 3
                    && plain[6] == (byte) NitroRegister.CTL_BOOL_INDEX) {
                ctlBool = (plain[7] & 255) | ((plain[8] & 255) << 8);
                return;
            }
            if (plain.length == 39 && plain[4] == 2 && plain[5] == 2
                    && (plain[6] == (byte) NitroRegister.GEAR1_INDEX
                    || plain[6] == (byte) NitroRegister.GEAR2_INDEX)) {
                if (!ignoreGearWrites) {
                    byte[] target = plain[6] == (byte) NitroRegister.GEAR1_INDEX ? gear1 : gear2;
                    System.arraycopy(plain, 7, target, 0, 32);
                }
                return;
            }
            if (plain.length == 11 && plain[4] == NitroRegister.FL_APL_TARGET
                    && plain[5] == 6 && plain[6] == NitroRegister.FL_APL_STATUS_INDEX) {
                int data = (plain[7] & 255) | ((plain[8] & 255) << 8);
                int value = (plain[9] & 255) | ((plain[10] & 255) << 8);
                if (data == 8 && value == 8) flAplStatus |= 8;
                else if (data == 8 && value == 0) flAplStatus &= ~8;
                return;
            }
            if (Arrays.equals(plain, CurrentRegister.read())) {
                sendSealed(new byte[] {
                        0x5A, (byte) 0xA5, 0x01, 0x01, 0x3E, 0x04, (byte) 0xA6, (byte) current
                });
                return;
            }
            if (plain.length == 8 && (plain[6] == (byte) 0xB1 || plain[6] == (byte) 0xB5)) {
                int value = plain[6] == (byte) 0xB1 ? 7556 : 82;
                sendSealed(new byte[] {
                        0x5A, (byte) 0xA5, 0x02, 0x01, 0x3E, 0x04, plain[6],
                        (byte) (value & 255), (byte) ((value >>> 8) & 255)
                });
                return;
            }
            if (plain.length == 9 && plain[6] == (byte) 0xA6 && plain[5] == 0x02) {
                current = plain[7] & 255;
            }
        }

        private void sendReadResponse(int index, byte[] data) {
            byte[] out = new byte[7 + data.length];
            out[0] = 0x5A;
            out[1] = (byte) 0xA5;
            out[2] = (byte) data.length;
            out[3] = (byte) (index == NitroRegister.CTL_BOOL_INDEX
                    || index == NitroRegister.FUN_APP_BOOL_INDEX ? 1
                    : index == NitroRegister.FL_APL_STATUS_INDEX
                    || index == NitroRegister.FL_APL_VERSION_INDEX ? 34 : 2);
            out[4] = 0x3E;
            out[5] = 0x04;
            out[6] = (byte) index;
            System.arraycopy(data, 0, out, 7, data.length);
            sendSealed(out);
        }

        private void sendIapAck(int result, int successIndex) {
            sendSealed(new byte[] {
                    0x5A, (byte) 0xA5, 0x02, (byte) FirmwareIap.MCU_RESPONSE_ID,
                    0x3E, (byte) FirmwareIap.CMD_ACK, (byte) result,
                    (byte) successIndex, (byte) (successIndex >>> 8)
            });
        }

        private void sendDisAck(int status) {
            sendSealed(new byte[] {
                    0x5A, (byte) 0xA5, 0x00, (byte) DisFirmwareIap.BOARD_ID,
                    0x3E, (byte) DisFirmwareIap.CMD_ACK, (byte) status
            });
        }

        private void sendTftAck(int status, byte[] payload) {
            sendSealed(tftAck(status, payload));
        }

        private void sendEcuAck(int result, int index) {
            sendSealed(new byte[] {
                    0x5A, (byte) 0xA5, 0x02, (byte) EcuFirmwareIap.BOARD_ID,
                    0x3E, (byte) EcuFirmwareIap.CMD_ACK, (byte) result,
                    (byte) index, (byte) (index >>> 8)
            });
        }

        private void sendSealed(byte[] inner) {
            client.deliver(proto.seal(inner));
        }
    }
}
