package com.shiver.audiofix.compat.musictriggers;

import org.junit.jupiter.api.Test;

import javax.sound.sampled.Mixer;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class MusicTriggersAudioTest {
    @Test
    void matchesOpenAlAndJavaSoundNames() {
        Mixer.Info monitor = mixer("Mi Monitor (NVIDIA High Definition Audio)");
        Mixer.Info speaker = mixer("扬声器 (Realtek(R) Audio)");
        assertSame(speaker, MusicTriggersAudio.selectMixer(
                "OpenAL Soft on 扬声器 (Realtek(R) Audio)", Arrays.asList(monitor, speaker)));
        assertSame(speaker, MusicTriggersAudio.selectMixer(speaker.getName(), Arrays.asList(monitor, speaker)));
        assertNull(MusicTriggersAudio.selectMixer("", Arrays.asList(monitor, speaker)));
        assertNull(MusicTriggersAudio.selectMixer("disconnected", Arrays.asList(monitor, speaker)));
    }

    @Test
    void acceptsOnlyUnambiguousTruncatedNamesAndPrefersExactMatch() {
        String name = "Mi Monitor (NVIDIA High Definition Audio)";
        Mixer.Info truncated = mixer(name.substring(0, 31));
        Mixer.Info full = mixer(name);
        assertSame(truncated, MusicTriggersAudio.selectMixer(name, Collections.singletonList(truncated)));
        assertSame(full, MusicTriggersAudio.selectMixer(name, Arrays.asList(truncated, full)));
        assertNull(MusicTriggersAudio.selectMixer(name, Arrays.asList(truncated, mixer(truncated.getName()))));
        assertNull(MusicTriggersAudio.selectMixer(name, Collections.singletonList(mixer("Mi Monitor"))));
    }

    private static Mixer.Info mixer(String name) {
        return new Mixer.Info(name, "test", "test", "1") { };
    }
}
