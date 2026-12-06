package com.shiver.audiofix.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class DeviceChangeTrackerTest {
    private final DeviceChangeTracker tracker = new DeviceChangeTracker();

    @Test
    void startupAndUnchangedOutputDoNotReload() {
        tracker.observe("speaker");
        tracker.observe("speaker");
        assertNull(tracker.pendingDevice());
    }

    @Test
    void stableChangeReloadsOnce() {
        tracker.observe("speaker");
        tracker.observe("headphones");
        assertNull(tracker.pendingDevice());
        tracker.observe("headphones");
        assertEquals("headphones", tracker.pendingDevice());
        tracker.applied("headphones");
        tracker.observe("headphones");
        assertNull(tracker.pendingDevice());
    }

    @Test
    void fallbackAndReconnectEachTriggerOneStableReload() {
        tracker.observe("device:headphones");
        tracker.observe("device:headphones");
        assertNull(tracker.pendingDevice());

        tracker.observe("default:speaker-id");
        assertNull(tracker.pendingDevice());
        tracker.observe("default:speaker-id");
        assertEquals("default:speaker-id", tracker.pendingDevice());
        tracker.applied(tracker.pendingDevice());
        assertNull(tracker.pendingDevice());

        tracker.observe("device:headphones");
        assertNull(tracker.pendingDevice());
        tracker.observe("device:headphones");
        assertEquals("device:headphones", tracker.pendingDevice());
        tracker.applied(tracker.pendingDevice());
        assertNull(tracker.pendingDevice());
    }

    @Test
    void shortLivedDeviceChangeIsIgnored() {
        tracker.observe("speaker");
        tracker.observe("headphones");
        tracker.observe("speaker");
        tracker.observe("speaker");
        assertNull(tracker.pendingDevice());
    }

    @Test
    void latestStableDeviceWins() {
        tracker.observe("speaker");
        tracker.observe("headphones");
        tracker.observe("headphones");
        tracker.observe("monitor");
        assertNull(tracker.pendingDevice());
        tracker.observe("monitor");
        assertEquals("monitor", tracker.pendingDevice());
    }

    @Test
    void noOutputWaitsAndSameDeviceReconnects() {
        tracker.observe("headphones");
        tracker.observe(null);
        tracker.observe(null);
        assertNull(tracker.pendingDevice());
        tracker.observe("headphones");
        tracker.observe("headphones");
        assertEquals("headphones", tracker.pendingDevice());
    }

    @Test
    void deviceAppearingAfterSilentStartupReloads() {
        tracker.observe(null);
        tracker.observe("speaker");
        tracker.observe("speaker");
        assertEquals("speaker", tracker.pendingDevice());
    }

    @Test
    void queryFailureCancelsStaleReloadWithoutPretendingToDisconnect() {
        tracker.observe("speaker");
        tracker.observe("headphones");
        tracker.observe("headphones");
        tracker.queryFailed();
        assertNull(tracker.pendingDevice());
        tracker.observe("speaker");
        tracker.observe("speaker");
        assertNull(tracker.pendingDevice());
    }

    @Test
    void changeDuringReloadRemainsPending() {
        tracker.observe("speaker");
        tracker.observe("headphones");
        tracker.observe("headphones");
        tracker.observe("monitor");
        tracker.observe("monitor");
        tracker.applied("headphones");
        assertEquals("monitor", tracker.pendingDevice());
    }

    @Test
    void disconnectDuringReloadStillRequiresRecovery() {
        tracker.observe("speaker");
        tracker.observe("headphones");
        tracker.observe("headphones");
        tracker.observe(null);
        tracker.applied("headphones");
        tracker.observe("headphones");
        tracker.observe("headphones");
        assertEquals("headphones", tracker.pendingDevice());
    }
}
