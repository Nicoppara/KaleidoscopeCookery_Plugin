package io.papermc.paper.command.brigadier;

import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;

// Reproduce Paper's server-only wrapper without starting Minecraft.
public final class ShadowBrigNode extends LiteralCommandNode<CommandSourceStack> {
    private final CommandNode<CommandSourceStack> handle;
    public ShadowBrigNode(CommandNode<CommandSourceStack> handle) {
        super(handle.getName(),null,s -> true,null,null,false);
        this.handle=handle;
    }
    @Override public CommandNode<CommandSourceStack> getChild(String name) {
        throw new UnsupportedOperationException("Cannot retrieve children from this node.");
    }
    public CommandNode<CommandSourceStack> getHandle() {return handle;}
}
