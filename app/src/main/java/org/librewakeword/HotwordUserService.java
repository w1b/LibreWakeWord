package org.librewakeword;

import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * Shizuku user service, running as the shell uid. It selects LibreWakeWord's voice-interaction
 * service and starts {@link HotwordInstrumentation} in the running app. {@link Arming} ends it as
 * soon as both have taken effect.
 */
public class HotwordUserService extends IHotwordUserService.Stub {
    private static final String TAG = "HotwordUserService";
    private static final String VIS_COMPONENT =
            "org.librewakeword/.WakewordVoiceInteractionService";
    private static final String INSTRUMENTATION_COMPONENT =
            "org.librewakeword/.HotwordInstrumentation";

    private volatile Process instrumentation;

    @Override
    public void startSession(boolean adoptPermissions, boolean selectService) {
        try {
            if (selectService) {
                // Only the voice-interaction service setting is needed, not the default assistant
                // role. The role observer resets this setting at boot and whenever the role
                // changes. The system binds the service when the value changes, so clear it first
                // in case it already names a service the system has given up on.
                putVoiceInteractionService("");
                Thread.sleep(500);
                putVoiceInteractionService(VIS_COMPONENT);
            }
            if (adoptPermissions) {
                // -w is what gives the instrumentation a UiAutomation connection to adopt with.
                instrumentation = new ProcessBuilder("am", "instrument", "--no-restart", "-w",
                        INSTRUMENTATION_COMPONENT)
                        .redirectErrorStream(true)
                        .start();
                Thread drain = new Thread(this::logInstrumentationOutput, "am-instrument-drain");
                drain.setDaemon(true);
                drain.start();
            }
        } catch (Throwable t) {
            Log.e(TAG, "startSession failed", t);
        }
    }

    private void putVoiceInteractionService(String value) throws Exception {
        int rc = new ProcessBuilder("settings", "put", "secure", "voice_interaction_service", value)
                .start().waitFor();
        Log.i(TAG, "voice_interaction_service=\"" + value + "\" rc=" + rc);
    }

    private void logInstrumentationOutput() {
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(instrumentation.getInputStream()))) {
            String line;
            while ((line = r.readLine()) != null) {
                Log.i(TAG, "[am instrument] " + line);
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void destroy() {
        Process process = instrumentation;
        if (process != null) {
            process.destroyForcibly();
        }
        System.exit(0);
    }
}
