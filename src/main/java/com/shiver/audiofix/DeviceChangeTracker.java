package com.shiver.audiofix;

import java.util.Objects;

/** 只在客户端线程使用；连续两次观测一致才切换，短暂无设备时等待恢复。 */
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

    // 查询失败不是拔出设备，不改变已应用的设备，也不使用过期的候选值。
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
