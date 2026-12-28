package org.librewakeword;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Starts the app process after boot and after an update; its Application then arms if it can. */
public class StartupReceiver extends BroadcastReceiver {
    private static final String TAG = "LibreWakeWordStartup";

    @Override
    public void onReceive(Context context, Intent intent) {
        Log.i(TAG, "received " + (intent == null ? "" : intent.getAction()));
    }
}
