package com.shiver.audiofix.compat.musictriggers;

import javax.sound.sampled.Line;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

final class SwitchingAudioLine implements InvocationHandler {
    private static final Set<SwitchingAudioLine> LINES = Collections.newSetFromMap(new WeakHashMap<>());
    private static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_DELAY_MILLIS = 500;
    private static final ScheduledExecutorService SWITCHER = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "AudioFix Music Triggers device switch");
        thread.setDaemon(true);
        return thread;
    });

    private final Line.Info info;
    private final Supplier<MusicTriggersAudio.Output> output;
    private final Factory factory;
    private final ScheduledExecutorService scheduler;
    private MusicTriggersAudio.Output attempted;
    private Choice current;
    private Method openMethod;
    private Object[] openArguments;
    private boolean started;
    private boolean written;
    private int attempts;
    private ScheduledFuture<?> pendingRetry;

    private SwitchingAudioLine(Line.Info info, Supplier<MusicTriggersAudio.Output> output, Factory factory,
                               ScheduledExecutorService scheduler)
            throws LineUnavailableException {
        this.info = info;
        this.output = output;
        this.factory = factory;
        this.scheduler = scheduler;
        attempted = output.get();
        current = factory.getLine(info, attempted.device);
    }

    static SourceDataLine create(Line.Info info, Supplier<MusicTriggersAudio.Output> output, Factory factory)
            throws LineUnavailableException {
        return create(info, output, factory, SWITCHER);
    }

    static SourceDataLine create(Line.Info info, Supplier<MusicTriggersAudio.Output> output, Factory factory,
                                 ScheduledExecutorService scheduler) throws LineUnavailableException {
        return (SourceDataLine) Proxy.newProxyInstance(SourceDataLine.class.getClassLoader(),
                new Class<?>[]{SourceDataLine.class}, new SwitchingAudioLine(info, output, factory, scheduler));
    }

    static void outputChanged() {
        List<SwitchingAudioLine> lines;
        synchronized (LINES) {
            if (LINES.isEmpty()) return;
            lines = new ArrayList<>(LINES);
        }
        SWITCHER.execute(() -> lines.forEach(SwitchingAudioLine::refresh));
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        String name = method.getName();
        if ("write".equals(name)) {
            return write((byte[]) args[0], (int) args[1], (int) args[2]);
        }
        if ("drain".equals(name)) {
            drain();
            return null;
        }
        synchronized (this) {
            return invokeLine(method, args);
        }
    }

    private Object invokeLine(Method method, Object[] args) throws Throwable {
        try {
            Object result = method.invoke(current.line, args);
            switch (method.getName()) {
                case "open":
                    openMethod = method;
                    openArguments = args == null ? null : args.clone();
                    synchronized (LINES) { LINES.add(this); }
                    break;
                case "close":
                    cancelRetry();
                    openMethod = null;
                    started = false;
                    written = false;
                    synchronized (LINES) { LINES.remove(this); }
                    break;
                case "start":
                    started = true;
                    break;
                case "stop":
                    started = false;
                    break;
                case "flush":
                    written = false;
                    break;
            }
            return result;
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private int write(byte[] bytes, int offset, int length) {
        int total = 0;
        do {
            Choice target;
            synchronized (this) {
                refresh();
                target = current;
            }
            int count = target.line.write(bytes, offset + total, length - total);
            total += count;
            synchronized (this) {
                if (target == current) {
                    written |= count > 0;
                    return total;
                }
            }
        } while (total < length);
        return total;
    }

    private void drain() {
        Choice target;
        synchronized (this) {
            refresh();
            if (!written) return;
            target = current;
        }
        target.line.drain();
        synchronized (this) {
            if (target == current) written = false;
        }
    }

    private synchronized void refresh() {
        MusicTriggersAudio.Output requested = output.get();
        if (requested == attempted || openMethod == null) {
            return;
        }
        cancelRetry();
        attempted = requested;
        attempts = 0;
        switchTo(requested);
    }

    private void switchTo(MusicTriggersAudio.Output requested) {
        attempts++;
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
            if (attempts < MAX_ATTEMPTS) {
                pendingRetry = scheduler.schedule(() -> retry(requested), RETRY_DELAY_MILLIS, TimeUnit.MILLISECONDS);
            }
            return;
        }
        current.line.stop();
        current.line.flush();
        current.line.close();
        current = replacement;
        written = false;
    }

    private synchronized void retry(MusicTriggersAudio.Output requested) {
        if (openMethod == null || requested != attempted) return;
        pendingRetry = null;
        if (requested != output.get()) {
            refresh();
            return;
        }
        switchTo(requested);
    }

    private void cancelRetry() {
        if (pendingRetry != null) {
            pendingRetry.cancel(false);
            pendingRetry = null;
        }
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
