package com.shiver.audiofix.compat.musictriggers;

import org.junit.jupiter.api.Test;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class SwitchingAudioLineTest {
    private static final AudioFormat FORMAT = new AudioFormat(48000, 16, 2, true, true);
    private static final DataLine.Info INFO = new DataLine.Info(SourceDataLine.class, FORMAT);

    @Test
    void routesFollowingFramesToNewDeviceWithoutReplayingPreviousFrames() throws Exception {
        AtomicReference<MusicTriggersAudio.Output> output = new AtomicReference<>(new MusicTriggersAudio.Output("A"));
        List<FakeLine> created = new ArrayList<>();
        SourceDataLine line = SwitchingAudioLine.create(INFO, output::get, (info, device) -> {
            FakeLine fake = new FakeLine(false);
            created.add(fake);
            return new SwitchingAudioLine.Choice(fake.line, device);
        });
        line.open(FORMAT, 19200);
        line.start();
        byte[] pcm = {1, 2, 3, 4, 5, 6, 7, 8};
        assertEquals(4, line.write(pcm, 0, 4));
        output.set(new MusicTriggersAudio.Output("B"));
        assertEquals(4, line.write(pcm, 4, 4));
        assertEquals(2, created.size());
        assertArrayEquals(new byte[]{1, 2, 3, 4}, created.get(0).bytes.toByteArray());
        assertArrayEquals(new byte[]{5, 6, 7, 8}, created.get(1).bytes.toByteArray());
        assertFalse(created.get(0).open);
        assertTrue(created.get(0).flushed);
        assertTrue(created.get(1).running);
        assertSame(FORMAT, created.get(1).format);
        assertEquals(19200, created.get(1).bufferSize);
        line.close();
        assertFalse(created.get(1).open);
    }

    @Test
    void switchesWhilePausedAndReopensReconnectedDeviceWithSameName() throws Exception {
        AtomicReference<MusicTriggersAudio.Output> output = new AtomicReference<>(new MusicTriggersAudio.Output("A"));
        List<FakeLine> created = new ArrayList<>();
        SourceDataLine line = SwitchingAudioLine.create(INFO, output::get, (info, device) -> {
            FakeLine fake = new FakeLine(false);
            created.add(fake);
            return new SwitchingAudioLine.Choice(fake.line, device);
        });
        line.open(FORMAT);
        line.start();
        line.write(new byte[4], 0, 4);
        line.drain();
        output.set(new MusicTriggersAudio.Output("A"));
        line.drain();
        assertEquals(2, created.size());
        assertFalse(created.get(0).open);
        assertTrue(created.get(1).started, "缓冲播放完毕不等于调用方停止了输出流");
        assertFalse(created.get(1).drained, "新输出没有音频数据，不应等待缓冲播放结束");
        line.drain();
        assertEquals(2, created.size());
        line.close();
    }

    @Test
    void failedSwitchKeepsOldStreamAndNextChangeCanRecover() throws Exception {
        AtomicReference<MusicTriggersAudio.Output> output = new AtomicReference<>(new MusicTriggersAudio.Output("A"));
        List<FakeLine> created = new ArrayList<>();
        SourceDataLine line = SwitchingAudioLine.create(INFO, output::get, (info, device) -> {
            FakeLine fake = new FakeLine("B".equals(device));
            created.add(fake);
            return new SwitchingAudioLine.Choice(fake.line, device);
        });
        line.open(FORMAT, 19200);
        line.start();
        output.set(new MusicTriggersAudio.Output("B"));
        byte[] pcm = {1, 2, 3, 4};
        assertEquals(4, line.write(pcm, 0, 4));
        assertEquals(4, line.write(pcm, 0, 4));
        assertEquals(2, created.size(), "失败后不应逐帧反复尝试");
        assertTrue(created.get(0).open);
        assertFalse(created.get(1).open);
        assertEquals(8, created.get(0).bytes.size());
        output.set(new MusicTriggersAudio.Output("C"));
        assertEquals(4, line.write(pcm, 0, 4));
        assertFalse(created.get(0).open);
        assertEquals(4, created.get(2).bytes.size());
        line.close();
    }

    @Test
    void preservesCheckedExceptionsFromOriginalLine() throws Exception {
        SourceDataLine line = SwitchingAudioLine.create(INFO, () -> new MusicTriggersAudio.Output("A"),
                (info, device) -> new SwitchingAudioLine.Choice(new FakeLine(true).line, device));
        assertThrows(LineUnavailableException.class, () -> line.open(FORMAT));
        line.close();
    }

    private static final class FakeLine {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final SourceDataLine line;
        boolean open;
        boolean running;
        boolean started;
        boolean flushed;
        boolean drained;
        AudioFormat format;
        int bufferSize;

        FakeLine(boolean failOpen) {
            line = (SourceDataLine) Proxy.newProxyInstance(SourceDataLine.class.getClassLoader(),
                    new Class<?>[]{SourceDataLine.class}, (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "open":
                                if (failOpen) throw new LineUnavailableException("test unavailable");
                                format = (AudioFormat) args[0];
                                bufferSize = args.length > 1 ? (int) args[1] : 0;
                                open = true;
                                return null;
                            case "start": running = true; started = true; return null;
                            case "stop": running = false; return null;
                            case "flush": flushed = true; return null;
                            case "drain": drained = true; running = false; return null;
                            case "close": open = false; running = false; return null;
                            case "isRunning": return running;
                            case "write":
                                assertTrue(open && running);
                                bytes.write((byte[]) args[0], (int) args[1], (int) args[2]);
                                return args[2];
                            default: throw new AssertionError(method.getName());
                        }
                    });
        }
    }
}
