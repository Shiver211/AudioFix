package com.shiver.audiofix.compat.musictriggers;

import com.shiver.audiofix.AudioFix;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Line;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import java.util.ArrayList;
import java.util.List;

public final class MusicTriggersAudio {
    private static volatile Output output = new Output("");

    private MusicTriggersAudio() { }

    public static void outputChanged(String device) {
        String name = device == null ? "" : device;
        if (!output.device.equals(name)) {
            output = new Output(name);
            SwitchingAudioLine.outputChanged();
        }
    }

    public static Line getLine(Line.Info info) throws LineUnavailableException {
        return SwitchingAudioLine.create(info, () -> output, MusicTriggersAudio::findLine);
    }

    private static SwitchingAudioLine.Choice findLine(Line.Info info, String device) throws LineUnavailableException {
        List<Mixer.Info> mixers = new ArrayList<>();
        for (Mixer.Info mixer : AudioSystem.getMixerInfo()) {
            if (AudioSystem.getMixer(mixer).isLineSupported(info)) {
                mixers.add(mixer);
            }
        }
        Mixer.Info selected = selectMixer(device, mixers);
        if (selected != null) {
            return new SwitchingAudioLine.Choice(
                    (SourceDataLine) AudioSystem.getMixer(selected).getLine(info), selected.getName());
        }
        if (!device.isEmpty()) {
            AudioFix.LOGGER.warn("Music Triggers 找不到对应的 Java Sound 设备，暂用系统默认：{}", device);
        }
        return new SwitchingAudioLine.Choice((SourceDataLine) AudioSystem.getLine(info), "系统默认");
    }

    static Mixer.Info selectMixer(String device, List<Mixer.Info> mixers) {
        String prefix = "OpenAL Soft on ";
        String name = device.startsWith(prefix) ? device.substring(prefix.length()) : device;
        Mixer.Info truncated = null;
        int matches = 0;
        for (Mixer.Info mixer : mixers) {
            if (name.equals(mixer.getName())) {
                return mixer;
            }
            if (mixer.getName().length() == 31 && name.startsWith(mixer.getName())) {
                truncated = mixer;
                matches++;
            }
        }
        return matches == 1 ? truncated : null;
    }

    static final class Output {
        final String device;

        Output(String device) { this.device = device; }
    }
}
