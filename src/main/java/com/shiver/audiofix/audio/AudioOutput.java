package com.shiver.audiofix.audio;

import com.shiver.audiofix.AudioFix;
import com.shiver.audiofix.compat.musictriggers.MusicTriggersAudio;
import net.minecraftforge.common.config.Configuration;
import org.lwjgl.LWJGLException;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALC11;

import java.io.File;
import java.util.Collections;
import java.util.Locale;

public final class AudioOutput {
    static final OutputSelection SELECTION = new OutputSelection();
    private static Configuration config;
    private static volatile boolean hooked;
    private static boolean enumerationSupported;
    private static boolean enumerationWarned;

    private AudioOutput() { }

    private static boolean supportedPlatform() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return os.startsWith("windows") || os.startsWith("mac") || os.startsWith("darwin");
    }

    public static void initialize(File configDirectory) {
        File directory = new File(configDirectory, "audiofix");
        BundledOpenAl.initialize(directory);
        config = new Configuration(new File(directory, "audio.cfg"));
        config.load();
        SELECTION.select(config.getString("outputDevice", Configuration.CATEGORY_GENERAL, "",
                "OpenAL device name. Empty = follow the system default. / 留空表示跟随系统默认。"));
        if (config.hasChanged()) {
            config.save();
        }
    }

    public static void cycle() {
        SELECTION.select(SELECTION.next());
        saveSelection();
    }

    public static String preferredDevice() {
        return SELECTION.preferred();
    }

    public static boolean isPreferredAvailable() {
        return SELECTION.isAvailable();
    }

    public static String target(String defaultDevice) {
        return SELECTION.target(defaultDevice);
    }

    private static void saveSelection() {
        config.get(Configuration.CATEGORY_GENERAL, "outputDevice", "").set(SELECTION.preferred());
        config.save();
    }

    /** 由声音库的初始化钩子调用，运行在原版声音加载线程上。 */
    public static void createContext() throws LWJGLException {
        String preferred = supportedPlatform() ? SELECTION.preferred() : "";
        try {
            BundledOpenAl.create(preferred.isEmpty() ? null : preferred);
        } catch (LWJGLException e) {
            if (preferred.isEmpty()) {
                throw e;
            }
            AudioFix.LOGGER.warn("指定音频设备不可用，暂时使用系统默认：{}", preferred);
            AL.destroy();
            BundledOpenAl.create(null);
            ALC10.alcGetError(null);
            preferred = "";
        }
        hooked = true;
        String actual = DeviceEnumeration.current(preferred);
        MusicTriggersAudio.outputChanged(actual);
        AudioFix.LOGGER.info("声音输出已初始化：{}；实际设备：{}；音频库：{}",
                preferred.isEmpty() ? "跟随系统默认" : preferred, actual, AL10.alGetString(AL10.AL_VERSION));
    }

    /** 仅在主线程确认声音系统加载完成后调用，避免与 OpenAL 的销毁/重建并发。 */
    public static void refreshDevices() {
        if (!AL.isCreated()) {
            return;
        }
        try {
            boolean all = ALC10.alcIsExtensionPresent(null, "ALC_ENUMERATE_ALL_EXT");
            enumerationSupported = all || ALC10.alcIsExtensionPresent(null, "ALC_ENUMERATION_EXT");
            if (!enumerationSupported) {
                SELECTION.updateDevices(Collections.emptyList());
                return;
            }
            SELECTION.updateDevices(DeviceEnumeration.read(
                    all ? ALC11.ALC_ALL_DEVICES_SPECIFIER : ALC10.ALC_DEVICE_SPECIFIER));
            if (SELECTION.migratePreferred()) {
                saveSelection();
            }
            enumerationWarned = false;
        } catch (RuntimeException e) {
            if (!enumerationWarned) {
                AudioFix.LOGGER.warn("无法刷新音频输出设备列表", e);
                enumerationWarned = true;
            }
        }
    }

    public static boolean canSelect() {
        return supportedPlatform() && hooked && (enumerationSupported && !SELECTION.devices().isEmpty()
                || !SELECTION.preferred().isEmpty());
    }
}
