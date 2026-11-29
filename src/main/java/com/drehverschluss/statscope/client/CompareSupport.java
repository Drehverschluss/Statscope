package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.Statscope;
import com.drehverschluss.statscope.core.compare.CompareRules;
import com.drehverschluss.statscope.core.compare.CompareView;
import com.drehverschluss.statscope.core.data.CompatProvider;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Helpers of the comparison (phase 4): polarity of attributes, the mode switch key, a log note when another mod
 * compares on the same key (Apotheosis), and the check that Tooltip Overhaul's comparison is really off.
 */
public final class CompareSupport {
    private static final Map<String, CompareRules.Polarity> POLARITY = new HashMap<>();
    private static boolean conflictsNoted;

    private CompareSupport() {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(ScreenEvent.KeyPressed.Pre.class, e -> {
            if (StatscopeKeys.CYCLE_COMPARE.matches(e.getKeyCode(), e.getScanCode())) cycleMode();
        });
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> {
            while (StatscopeKeys.CYCLE_COMPARE.consumeClick()) cycleMode();
        });
    }

    static void invalidate() {
        POLARITY.clear();
    }

    /**
     * Polarity of an attribute: the rule files first ({@code compare.polarity}), then the attribute's sentiment (the
     * color the game gives a positive value: blue = higher is better, red = lower is better, gray = neutral).
     */
    public static CompareRules.Polarity polarity(String attributeId) {
        return POLARITY.computeIfAbsent(attributeId, id -> {
            CompareRules.Polarity p = RulesLoader.rules().compare().polarityOf(id);
            if (p != null) return p;
            ResourceLocation rl = ResourceLocation.tryParse(id);
            Attribute a = rl == null ? null : BuiltInRegistries.ATTRIBUTE.get(rl);
            if (a == null) return CompareRules.Polarity.HIGHER; // statscope:attack_range and unknown ids
            ChatFormatting f = a.getStyle(true);
            return f == ChatFormatting.RED ? CompareRules.Polarity.LOWER : f == ChatFormatting.GRAY ? CompareRules.Polarity.NEUTRAL : CompareRules.Polarity.HIGHER;
        });
    }

    /** The mode switch key: next mode, if the pack allows players to switch (config {@code compare.playerCanSwitchMode}). */
    private static void cycleMode() {
        Minecraft mc = Minecraft.getInstance();
        if (!StatscopeConfig.COMPARE_PLAYER_SWITCH.get()) {
            if (mc.player != null) mc.player.displayClientMessage(Component.translatable("statscope.compare.mode.locked"), true);
            TooltipHandler.flash(Component.translatable("statscope.compare.mode.locked"));
            return;
        }
        CompareView.Mode next = StatscopeConfig.compareMode().next();
        StatscopeConfig.COMPARE_MODE.set(next.id());
        StatscopeConfig.SPEC.save();
        TooltipHandler.flash(Component.translatable("statscope.compare.mode.switched", Component.translatable("statscope.compare.mode." + next.id())));
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.translatable("statscope.compare.mode.switched",
                Component.translatable("statscope.compare.mode." + next.id())), true);
        }
    }

    /** One log note per session if another mod shows its own comparison on Statscope's compare key. */
    static void noteConflictsOnce() {
        if (conflictsNoted) return;
        conflictsNoted = true;
        String ours = StatscopeKeys.COMPARE.saveString();
        for (CompatProvider p : CompatManager.active()) {
            try {
                String note = p.compareConflict(ours);
                if (note != null) Statscope.LOGGER.warn("Statscope: {}", note);
            } catch (Throwable t) {
                Statscope.LOGGER.debug("Statscope: compare key check of {} failed: {}", p.id(), t.toString());
            }
        }
    }

    /**
     * After start: is Tooltip Overhaul's comparison switched off? The mixin adds a handler to
     * {@code EquippedContextCalculator}; if it is missing (another version), both comparisons show and the log says so.
     */
    static void checkTooltipOverhaul() {
        if (ModList.get() == null || !ModList.get().isLoaded("tooltipoverhaul")) return;
        try {
            Class<?> c = Class.forName("dev.xylonity.tooltipoverhaul.client.util.EquippedContextCalculator");
            boolean applied = false;
            for (var m : c.getDeclaredMethods()) {
                if (m.getName().contains("statscope$blockCompare")) applied = true;
            }
            if (applied) {
                Statscope.LOGGER.info("Statscope: Tooltip Overhaul's comparison is {} (config compare.disableTooltipOverhaulCompare)",
                    StatscopeConfig.DISABLE_TOOLTIP_OVERHAUL_COMPARE.get() ? "switched off" : "kept on");
            } else {
                Statscope.LOGGER.warn("Statscope: could not switch off Tooltip Overhaul's comparison (this version of Tooltip Overhaul is not"
                    + " supported); both comparisons show on the compare key");
            }
        } catch (Throwable t) {
            Statscope.LOGGER.warn("Statscope: could not switch off Tooltip Overhaul's comparison ({}); both comparisons show on the compare key", t.toString());
        }
    }
}
