package com.shiver.audiofix.audio;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

final class OutputSelection {
    private static final String OPENAL_PREFIX = "OpenAL Soft on ";
    private volatile String preferred = "";
    private volatile List<String> devices = Collections.emptyList();

    String preferred() { return preferred; }

    List<String> devices() { return devices; }

    void select(String device) { preferred = device; }

    void updateDevices(List<String> names) {
        LinkedHashSet<String> unique = new LinkedHashSet<>(names);
        unique.remove("");
        devices = Collections.unmodifiableList(new ArrayList<>(unique));
    }

    boolean migratePreferred() {
        if (preferred.isEmpty() || devices.contains(preferred)) {
            return false;
        }
        String alias = preferred.startsWith(OPENAL_PREFIX)
                ? preferred.substring(OPENAL_PREFIX.length()) : OPENAL_PREFIX + preferred;
        if (!devices.contains(alias)) {
            return false;
        }
        preferred = alias;
        return true;
    }

    String next() {
        if (preferred.isEmpty()) {
            return devices.isEmpty() ? "" : devices.get(0);
        }
        int index = devices.indexOf(preferred);
        return index < 0 || index + 1 == devices.size() ? "" : devices.get(index + 1);
    }

    boolean isAvailable() {
        return !preferred.isEmpty() && devices.contains(preferred);
    }

    String target(String defaultDevice) {
        if (isAvailable()) {
            return "device:" + preferred;
        }
        return defaultDevice == null ? null : "default:" + defaultDevice;
    }
}
