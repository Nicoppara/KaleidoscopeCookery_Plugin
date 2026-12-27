package net.kaleidoscope.lib.ce;

import java.util.*;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.network.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.nbt.*;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.ClassFileLocator;
import net.momirealms.craftengine.libraries.bytebuddy.pool.TypePool;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.*;
import org.junit.jupiter.api.Test;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NetworkItemsTest {
    @Test void isolatedAdapterResourcesCanResolveTheBootstrapSuperclass()throws Exception {
        ClassLoader resources=new ClassLoader(null){
            @Override public java.io.InputStream getResourceAsStream(String name){return name.startsWith("net/kaleidoscope/lib/ce/")?NetworkItems.class.getClassLoader().getResourceAsStream(name):null;}
        };
        try(var locator=NetworkItems.dispatchLocator(resources)) {
            var pool=TypePool.Default.of(locator);
            var dispatch=pool.describe(LegacyNetworkDispatch.class.getName()).resolve();
            assertEquals("java.lang.Object",dispatch.getSuperClass().asErasure().getName());
            assertNotNull(new ByteBuddy().redefine(dispatch,locator).make(pool).getBytes());
        }
    }
    @Test void transformedRealCeBodyCallsBothDispatchPhases()throws Exception {
        var locator=ClassFileLocator.ForClassLoader.of(getClass().getClassLoader());var pool=TypePool.Default.of(locator);
        var type=pool.describe("net.momirealms.craftengine.bukkit.item.ModernNetworkItemHandler").resolve();
        var result=new ByteBuddy().redefine(type,locator).visit(Advice.to(NetworkItems.ProjectionAdvice.class).on(named("s2c").and(takesArguments(3)))).make(pool);
        var calls=new HashSet<String>();
        new ClassReader(result.getBytes()).accept(new ClassVisitor(Opcodes.ASM9){
            public MethodVisitor visitMethod(int access,String name,String descriptor,String signature,String[] exceptions){
                return new MethodVisitor(Opcodes.ASM9){public void visitMethodInsn(int opcode,String owner,String method,String desc,boolean itf){if(owner.equals("net/kaleidoscope/lib/ce/LegacyNetworkDispatch"))calls.add(name+":"+method);}};
            }
        },ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
        assertEquals(Set.of("s2c:enter","s2c:exit"),calls);
    }
    @Test void componentSnapshotsKeepNamespacesAndRestoreDefaultPatches(){
        Item item=mock(Item.class);when(item.copy()).thenReturn(item);var lore=Key.minecraft("lore");
        when(item.getComponentAsSparrowTag(lore)).thenReturn(new StringTag("original"));
        var frame=new NetworkItems.Frame(item,null,ItemPacketSource.GENERIC,List.of());
        frame.saveComponent("lore");assertTrue(frame.saved.containsKey("minecraft:lore"));
        assertEquals(NetworkItemHandler.pack(NetworkItemHandler.Operation.ADD,new StringTag("original")),frame.saved.get("minecraft:lore"));
        frame.saveComponentPatch("custom_data");
        assertEquals(NetworkItemHandler.pack(NetworkItemHandler.Operation.REMOVE),frame.saved.get("minecraft:custom_data"));
        var model=Key.minecraft("item_model");when(item.hasComponent(model)).thenReturn(true);
        frame.saveComponentPatch("item_model");
        assertEquals(NetworkItemHandler.pack(NetworkItemHandler.Operation.RESET),frame.saved.get("minecraft:item_model"));
    }
    @Test void closingDispatchDoesNotLoseRestorationForAnInflightPacket(){
        LegacyNetworkDispatch.callback=(phase,data)->phase.equals("enter")?new Object[]{"copy","frame"}:"restored";
        try {var data=LegacyNetworkDispatch.enter("original",null,null);LegacyNetworkDispatch.callback=null;
            assertEquals("copy",data[0]);assertEquals("restored",LegacyNetworkDispatch.exit(data[1],"result"));
            assertNull(LegacyNetworkDispatch.enter("next",null,null));
        } finally {LegacyNetworkDispatch.callback=null;}
    }
}
