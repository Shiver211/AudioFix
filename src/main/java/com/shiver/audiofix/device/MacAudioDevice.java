package com.shiver.audiofix.device;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.ptr.IntByReference;

import java.util.Arrays;
import java.util.List;

public final class MacAudioDevice implements DefaultAudioDevice {
    private final CoreAudio coreAudio = (CoreAudio) Native.loadLibrary("CoreAudio", CoreAudio.class);

    @Override
    public String readId() {
        IntByReference size = new IntByReference(4);
        IntByReference device = new IntByReference();
        // AudioObjectID 1 = kAudioObjectSystemObject；0 = kAudioObjectUnknown。
        int status = coreAudio.AudioObjectGetPropertyData(1, new PropertyAddress(),
                0, null, size, device);
        if (status != 0) {
            throw new IllegalStateException("AudioObjectGetPropertyData OSStatus=" + status);
        }
        return device.getValue() == 0 ? null : Integer.toUnsignedString(device.getValue());
    }

    public interface CoreAudio extends Library {
        int AudioObjectGetPropertyData(int object, PropertyAddress address, int qualifierSize,
                                       Pointer qualifier, IntByReference dataSize, IntByReference data);
    }

    public static final class PropertyAddress extends Structure {
        public int selector = 0x644f7574; // 'dOut'：默认媒体输出，不是系统提示音输出。
        public int scope = 0x676c6f62;    // 'glob'：全局作用域。
        public int element = 0;

        @Override
        protected List<String> getFieldOrder() {
            return Arrays.asList("selector", "scope", "element");
        }
    }
}
