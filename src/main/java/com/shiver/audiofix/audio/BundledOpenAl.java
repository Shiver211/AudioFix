package com.shiver.audiofix.audio;

import com.shiver.audiofix.AudioFix;
import org.lwjgl.LWJGLException;
import org.lwjgl.Sys;
import org.lwjgl.openal.AL;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

final class BundledOpenAl {
    static final String VERSION = "1.25.2";
    private static Path directory;

    private BundledOpenAl() { }

    static void initialize(File configDirectory) {
        directory = null;
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            return;
        }
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        if (!arch.equals("amd64") && !arch.equals("x86_64")) {
            AudioFix.LOGGER.warn("内置 OpenAL 仅支持 Windows x64，当前 Java 架构为 {}，使用启动器的音频库", arch);
            return;
        }
        String nativePath = "win64/OpenAL64.dll";
        Path target = configDirectory.toPath().resolve("audiofix/natives/openal-soft-" + VERSION)
                .resolve(nativePath).toAbsolutePath();
        try {
            Files.createDirectories(target.getParent());
            if (!Files.exists(target)) {
                try (InputStream input = BundledOpenAl.class.getResourceAsStream(
                        "/assets/audiofix/natives/" + nativePath)) {
                    if (input == null) {
                        throw new IOException("缺少内置音频库：" + nativePath);
                    }
                    Files.copy(input, target);
                }
            }
            directory = target.getParent();
            AudioFix.LOGGER.info("已准备内置 OpenAL Soft {}：{}", VERSION, target);
        } catch (IOException e) {
            AudioFix.LOGGER.warn("无法释放内置 OpenAL，使用启动器的音频库", e);
        }
    }

    static void create(String device) throws LWJGLException {
        if (directory == null) {
            AL.create(device, 44100, 60, false);
            return;
        }
        Sys.initialize();
        String previous = System.getProperty("org.lwjgl.librarypath");
        try {
            System.setProperty("org.lwjgl.librarypath", directory.toString());
            AL.create(device, 44100, 60, false);
        } finally {
            if (previous == null) {
                System.clearProperty("org.lwjgl.librarypath");
            } else {
                System.setProperty("org.lwjgl.librarypath", previous);
            }
        }
    }
}
