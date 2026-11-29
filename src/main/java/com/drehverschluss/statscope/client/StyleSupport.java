package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.core.style.StyleDef;
import com.drehverschluss.statscope.core.style.StyleOrder;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The style switch key (phase 5, concept 7/9): the next loaded style (built in, from resource packs and from
 * {@code config/statscope/styles/}), if the pack lets players switch ({@code playerCanSwitchStyle}). Takes effect at once:
 * the config is saved, the tooltip cache dropped, and the action bar names the new style.
 */
public final class StyleSupport {
    private StyleSupport() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(ScreenEvent.KeyPressed.Pre.class, e -> {
            if (StatscopeKeys.CYCLE_STYLE.matches(e.getKeyCode(), e.getScanCode())) cycle();
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> {
            while (StatscopeKeys.CYCLE_STYLE.consumeClick()) cycle();
        });
    }


    static void cycle() {
        Minecraft mc = Minecraft.getInstance();
        if (!StatscopeConfig.STYLE_PLAYER_SWITCH.get()) {
            if (mc.player != null) mc.player.displayClientMessage(Component.translatable("statscope.style.locked"), true);
            TooltipHandler.flash(Component.translatable("statscope.style.locked"));
            return;
        }
        String next = StyleOrder.next(RulesLoader.styleIds(), RulesLoader.styleId());
        StatscopeConfig.STYLE.set(next);
        StatscopeConfig.SPEC.save();
        StyleDef st = RulesLoader.style(next);
        String name = st != null ? st.name() : next;
        if (mc.player != null) mc.player.displayClientMessage(Component.translatable("statscope.style.switched", name), true);
        // the tooltip covers the action bar: the name also shows for two seconds in the hint line of the tooltip (HALT 1, e)
        TooltipHandler.flash(Component.translatable("statscope.style.flash", name));
    }
}
