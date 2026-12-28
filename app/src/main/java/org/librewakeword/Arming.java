package org.librewakeword;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.hardware.soundtrigger.SoundTrigger;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.os.ServiceManager;
import android.util.Log;

import com.android.internal.app.IVoiceInteractionManagerService;

import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

/**
 * Arms and disarms the detector.
 *
 * <p>Arming needs two things: the permissions borrowed by {@link HotwordInstrumentation}, and
 * {@link WakewordVoiceInteractionService} being bound by the system as the active voice-interaction
 * service. Only shell can provide them, so Shizuku is needed once per app process, in practice
 * once per boot. From then on everything here, including stopping, re-arming and switching
 * models, works without Shizuku.
 */
public final class Arming {
    private static final String TAG = "HotwordArming";
    private static final long SHIZUKU_TIMEOUT_MS = 20_000L;
    private static final int PER_USER_UID_RANGE = 100_000;

    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    // Enrolling and starting the detector block, and must not overlap a stop or a model switch.
    private static final ExecutorService worker = Executors.newSingleThreadExecutor(
            task -> new Thread(task, "hotword-arming"));
    private static final Runnable shizukuTimeout = () -> {
        Log.e(TAG, "timed out waiting for Shizuku");
        releaseShizuku();
        WakewordState.setError("Shizuku didn't start the arming session. Check that it is running.");
    };

    private static volatile Context appContext;
    /** The Shizuku user service while it is starting a session. Main thread only. */
    private static ServiceConnection shizukuConnection;

    static void init(Context context) {
        appContext = context.getApplicationContext();
        // Fires right away if Shizuku is already running, and again whenever it starts.
        Shizuku.addBinderReceivedListenerSticky(Arming::autoArm);
    }

    /** Arm button: clears a previous stop or error. */
    static void armNow() {
        WakewordState.setUserStopped(appContext, false);
        WakewordState.clearError();
        mainHandler.post(Arming::arm);
    }

    /** Arms unless the user stopped arming. */
    static void autoArm() {
        mainHandler.post(Arming::arm);
    }

    static void stop() {
        WakewordState.setUserStopped(appContext, true);
        worker.execute(Arming::disarm);
    }

    /** Re-enrolls the configured model if the detector is running, so a new one takes effect. */
    static void reloadModel() {
        worker.execute(() -> {
            if (!WakewordVoiceInteractionService.isArmed()) {
                return;
            }
            WakewordState.setArming(true);
            disarm();
            startDetector();
        });
    }

    static void onPermissionsAdopted() {
        mainHandler.post(Arming::finishShizukuSession);
    }

    static void onVoiceInteractionServiceReady() {
        mainHandler.post(Arming::finishShizukuSession);
    }

    /** Whether arming can go ahead without Shizuku. */
    static boolean isShizukuDone() {
        return HotwordInstrumentation.holdsPermissions()
                && WakewordVoiceInteractionService.isReady();
    }

    private static void arm() {
        WakewordState state = WakewordState.evaluate(appContext);
        if (state.code != WakewordState.Code.READY_TO_ARM) {
            Log.i(TAG, "not arming: " + state.label());
            return;
        }
        WakewordState.setArming(true);
        if (isShizukuDone()) {
            worker.execute(Arming::startDetector);
        } else {
            startShizukuSession();
        }
    }

    private static void startShizukuSession() {
        boolean needsPermissions = !HotwordInstrumentation.holdsPermissions();
        boolean needsBinding = !WakewordVoiceInteractionService.isReady();
        Log.i(TAG, "starting Shizuku session permissions=" + needsPermissions
                + " binding=" + needsBinding);
        shizukuConnection = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder binder) {
                try {
                    IHotwordUserService.Stub.asInterface(binder)
                            .startSession(needsPermissions, needsBinding);
                } catch (Throwable t) {
                    failShizukuSession("Could not start arming", t);
                }
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
            }
        };
        mainHandler.postDelayed(shizukuTimeout, SHIZUKU_TIMEOUT_MS);
        try {
            Shizuku.bindUserService(userServiceArgs(), shizukuConnection);
        } catch (Throwable t) {
            failShizukuSession("Could not reach Shizuku", t);
        }
    }

    /** Lets go of Shizuku and starts the detector once it has provided everything. */
    private static void finishShizukuSession() {
        if (shizukuConnection == null || !isShizukuDone()) {
            return;
        }
        releaseShizuku();
        worker.execute(Arming::startDetector);
    }

    private static void failShizukuSession(String message, Throwable t) {
        Log.e(TAG, message, t);
        releaseShizuku();
        WakewordState.setError(message + ": " + rootCause(t));
    }

    /** Ends the shell-side processes. The adopted permissions don't depend on them. */
    private static void releaseShizuku() {
        mainHandler.removeCallbacks(shizukuTimeout);
        ServiceConnection connection = shizukuConnection;
        shizukuConnection = null;
        if (connection == null) {
            return;
        }
        try {
            Shizuku.unbindUserService(userServiceArgs(), connection, true);
        } catch (Throwable t) {
            // Shizuku itself is gone, and its user service with it.
            Log.w(TAG, "could not stop the Shizuku user service", t);
        }
    }

    private static Shizuku.UserServiceArgs userServiceArgs() {
        return new Shizuku.UserServiceArgs(
                new ComponentName(appContext.getPackageName(), HotwordUserService.class.getName()))
                .daemon(false)
                .processNameSuffix("hotword")
                .debuggable(false)
                // Bump whenever HotwordUserService changes so Shizuku replaces a running one.
                .version(22);
    }

    /** Runs on the worker. */
    private static void startDetector() {
        try {
            if (WakewordState.isUserStopped(appContext)) {
                return;
            }
            WakewordVoiceInteractionService service = WakewordVoiceInteractionService.current();
            if (service == null) {
                throw new IllegalStateException("Voice interaction service is not running");
            }
            enrollModel();
            if (!service.arm()) {
                service.disarm();
                throw new IllegalStateException("Detector did not start");
            }
            Log.i(TAG, "armed");
        } catch (Throwable t) {
            Log.e(TAG, "arming failed", t);
            WakewordState.setError("Arming failed: " + rootCause(t));
        } finally {
            WakewordState.setArming(false);
        }
    }

    /** Runs on the worker. */
    private static void disarm() {
        WakewordVoiceInteractionService service = WakewordVoiceInteractionService.current();
        if (service == null) {
            return;
        }
        try {
            service.disarm();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** (Re)writes the configured model into the system keyphrase database for this user. */
    private static void enrollModel() throws Exception {
        ModelConfig cfg = ModelConfig.load(appContext);
        byte[] modelData = ModelConfig.readModelBytes(appContext);
        IVoiceInteractionManagerService vims = IVoiceInteractionManagerService.Stub.asInterface(
                ServiceManager.getService("voiceinteraction"));
        SoundTrigger.Keyphrase keyphrase = new SoundTrigger.Keyphrase(cfg.keyphraseId,
                SoundTrigger.RECOGNITION_MODE_VOICE_TRIGGER, cfg.locale(), cfg.phrase,
                new int[]{Process.myUid() / PER_USER_UID_RANGE});
        SoundTrigger.KeyphraseSoundModel model = new SoundTrigger.KeyphraseSoundModel(
                UUID.randomUUID(), cfg.vendorUuid, modelData,
                new SoundTrigger.Keyphrase[]{keyphrase}, cfg.modelVersion);
        // Each enrollment uses a fresh model UUID, so remove the previous one first.
        vims.deleteKeyphraseSoundModel(cfg.keyphraseId, cfg.localeTag);
        int status = vims.updateKeyphraseSoundModel(model);
        if (status != SoundTrigger.STATUS_OK) {
            throw new IllegalStateException("updateKeyphraseSoundModel returned " + status);
        }
        Log.i(TAG, "enrolled \"" + cfg.phrase + "\" " + cfg.localeTag + " id=" + cfg.keyphraseId
                + " " + cfg.describeModel());
    }

    static String rootCause(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null) cur = cur.getCause();
        return cur.getMessage() != null ? cur.getMessage() : cur.getClass().getSimpleName();
    }

    private Arming() {
    }
}
