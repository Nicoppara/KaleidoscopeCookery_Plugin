package net.kaleidoscope.lib.bukkit;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.EntitySelectorArgumentResolver;
import net.kaleidoscope.lib.api.effect.CustomEffectService;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class EffectCommandsTest {
    @Test void shadowNodeOnlyExposesItsHandle() throws Exception {
        var service=mock(CustomEffectService.class);
        String id="kaleidoscopecookery:vigor";
        when(service.ids()).thenReturn(Set.of(id));
        var vanilla=Commands.literal("effect").then(Commands.literal("give")
                .then(Commands.argument("targets",StringArgumentType.word())
                .then(Commands.argument("effect",StringArgumentType.word())))).build();
        var shadow=new io.papermc.paper.command.brigadier.ShadowBrigNode(vanilla);
        var bridge=new EffectCommands(mock(Plugin.class),service);
        bridge.attach(shadow);
        bridge.attach(shadow);
        var targets=vanilla.getChild("give").getChild("targets");
        assertNotNull(targets.getChild(id));
        assertEquals(2,targets.getChildren().size());
    }

    @Test void customBranchesPreserveVanillaAndCheckRanges() throws Exception {
        var service=mock(CustomEffectService.class);
        var plugin=mock(Plugin.class);
        when(plugin.isEnabled()).thenReturn(true);
        String id="kaleidoscopecookery:vigor";
        when(service.ids()).thenReturn(Set.of(id));
        var actor=mock(LivingEntity.class);
        var source=mock(CommandSourceStack.class);
        when(source.getSender()).thenReturn(mock(CommandSender.class));
        var selector=mock(EntitySelectorArgumentResolver.class);
        when(selector.resolve(source)).thenReturn(List.of(actor));
        var commands=new EffectCommands(plugin,service);
        var dispatcher=new CommandDispatcher<CommandSourceStack>();
        for(String verb:List.of("give","clear")){
            var node=Commands.<EntitySelectorArgumentResolver>argument("targets",reader->{
                reader.readUnquotedString(); return selector;
            }).then(Commands.argument("effect",StringArgumentType.greedyString()).executes(ctx->7)).build();
            commands.extend(node,verb.equals("give"));
            dispatcher.register(Commands.literal(verb).then(node));
        }
        when(service.apply(actor,id,1200,2)).thenReturn(true);
        when(service.clear(actor,id)).thenReturn(true);
        assertEquals(1,dispatcher.execute("give Alex "+id+" 60 2",source));
        assertEquals(1,dispatcher.execute("clear Alex "+id,source));
        assertEquals(7,dispatcher.execute("give Alex minecraft:speed",source));
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("give Alex "+id+" 0",source));
        assertThrows(CommandSyntaxException.class,()->dispatcher.execute("give Alex "+id+" 1 256",source));
        verify(service).apply(actor,id,1200,2);
        verify(service).clear(actor,id);
    }
}
