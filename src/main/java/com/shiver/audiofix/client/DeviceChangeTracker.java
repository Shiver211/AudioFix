package com.shiver.audiofix.client;

import java.util.Objects;

final class DeviceChangeTracker {
    private boolean initialized;
    private String appliedDevice;
    private String candidate;
    private int observations;
    private boolean disconnected;

    void observe(String device) {
        if (!initialized) {
            initialized = true;
            appliedDevice = device;
        }
        if (device == null) {
            disconnected = true;
        }
        if (!Objects.equals(candidate, device)) {
            candidate = device;
            observations = 0;
        }
        observations = Math.min(2, observations + 1);
    }

    void queryFailed() {
        candidate = null;
        observations = 0;
    }

    String pendingDevice() {
        return candidate != null && observations >= 2
                && (disconnected || !candidate.equals(appliedDevice)) ? candidate : null;
    }

    void applied(String device) {
        appliedDevice = device;
        disconnected = candidate == null;
    }
}
