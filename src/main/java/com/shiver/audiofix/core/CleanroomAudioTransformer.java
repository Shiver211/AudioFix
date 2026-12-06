package com.shiver.audiofix.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

public final class CleanroomAudioTransformer implements IClassTransformer {
    @Override
    public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !"org.lwjgl.openal.AL".equals(transformedName)) {
            return bytes;
        }
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        boolean changed = false;
        for (MethodNode method : node.methods) {
            if (!"create".equals(method.name) || !"(Ljava/lang/String;IIZZ)V".equals(method.desc)) {
                continue;
            }
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (!(instruction instanceof MethodInsnNode)) {
                    continue;
                }
                MethodInsnNode call = (MethodInsnNode) instruction;
                if (call.getOpcode() != Opcodes.INVOKESTATIC || !"org/lwjgl/openal/ALC10".equals(call.owner)
                        || !"alcOpenDevice".equals(call.name) || !"(Ljava/lang/CharSequence;)J".equals(call.desc)) {
                    continue;
                }
                AbstractInsnNode argument = call.getPrevious();
                while (argument != null && argument.getOpcode() < 0) {
                    argument = argument.getPrevious();
                }
                if (argument instanceof VarInsnNode && argument.getOpcode() == Opcodes.ALOAD
                        && ((VarInsnNode) argument).var != 0) {
                    ((VarInsnNode) argument).var = 0;
                    changed = true;
                }
            }
        }
        if (!changed) {
            return bytes;
        }
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }
}
