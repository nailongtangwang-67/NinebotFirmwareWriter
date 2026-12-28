package com.nailongtangwang.firmwarewriter.ble;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.EnumMap;






public final class VehicleSession implements Transport.Listener {
    public interface Callback {
        void onSessionUpdate(VehicleSession session);
        void onSessionClosed(String message);
    }

    private enum Step { CONNECT, HELLO, PREPARE, CONFIRM, AUTH, READ, INFO, WRITE, READY, NITRO, FLASH, DIS, TFT, ECU }

    private enum NitroPhase {
        IDLE,
        READ_SUPPORT,
        READ_CTL,
        WRITE_CTL,
        VERIFY_CTL,
        READ_GEAR,
        WRITE_GEAR,
        VERIFY_GEAR,
        READ_LIGHT,
        READ_LIGHT_SHORT,
        READ_LIGHT_VERSION,
        WRITE_LIGHT,
        VERIFY_LIGHT,
        VERIFY_LIGHT_SHORT,
        VERIFY_LIGHT_VERSION
    }

    private enum FlashPhase { IDLE, BEGIN, WRITE, CRC }

    private enum DisPhase { IDLE, BEGIN, WRITE, CRC }

    private enum TftPhase { IDLE, BEGIN, WRITE, CRC }

    private enum EcuPhase { IDLE, BEGIN, WRITE, CRC }

    private interface Action {
        void run() throws Exception;
    }

    private final String name;
    private final boolean manual;
    private final Protocol protocol;
    private final byte[] secret;
    private final Transport link;
    private final Timer timer;
    private final Callback callback;

    private byte[] serial;
    private Step step = Step.CONNECT;
    private boolean closed;
    private Integer expected;
    private byte[] buffer = new byte[0];
    private Integer amps;
    private Integer volts;
    private Integer battery;
    private String message = "正在准备连接…";
    private final ArrayDeque<TelemetryField> queue = new ArrayDeque<>();
    private final EnumMap<TelemetryField, Integer> values = new EnumMap<>(TelemetryField.class);

    private NitroPhase nitroPhase = NitroPhase.IDLE;
    private boolean nitroApply;
    private boolean nitroDesiredOn;
    private boolean nitroLightOnly;
    private int nitroGearMode;
    private Integer nitroCtlWord;
    private Integer nitroSupportWord;
    private byte[] nitroGear1Block;
    private byte[] nitroGear2Block;
    private Boolean nitroLightEffect;
    private int nitroCtlTargetWord;
    private byte[] nitroGearTargetBlock;

    private FlashPhase flashPhase = FlashPhase.IDLE;
    private byte[] flashData;
    private int flashTotal;
    private int flashSent;
    private int flashChunkIndex;
    private int flashAttempts;

    private DisPhase disPhase = DisPhase.IDLE;
    private byte[] disData;
    private int disTotal;
    private int disSent;
    private int disPackets;
    private int disPacketIndex;
    private int disRetries;
    private int disLastPercent = -1;

    private TftPhase tftPhase = TftPhase.IDLE;
    private byte[] tftData;
    private int tftTotal;
    private int tftSent;
    private int tftPacketCount;
    private int tftPacketIndex;
    private int tftResponsePacketCount;
    private boolean tftNewProtocol;
    private int tftRetryCount;
    private int tftMinAckIndex;
    private boolean tftAwaitingAck;
    private int tftLastPercent = -1;

    private EcuPhase ecuPhase = EcuPhase.IDLE;
    private byte[] ecuData;
    private int ecuTotal;
    private int ecuSent;
    private int ecuChunkIndex;
    private int ecuAttempts;

    public VehicleSession(String name, byte[] suppliedKey, Transport link, Timer timer, Callback callback) {
        this.name = name;
        this.manual = suppliedKey != null;
        this.link = link;
        this.timer = timer;
        this.callback = callback;
        this.protocol = new Protocol(name);
        if (suppliedKey != null) {
            this.secret = suppliedKey.clone();
        } else {
            this.secret = new byte[32];
            new SecureRandom().nextBytes(this.secret);
        }
    }

    public boolean isReady() {
        return step == Step.READY && !closed;
    }

    public Integer getAmps() { return amps; }
    public Integer getVolts() { return volts; }
    public Integer getBattery() { return battery; }
    public String getMessage() { return message; }
    public String getName() { return name; }

    private void update(String nextMessage) {
        message = nextMessage;
        if (!closed) callback.onSessionUpdate(this);
    }

    private void waitFor(Step next, String text, long millis) {
        step = next;
        timer.clear();
        timer.schedule(millis, () -> guarded(this::timeout));
        update(text);
    }

    private void timeout() {
        if (closed) return;
        if (step == Step.READ) {
            boolean verifying = expected != null;
            amps = null;
            expected = null;
            step = Step.READY;
            update(verifying ? "未能核对写入结果，请重新读取" : "读取超时，请重试");
        } else if (step == Step.INFO) {
            acceptTelemetry(null);
        } else if (step == Step.NITRO) {
            nitroTimeout();
        } else if (step == Step.FLASH) {
            flashTimeout();
        } else if (step == Step.DIS) {
            disTimeout();
        } else if (step == Step.TFT) {
            tftTimeout();
        } else if (step == Step.ECU) {
            ecuTimeout();
        } else if (step == Step.CONFIRM) {
            close("车端确认超时");
        } else if (step == Step.AUTH) {
            close("认证超时，请检查密钥或重新配对");
        } else {
            close("通信超时，请重新连接");
        }
    }

    public void connect() {
        guarded(() -> {
            waitFor(Step.CONNECT, "正在连接车辆…", 15000);
            link.connect(this);
        });
    }

    public void close(String text) {
        if (closed) return;
        closed = true;
        timer.clear();
        Arrays.fill(secret, (byte) 0);
        link.close();
        message = text;
        callback.onSessionClosed(text);
    }

    private void guarded(Action action) {
        if (closed) return;
        try {
            action.run();
        } catch (SecurityException e) {
            close("请授予蓝牙权限");
        } catch (Exception e) {
            String reason = e.getMessage();
            close(reason == null || reason.isEmpty() ? "蓝牙通信失败" : reason);
        }
    }

    @Override
    public void failed(String reason) {
        close(reason);
    }

    @Override
    public void connected() {
        guarded(() -> {
            waitFor(Step.HELLO, "正在核对序列号…", 6000);
            send(protocol.hello());
        });
    }

    private void send(byte[] packet) {
        link.send(packet);
    }

    @Override
    public void sent() {
        if (closed) return;
        if (step == Step.WRITE) {
            timer.schedule(450, () -> guarded(() -> {
                if (step == Step.WRITE) requestReading();
            }));
        } else if (step == Step.NITRO
                && (nitroPhase == NitroPhase.WRITE_CTL
                || nitroPhase == NitroPhase.WRITE_GEAR
                || nitroPhase == NitroPhase.WRITE_LIGHT)) {
            timer.schedule(450, () -> guarded(this::afterNitroWrite));
        }
    }

    @Override
    public void received(byte[] chunk) {
        guarded(() -> {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            all.write(buffer);
            all.write(chunk);
            buffer = all.toByteArray();
            while (!closed && buffer.length >= 3) {
                if ((buffer[0] & 255) != 0x5A || (buffer[1] & 255) != 0xA5) {
                    throw new IllegalStateException("无效的车辆数据帧");
                }
                int size = 13 + (buffer[2] & 255);
                if (buffer.length < size) break;
                byte[] packet = Arrays.copyOf(buffer, size);
                buffer = Arrays.copyOfRange(buffer, size, buffer.length);
                receive(packet);
            }
        });
    }

    private byte[] authFrame() {
        return concat(Protocol.hex("5AA50E3E045D00"), serial);
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private void authenticate() {
        protocol.session(secret);
        waitFor(Step.AUTH, "正在认证…", 6000);
        send(protocol.seal(authFrame()));
    }

    private void prepare(int index) {
        if (index == 3) {
            protocol.session(protocol.identity);
            waitFor(Step.CONFIRM, "请在 60 秒内按下车辆配对键", 60000);
            send(protocol.seal(concat(Protocol.hex("5AA5203E045C00"), secret)));
        } else {
            send(protocol.seal(authFrame()));
            timer.schedule(510, () -> guarded(() -> prepare(index + 1)));
        }
    }

    private void receive(byte[] packet) {
        if (step == Step.HELLO) {
            serial = protocol.identify(packet);
            if (!new String(serial, StandardCharsets.US_ASCII).equalsIgnoreCase(name)) {
                throw new IllegalStateException("序列号与所选车辆不符");
            }
            if (manual) {
                authenticate();
            } else {
                protocol.session(secret);
                waitFor(Step.PREPARE, "正在准备配对…", 6000);
                prepare(0);
            }
            return;
        }
        if (step == Step.PREPARE || step == Step.CONNECT) return;
        byte[] plain = protocol.open(packet);
        if (plain == null && step == Step.CONFIRM) {
            protocol.session(secret);
            plain = protocol.open(packet);
            if (plain == null) protocol.session(protocol.identity);
        }
        if (plain == null || plain.length < 7 || (plain[4] & 255) != 62) return;
        BleLog.add("RX_PLAIN", "step=" + step + "; bytes=" + plain.length
                + "; hex=" + BleLog.hex(plain));
        switch (step) {
            case CONFIRM:
                if ((plain[3] & 255) == 4 && (plain[5] & 255) == 92 && plain.length == 7) {
                    int result = plain[6] & 255;
                    if (result == 0) return;
                    if (result == 1) authenticate();
                    else close("车辆拒绝配对");
                }
                break;
            case AUTH:
                if ((plain[3] & 255) == 4 && (plain[5] & 255) == 93) {
                    if ((plain[6] & 255) != 1) throw new IllegalStateException("认证失败，请检查密钥");
                    Arrays.fill(secret, (byte) 0);
                    requestReading();
                }
                break;
            case READ:
                Integer result = CurrentRegister.parse(plain);
                if (result == null) return;
                timer.clear();
                amps = result;
                if (expected == null) {
                    beginTelemetryRead();
                } else {
                    int target = expected;
                    expected = null;
                    step = Step.READY;
                    update(target == result ? "已写入并回读核对 " + result + " A"
                            : "写入未确认，实际读数 " + result + " A");
                }
                break;
            case INFO:
                TelemetryField field = queue.peek();
                if (field != null) {
                    Integer value = field.parse(plain);
                    if (value != null) {
                        timer.clear();
                        acceptTelemetry(value);
                    }
                }
                break;
            case NITRO:
                handleNitroFrame(plain);
                break;
            case FLASH:
                handleFlashAck(plain);
                break;
            case DIS:
                handleDisAck(plain);
                break;
            case TFT:
                handleTftAck(plain);
                break;
            case ECU:
                handleEcuAck(plain);
                break;
            default:
                break;
        }
    }

    private void requestReading() {
        if (expected == null) amps = null;
        waitFor(Step.READ, expected == null ? "正在读取电流上限…" : "正在核对写入结果…", 6000);
        send(protocol.seal(CurrentRegister.read()));
    }

    private void beginTelemetryRead() {
        queue.clear();
        values.clear();
        volts = null;
        battery = null;
        queue.add(TelemetryField.VOLTS);
        queue.add(TelemetryField.BATTERY);
        nextTelemetry();
    }

    private void nextTelemetry() {
        timer.clear();
        TelemetryField field = queue.peek();
        if (field == null) {
            step = Step.READY;
            update("已读取控制器设置与车辆信息");
            return;
        }
        step = Step.INFO;
        timer.schedule(3000, () -> guarded(() -> acceptTelemetry(null)));
        update("正在读取" + field.label + "…");
        send(protocol.seal(field.request()));
    }

    private void acceptTelemetry(Integer value) {
        if (closed || step != Step.INFO) return;
        TelemetryField field = queue.poll();
        if (field == null) return;
        if (value != null) {
            values.put(field, value);
            if (field == TelemetryField.VOLTS) volts = value;
            else if (field == TelemetryField.BATTERY) battery = value;
        }
        nextTelemetry();
    }

    public void refreshAll() {
        guarded(() -> {
            if (!isReady()) return;
            expected = null;
            amps = null;
            requestReading();
        });
    }

    public void applyCurrent(int target) {
        guarded(() -> {
            if (!isReady() || amps == null || target == amps) return;
            if (target < CurrentRegister.VERIFIED_MIN || target > CurrentRegister.BASIC_MAX) {
                throw new IllegalArgumentException("电流范围 40–120 A");
            }
            expected = target;
            waitFor(Step.WRITE, "正在写入 " + target + " A…", 6000);
            send(protocol.seal(CurrentRegister.write(target)));
        });
    }

    public Integer getNitroCtlWord() { return nitroCtlWord; }

    public Boolean getNitroCtlOn() {
        return nitroCtlWord == null ? null : NitroRegister.isNitrogenModeOn(nitroCtlWord);
    }

    public Boolean getNitroGearOn(int mode) {
        byte[] block = mode == 1 ? nitroGear1Block : mode == 2 ? nitroGear2Block : null;
        return block == null ? null : NitroRegister.isGearNitroOn(block);
    }

    public Boolean getNitroLightEffectOn() { return nitroLightEffect; }
    public Integer getNitroSupportWord() { return nitroSupportWord; }

    public boolean isNitroBusy() { return step == Step.NITRO; }

    
    public void readNitroState() {
        guarded(() -> {
            if (!isReady() || nitroPhase != NitroPhase.IDLE) return;
            nitroApply = false;
            nitroLightOnly = false;
            beginNitroSupportRead();
        });
    }

    




    public void applyTrackNitro(int mode, boolean on) {
        guarded(() -> {
            if (!isReady() || nitroPhase != NitroPhase.IDLE) return;
            if (mode != 1 && mode != 2) throw new IllegalArgumentException("玩家模式必须是 X1 或 X2");
            nitroApply = true;
            nitroDesiredOn = on;
            nitroLightOnly = false;
            nitroGearMode = mode;
            beginNitroSupportRead();
        });
    }

    
    public void applyNitroLight(boolean on) {
        guarded(() -> {
            if (!isReady() || nitroPhase != NitroPhase.IDLE) return;
            nitroApply = true;
            nitroDesiredOn = on;
            nitroLightOnly = true;
            beginNitroSupportRead();
        });
    }

    private void beginNitroSupportRead() {
        nitroPhase = NitroPhase.READ_SUPPORT;
        waitFor(Step.NITRO, "正在读取车端氮气功能位 app_0x8a…", 2500);
        send(protocol.seal(NitroRegister.readFunAppBool()));
    }

    private void continueAfterSupportRead() {
        if (nitroApply && nitroLightOnly) {
            startNitroLightRead("正在读取氮气灯效…");
        } else {
            startNitroCtlRead("正在读取仪表氮气模式…");
        }
    }

    private void startNitroCtlRead(String text) {
        nitroPhase = NitroPhase.READ_CTL;
        waitFor(Step.NITRO, text, 6000);
        send(protocol.seal(NitroRegister.readCtlBool()));
    }

    private void startNitroGearRead(int mode) {
        nitroGearMode = mode;
        nitroPhase = NitroPhase.READ_GEAR;
        waitFor(Step.NITRO, mode == 1 ? "正在读取 X1 氮气加速状态…" : "正在读取 X2 氮气加速状态…", 6000);
        send(protocol.seal(NitroRegister.readGear(mode)));
    }

    private void startNitroLightRead(String text) {
        nitroPhase = NitroPhase.READ_LIGHT;
        waitFor(Step.NITRO, text, 3000);
        send(protocol.seal(NitroRegister.readFlAplStatus()));
    }

    private void writeNitroCtl(int word) {
        nitroCtlTargetWord = word;
        nitroPhase = NitroPhase.WRITE_CTL;
        waitFor(Step.NITRO, "正在写入仪表氮气模式…", 6000);
        send(protocol.seal(NitroRegister.writeCtlBool(word)));
    }

    private void writeNitroGear(byte[] block) {
        nitroGearTargetBlock = block;
        nitroPhase = NitroPhase.WRITE_GEAR;
        waitFor(Step.NITRO, nitroGearMode == 1 ? "正在写入 X1 氮气加速…" : "正在写入 X2 氮气加速…", 6000);
        send(protocol.seal(NitroRegister.writeGear(nitroGearMode, block)));
    }

    private void writeNitroLight() {
        nitroPhase = NitroPhase.WRITE_LIGHT;
        waitFor(Step.NITRO, "正在写入氮气灯效（紫灯爆闪）…", 6000);
        send(protocol.seal(NitroRegister.writeLightEffectNitro(nitroDesiredOn)));
    }

    private void afterNitroWrite() {
        if (closed || step != Step.NITRO) return;
        switch (nitroPhase) {
            case WRITE_CTL:
                nitroPhase = NitroPhase.VERIFY_CTL;
                waitFor(Step.NITRO, "正在回读仪表氮气模式…", 6000);
                send(protocol.seal(NitroRegister.readCtlBool()));
                break;
            case WRITE_GEAR:
                nitroPhase = NitroPhase.VERIFY_GEAR;
                waitFor(Step.NITRO, "正在回读玩家模式氮气加速…", 6000);
                send(protocol.seal(NitroRegister.readGear(nitroGearMode)));
                break;
            case WRITE_LIGHT:
                nitroPhase = NitroPhase.VERIFY_LIGHT;
                waitFor(Step.NITRO, "正在回读氮气灯效…", 6000);
                send(protocol.seal(NitroRegister.readFlAplStatus()));
                break;
            default:
                break;
        }
    }

    private void handleNitroFrame(byte[] plain) {
        switch (nitroPhase) {
            case READ_SUPPORT: {
                Integer word = NitroRegister.parseFunAppBool(plain);
                if (word == null) return;
                nitroSupportWord = word;
                BleLog.add("NITRO_SUPPORT", "app_0x8a=0x"
                        + Integer.toHexString(word & 0xFFFF).toUpperCase()
                        + "; nitroBit13=" + ((word & NitroRegister.NITRO_SUPPORT_MASK) != 0));
                continueAfterSupportRead();
                break;
            }
            case READ_CTL: {
                Integer value = NitroRegister.parseCtlBool(plain);
                if (value == null) return;
                nitroCtlWord = value;
                if (!nitroApply) {
                    startNitroGearRead(1);
                    return;
                }
                if (NitroRegister.isNitrogenModeOn(value) == nitroDesiredOn) {
                    startNitroGearRead(nitroGearMode);
                } else {
                    writeNitroCtl(NitroRegister.setNitrogenMode(value, nitroDesiredOn));
                }
                break;
            }
            case VERIFY_CTL: {
                Integer value = NitroRegister.parseCtlBool(plain);
                if (value == null) return;
                nitroCtlWord = value;
                if (NitroRegister.isNitrogenModeOn(value) != nitroDesiredOn) {
                    finishNitro("仪表氮气模式回读不一致，已停止；请重新读取确认");
                } else if (NitroRegister.isNitrogenModeOn(value) == nitroDesiredOn) {
                    startNitroGearRead(nitroGearMode);
                }
                break;
            }
            case READ_GEAR: {
                byte[] block = NitroRegister.parseGearBlock(plain, nitroGearMode);
                if (block == null) return;
                if (nitroGearMode == 1) nitroGear1Block = block;
                else nitroGear2Block = block;
                if (!nitroApply) {
                    if (nitroGearMode == 1) startNitroGearRead(2);
                    else finishNitro("已读取仪表氮气模式与 X1/X2");
                    return;
                }
                byte[] desired = NitroRegister.withGearNitro(block, nitroDesiredOn);
                if (Arrays.equals(block, desired)) {
                    finishNitro(nitroSuccessMessage());
                } else {
                    writeNitroGear(desired);
                }
                break;
            }
            case VERIFY_GEAR: {
                byte[] block = NitroRegister.parseGearBlock(plain, nitroGearMode);
                if (block == null) return;
                if (nitroGearMode == 1) nitroGear1Block = block;
                else nitroGear2Block = block;
                if (nitroGearTargetBlock != null && Arrays.equals(block, nitroGearTargetBlock)) {
                    finishNitro(nitroSuccessMessage());
                } else {
                    finishNitro("氮气加速回读不一致，已停止；请重新读取确认");
                }
                break;
            }
            case READ_LIGHT: {
                handleNitroLightStatus(plain, false);
                break;
            }
            case VERIFY_LIGHT: {
                handleNitroLightStatus(plain, true);
                break;
            }
            case READ_LIGHT_SHORT: {
                handleNitroLightStatus(plain, false);
                break;
            }
            case VERIFY_LIGHT_SHORT: {
                handleNitroLightStatus(plain, true);
                break;
            }
            case READ_LIGHT_VERSION: {
                handleNitroLightVersion(plain, false);
                break;
            }
            case VERIFY_LIGHT_VERSION: {
                handleNitroLightVersion(plain, true);
                break;
            }
            default:
                break;
        }
    }

    private void handleNitroLightStatus(byte[] plain, boolean verify) {
        Boolean on = NitroRegister.parseLightEffectNitro(plain);
        if (on == null) return;
        nitroLightEffect = on;
        if (!nitroApply) {
            finishNitro("已读取当前氮气相关状态");
        } else if (on.booleanValue() == nitroDesiredOn) {
            finishNitro(nitroSuccessMessage());
        } else if (!verify) {
            writeNitroLight();
        } else {
            finishNitro("氮气灯效回读不一致，已停止；请重新读取确认");
        }
    }

    private void handleNitroLightVersion(byte[] plain, boolean verify) {
        Integer version = NitroRegister.parseFlAplVersion(plain);
        if (version == null) return;
        BleLog.add("NITRO_FLAPL", "version=0x"
                + Integer.toHexString(version & 0xFFFF).toUpperCase()
                + "; verify=" + verify);
        if (!nitroApply) {
            finishNitro("已读取仪表氮气模式与 X1/X2；FL-APL 版本有响应，但灯效状态超时");
        } else if (!verify) {
            BleLog.add("ACTION", "FL-APL status timeouts; version responded; sending setFL-APLStatus without readback");
            writeNitroLight();
        } else {
            finishNitro("氮气灯效写入已发送，但 FL-APL 状态回读超时（版本有响应）；写入未确认，请目视确认");
        }
    }

    private void nitroTimeout() {
        BleLog.add("NITRO_TIMEOUT", "phase=" + nitroPhase);
        switch (nitroPhase) {
            case READ_SUPPORT:
                BleLog.add("NITRO_SUPPORT", "rFunAppBool timeout; continuing without support word");
                continueAfterSupportRead();
                return;
            case READ_LIGHT:
                nitroPhase = NitroPhase.READ_LIGHT_SHORT;
                waitFor(Step.NITRO, "氮气灯效 18B 状态无响应，回退读取 2B 短状态…", 2000);
                send(protocol.seal(NitroRegister.readFlAplStatusShort()));
                return;
            case READ_LIGHT_SHORT:
                nitroPhase = NitroPhase.READ_LIGHT_VERSION;
                waitFor(Step.NITRO, "灯效短状态仍无响应，读取 FL-APL 版本（只读）…", 2000);
                send(protocol.seal(NitroRegister.readFlAplVersion()));
                return;
            case READ_LIGHT_VERSION:
                if (nitroApply) {
                    BleLog.add("ACTION", "FL-APL reads timed out; attempting write-only fallback");
                    writeNitroLight();
                } else {
                    finishNitro("已读取仪表氮气模式与 X1/X2；氮气灯效状态、短状态、版本读均无响应");
                }
                return;
            case VERIFY_LIGHT:
                nitroPhase = NitroPhase.VERIFY_LIGHT_SHORT;
                waitFor(Step.NITRO, "氮气灯效回读 18B 超时，回退读取 2B 短状态…", 2000);
                send(protocol.seal(NitroRegister.readFlAplStatusShort()));
                return;
            case VERIFY_LIGHT_SHORT:
                nitroPhase = NitroPhase.VERIFY_LIGHT_VERSION;
                waitFor(Step.NITRO, "氮气灯效短状态回读超时，读取 FL-APL 版本（只读）…", 2000);
                send(protocol.seal(NitroRegister.readFlAplVersion()));
                return;
            case VERIFY_LIGHT_VERSION:
                finishNitro("氮气灯效写入已发送，但 FL-APL 状态与版本均无响应，无法回读确认；请目视确认效果");
                return;
            default:
                finishNitro("氮气操作超时，未确认写入，请重新读取");
        }
    }

    private String nitroSuccessMessage() {
        if (nitroLightOnly) {
            return nitroDesiredOn ? "氮气灯效已开启并回读通过" : "氮气灯效已关闭并回读通过";
        }
        return nitroDesiredOn
                ? "已开启并回读通过：仪表氮气模式、玩家模式 X" + nitroGearMode + " 氮气加速"
                : "已关闭并回读通过：仪表氮气模式、玩家模式 X" + nitroGearMode + " 氮气加速";
    }

    private void finishNitro(String text) {
        nitroPhase = NitroPhase.IDLE;
        step = Step.READY;
        timer.clear();
        update(text);
    }

    public boolean isFlashing() { return step == Step.FLASH; }
    public int getFlashTotal() { return flashTotal; }
    public int getFlashBytesSent() { return flashSent; }

    




    public void startFirmwareFlash(byte[] firmware) {
        guarded(() -> {
            if (!isReady() || nitroPhase != NitroPhase.IDLE || flashPhase != FlashPhase.IDLE) return;
            if (firmware == null || firmware.length == 0) {
                throw new IllegalArgumentException("固件为空");
            }
            if (firmware.length > 16 * 1024 * 1024) {
                throw new IllegalArgumentException("固件大于 16MB，已拒绝");
            }
            flashData = firmware.clone();
            flashTotal = flashData.length;
            flashSent = 0;
            flashChunkIndex = 0;
            flashAttempts = 0;
            flashPhase = FlashPhase.BEGIN;
            waitFor(Step.FLASH, "固件 IAP：发送 begin，长度 " + flashTotal + " 字节…", 5000);
            send(protocol.seal(FirmwareIap.begin(flashTotal)));
        });
    }

    private byte[] flashChunk() {
        byte[] chunk = new byte[FirmwareIap.CHUNK_SIZE];
        int len = Math.min(FirmwareIap.CHUNK_SIZE, flashTotal - flashSent);
        System.arraycopy(flashData, flashSent, chunk, 0, len);
        return chunk;
    }

    private void sendFlashChunk() {
        flashAttempts = 0;
        flashPhase = FlashPhase.WRITE;
        waitFor(Step.FLASH, "固件写入中 " + flashSent + "/" + flashTotal
                + " 字节（包 " + (flashChunkIndex & 255) + "）…", 5000);
        send(protocol.seal(FirmwareIap.writeChunk(flashChunkIndex, flashChunk())));
    }

    private void sendFlashCrc() {
        flashAttempts = 0;
        flashPhase = FlashPhase.CRC;
        waitFor(Step.FLASH, "固件写入完成，发送 CRC…", 5000);
        send(protocol.seal(FirmwareIap.crc(FirmwareImage.crc(flashData))));
    }

    private void handleFlashAck(byte[] plain) {
        FirmwareIap.Ack ack = FirmwareIap.parseAck(plain);
        if (ack == null) return;
        timer.clear();
        if (ack.resultCode != 0) {
            finishFlash("固件写入停止：IAP 返回结果码 " + ack.resultCode
                    + "。控制器可能已进入 IAP，请勿断电，重新连接后核对状态");
            return;
        }
        if (flashPhase == FlashPhase.BEGIN) {
            flashChunkIndex = 0;
            flashSent = 0;
            if (flashTotal == 0) {
                finishFlash("固件长度为 0，未写入");
            } else {
                sendFlashChunk();
            }
            return;
        }
        if (flashPhase == FlashPhase.WRITE) {
            int expected = flashChunkIndex & 255;
            if (ack.successIndex != expected) {
                finishFlash("固件写入停止：设备确认索引 " + ack.successIndex
                        + " 与当前包 " + expected + " 不一致，请勿断电");
                return;
            }
            flashSent += Math.min(FirmwareIap.CHUNK_SIZE, flashTotal - flashSent);
            flashChunkIndex++;
            if (flashSent < flashTotal) {
                sendFlashChunk();
            } else {
                sendFlashCrc();
            }
            return;
        }
        if (flashPhase == FlashPhase.CRC) {
            send(protocol.seal(FirmwareIap.reset()));
            finishFlash("固件写入完成：begin / write / CRC 通过，已发送 reset。"
                    + "等待控制器重启；状态未做回读");
        }
    }

    private void flashTimeout() {
        if (flashPhase == FlashPhase.WRITE && flashAttempts < 5) {
            flashAttempts++;
            waitFor(Step.FLASH, "固件写入超时，重发包 " + (flashChunkIndex & 255)
                    + "（第 " + flashAttempts + " 次重试）…", 5000);
            send(protocol.seal(FirmwareIap.writeChunk(flashChunkIndex, flashChunk())));
            return;
        }
        finishFlash("固件写入未确认成功：IAP " + flashPhase
                + " 超时。控制器可能正在 IAP，请勿断电；请重新连接后核对状态");
    }

    private void finishFlash(String text) {
        flashPhase = FlashPhase.IDLE;
        flashData = null;
        flashAttempts = 0;
        step = Step.READY;
        timer.clear();
        update(text);
    }

    public boolean isDisFlashing() { return step == Step.DIS; }
    public int getDisTotal() { return disTotal; }
    public int getDisSent() { return disSent; }

    



    public void startDisFirmware(byte[] firmware) {
        guarded(() -> {
            if (!isReady() || nitroPhase != NitroPhase.IDLE
                    || flashPhase != FlashPhase.IDLE || disPhase != DisPhase.IDLE) return;
            if (firmware == null || firmware.length == 0) {
                throw new IllegalArgumentException("DIS 固件为空");
            }
            if (firmware.length > 8 * 1024 * 1024) {
                throw new IllegalArgumentException("DIS 固件大于 8MB，已拒绝");
            }
            disData = firmware.clone();
            disTotal = disData.length;
            disSent = 0;
            disPackets = DisFirmwareIap.packetCount(disTotal);
            disPacketIndex = 0;
            disRetries = 0;
            disLastPercent = -1;
            disPhase = DisPhase.BEGIN;
            waitFor(Step.DIS, "DIS IAP：发送 begin，长度 " + disTotal + " 字节…", 3000);
            send(protocol.seal(DisFirmwareIap.begin(disTotal)));
        });
    }

    private void armDisTimer(long millis) {
        step = Step.DIS;
        timer.clear();
        timer.schedule(millis, () -> guarded(this::timeout));
    }

    private void sendDisPacket() {
        int percent = disTotal == 0 ? 0 : (int) ((long) disSent * 100L / disTotal);
        if (percent != disLastPercent) {
            disLastPercent = percent;
            update("DIS IAP 写入中 " + percent + "%（" + disSent + "/" + disTotal + " 字节）");
            BleLog.add("DIS_OTA_PROGRESS", percent + "% packet=" + disPacketIndex + "/" + disPackets);
        }
        armDisTimer(5000);
        send(protocol.seal(DisFirmwareIap.write(disPacketIndex, DisFirmwareIap.packet(disData, disPacketIndex))));
    }

    private void sendDisCrc() {
        disPhase = DisPhase.CRC;
        disLastPercent = 100;
        update("DIS IAP 分包完成，发送 CRC…");
        armDisTimer(5000);
        send(protocol.seal(DisFirmwareIap.crc(FirmwareImage.crc(disData))));
    }

    private void handleDisAck(byte[] plain) {
        DisFirmwareIap.Ack ack = DisFirmwareIap.parseAck(plain);
        if (ack == null) return;
        timer.clear();
        if (disPhase == DisPhase.BEGIN) {
            if (ack.status != DisFirmwareIap.STATUS_OK) {
                finishDis("DIS IAP BEGIN 被拒绝 status=" + ack.status + "；未写入，可重连重试");
                return;
            }
            disPhase = DisPhase.WRITE;
            disPacketIndex = 0;
            disSent = 0;
            disRetries = 0;
            sendDisPacket();
            return;
        }
        if (disPhase == DisPhase.WRITE) {
            if (ack.status == DisFirmwareIap.STATUS_RESEND && disRetries < 3) {
                disRetries++;
                sendDisPacket();
                return;
            }
            if (ack.status != DisFirmwareIap.STATUS_OK) {
                finishDis("DIS IAP 写入失败 status=" + ack.status + "，包 "
                        + (disPacketIndex + 1) + "/" + disPackets
                        + "；请勿断电，重连后可写入 DIS 原厂恢复");
                return;
            }
            disRetries = 0;
            disPacketIndex++;
            disSent = Math.min(disTotal, disPacketIndex * DisFirmwareIap.PACKET_SIZE);
            if (disPacketIndex >= disPackets) {
                sendDisCrc();
            } else {
                sendDisPacket();
            }
            return;
        }
        if (disPhase == DisPhase.CRC) {
            if (ack.status != DisFirmwareIap.STATUS_OK) {
                finishDis("DIS IAP CRC 被拒绝 status=" + ack.status
                        + "；请勿断电，重连后可写入 DIS 原厂恢复");
                return;
            }
            send(protocol.seal(DisFirmwareIap.reset()));
            finishDis("DIS IAP 完成：CRC 通过，已发送复位；仪表可能重启");
        }
    }

    private void disTimeout() {
        BleLog.add("DIS_OTA_TIMEOUT", "phase=" + disPhase + " packet=" + disPacketIndex);
        finishDis("DIS IAP 超时（" + disPhase + "，包 " + disPacketIndex + "/" + disPackets
                + "）；写入未确认，请勿断电；重连后写入 DIS 原厂恢复");
    }

    private void finishDis(String text) {
        disPhase = DisPhase.IDLE;
        disData = null;
        disRetries = 0;
        step = Step.READY;
        timer.clear();
        update(text);
    }

    public boolean isTftFlashing() { return step == Step.TFT; }
    public int getTftTotal() { return tftTotal; }
    public int getTftSent() { return tftSent; }

    



    public void startTftFirmware(byte[] firmware) {
        guarded(() -> {
            if (!isReady() || nitroPhase != NitroPhase.IDLE
                    || flashPhase != FlashPhase.IDLE || disPhase != DisPhase.IDLE
                    || tftPhase != TftPhase.IDLE) return;
            if (firmware == null || firmware.length == 0) {
                throw new IllegalArgumentException("TFT 固件为空");
            }
            if (firmware.length > 8 * 1024 * 1024) {
                throw new IllegalArgumentException("TFT 固件大于 8MB，已拒绝");
            }
            tftData = firmware.clone();
            tftTotal = tftData.length;
            tftSent = 0;
            tftPacketCount = TftFirmwareIap.packetCount(tftTotal);
            tftPacketIndex = 0;
            tftResponsePacketCount = 0;
            tftNewProtocol = false;
            tftRetryCount = 0;
            tftAwaitingAck = false;
            tftLastPercent = -1;
            tftPhase = TftPhase.BEGIN;
            byte[] md5 = MessageDigest.getInstance("MD5").digest(tftData);
            step = Step.TFT;
            timer.clear();
            timer.schedule(5000, () -> guarded(this::tftTimeout));
            update("TFT IAP：发送 BEGIN（MD5，长度 " + tftTotal + " 字节）…");
            send(protocol.seal(TftFirmwareIap.begin(tftTotal, md5)));
        });
    }

    private void scheduleTftTick(long millis) {
        timer.clear();
        timer.schedule(millis, () -> guarded(this::tftTick));
    }

    private void updateTftProgress() {
        int pct = tftPacketCount == 0 ? 0
                : Math.min(99, (int) ((long) tftPacketIndex * 100L / tftPacketCount));
        if (pct != tftLastPercent) {
            tftLastPercent = pct;
            update("TFT IAP 写入中 " + pct + "%（" + tftSent + "/" + tftTotal + " 字节）");
            BleLog.add("TFT_OTA_PROGRESS", pct + "% packet=" + tftPacketIndex + "/" + tftPacketCount);
        }
    }

    private void tftTick() {
        if (closed || step != Step.TFT || tftPhase != TftPhase.WRITE || tftAwaitingAck) return;
        int offset = tftPacketIndex * TftFirmwareIap.PACKET_SIZE;
        int length = Math.min(TftFirmwareIap.PACKET_SIZE, tftTotal - offset);
        byte[] chunk = Arrays.copyOfRange(tftData, offset, offset + length);
        boolean needResponse = !tftNewProtocol || tftResponsePacketCount == 0
                || (tftPacketIndex + 1) % tftResponsePacketCount == 0
                || tftPacketIndex == tftPacketCount - 1;
        int indexField = !tftNewProtocol ? tftPacketIndex & 0xFF
                : tftResponsePacketCount > 0
                        ? tftPacketIndex % tftResponsePacketCount : 0;

        if (needResponse) {
            tftMinAckIndex = tftNewProtocol && tftResponsePacketCount > 0
                    ? Math.max(0, tftPacketIndex - tftResponsePacketCount + 1)
                    : tftPacketIndex;
            tftAwaitingAck = true;
            timer.clear();
            timer.schedule(5000, () -> guarded(this::tftTimeout));
            send(protocol.seal(TftFirmwareIap.write(indexField, chunk)));
            return;
        }

        send(protocol.seal(TftFirmwareIap.write(indexField, chunk)));
        tftPacketIndex++;
        tftSent = Math.min(tftTotal, tftPacketIndex * TftFirmwareIap.PACKET_SIZE);
        updateTftProgress();
        if (tftPacketIndex >= tftPacketCount) sendTftCrc();
        else scheduleTftTick(10);
    }

    private void sendTftCrc() {
        tftPhase = TftPhase.CRC;
        tftAwaitingAck = false;
        tftSent = tftTotal;
        tftLastPercent = 100;
        update("TFT IAP 分包完成，发送 CRC…");
        timer.clear();
        timer.schedule(5000, () -> guarded(this::tftTimeout));
        send(protocol.seal(TftFirmwareIap.crc(FirmwareImage.crc(tftData))));
    }

    private void handleTftAck(byte[] plain) {
        TftFirmwareIap.Ack ack = TftFirmwareIap.parseAck(plain);
        if (ack == null) return;
        if (tftPhase == TftPhase.BEGIN) {
            timer.clear();
            if (ack.status != TftFirmwareIap.STATUS_OK) {
                finishTft("TFT IAP BEGIN 被拒绝 status=" + ack.status + "；未写入，可重连重试");
                return;
            }
            byte[] payload = ack.payload;
            tftNewProtocol = payload.length >= 3;
            tftResponsePacketCount = tftNewProtocol ? TftFirmwareIap.readU16Le(payload, 1) : 0;
            int resumeIndex = 0;
            if (tftNewProtocol && payload.length >= 7 && (payload[6] & 0x80) == 0) {
                resumeIndex = TftFirmwareIap.readIntLe(payload, 3);
            }
            tftPacketIndex = resumeIndex > 0 ? resumeIndex + 1 : 0;
            if (tftPacketIndex < 0 || tftPacketIndex > tftPacketCount) {
                finishTft("TFT 断点索引非法：" + resumeIndex + "/" + tftPacketCount);
                return;
            }
            tftPhase = TftPhase.WRITE;
            tftAwaitingAck = false;
            tftRetryCount = 0;
            tftLastPercent = -1;
            update("TFT IAP BEGIN 成功：共 " + tftPacketCount + " 包"
                    + (resumeIndex > 0 ? "，断点续传 " + resumeIndex : ""));
            scheduleTftTick(0);
            return;
        }

        if (tftPhase == TftPhase.WRITE) {
            if (!tftAwaitingAck) return;
            if (ack.status == TftFirmwareIap.STATUS_OK && ack.payload.length >= 4) {
                int ackIndex = TftFirmwareIap.readIntLe(ack.payload, 0);
                if (ackIndex < tftMinAckIndex) return;
            }
            timer.clear();
            tftAwaitingAck = false;
            if (ack.status == TftFirmwareIap.STATUS_RESEND && tftRetryCount < 3) {
                tftRetryCount++;
                int ackIndex = ack.payload.length >= 4
                        ? TftFirmwareIap.readIntLe(ack.payload, 0) : tftPacketIndex;
                tftPacketIndex = (ackIndex >= 0 && ackIndex < tftPacketCount)
                        ? ackIndex + 1 : tftPacketIndex + 1;
                if (tftPacketIndex >= tftPacketCount) sendTftCrc();
                else scheduleTftTick(0);
                return;
            }
            if (ack.status != TftFirmwareIap.STATUS_OK) {
                finishTft("TFT IAP 写入失败 status=" + ack.status + "，包 "
                        + (tftPacketIndex + 1) + "/" + tftPacketCount
                        + "；请勿断电，重连后可写回原厂 TFT 固件");
                return;
            }
            tftRetryCount = 0;
            tftPacketIndex++;
            tftSent = Math.min(tftTotal, tftPacketIndex * TftFirmwareIap.PACKET_SIZE);
            updateTftProgress();
            if (tftPacketIndex >= tftPacketCount) sendTftCrc();
            else scheduleTftTick(10);
            return;
        }

        if (tftPhase == TftPhase.CRC) {
            timer.clear();
            if (ack.status != TftFirmwareIap.STATUS_OK) {
                finishTft("TFT IAP CRC 被拒绝 status=" + ack.status
                        + "；请勿断电，重连后可写回原厂 TFT 固件");
                return;
            }
            send(protocol.seal(TftFirmwareIap.reset()));
            tftSent = tftTotal;
            finishTft("TFT IAP 完成：CRC 通过，已发送复位；彩屏可能重启");
        }
    }

    private void tftTimeout() {
        BleLog.add("TFT_OTA_TIMEOUT", "phase=" + tftPhase + " packet=" + tftPacketIndex);
        finishTft("TFT IAP 超时（" + tftPhase + "，包 " + tftPacketIndex + "/" + tftPacketCount
                + "）；写入未确认，请勿断电；重连后可写回原厂 TFT 固件");
    }

    private void finishTft(String text) {
        tftPhase = TftPhase.IDLE;
        tftData = null;
        tftRetryCount = 0;
        tftAwaitingAck = false;
        step = Step.READY;
        timer.clear();
        update(text);
    }

    public boolean isEcuFlashing() { return step == Step.ECU; }
    public int getEcuTotal() { return ecuTotal; }
    public int getEcuSent() { return ecuSent; }

    





    public void startEcuFirmware(byte[] firmware) {
        guarded(() -> {
            if (!isReady() || nitroPhase != NitroPhase.IDLE
                    || flashPhase != FlashPhase.IDLE || disPhase != DisPhase.IDLE
                    || tftPhase != TftPhase.IDLE || ecuPhase != EcuPhase.IDLE) return;
            if (firmware == null || firmware.length == 0) {
                throw new IllegalArgumentException("ECU 固件为空");
            }
            if (firmware.length > 16 * 1024 * 1024) {
                throw new IllegalArgumentException("ECU 固件大于 16MB，已拒绝");
            }
            ecuData = firmware.clone();
            ecuTotal = ecuData.length;
            ecuSent = 0;
            ecuChunkIndex = 0;
            ecuAttempts = 0;
            ecuPhase = EcuPhase.BEGIN;
            waitFor(Step.ECU, "ECU IAP：发送 begin，长度 " + ecuTotal + " 字节…", 5000);
            send(protocol.seal(EcuFirmwareIap.begin(ecuTotal)));
        });
    }

    private byte[] ecuChunk() {
        byte[] chunk = new byte[EcuFirmwareIap.CHUNK_SIZE];
        int len = Math.min(EcuFirmwareIap.CHUNK_SIZE, ecuTotal - ecuSent);
        System.arraycopy(ecuData, ecuSent, chunk, 0, len);
        return chunk;
    }

    private void sendEcuChunk() {
        ecuAttempts = 0;
        ecuPhase = EcuPhase.WRITE;
        waitFor(Step.ECU, "ECU IAP 写入中 " + ecuSent + "/" + ecuTotal
                + " 字节（索引 " + (ecuChunkIndex & 255) + "）…", 5000);
        send(protocol.seal(EcuFirmwareIap.writeChunk(ecuChunkIndex, ecuChunk())));
    }

    private void sendEcuCrc() {
        ecuAttempts = 0;
        ecuPhase = EcuPhase.CRC;
        waitFor(Step.ECU, "ECU IAP 分包完成，发送 CRC…", 5000);
        send(protocol.seal(EcuFirmwareIap.crc(FirmwareImage.crc(ecuData))));
    }

    private void handleEcuAck(byte[] plain) {
        EcuFirmwareIap.Ack ack = EcuFirmwareIap.parseAck(plain);
        if (ack == null) return;
        timer.clear();
        if (ack.resultCode != 0) {
            finishEcu("ECU IAP 写入停止：结果码 " + ack.resultCode
                    + "。中控可能已进入 IAP，请勿断电，重新连接后核对状态");
            return;
        }
        if (ecuPhase == EcuPhase.BEGIN) {
            ecuChunkIndex = 0;
            ecuSent = 0;
            sendEcuChunk();
            return;
        }
        if (ecuPhase == EcuPhase.WRITE) {
            int expected = ecuChunkIndex & 255;
            if (ack.successIndex != expected) {
                finishEcu("ECU IAP 写入停止：设备确认索引 " + ack.successIndex
                        + " 与当前包 " + expected + " 不一致，请勿断电");
                return;
            }
            ecuSent += Math.min(EcuFirmwareIap.CHUNK_SIZE, ecuTotal - ecuSent);
            ecuChunkIndex++;
            if (ecuSent < ecuTotal) sendEcuChunk();
            else sendEcuCrc();
            return;
        }
        if (ecuPhase == EcuPhase.CRC) {
            
            finishEcu("ECU IAP 完成：CRC 通过（ECU reset=false，未发送 reset）");
        }
    }

    private void ecuTimeout() {
        if (ecuPhase == EcuPhase.WRITE && ecuAttempts < 5) {
            ecuAttempts++;
            waitFor(Step.ECU, "ECU 写入超时，重发包 " + (ecuChunkIndex & 255)
                    + "（第 " + ecuAttempts + " 次重试）…", 5000);
            send(protocol.seal(EcuFirmwareIap.writeChunk(ecuChunkIndex, ecuChunk())));
            return;
        }
        finishEcu("ECU IAP 写入未确认成功：" + ecuPhase
                + " 超时。中控可能正在 IAP，请勿断电；重新连接后核对状态");
    }

    private void finishEcu(String text) {
        ecuPhase = EcuPhase.IDLE;
        ecuData = null;
        ecuAttempts = 0;
        step = Step.READY;
        timer.clear();
        update(text);
    }
}
