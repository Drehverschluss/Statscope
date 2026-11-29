package com.drehverschluss.statscope.compat.tooltipoverhaul.mixin;

import com.drehverschluss.statscope.compat.tooltipoverhaul.HeaderRating;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Rarity in the head (phase 6.5): the text of Tooltip Overhaul's rating line becomes RarityCore's tier with its stars
 * ("Legendary ★★★★★", in the tier color) for equipment Statscope has rebuilt. The component brings its own colors, so
 * Tooltip Overhaul's default color for the line does not apply.
 */
@Pseudo
@Mixin(targets = "dev.xylonity.tooltipoverhaul.client.util.TextUtils", remap = false)
public abstract class TextUtilsMixin {
    @Inject(method = "getRatingText", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void statscope$ratingText(@Coerce Object context, CallbackInfoReturnable<Component> cir) {
        try {
            Component line = HeaderRating.line(context);
            if (line != null) cir.setReturnValue(line);
        } catch (Throwable ignored) {
            // Tooltip Overhaul decides itself
        }
    }
}
