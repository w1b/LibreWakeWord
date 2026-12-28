package org.librewakeword.sdk;

oneway interface IWakewordDeliveryCallback {
    void acknowledge(String eventId);
}
