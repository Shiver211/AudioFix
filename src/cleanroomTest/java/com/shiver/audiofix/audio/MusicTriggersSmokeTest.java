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
import java.util.ArrayList;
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
        List<Playback> channels = new ArrayList<>();
        for (String name : new String[]{"main", "jukebox", "preview"}) {
            channels.add(new Playback(name, loader));
        }
        try {
            String initial = select(devices.get(0));
            channels.forEach(channel -> channel.thread.start());
            await(() -> hasOnlyOutput(initial, channels.size()), channels);
            for (int round = 0; round < 3; round++) {
                for (String device : devices) {
                    long[] before = frameCounts(channels);
                    String actual = select(device);
                    await(() -> hasOnlyOutput(actual, channels.size()) && progressed(channels, before), channels);
                    require(channels.stream().allMatch(channel -> channel.stops.get() == 0),
                            "切换不应停止原曲目");
                    System.out.println("Music Triggers 三频道实际输出验证通过：" + actual
                            + "；连续帧数：" + java.util.Arrays.toString(frameCounts(channels)));
                }
            }
            for (int i = 0; i < 3; i++) {
                channels.forEach(channel -> {
                    channel.pausedObserved.set(false);
                    channel.paused.set(true);
                });
                await(() -> channels.stream().allMatch(channel -> channel.pausedObserved.get()), channels);
                long[] beforePause = frameCounts(channels);
                String pausedOutput = select(devices.get(i % devices.size()));
                await(() -> hasOnlyOutput(pausedOutput, channels.size()), channels);
                require(java.util.Arrays.equals(beforePause, frameCounts(channels)),
                        "暂停时切换不应推进音乐进度");
                channels.forEach(channel -> channel.paused.set(false));
                await(() -> progressed(channels, beforePause), channels);
            }
            for (String device : new String[]{"", "AudioFix-test-disconnected-device"}) {
                long[] before = frameCounts(channels);
                String actual = select(device);
                await(() -> hasOnlyOutput(actual, channels.size()) && progressed(channels, before), channels);
                require(channels.stream().allMatch(channel -> channel.stops.get() == 0),
                        "回默认或缺失设备回退不应停止曲目");
            }
            System.out.println("Music Triggers 三频道原始播放循环：反复切换、暂停切换、默认与缺失设备回退、连续帧均通过");
        } finally {
            channels.forEach(channel -> {
                channel.paused.set(false);
                channel.finish.set(true);
            });
            for (Playback channel : channels) channel.thread.join(3000);
            for (Mixer.Info info : AudioSystem.getMixerInfo()) {
                for (Line line : AudioSystem.getMixer(info).getSourceLines()) {
                    line.close();
                }
            }
        }
        for (Playback channel : channels) {
            require(!channel.thread.isAlive(), "测试输出线程未退出：" + channel.thread.getName());
            require(channel.failure.get() == null, "测试输出线程失败：" + channel.failure.get());
        }
    }

    private static String select(String device) throws Exception {
        AL.destroy();
        AudioOutput.SELECTION.select(device);
        AudioOutput.createContext();
        return ALC10.alcGetString(AL.getDevice(), ALC11.ALC_ALL_DEVICES_SPECIFIER);
    }

    private static boolean hasOnlyOutput(String openAlName, int expectedCount) {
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
        return count == expectedCount;
    }

    private static long[] frameCounts(List<Playback> channels) {
        return channels.stream().mapToLong(channel -> channel.frames.get()).toArray();
    }

    private static boolean progressed(List<Playback> channels, long[] before) {
        for (int i = 0; i < channels.size(); i++) {
            if (channels.get(i).frames.get() <= before[i] + 8) return false;
        }
        return true;
    }

    private static void await(BooleanSupplier condition, List<Playback> channels) throws Exception {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (!condition.getAsBoolean()) {
            for (Playback channel : channels) {
                if (channel.failure.get() != null) throw new AssertionError("音乐线程失败", channel.failure.get());
            }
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

    private static final class Playback {
        final AtomicBoolean paused = new AtomicBoolean();
        final AtomicBoolean pausedObserved = new AtomicBoolean();
        final AtomicBoolean finish = new AtomicBoolean();
        final AtomicLong frames = new AtomicLong();
        final AtomicLong stops = new AtomicLong();
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Thread thread;

        Playback(String name, ClassLoader loader) throws Exception {
            Class<?> outputClass = Class.forName(OUTPUT, true, loader);
            Class<?> formatClass = Class.forName(LAVA + "format.AudioDataFormat", true, loader);
            Object format = Class.forName(LAVA + "format.StandardAudioDataFormats", true, loader)
                    .getField("DISCORD_PCM_S16_BE").get(null);
            Class<?> playerClass = Class.forName(LAVA + "player.AudioPlayer", true, loader);
            Constructor<?> frame = Class.forName(LAVA + "track.playback.ImmutableAudioFrame", true, loader)
                    .getConstructor(long.class, byte[].class, int.class, formatClass, String[].class);
            byte[] silence = (byte[]) formatClass.getMethod("silenceBytes").invoke(format);

            // 只运行输出循环，跳过整包频道配置；不启动这个未初始化的 Thread 对象。
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            Field unsafeField = unsafeClass.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            Object output = unsafeClass.getMethod("allocateInstance", Class.class)
                    .invoke(unsafeField.get(null), outputClass);
            Field running = outputClass.getDeclaredField("runAudioLoop");
            running.setAccessible(true);
            running.setBoolean(output, true);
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
            thread = new Thread(() -> {
                try {
                    loop.invoke(output, player, format, 20L);
                } catch (Throwable e) {
                    failure.set(e);
                }
            }, "AudioFix Music Triggers smoke [" + name + "]");
            thread.setDaemon(true);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
