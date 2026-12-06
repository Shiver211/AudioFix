package com.shiver.audiofix.core;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;

class AudioDeviceTransformerTest {
    @Test
    void cleanroomPatchLeavesOriginalLwjgl2Unchanged() throws Exception {
        try (InputStream stream = getClass().getResourceAsStream("/org/lwjgl/openal/AL.class")) {
            assertNotNull(stream);
            byte[] original = IOUtils.toByteArray(stream);
            assertSame(original, new CleanroomAudioTransformer().transform(
                    "org.lwjgl.openal.AL", "org.lwjgl.openal.AL", original));
        }
    }

    @Test
    void actualSoundLibraryUsesDeviceHookOnlyInsideInit() throws Exception {
        byte[] original;
        try (InputStream stream = getClass().getResourceAsStream(
                "/paulscode/sound/libraries/LibraryLWJGLOpenAL.class")) {
            assertNotNull(stream);
            original = IOUtils.toByteArray(stream);
        }
        AudioDeviceTransformer transformer = new AudioDeviceTransformer();
        byte[] transformed = transformer.transform("paulscode.sound.libraries.LibraryLWJGLOpenAL",
                "paulscode.sound.libraries.LibraryLWJGLOpenAL", original);
        ClassNode node = new ClassNode();
        new ClassReader(transformed).accept(node, 0);
        int hooks = 0;
        int compatibilityCreates = 0;
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof MethodInsnNode) {
                    MethodInsnNode call = (MethodInsnNode) instruction;
                    if ("com/shiver/audiofix/audio/AudioOutput".equals(call.owner)) {
                        assertEquals("init", method.name);
                        assertEquals("createContext", call.name);
                        assertEquals("()V", call.desc);
                        ClassNode target = new ClassNode();
                        try (InputStream stream = getClass().getResourceAsStream(
                                "/" + call.owner + ".class")) {
                            assertNotNull(stream, "注入目标必须存在于实际编译产物中");
                            new ClassReader(stream).accept(target, ClassReader.SKIP_CODE);
                        }
                        assertEquals(Opcodes.ACC_PUBLIC, target.access & Opcodes.ACC_PUBLIC);
                        int requiredAccess = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC;
                        assertTrue(target.methods.stream().anyMatch(targetMethod ->
                                call.name.equals(targetMethod.name) && call.desc.equals(targetMethod.desc)
                                        && (targetMethod.access & requiredAccess) == requiredAccess),
                                "声音库必须能跨包调用注入目标");
                        hooks++;
                    }
                    if ("org/lwjgl/openal/AL".equals(call.owner) && "create".equals(call.name)) {
                        assertNotEquals("init", method.name);
                        compatibilityCreates++;
                    }
                }
            }
        }
        assertEquals(1, hooks);
        assertTrue(compatibilityCreates > 0);
        assertSame(transformed, transformer.transform("paulscode.sound.libraries.LibraryLWJGLOpenAL",
                "paulscode.sound.libraries.LibraryLWJGLOpenAL", transformed));
        assertSame(original, transformer.transform("other.Class", "other.Class", original));
    }
}
