package com.shiver.audiofix.compat.musictriggers;

import com.shiver.audiofix.AudioFix;

import javax.sound.sampled.Line;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.function.Supplier;

final class SwitchingAudioLine implements InvocationHandler {
    private final Line.Info info;
    private final Supplier<MusicTriggersAudio.Output> output;
    private final Factory factory;
    private MusicTriggersAudio.Output applied;
    private Choice current;
    private Method openMethod;
    private Object[] openArguments;
    private boolean started;
    private boolean written;

    private SwitchingAudioLine(Line.Info info, Supplier<MusicTriggersAudio.Output> output, Factory factory)
            throws LineUnavailableException {
        this.info = info;
        this.output = output;
        this.factory = factory;
        applied = output.get();
        current = factory.getLine(info, applied.device);
    }

    static SourceDataLine create(Line.Info info, Supplier<MusicTriggersAudio.Output> output, Factory factory)
            throws LineUnavailableException {
        return (SourceDataLine) Proxy.newProxyInstance(SourceDataLine.class.getClassLoader(),
                new Class<?>[]{SourceDataLine.class}, new SwitchingAudioLine(info, output, factory));
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        String name = method.getName();
        if ("write".equals(name) || "drain".equals(name)) {
            refresh();
        }
        // 新设备没有缓冲可等待，避免暂停期间在空输出流的 drain 中阻塞。
        if ("drain".equals(name) && !written) {
            return null;
        }
        try {
            Object result = method.invoke(current.line, args);
            switch (name) {
                case "open":
                    openMethod = method;
                    openArguments = args == null ? null : args.clone();
                    break;
                case "close":
                    openMethod = null;
                    started = false;
                    written = false;
                    break;
                case "start":
                    started = true;
                    break;
                case "stop":
                    started = false;
                    break;
                case "write":
                    written |= (int) result > 0;
                    break;
                case "drain":
                case "flush":
                    written = false;
                    break;
            }
            return result;
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private void refresh() {
        MusicTriggersAudio.Output requested = output.get();
        if (requested == applied || openMethod == null) {
            return;
        }
        applied = requested;
        Choice replacement = null;
        try {
            replacement = factory.getLine(info, requested.device);
            openMethod.invoke(replacement.line, openArguments);
            if (started) {
                replacement.line.start();
            }
        } catch (Exception e) {
            if (replacement != null) {
                replacement.line.close();
            }
            AudioFix.LOGGER.warn("Music Triggers 输出切换失败，保留原输出：{}", requested.device, e);
            return;
        }
        // 在音乐线程内更换输出，保留原解码器和曲目进度；舍弃旧设备的少量缓冲。
        current.line.stop();
        current.line.flush();
        current.line.close();
        current = replacement;
        written = false;
    }

    interface Factory {
        Choice getLine(Line.Info info, String device) throws LineUnavailableException;
    }

    static final class Choice {
        final SourceDataLine line;
        final String name;

        Choice(SourceDataLine line, String name) {
            this.line = line;
            this.name = name;
        }
    }
}
