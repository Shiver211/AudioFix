package com.shiver.audiofix.audio;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class OutputSelectionTest {
    private final OutputSelection selection = new OutputSelection();

    @Test
    void cyclesThroughDevicesAndBackToDefault() {
        selection.updateDevices(Arrays.asList("扬声器", "耳机", "扬声器", ""));
        assertEquals(2, selection.devices().size());
        assertEquals("", selection.preferred());
        selection.select(selection.next());
        assertEquals("扬声器", selection.preferred());
        selection.select(selection.next());
        assertEquals("耳机", selection.preferred());
        selection.select(selection.next());
        assertEquals("", selection.preferred());
    }

    @Test
    void disconnectedPreferenceIsRetainedAndCanReturnToDefault() {
        selection.select("headphones");
        selection.updateDevices(Collections.singletonList("speaker"));
        assertEquals("default:speaker-id", selection.target("speaker-id"));
        assertEquals("headphones", selection.preferred());
        assertEquals("", selection.next());
        selection.updateDevices(Arrays.asList("speaker", "headphones"));
        assertEquals("device:headphones", selection.target("speaker-id"));
    }

    @Test
    void fixedDeviceIgnoresDefaultChangesOrMissingDefault() {
        selection.updateDevices(Collections.singletonList("headphones"));
        selection.select("headphones");
        assertEquals("device:headphones", selection.target("speaker-id"));
        assertEquals("device:headphones", selection.target("monitor-id"));
        assertEquals("device:headphones", selection.target(null));
    }

    @Test
    void noDevicesKeepsSystemDefaultAndWaitsForAnOutput() {
        assertEquals("", selection.next());
        assertNull(selection.target(null));
        assertEquals("default:speaker-id", selection.target("speaker-id"));
    }

    @Test
    void migratesOldNamesAndKeepsCyclingFromTheSameDevice() {
        selection.select("扬声器 (Realtek(R) Audio)");
        selection.updateDevices(Arrays.asList("OpenAL Soft on 扬声器 (Realtek(R) Audio)",
                "OpenAL Soft on Headphones"));
        assertTrue(selection.migratePreferred());
        assertEquals("OpenAL Soft on 扬声器 (Realtek(R) Audio)", selection.preferred());
        assertTrue(selection.isAvailable());
        assertEquals("OpenAL Soft on Headphones", selection.next());
        assertFalse(selection.migratePreferred());
    }

    @Test
    void exactMatchWinsAndDisconnectedPreferenceStaysSaved() {
        selection.select("speaker");
        selection.updateDevices(Arrays.asList("speaker", "OpenAL Soft on speaker"));
        assertFalse(selection.migratePreferred());
        assertEquals("speaker", selection.preferred());
        selection.updateDevices(Collections.emptyList());
        assertFalse(selection.migratePreferred());
        assertEquals("speaker", selection.preferred());
    }

    @Test
    void canReturnToOlderAudioLibraryWithoutLosingPreference() {
        selection.select("OpenAL Soft on speaker");
        selection.updateDevices(Collections.singletonList("speaker"));
        assertTrue(selection.migratePreferred());
        assertEquals("speaker", selection.preferred());
        selection.select("");
        assertFalse(selection.migratePreferred());
        assertEquals("", selection.preferred());
    }
}
