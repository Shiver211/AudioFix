package com.shiver.audiofix.device;

import com.sun.jna.Function;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** 使用游戏已有的 JNA 调用 MMDevice API，不额外打包原生库。 */
public final class WindowsAudioDevice implements DefaultAudioDevice {
    private static final int E_NOTFOUND = 0x80070490;
    private final Ole32 ole32 = Native.loadLibrary("Ole32", Ole32.class);

    @Override
    public String readId() {
        // COM 的初始化、调用与释放都在同一个检测线程上配对完成。
        check(ole32.CoInitializeEx(null, 0), "CoInitializeEx");
        Pointer enumerator = null;
        Pointer device = null;
        Pointer id = null;
        try {
            PointerByReference result = new PointerByReference();
            check(ole32.CoCreateInstance(
                    new Guid("bcde0395-e52f-467c-8e3d-c4579291692e"), null, 1,
                    new Guid("a95664d2-9614-4f35-a746-de8db63617e6"), result), "CoCreateInstance");
            enumerator = result.getValue();

            // IMMDeviceEnumerator::GetDefaultAudioEndpoint，eRender + eMultimedia（与 OpenAL 一致）。
            result = new PointerByReference();
            int status = method(enumerator, 4).invokeInt(new Object[]{enumerator, 0, 1, result});
            if (status == E_NOTFOUND) {
                return null;
            }
            check(status, "GetDefaultAudioEndpoint");
            device = result.getValue();

            // IMMDevice::GetId，返回的 UTF-16 字符串由 CoTaskMemFree 释放。
            result = new PointerByReference();
            check(method(device, 5).invokeInt(new Object[]{device, result}), "GetId");
            id = result.getValue();
            return id.getWideString(0);
        } finally {
            if (id != null) {
                ole32.CoTaskMemFree(id);
            }
            release(device);
            release(enumerator);
            ole32.CoUninitialize();
        }
    }

    private static Function method(Pointer object, int index) {
        Pointer address = object.getPointer(0).getPointer((long) index * Native.POINTER_SIZE);
        return Function.getFunction(address, Function.ALT_CONVENTION);
    }

    private static void release(Pointer object) {
        if (object != null) {
            method(object, 2).invokeInt(new Object[]{object}); // IUnknown::Release
        }
    }

    private static void check(int status, String operation) {
        if (status < 0) {
            throw new IllegalStateException(operation + " HRESULT=0x" + Integer.toHexString(status));
        }
    }

    public interface Ole32 extends StdCallLibrary {
        int CoInitializeEx(Pointer reserved, int flags);
        int CoCreateInstance(Guid clsid, Pointer outer, int context, Guid iid, PointerByReference result);
        void CoTaskMemFree(Pointer pointer);
        void CoUninitialize();
    }

    public static final class Guid extends Structure {
        public int data1;
        public short data2;
        public short data3;
        public byte[] data4 = new byte[8];

        public Guid(String value) {
            UUID uuid = UUID.fromString(value);
            long high = uuid.getMostSignificantBits();
            long low = uuid.getLeastSignificantBits();
            data1 = (int) (high >>> 32);
            data2 = (short) (high >>> 16);
            data3 = (short) high;
            for (int i = 0; i < data4.length; i++) {
                data4[i] = (byte) (low >>> (56 - i * 8));
            }
        }

        @Override
        protected List<String> getFieldOrder() {
            return Arrays.asList("data1", "data2", "data3", "data4");
        }
    }
}
