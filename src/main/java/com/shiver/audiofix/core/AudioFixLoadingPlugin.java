package com.shiver.audiofix.core;

import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;

import java.util.Locale;
import java.util.Map;

@IFMLLoadingPlugin.Name("AudioFix")
@IFMLLoadingPlugin.MCVersion("1.12.2")
@IFMLLoadingPlugin.TransformerExclusions("com.shiver.audiofix.core.")
public final class AudioFixLoadingPlugin implements IFMLLoadingPlugin {
    public static boolean isUnsupportedPlatform() {
        return !System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    }

    @Override
    public String[] getASMTransformerClass() {
        if (isUnsupportedPlatform()) {
            return new String[0];
        }
        return new String[]{
                "com.shiver.audiofix.core.AudioDeviceTransformer",
                "com.shiver.audiofix.core.CleanroomAudioTransformer",
                "com.shiver.audiofix.core.MusicTriggersTransformer"
        };
    }

    @Override
    public String getModContainerClass() { return null; }

    @Override
    public String getSetupClass() { return null; }

    @Override
    public void injectData(Map<String, Object> data) { }

    @Override
    public String getAccessTransformerClass() { return null; }
}
