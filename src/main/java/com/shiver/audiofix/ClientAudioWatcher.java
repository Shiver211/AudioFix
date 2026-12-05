package com.shiver.audiofix;

import com.shiver.audiofix.device.DefaultAudioDevice;
import com.shiver.audiofix.device.MacAudioDevice;
import com.shiver.audiofix.device.WindowsAudioDevice;
import net.minecraft.client.audio.SoundManager;
import net.minecraftforge.client.event.sound.SoundLoadEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;

import java.lang.reflect.Field;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class ClientAudioWatcher {
    private static final long RELOAD_COOLDOWN = TimeUnit.SECONDS.toNanos(5);
    private final Field loaded = ReflectionHelper.findField(SoundManager.class, "loaded", "field_148617_f");
    private final DeviceChangeTracker changes = new DeviceChangeTracker();
    private volatile Sample latest;
    private Sample consumed;
    private SoundManager manager;
    private long nextReload;
    private String reloadingDevice;
    private boolean disabled;

    void start() {
        Thread thread = new Thread(this::watchDevices, "AudioFix Device Watcher");
        thread.setDaemon(true);
        thread.start();
    }

    private void watchDevices() {
        try {
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            DefaultAudioDevice device;
            if (os.startsWith("windows")) {
                device = new WindowsAudioDevice();
            } else if (os.startsWith("mac") || os.startsWith("darwin")) {
                device = new MacAudioDevice();
            } else {
                AudioFix.LOGGER.info("AudioFix 暂不支持此系统：{}", os);
                return;
            }
            AudioFix.LOGGER.info("开始跟随系统默认音频输出：{}", os);
            boolean warned = false;
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    latest = new Sample(device.readId(), true);
                    warned = false;
                } catch (RuntimeException e) {
                    latest = new Sample(null, false);
                    if (!warned) {
                        AudioFix.LOGGER.warn("无法读取默认音频设备，将继续重试", e);
                        warned = true;
                    }
                }
                Thread.sleep(1000);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException | LinkageError e) {
            latest = new Sample(null, false);
            AudioFix.LOGGER.error("系统音频接口不可用，自动切换已停用", e);
        }
    }

    @SubscribeEvent
    public void onSoundLoad(SoundLoadEvent event) {
        manager = event.getManager();
        // 该事件只表示启动了异步加载，不表示加载已经完成。
        nextReload = System.nanoTime() + RELOAD_COOLDOWN;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || disabled) {
            return;
        }
        Sample sample = latest;
        if (sample != null && sample != consumed) {
            consumed = sample;
            if (sample.success) {
                changes.observe(sample.id);
            } else {
                changes.queryFailed();
            }
        }
        if (manager == null) {
            return;
        }
        try {
            // 等待原版 Sound Library Loader 完成，避免重建尚在初始化的 OpenAL。
            if (!loaded.getBoolean(manager)) {
                return;
            }
            if (reloadingDevice != null) {
                changes.applied(reloadingDevice);
                AudioFix.LOGGER.info("声音系统已重载，默认输出设备：{}", reloadingDevice);
                reloadingDevice = null;
            }
            String target = changes.pendingDevice();
            if (target != null && System.nanoTime() >= nextReload) {
                AudioFix.LOGGER.info("默认输出设备发生变化，重载声音系统：{}", target);
                manager.reloadSoundSystem();
                reloadingDevice = target;
                nextReload = System.nanoTime() + RELOAD_COOLDOWN;
            }
        } catch (IllegalAccessException | RuntimeException e) {
            disabled = true;
            AudioFix.LOGGER.error("声音重载失败，自动切换已停用", e);
        }
    }

    private static final class Sample {
        final String id;
        final boolean success;

        Sample(String id, boolean success) {
            this.id = id;
            this.success = success;
        }
    }
}
