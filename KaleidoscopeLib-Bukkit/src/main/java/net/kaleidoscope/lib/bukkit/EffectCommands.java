package net.kaleidoscope.lib.bukkit;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.EntitySelectorArgumentResolver;
import net.kaleidoscope.lib.api.effect.CustomEffectService;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.Plugin;
import java.util.List;

final class EffectCommands {
    private final Plugin plugin;
    private final CustomEffectService effects;

    EffectCommands(Plugin plugin, CustomEffectService effects) {
        this.plugin = plugin;
        this.effects = effects;
    }

    void register(Commands commands) {
        var root = Commands.literal("keffect").requires(source ->
                source.getSender().hasPermission("minecraft.command.effect")
                || source.getSender().hasPermission("kaleidoscope.admin"));
        root.then(Commands.literal("list").executes(ctx -> {
            var ids = effects.ids().stream().sorted().toList();
            ctx.getSource().getSender().sendMessage(String.join(", ",ids));
            return ids.size();
        }));
        for (String verb : List.of("give","clear")) {
            boolean give = verb.equals("give");
            var targets = Commands.argument("targets",ArgumentTypes.entities());
            if (!give) targets.executes(ctx -> execute(ctx,null,0,0));
            for (String id : effects.ids()) targets.then(branch(id,give));
            root.then(Commands.literal(verb).then(targets));
        }
        commands.register(root.build(),"管理森罗物语效果");
        try {
            var dispatcher = commands.getDispatcher().getRoot();
            for (String label : List.of("effect","minecraft:effect")) {
                var vanilla = dispatcher.getChild(label);
                if (vanilla != null) attach(vanilla);
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            plugin.getLogger().warning("无法扩展原版 /effect，可使用 /keffect。"+error);
        }
    }

    @SuppressWarnings("unchecked")
    void attach(CommandNode<CommandSourceStack> vanilla) throws ReflectiveOperationException {
        // Paper exposes vanilla roots as shadow literals whose child methods always throw.
        if (vanilla.getClass().getName().equals("io.papermc.paper.command.brigadier.ShadowBrigNode")) {
            vanilla = (CommandNode<CommandSourceStack>)vanilla.getClass().getMethod("getHandle").invoke(vanilla);
        }
        for (String verb : List.of("give","clear")) {
            var action=vanilla.getChild(verb);
            if (action==null) continue;
            var targets=action.getChild("targets");
            if (targets!=null && targets.getChild("effect")!=null) extend(targets,verb.equals("give"));
        }
    }

    void extend(CommandNode<CommandSourceStack> targets, boolean give) {
        for (String id : effects.ids()) {
            if (targets.getChild(id) == null) targets.addChild(branch(id,give));
        }
    }

    private LiteralCommandNode<CommandSourceStack> branch(String id, boolean give) {
        var node = Commands.literal(id).executes(ctx -> execute(ctx,id,give ? 600 : 0,0));
        if (give) {
            node.then(Commands.argument("seconds",IntegerArgumentType.integer(1,1_000_000))
                    .executes(ctx -> execute(ctx,id,20*IntegerArgumentType.getInteger(ctx,"seconds"),0))
                    .then(Commands.argument("amplifier",IntegerArgumentType.integer(0,255))
                            .executes(ctx -> execute(ctx,id,20*IntegerArgumentType.getInteger(ctx,"seconds"),
                                    IntegerArgumentType.getInteger(ctx,"amplifier")))));
        }
        return node.build();
    }

    private int execute(CommandContext<CommandSourceStack> ctx,String id,int ticks,int amplifier)
            throws CommandSyntaxException {
        if (!plugin.isEnabled()) return 0;
        Object target = ctx.getArgument("targets",Object.class);
        EntitySelectorArgumentResolver resolver;
        if (target instanceof EntitySelectorArgumentResolver paper) resolver=paper;
        else {
            // Vanilla stores an NMS selector. Reparse its exact span with Paper's public resolver.
            var token=ctx.getNodes().stream().filter(n -> n.getNode().getName().equals("targets"))
                    .findFirst().orElseThrow().getRange().get(ctx.getInput());
            resolver=ArgumentTypes.entities().parse(new StringReader(token));
        }
        var ids = id == null ? effects.ids() : java.util.Set.of(id);
        int count=0;
        for (var entity : resolver.resolve(ctx.getSource())) {
            if (!(entity instanceof LivingEntity living)) continue;
            boolean accepted=false;
            for (var key : ids) {
                accepted |= ticks==0 ? effects.clear(living,key) : effects.apply(living,key,ticks,amplifier);
            }
            if (accepted) count++;
        }
        ctx.getSource().getSender().sendMessage("森罗效果 " + (id==null?"全部":id)
                + (ticks==0?" 清除":" 施加") + "，已受理 " + count + " 个目标");
        return count;
    }
}
