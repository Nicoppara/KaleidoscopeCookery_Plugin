package com.dirges.kaleidoscope.tavern.vineyard;

import com.dirges.kaleidoscope.runtime.compat.ServerHookManager;
import net.momirealms.craftengine.libraries.bytebuddy.asm.*;
import net.momirealms.craftengine.libraries.bytebuddy.description.method.*;
import net.momirealms.craftengine.libraries.bytebuddy.description.type.TypeDescription;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.*;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.Implementation;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.*;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import java.util.function.BiFunction;
import java.util.Set;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;

/** Adds a decoration call inside TreeFeature's existing context/bounds lifecycle. */
public final class NativeTreeGeneration implements AutoCloseable {
    static final String TARGET = "net.minecraft.world.level.levelgen.feature.TreeFeature";
    static final String CONTEXT = "net/minecraft/world/level/levelgen/feature/treedecorators/TreeDecorator$Context";
    private static final String BRIDGE = "com.dirges.kaleidoscope.tavern.vineyard.TreeGenerationBridge";
    private final ServerHookManager.CallbackHook<BiFunction<String, Object[], Object>> hook;

    public NativeTreeGeneration(ClassLoader pluginLoader, BiFunction<String, Object[], Object> handler) {
        try {
            ClassLoader serverLoader = Class.forName(TARGET).getClassLoader();
            Class<?> bridge = ServerHookManager.injectClass(serverLoader, TreeGenerationBridge.class);
            bridge.getMethod("begin", Object.class, Object[].class);
            hook = new ServerHookManager.CallbackHook<>(bridge, handler, "Tavern tree decoration", Set.of(TARGET),
                    (builder, type, loader, module, domain) -> visitor(builder, CONTEXT));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot inject server-loader tree bridge", error);
        }
    }

    static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder, String contextOwner) {
        return builder.visit(Advice.to(FrameAdvice.class).on(named("place")))
                .visit(new AsmVisitorWrapper.ForDeclaredMethods().method(named("place"), new DecorationVisitor(contextOwner))
                        .writerFlags(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES));
    }
    static final class DecorationVisitor implements AsmVisitorWrapper.ForDeclaredMethods.MethodVisitorWrapper {
        private final String contextOwner;
        DecorationVisitor(String contextOwner) { this.contextOwner = contextOwner; }
        @Override public MethodVisitor wrap(TypeDescription type, MethodDescription method, MethodVisitor visitor,
                                             Implementation.Context implementation, TypePool pool, int writerFlags, int readerFlags) {
            return new MethodVisitor(Opcodes.ASM9, visitor) {
                int empty, context, decorate;
                private void hook(String name, String descriptor) { super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE.replace('.', '/'), name, descriptor, false); }
                @Override public void visitMethodInsn(int opcode, String owner, String name, String descriptor, boolean isInterface) {
                    super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
                    if (owner.equals("java/util/List") && name.equals("isEmpty") && descriptor.equals("()Z")) { hook("empty", "(Z)Z"); empty++; }
                    if (owner.equals(contextOwner) && name.equals("<init>")) { super.visitInsn(Opcodes.DUP); hook("context", "(Ljava/lang/Object;)V"); context++; }
                    if (owner.equals("java/util/List") && name.equals("forEach") && descriptor.equals("(Ljava/util/function/Consumer;)V")) { hook("decorate", "()V"); decorate++; }
                }
                @Override public void visitEnd() {
                    if (empty != 1 || context != 1 || decorate != 1) throw new IllegalStateException("Unexpected TreeFeature decoration bytecode " + empty + "/" + context + "/" + decorate);
                    super.visitEnd();
                }
            };
        }
    }
    public static final class FrameAdvice {
        @Advice.OnMethodEnter
        public static void begin(@Advice.This Object feature, @Advice.AllArguments Object[] args) {
            TreeGenerationBridge.begin(feature, args);
        }
        @Advice.OnMethodExit(onThrowable = Throwable.class) public static void end() { TreeGenerationBridge.end(); }
    }
    @Override public void close() {
        hook.close();
    }
}
