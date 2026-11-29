package com.drehverschluss.statscope.compat.tooltipoverhaul.mixin;

import com.drehverschluss.statscope.compat.tooltipoverhaul.PinnedTooltips;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Pinned tooltips of Tooltip Overhaul 2.1.1 rebuild their content every frame from the raw tooltip lines
 * ({@code TextUtils.getTooltipComponentsFrom}, without {@code GatherComponents}), so Statscope's sections, its
 * components and the rarity in the head were missing there (phase 6.5). For equipment the content is built like a
 * normal tooltip instead ({@link PinnedTooltips}); every other item keeps Tooltip Overhaul's way. Never required: if
 * the call is gone in another version, pinned tooltips stay as they were and the log says so.
 */
@Pseudo
@Mixin(targets = "dev.xylonity.tooltipoverhaul.client.render.PinnedTooltipState", remap = false)
public abstract class PinnedTooltipStateMixin {
    @Redirect(method = "liveComponents", require = 0, remap = false, at = @At(value = "INVOKE", remap = false,
        target = "Ldev/xylonity/tooltipoverhaul/client/util/TextUtils;getTooltipComponentsFrom(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/client/gui/Font;IF)Ljava/util/List;"))
    private static List<ClientTooltipComponent> statscope$pinnedComponents(ItemStack stack, Font font, int width, float split) {
        return PinnedTooltips.components(stack, font, width, split);
    }
}
