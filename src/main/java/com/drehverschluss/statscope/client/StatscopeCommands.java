package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.Statscope;
import com.mojang.brigadier.CommandDispatcher;
import java.nio.file.Path;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/** Client commands {@code /statscope dump} and {@code /statscope reload}. */
public final class StatscopeCommands {
    private StatscopeCommands() {}

    static void register(RegisterClientCommandsEvent e) {
        CommandDispatcher<CommandSourceStack> d = e.getDispatcher();
        d.register(Commands.literal(Statscope.MODID)
            .then(Commands.literal("reload").executes(c -> {
                Minecraft mc = Minecraft.getInstance();
                RulesLoader.reload(mc.getResourceManager());
                c.getSource().sendSuccess(() -> Component.translatable("statscope.command.reload", RulesLoader.summary()), false);
                return 1;
            }))
            .then(Commands.literal("dump").executes(c -> {
                Minecraft mc = Minecraft.getInstance();
                ItemStack stack = mc.player == null ? ItemStack.EMPTY : mc.player.getMainHandItem();
                if (stack.isEmpty()) {
                    c.getSource().sendFailure(Component.translatable("statscope.command.dump.empty"));
                    return 0;
                }
                try {
                    Path p = DumpWriter.dump(stack);
                    Path abs = p.toAbsolutePath().normalize();
                    Component link = Component.literal(p.getFileName().toString()).withStyle(s -> s.withUnderlined(true).withColor(ChatFormatting.AQUA)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, abs.toString()))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(abs.toString()))));
                    c.getSource().sendSuccess(() -> Component.translatable("statscope.command.dump.done", link), false);
                    return 1;
                } catch (Exception ex) {
                    Statscope.LOGGER.error("Statscope: dump failed", ex);
                    c.getSource().sendFailure(Component.translatable("statscope.command.dump.failed", ex.toString()));
                    return 0;
                }
            })));
    }
}
