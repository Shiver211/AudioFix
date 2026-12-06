package com.shiver.audiofix.audio;

import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.fml.relauncher.FMLInjectionData;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Tag("openal")
@EnabledOnOs(OS.WINDOWS)
@EnabledIfSystemProperty(named = "os.arch", matches = "(?i)(amd64|x86_64)")
class BundledOpenAlTest {
    @Test
    void realDevicesOpenAfterMigrationAndMissingDeviceFallsBack() throws Exception {
        Path temporary = Files.createTempDirectory(
                Files.createDirectories(Paths.get("build/openal-smoke")), "run-");
        String previousPath = System.getProperty("org.lwjgl.librarypath");
        File configDirectory = temporary.resolve("config").toFile();
        File config = new File(configDirectory, "audiofix/audio.cfg");
        Field minecraftHome = FMLInjectionData.class.getDeclaredField("minecraftHome");
        minecraftHome.setAccessible(true);
        Object previousHome = minecraftHome.get(null);
        minecraftHome.set(null, temporary.toFile());
        try {
            AudioOutput.initialize(configDirectory);
            assertTrue(config.isFile());
            assertFalse(new File(configDirectory, "audiofix.cfg").exists());
            AudioOutput.createContext();
            assertTrue(AL10.alGetString(AL10.AL_VERSION).contains(BundledOpenAl.VERSION));
            AudioOutput.refreshDevices();
            List<String> devices = new ArrayList<>(AudioOutput.SELECTION.devices());
            assertFalse(devices.isEmpty(), "原生验证需要至少一个可用输出设备");
            assertTrue(devices.contains(DeviceEnumeration.current("")), "实际设备名应能匹配枚举结果");
            System.out.println("实际可选音频设备：" + devices);
            for (String device : devices) {
                AL.destroy();
                AudioOutput.SELECTION.select(device);
                // 直接打开以禁止回退掩盖指定设备初始化失败。
                BundledOpenAl.create(device);
                assertNotNull(AL.getDevice());
                assertNotNull(AL.getContext());
                assertEquals(device, DeviceEnumeration.current(device));
                assertTrue(AL10.alGetString(AL10.AL_VERSION).contains(BundledOpenAl.VERSION));
                System.out.println("已直接打开设备：" + device);
                assertEquals(previousPath, System.getProperty("org.lwjgl.librarypath"));
            }

            String current = devices.get(0);
            assertTrue(current.startsWith("OpenAL Soft on "));
            AL.destroy();
            Configuration oldConfig = new Configuration(config);
            oldConfig.load();
            oldConfig.get(Configuration.CATEGORY_GENERAL, "outputDevice", "")
                    .set(current.substring("OpenAL Soft on ".length()));
            oldConfig.save();
            AudioOutput.initialize(configDirectory);
            AudioOutput.createContext();
            AudioOutput.refreshDevices();
            assertEquals(current, AudioOutput.SELECTION.preferred());
            assertNotNull(AL.getDevice());
            AL.destroy();
            AudioOutput.initialize(configDirectory);
            assertEquals(current, AudioOutput.SELECTION.preferred(), "迁移后的名称应写入配置");

            AudioOutput.SELECTION.select("AudioFix-test-disconnected-device");
            AudioOutput.createContext();
            assertTrue(AL.isCreated());
            assertTrue(AL10.alGetString(AL10.AL_VERSION).contains(BundledOpenAl.VERSION));
            assertEquals("AudioFix-test-disconnected-device", AudioOutput.SELECTION.preferred());
            assertTrue(devices.contains(DeviceEnumeration.current("")), "回退后应返回实际设备名");
            assertEquals(previousPath, System.getProperty("org.lwjgl.librarypath"));
        } finally {
            AL.destroy();
            minecraftHome.set(null, previousHome);
        }
    }
}
