package com.shiver.audiofix.device;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import static org.junit.jupiter.api.Assertions.assertTrue;

class NativeAudioDeviceTest {
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void windowsCanReadAndReleaseDefaultEndpointRepeatedly() {
        checkNativeDevice(new WindowsAudioDevice());
    }

    @Test
    @EnabledOnOs(OS.MAC)
    void macCanReadDefaultOutput() {
        checkNativeDevice(new MacAudioDevice());
    }

    private void checkNativeDevice(DefaultAudioDevice device) {
        for (int i = 0; i < 20; i++) {
            String id = device.readId();
            assertTrue(id == null || !id.isEmpty());
            if (i == 0) {
                System.out.println("系统默认输出设备：" + id);
            }
        }
    }
}
