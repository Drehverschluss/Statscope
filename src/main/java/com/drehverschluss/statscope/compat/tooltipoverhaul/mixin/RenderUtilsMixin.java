package com.drehverschluss.statscope.compat.tooltipoverhaul.mixin;

import com.drehverschluss.statscope.compat.tooltipoverhaul.HeaderRating;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Rarity in the head (phase 6.5): Tooltip Overhaul shows its rating line for equipment Statscope has rebuilt, also
 * when {@code SHOW_RATING} is off. Only applied when Tooltip Overhaul is there and never required; whether it applied
 * is checked at start ({@code HeaderSupport.check}).
 */
@Pseudo
@Mixin(targets = "dev.xylonity.tooltipoverhaul.client.util.RenderUtils", remap = false)
public abstract class RenderUtilsMixin {
    @Inject(method = "hasRating", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void statscope$hasRating(@Coerce Object context, CallbackInfoReturnable<Boolean> cir) {
        try {
            if (HeaderRating.line(context) != null) cir.setReturnValue(true);
        } catch (Throwable ignored) {
            // Tooltip Overhaul decides itself
        }
    }
}
