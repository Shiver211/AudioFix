package com.shiver.audiofix.audio;

import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALC11;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

final class DeviceEnumeration {
    private static final Method STRING_LIST = findStringList();

    private DeviceEnumeration() { }

    static boolean usesLwjgl3() {
        return STRING_LIST != null;
    }

    static String current(String openedDevice) {
        boolean all = ALC10.alcIsExtensionPresent(AL.getDevice(), "ALC_ENUMERATE_ALL_EXT");
        if (all && !usesLwjgl3()) {
            // LWJGL 2 会把 ALL_DEVICES 的单个设备名误读为列表，避免越界读取。
            return openedDevice.isEmpty()
                    ? ALC10.alcGetString(null, ALC11.ALC_DEFAULT_ALL_DEVICES_SPECIFIER) : openedDevice;
        }
        return ALC10.alcGetString(AL.getDevice(),
                all ? ALC11.ALC_ALL_DEVICES_SPECIFIER : ALC10.ALC_DEVICE_SPECIFIER);
    }

    private static Method findStringList() {
        try {
            return Class.forName("org.lwjgl.openal.ALUtil", false, DeviceEnumeration.class.getClassLoader())
                    .getMethod("getStringList", long.class, int.class);
        } catch (ClassNotFoundException e) {
            return null;
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("LWJGL 3 缺少音频设备枚举接口", e);
        }
    }

    @SuppressWarnings("unchecked")
    static List<String> read(int token) {
        if (usesLwjgl3()) {
            try {
                // LWJGL 3 的 alcGetString 只读取一个字符串，列表必须用 ALUtil。
                List<String> devices = null;
                if (STRING_LIST != null) {
                    devices = (List<String>) STRING_LIST.invoke(null, 0L, token);
                }
                return devices == null ? Collections.emptyList() : devices;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("无法枚举 LWJGL 3 音频设备", e);
            }
        }
        String names = ALC10.alcGetString(null, token);
        return names == null ? Collections.emptyList() : Arrays.asList(names.split("\u0000"));
    }
}
