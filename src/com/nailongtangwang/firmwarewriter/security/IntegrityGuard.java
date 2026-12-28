package com.nailongtangwang.firmwarewriter.security;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;
import android.os.Debug;

import java.security.MessageDigest;







public final class IntegrityGuard {
    public static final String EXPECTED_PACKAGE = "com.nailongtangwang.firmwarewriter";
    public static final String EXPECTED_SIGNER_SHA256 =
            "131AD681DD1A296C6533F8902D4FD7549765BB82599043EAFAC325D6F4D40DC6";
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();
    private static final String[] HOOK_CLASSES = {
            "de.robv.android.xposed.XposedBridge",
            "de.robv.android.xposed.XposedHelpers",
            "de.robv.android.xposed.XC_MethodHook",
            "com.saurik.substrate.MS",
            "me.weishu.epic.art.Epic"
    };
    private static Boolean verified;

    private IntegrityGuard() {
    }

    
    public static synchronized boolean verifySigner(Context context) {
        if (verified != null) return verified;
        boolean ok = false;
        try {
            if (!EXPECTED_PACKAGE.equals(context.getPackageName())) {
                verified = false;
                return false;
            }
            PackageManager pm = context.getPackageManager();
            PackageInfo info;
            Signature[] signatures = null;
            if (Build.VERSION.SDK_INT >= 28) {
                info = pm.getPackageInfo(EXPECTED_PACKAGE,
                        PackageManager.GET_SIGNING_CERTIFICATES);
                SigningInfo signingInfo = info.signingInfo;
                if (signingInfo != null) {
                    signatures = signingInfo.hasMultipleSigners()
                            ? signingInfo.getApkContentsSigners()
                            : signingInfo.getSigningCertificateHistory();
                }
            } else {
                info = pm.getPackageInfo(EXPECTED_PACKAGE, PackageManager.GET_SIGNATURES);
                signatures = info.signatures;
            }
            if (signatures != null) {
                for (Signature signature : signatures) {
                    if (signature != null
                            && EXPECTED_SIGNER_SHA256.equalsIgnoreCase(
                            sha256Hex(signature.toByteArray()))) {
                        ok = true;
                        break;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        verified = ok;
        return ok;
    }

    
    public static boolean isTrustedRun(Context context) {
        if (!verifySigner(context)) return false;
        try {
            ApplicationInfo info = context.getApplicationInfo();
            if ((info.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) return false;
            if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) return false;
        } catch (Throwable ignored) {
            return false;
        }
        for (String hookClass : HOOK_CLASSES) {
            try {
                Class.forName(hookClass);
                return false;
            } catch (Throwable ignored) {
                
            }
        }
        return true;
    }

    public static String sha256Hex(byte[] data) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(HEX[(b >>> 4) & 0x0F]);
                sb.append(HEX[b & 0x0F]);
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
