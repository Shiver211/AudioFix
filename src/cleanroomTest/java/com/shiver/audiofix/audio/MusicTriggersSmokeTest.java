package com.shiver.audiofix.audio;

import com.shiver.audiofix.core.MusicTriggersTransformer;
import org.apache.commons.io.IOUtils;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALC11;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Line;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** 在真实 Music Triggers 输出循环中播放静音帧，避免启动整包或改变系统默认设备。 */
final class MusicTriggersSmokeTest {
    private static final String LAVA = "mods.thecomputerizer.shadow.com.sedmelluq.discord.lavaplayer.";
    private static final String OUTPUT = "mods.thecomputerizer.musictriggers.api.client.audio.AudioOutput";

    static void run(List<String> devices) throws Exception {
        ClassLoader loader = MusicTriggersSmokeTest.class.getClassLoader();
        try (InputStream stream = loader.getResourceAsStream(OUTPUT.replace('.', '/') + ".class")) {
            byte[] original = IOUtils.toByteArray(stream);
            MusicTriggersTransformer transformer = new MusicTriggersTransformer();
            byte[] patched = transformer.transform(OUTPUT, OUTPUT, original);
            require(patched != original, "真实 Music Triggers 类未命中补丁");
            require(transformer.transform(OUTPUT, OUTPUT, patched) == patched, "补丁应可重复执行");
            require(transformer.transform("other.Class", "other.Class", original) == original,
                    "不应修改其他类");
        }
        Class<?> outputClass = Class.forName(OUTPUT, true, loader);
        Class<?> formatClass = Class.forName(LAVA + "format.AudioDataFormat", true, loader);
        Object format = Class.forName(LAVA + "format.StandardAudioDataFormats", true, loader)
                .getField("DISCORD_PCM_S16_BE").get(null);
        Class<?> playerClass = Class.forName(LAVA + "player.AudioPlayer", true, loader);
        Constructor<?> frame = Class.forName(LAVA + "track.playback.ImmutableAudioFrame", true, loader)
                .getConstructor(long.class, byte[].class, int.class, formatClass, String[].class);
        byte[] silence = (byte[]) formatClass.getMethod("silenceBytes").invoke(format);

        // 只运行输出循环，跳过需要整包频道配置的构造器；不启动这个未初始化的 Thread 对象。
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field unsafeField = unsafeClass.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Object output = unsafeClass.getMethod("allocateInstance", Class.class)
                .invoke(unsafeField.get(null), outputClass);
        Field running = outputClass.getDeclaredField("runAudioLoop");
        running.setAccessible(true);
        running.setBoolean(output, true);
        AtomicBoolean paused = new AtomicBoolean();
        AtomicBoolean pausedObserved = new AtomicBoolean();
        AtomicBoolean finish = new AtomicBoolean();
        AtomicLong frames = new AtomicLong();
        AtomicLong stops = new AtomicLong();
        Object player = Proxy.newProxyInstance(loader, new Class<?>[]{playerClass}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "isPaused":
                    boolean value = paused.get();
                    if (value) pausedObserved.set(true);
                    return value;
                case "provide":
                    if (finish.get()) running.setBoolean(output, false);
                    return frame.newInstance(frames.incrementAndGet() * 20, silence, 100, format, new String[0]);
                case "stopTrack": stops.incrementAndGet(); return null;
                default: throw new AssertionError("不应重置或操作播放器：" + method.getName());
            }
        });
        Method loop = outputClass.getDeclaredMethod("loopRunner", playerClass, formatClass, long.class);
        loop.setAccessible(true);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            try {
                loop.invoke(output, player, format, 20L);
            } catch (Throwable e) {
                failure.set(e);
            }
        }, "AudioFix Music Triggers smoke test");
        thread.setDaemon(true);
        try {
            String initial = select(devices.get(0));
            thread.start();
            await(() -> hasOnlyOutput(initial), failure);
            for (String device : devices) {
                long before = frames.get();
                String actual = select(device);
                await(() -> hasOnlyOutput(actual) && frames.get() > before + 8, failure);
                require(stops.get() == 0, "切换不应停止原曲目");
                System.out.println("Music Triggers 实际输出验证通过：" + actual + "；连续帧数：" + frames.get());
            }
            for (int i = 0; i < 3; i++) {
                pausedObserved.set(false);
                paused.set(true);
                await(pausedObserved::get, failure);
                long beforePause = frames.get();
                String pausedOutput = select(devices.get(i % devices.size()));
                await(() -> hasOnlyOutput(pausedOutput), failure);
                require(frames.get() == beforePause, "暂停时切换不应推进音乐进度");
                paused.set(false);
                await(() -> frames.get() > beforePause + 8, failure);
            }
            for (String device : new String[]{"", "AudioFix-test-disconnected-device"}) {
                long before = frames.get();
                String actual = select(device);
                await(() -> hasOnlyOutput(actual) && frames.get() > before + 8, failure);
                require(stops.get() == 0, "回默认或缺失设备回退不应停止曲目");
            }
            System.out.println("Music Triggers 原始播放循环：双设备切换、暂停切换、默认与缺失设备回退、连续帧均通过");
        } finally {
            paused.set(false);
            finish.set(true);
            thread.join(3000);
            for (Mixer.Info info : AudioSystem.getMixerInfo()) {
                for (Line line : AudioSystem.getMixer(info).getSourceLines()) {
                    line.close();
                }
            }
        }
        require(!thread.isAlive(), "测试输出线程未退出");
        require(failure.get() == null, "测试输出线程失败：" + failure.get());
    }

    private static String select(String device) throws Exception {
        AL.destroy();
        AudioOutput.SELECTION.select(device);
        AudioOutput.createContext();
        return ALC10.alcGetString(AL.getDevice(), ALC11.ALC_ALL_DEVICES_SPECIFIER);
    }

    private static boolean hasOnlyOutput(String openAlName) {
        String name = openAlName.replace("OpenAL Soft on ", "");
        int count = 0;
        for (Mixer.Info info : AudioSystem.getMixerInfo()) {
            for (Line line : AudioSystem.getMixer(info).getSourceLines()) {
                if (line instanceof SourceDataLine && line.isOpen()) {
                    if (!info.getName().equals(name)) return false;
                    count++;
                }
            }
        }
        return count == 1;
    }

    private static void await(BooleanSupplier condition, AtomicReference<Throwable> failure) throws Exception {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (!condition.getAsBoolean()) {
            if (failure.get() != null) throw new AssertionError("音乐线程失败", failure.get());
            if (System.nanoTime() >= deadline) {
                Thread.getAllStackTraces().forEach((thread, stack) -> {
                    if (thread.getName().contains("Music Triggers smoke")) {
                        for (StackTraceElement frame : stack) System.err.println(frame);
                    }
                });
                throw new AssertionError("等待实际音乐输出切换超时");
            }
            Thread.sleep(10);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
