package com.drehverschluss.statscope.compat.tooltipoverhaul.mixin;

import com.drehverschluss.statscope.compat.tooltipoverhaul.HeaderRating;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Rarity in the head (phase 6.5): a style can align the tier line itself (style {@code rarity.align}, e.g. "middle"
 * for Path of Exile); without it Tooltip Overhaul's own rating alignment stays.
 */
@Pseudo
@Mixin(targets = "dev.xylonity.tooltipoverhaul.client.util.PositionUtils", remap = false)
public abstract class PositionUtilsMixin {
    @Inject(method = "getRatingTextAlignment", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void statscope$ratingAlign(@Coerce Object context, CallbackInfoReturnable<String> cir) {
        try {
            String a = HeaderRating.align(context);
            if (a != null) cir.setReturnValue(a);
        } catch (Throwable ignored) {
            // Tooltip Overhaul decides itself
        }
    }
}
