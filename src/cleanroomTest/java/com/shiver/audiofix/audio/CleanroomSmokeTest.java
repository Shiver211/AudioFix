package com.shiver.audiofix.audio;

import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;
import net.minecraftforge.fml.relauncher.FMLInjectionData;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALC10;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public final class CleanroomSmokeTest {
    public static void main(String[] args) throws Exception {
        List<URL> urls = new ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            urls.add(new File(entry).toURI().toURL());
        }
        Path temporary = Files.createTempDirectory(
                Files.createDirectories(Paths.get("build/cleanroom-smoke")), "run-");
        Launch.minecraftHome = temporary.toFile();
        Launch.blackboard = new HashMap<>();
        try (LaunchClassLoader loader = new LaunchClassLoader(urls.toArray(new URL[0]))) {
            Launch.classLoader = loader;
            Thread.currentThread().setContextClassLoader(loader);
            Method inclusion = loader.getClass().getSuperclass()
                    .getDeclaredMethod("addClassLoaderInclusion", String.class);
            inclusion.setAccessible(true);
            inclusion.invoke(loader, "com.shiver.audiofix.");
            inclusion.invoke(loader, "mods.thecomputerizer.musictriggers.");
            inclusion.invoke(loader, "mods.thecomputerizer.shadow.");
            Object holder = loader.getClass().getMethod("getTransformerHolder").invoke(null);
            Method initialize = Class.forName("top.outlands.foundation.TransformerDelegate", true, loader)
                    .getDeclaredMethod("fillTransformerHolder", holder.getClass());
            initialize.setAccessible(true);
            initialize.invoke(null, holder);
            loader.addTransformerExclusion("com.shiver.audiofix.core.");
            loader.registerTransformer("net.minecraftforge.fml.common.asm.transformers.LWJGLTransformer");
            loader.registerTransformer("com.shiver.audiofix.core.AudioDeviceTransformer");
            loader.registerTransformer("com.shiver.audiofix.core.CleanroomAudioTransformer");
            loader.registerTransformer("com.shiver.audiofix.core.MusicTriggersTransformer");
            Class.forName(CleanroomSmokeTest.class.getName() + "$Checks", true, loader)
                    .getMethod("run", File.class).invoke(null, temporary.toFile());
        }
    }

    public static final class Checks {
        public static void run(File temporary) throws Exception {
            Field minecraftHome = FMLInjectionData.class.getDeclaredField("minecraftHome");
            minecraftHome.setAccessible(true);
            minecraftHome.set(null, temporary);
            Path configDirectory = temporary.toPath().resolve("config");
            Files.createDirectories(configDirectory);
            Path oldConfig = configDirectory.resolve("audiofix.cfg");
            byte[] oldContent = "general {\n S:outputDevice=ignored-old-device\n}\n"
                    .getBytes(StandardCharsets.UTF_8);
            Files.write(oldConfig, oldContent);
            String previousPath = System.getProperty("org.lwjgl.librarypath");
            require(DeviceEnumeration.usesLwjgl3(), "测试需要真实 LWJGL 3 运行库");
            AudioOutput.initialize(configDirectory.toFile());
            require(AudioOutput.preferredDevice().isEmpty(), "不应读取旧配置");
            require(Files.isRegularFile(configDirectory.resolve("audiofix/audio.cfg")), "新配置路径不正确");
            require(!Files.exists(configDirectory.resolve("audiofix/natives")), "Cleanroom 不应释放内置库");
            require(java.util.Objects.equals(previousPath, System.getProperty("org.lwjgl.librarypath")),
                    "初始化不应修改 Cleanroom 原生库路径");
            try {
                AudioOutput.createContext();
                // LWJGL 3 首次加载原生库时会自行设置解压路径。
                previousPath = System.getProperty("org.lwjgl.librarypath");
                AudioOutput.refreshDevices();
                List<String> devices = new ArrayList<>(AudioOutput.SELECTION.devices());
                require(devices.size() >= 2, "本测试需要至少两个输出设备以验证未被截断");
                System.out.println("完整设备列表：" + devices);
                for (String device : devices) {
                    AudioOutput.cycle();
                    require(device.equals(AudioOutput.preferredDevice()), "循环选择遗漏设备");
                    AL.destroy();
                    AudioOutput.createContext();
                    String actual = actualDevice();
                    require(device.equals(actual), "实际输出与指定设备不同：" + actual);
                    System.out.println("指定输出验证通过：" + actual);
                    AL.destroy();
                    AudioOutput.initialize(configDirectory.toFile());
                    require(device.equals(AudioOutput.preferredDevice()), "输出选择未保存");
                }
                AudioOutput.cycle();
                require(AudioOutput.preferredDevice().isEmpty(), "应能返回系统默认");
                AudioOutput.createContext();
                String defaultDevice = actualDevice();
                AL.destroy();
                AudioOutput.SELECTION.select("AudioFix-test-disconnected-device");
                AudioOutput.createContext();
                require(defaultDevice.equals(actualDevice()), "缺失设备应回退系统默认");
                require("AudioFix-test-disconnected-device".equals(AudioOutput.preferredDevice()),
                        "回退不应清除偏好");
                require(java.util.Objects.equals(previousPath, System.getProperty("org.lwjgl.librarypath")),
                        "不应修改 Cleanroom 原生库路径");
                require(java.util.Arrays.equals(oldContent, Files.readAllBytes(oldConfig)), "不应修改旧配置");
                System.out.println("Cleanroom 的配置、设备选择、保存、默认输出和缺失设备回退均通过");
                if (Checks.class.getClassLoader().getResource(
                        "mods/thecomputerizer/musictriggers/api/client/audio/AudioOutput.class") != null) {
                    MusicTriggersSmokeTest.run(devices);
                }
            } finally {
                AL.destroy();
            }
        }

        private static String actualDevice() throws Exception {
            Object device = AL.getDevice();
            Field handle = device.getClass().getDeclaredField("device");
            handle.setAccessible(true);
            return (String) ALC10.class.getMethod("alcGetString", long.class, int.class)
                    .invoke(null, handle.getLong(device), 0x1013);
        }

        private static void require(boolean condition, String message) {
            if (!condition) {
                throw new AssertionError(message);
            }
        }
    }
}
