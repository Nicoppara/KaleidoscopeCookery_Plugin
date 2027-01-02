package com.dirges.kaleidoscope.grilling.oil;

import net.momirealms.craftengine.libraries.bytebuddy.asm.AsmVisitorWrapper;
import net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.*;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** Canvas precomputes path types before custom oil states are bound. */
final class CanvasOilPathHook {
    private static final String WALK = NativeOilEntityPhysics.WALK.replace('.', '/');
    private static final String PATH = "net/minecraft/world/level/pathfinder/PathType";
    private static final String STATE = "net/minecraft/world/level/block/state/BlockState";
    private static final String LOOKUP = "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)L" + PATH + ";";

    private CanvasOilPathHook() {}

    static boolean supports(TypeDescription type) {
        if (!type.getName().equals(NativeOilEntityPhysics.WALK)) return false;
        var methods = type.getDeclaredMethods();
        if (!methods.filter(isStatic().and(named("canvasPathType")).and(hasDescriptor(LOOKUP))).isEmpty())
            return true;
        return methods.filter(isStatic().and(named("canvas$getPathTypeFromBlockState"))
                    .and(hasDescriptor("(L" + STATE + ";)L" + PATH + ";"))).size() == 1
                && methods.filter(isStatic().and(named("getPathTypeFromState")).and(hasDescriptor(LOOKUP))).size() == 1
                && type.getDeclaredFields().filter(isStatic().and(named("PATH_TYPES"))
                    .and(hasDescriptor("[L" + PATH + ";"))).size() == 1;
    }

    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder, boolean legacy) {
        boolean direct = !builder.toTypeDescription().getDeclaredMethods()
                .filter(isStatic().and(named("canvasPathType")).and(hasDescriptor(LOOKUP))).isEmpty();
        String lookup = direct ? "canvasPathType" : "getPathTypeFromState";
        return builder.visit(new AsmVisitorWrapper.ForDeclaredMethods()
                .method(isStatic().and(named(lookup)).and(hasDescriptor(LOOKUP)),
                        (type, method, visitor, context, pool, writer, reader) -> new CachedLookup(visitor, legacy, direct))
                .writerFlags(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS)
                .readerFlags(ClassReader.EXPAND_FRAMES));
    }

    private static final class CachedLookup extends MethodVisitor {
        private final boolean legacy, direct;
        private int loads, tables, reads;

        CachedLookup(MethodVisitor visitor, boolean legacy, boolean direct) {
            super(Opcodes.ASM9, visitor);
            this.legacy = legacy;
            this.direct = direct;
        }

        @Override public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
            super.visitMethodInsn(opcode, owner, name, desc, itf);
            if (name.equals("getBlockStateIfLoaded") && desc.equals("(Lnet/minecraft/core/BlockPos;)L" + STATE + ";"))
                loads++;
        }

        @Override public void visitFieldInsn(int opcode, String owner, String name, String desc) {
            if (opcode == Opcodes.GETSTATIC && owner.equals(WALK) && name.equals("PATH_TYPES") && desc.equals("[L" + PATH + ";"))
                tables++;
            if (opcode == Opcodes.GETFIELD && name.equals("pathType") && desc.equals(direct ? "L" + PATH + ";" : "B")) {
                if (loads != 1 || tables != (direct ? 0 : 1))
                    throw new IllegalStateException("Unexpected Canvas path cache lookup");
                reads++;
                // At GETFIELD the null check has already passed. Reuse the state on the operand stack.
                Label cached = new Label();
                super.visitInsn(Opcodes.DUP);
                super.visitInsn(Opcodes.ICONST_0);
                super.visitInsn(Opcodes.SWAP);
                String bridge = legacy ? LegacyOilPhysics.RUNTIME : NativeOilEntityPhysics.PATH_BRIDGE;
                super.visitMethodInsn(Opcodes.INVOKESTATIC, bridge.replace('.', '/'), legacy ? "path" : "allows",
                        "(ZLjava/lang/Object;)Z", false);
                super.visitJumpInsn(Opcodes.IFEQ, cached);
                // Older Canvas holds just the state. Indexed versions also hold the PATH_TYPES array.
                super.visitInsn(direct ? Opcodes.POP : Opcodes.POP2);
                super.visitFieldInsn(Opcodes.GETSTATIC, PATH, "WATER", "L" + PATH + ";");
                super.visitInsn(Opcodes.ARETURN);
                super.visitLabel(cached);
            }
            super.visitFieldInsn(opcode, owner, name, desc);
        }

        @Override public void visitEnd() {
            if (reads != 1) throw new IllegalStateException("Expected one Canvas pathType read, found " + reads);
            super.visitEnd();
        }
    }
}
