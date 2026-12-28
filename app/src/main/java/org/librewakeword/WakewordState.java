package org.librewakeword;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import rikka.shizuku.Shizuku;

/**
 * Arming state shown in the UI and used to gate automatic arming.
 *
 * <p>Only a user stop is persisted. Arming progress and errors belong to this process: the
 * detector and the permissions it needs end with it too.
 */
final class WakewordState {
    private static final String PREFS = "wakeword_state";
    private static final String KEY_USER_STOPPED = "user_stopped";

    private static volatile boolean arming;
    private static volatile String error = "";

    enum Code {
        NEEDS_SHIZUKU,
        NEEDS_SHIZUKU_PERMISSION,
        NEEDS_MODEL,
        READY_TO_ARM,
        ARMING,
        LISTENING,
        STOPPED,
        ERROR
    }

    final Code code;
    final String detail;
    final ModelConfig modelConfig;

    private WakewordState(Code code, String detail, ModelConfig modelConfig) {
        this.code = code;
        this.detail = detail;
        this.modelConfig = modelConfig;
    }

    static WakewordState evaluate(Context ctx) {
        ModelConfig modelConfig = ModelConfig.load(ctx);
        if (WakewordVoiceInteractionService.isArmed()) {
            return new WakewordState(Code.LISTENING, "The DSP is listening", modelConfig);
        }
        String currentError = error;
        if (!currentError.isEmpty()) {
            return new WakewordState(Code.ERROR, currentError, modelConfig);
        }
        if (isUserStopped(ctx)) {
            return new WakewordState(Code.STOPPED,
                    "Stopped. LibreWakeWord won't re-arm on its own until you tap Arm.",
                    modelConfig);
        }
        if (arming) {
            return new WakewordState(Code.ARMING, "Starting the DSP detector", modelConfig);
        }
        if (!Arming.isShizukuDone()) {
            if (!Shizuku.pingBinder()) {
                return new WakewordState(Code.NEEDS_SHIZUKU,
                        "Start Shizuku to arm. It's only needed for a moment after each reboot or "
                                + "app update; you can stop it once LibreWakeWord is listening.",
                        modelConfig);
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                return new WakewordState(Code.NEEDS_SHIZUKU_PERMISSION,
                        "Allow LibreWakeWord in Shizuku", modelConfig);
            }
        }
        if (!modelConfig.hasUsableModel()) {
            return new WakewordState(Code.NEEDS_MODEL, "Import a wake word model in settings",
                    modelConfig);
        }
        return new WakewordState(Code.READY_TO_ARM, "Ready to arm", modelConfig);
    }

    static void setArming(boolean value) {
        arming = value;
    }

    static void setError(String message) {
        arming = false;
        error = message;
    }

    static void clearError() {
        error = "";
    }

    /** A user stop is remembered so automatic arming (boot, Shizuku start) doesn't undo it. */
    @SuppressLint("ApplySharedPref")
    static void setUserStopped(Context ctx, boolean stopped) {
        prefs(ctx).edit().putBoolean(KEY_USER_STOPPED, stopped).commit();
    }

    static boolean isUserStopped(Context ctx) {
        return prefs(ctx).getBoolean(KEY_USER_STOPPED, false);
    }

    String label() {
        return code.name() + ": " + detail;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
