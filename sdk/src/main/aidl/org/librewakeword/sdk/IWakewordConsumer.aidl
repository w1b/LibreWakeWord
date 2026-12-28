package org.librewakeword.sdk;

import org.librewakeword.sdk.WakewordAvailability;
import org.librewakeword.sdk.WakewordEvent;
import org.librewakeword.sdk.IWakewordDeliveryCallback;

interface IWakewordConsumer {
    oneway void completeMicrophoneHandoff(
        in WakewordEvent event,
        in IWakewordDeliveryCallback callback
    );
    oneway void onWakewordEvent(in WakewordEvent event, in IWakewordDeliveryCallback callback);
    oneway void onAvailabilityChanged(in WakewordAvailability availability);
}
