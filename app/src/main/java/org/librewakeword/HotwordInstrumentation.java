package org.librewakeword;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.util.Log;

/**
 * Borrows shell's permissions for LibreWakeWord's uid.
 *
 * <p>{@link HotwordUserService} (running as the shell uid inside Shizuku) launches this with
 * {@code am instrument --no-restart}, so it runs inside the live app process instead of replacing
 * it. Because shell is the instrumentation source, this process may adopt shell's permissions.
 *
 * <p>system_server keeps the adopted permissions until the instrumentation finishes or this
 * process dies. It doesn't track the shell process that started the instrumentation, so Shizuku
 * is only needed for the moment this takes. The instrumentation is therefore deliberately never
 * finished once the permissions are adopted: they last until this process dies, which includes a
 * reboot or an app update.
 */
public class HotwordInstrumentation extends Instrumentation {
    private static final String TAG = "HotwordInstr";

    private static volatile boolean permissionsHeld;

    /** Whether this process has borrowed the permissions arming needs. */
    static boolean holdsPermissions() {
        return permissionsHeld;
    }

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override
    public void onStart() {
        try {
            UiAutomation ui = getUiAutomation(UiAutomation.FLAG_DONT_USE_ACCESSIBILITY);
            // MANAGE_VOICE_KEYPHRASES: enrolling the keyphrase model.
            // RECORD_AUDIO + CAPTURE_AUDIO_HOTWORD: checked by the sound-trigger middleware for
            // the lifetime of the recognition session, and by audio policy for the
            // capture-session AudioRecord that feeds the second-stage verifier.
            // START_ACTIVITIES_FROM_BACKGROUND: lets the router lend a woken handler activity
            // starts.
            ui.adoptShellPermissionIdentity(
                    "android.permission.MANAGE_VOICE_KEYPHRASES",
                    "android.permission.CAPTURE_AUDIO_HOTWORD",
                    "android.permission.RECORD_AUDIO",
                    "android.permission.START_ACTIVITIES_FROM_BACKGROUND");
            permissionsHeld = true;
            Log.i(TAG, "adopted shell permissions");
        } catch (Throwable t) {
            Log.e(TAG, "could not adopt shell permissions", t);
            WakewordState.setError("Could not borrow permissions: " + Arming.rootCause(t));
            finish(0, new Bundle());
            return;
        }
        Arming.onPermissionsAdopted();
    }
}
