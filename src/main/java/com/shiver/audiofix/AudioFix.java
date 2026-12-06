package com.shiver.audiofix;

import com.shiver.audiofix.audio.AudioOutput;
import com.shiver.audiofix.client.ClientAudioWatcher;
import com.shiver.audiofix.client.SoundOptionsButton;
import com.shiver.audiofix.core.AudioFixLoadingPlugin;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = Tags.MOD_ID, name = Tags.MOD_NAME, version = Tags.VERSION,
        clientSideOnly = true, acceptableRemoteVersions = "*", acceptedMinecraftVersions = "[1.12.2]")
public final class AudioFix {
    public static final Logger LOGGER = LogManager.getLogger(Tags.MOD_NAME);

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        if (AudioFixLoadingPlugin.isUnsupportedPlatform()) {
            return;
        }
        try {
            AudioOutput.initialize(event.getModConfigurationDirectory());
            ClientAudioWatcher watcher = new ClientAudioWatcher();
            MinecraftForge.EVENT_BUS.register(watcher);
            MinecraftForge.EVENT_BUS.register(new SoundOptionsButton(watcher));
            watcher.start();
        } catch (RuntimeException | LinkageError e) {
            LOGGER.error("AudioFix 初始化失败，自动切换已停用", e);
        }
    }
}
