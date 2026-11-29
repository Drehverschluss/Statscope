package com.drehverschluss.statscope.compat.tooltipoverhaul;

import com.drehverschluss.statscope.Statscope;
import com.drehverschluss.statscope.client.StatscopeConfig;
import com.drehverschluss.statscope.client.TooltipHandler;
import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Content of Tooltip Overhaul's pinned tooltips (phase 6.5, see {@code PinnedTooltipStateMixin}): equipment is built
 * like a normal tooltip (tooltip lines with the client flag and {@code GatherComponents}), so Statscope's view and the
 * rarity in the head show there too; every other item, or Statscope switched off, keeps Tooltip Overhaul's own build.
 */
public final class PinnedTooltips {
    @Nullable
    private static Method original;
    private static boolean failed;

    private PinnedTooltips() {}

    @SuppressWarnings("unchecked")
    public static List<ClientTooltipComponent> components(ItemStack stack, Font font, int width, float split) {
        if (!failed && StatscopeConfig.pinnedTooltips()) {
            try {
                List<ClientTooltipComponent> own = TooltipHandler.pinnedComponents(stack, font, width);
                if (own != null) return own;
            } catch (Throwable t) {
                failed = true;
                Statscope.LOGGER.error("Statscope: building a pinned tooltip failed, pinned tooltips stay as Tooltip Overhaul builds them: {}", t.toString());
            }
        }
        try {
            if (original == null) {
                original = Class.forName("dev.xylonity.tooltipoverhaul.client.util.TextUtils")
                    .getMethod("getTooltipComponentsFrom", ItemStack.class, Font.class, int.class, float.class);
            }
            return (List<ClientTooltipComponent>) original.invoke(null, stack, font, width, split);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
