package com.drehverschluss.statscope.compat.tooltipoverhaul.mixin;

import com.drehverschluss.statscope.client.StatscopeConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Switches off Tooltip Overhaul's own comparison (concept 6, decision 29.11.2026): its key check
 * {@code EquippedContextCalculator.isComparisonRequested()} answers false while the config switch
 * {@code compare.disableTooltipOverhaulCompare} is on, so Tooltip Overhaul neither builds the equipped item's tooltip
 * nor rebuilds the hovered one without GatherComponents. Pinned tooltips do not use this check.
 * <p>
 * Only applied when Tooltip Overhaul is there ({@code @Pseudo}) and never required: if the method is gone in another
 * version, the mixin does nothing and {@code CompareSupport.checkTooltipOverhaul} writes a note to the log.
 */
@Pseudo
@Mixin(targets = "dev.xylonity.tooltipoverhaul.client.util.EquippedContextCalculator", remap = false)
public abstract class EquippedContextCalculatorMixin {
    @Inject(method = "isComparisonRequested", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void statscope$blockCompare(CallbackInfoReturnable<Boolean> cir) {
        try {
            if (StatscopeConfig.DISABLE_TOOLTIP_OVERHAUL_COMPARE.get()) cir.setReturnValue(false);
        } catch (Throwable ignored) {
            // config not loaded yet: Tooltip Overhaul decides itself
        }
    }
}
