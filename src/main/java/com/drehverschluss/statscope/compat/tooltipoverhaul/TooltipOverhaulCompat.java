package com.drehverschluss.statscope.compat.tooltipoverhaul;

import com.drehverschluss.statscope.core.data.CompatProvider;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import org.jetbrains.annotations.Nullable;

/**
 * Tooltip Overhaul, by reflection only (no compile dependency, GPL-3.0; nothing is copied): the indent of the title
 * and the rating line under it, so Statscope can work out the inner width of the tooltip and center its own lines
 * (concept 4.3). Values come from the item's custom frame ({@code CustomFrameManager.of(stack)}) and fall back to
 * {@code TooltipsConfig}; both are read live, so a config reload is picked up. The layout rules follow Tooltip
 * Overhaul 2.1.1 ({@code TooltipLayout.titleInset}): classic and badge indent the title by icon size + 3 (icon 22 px,
 * 16 px in compact, times the frame's icon size), floating does not.
 */
public final class TooltipOverhaulCompat implements CompatProvider {
    private final Field layoutField, ratingField, disableIconField;
    private final Method frameOf;
    private final Method getIconSize, getTooltipLayout, shouldShowRating, shouldDisableIcon, hasCustomItemRating, getItemRating;

    public TooltipOverhaulCompat() throws ReflectiveOperationException {
        Class<?> config = Class.forName("dev.xylonity.tooltipoverhaul.config.TooltipsConfig");
        layoutField = config.getField("TOOLTIP_LAYOUT");
        ratingField = config.getField("SHOW_RATING");
        disableIconField = config.getField("DISABLE_ICON");
        Class<?> manager = Class.forName("dev.xylonity.tooltipoverhaul.client.frame.CustomFrameManager");
        frameOf = manager.getMethod("of", ItemStack.class);
        Class<?> data = Class.forName("dev.xylonity.tooltipoverhaul.client.frame.CustomFrameData");
        getIconSize = data.getMethod("getIconSize");
        getTooltipLayout = data.getMethod("getTooltipLayout");
        shouldShowRating = data.getMethod("shouldShowRating");
        shouldDisableIcon = data.getMethod("shouldDisableIcon");
        hasCustomItemRating = data.getMethod("hasCustomItemRating");
        getItemRating = data.getMethod("getItemRating", ItemStack.class);
    }

    @Override
    public String id() {
        return "tooltipoverhaul";
    }

    @Override
    public int headerInset(ItemStack stack) {
        try {
            Object frame = frame(stack);
            String layout = frame != null ? (String) getTooltipLayout.invoke(frame) : (String) layoutField.get(null);
            boolean noIcon = frame != null ? (Boolean) shouldDisableIcon.invoke(frame) : disableIconField.getBoolean(null);
            float iconScale = frame != null ? (Float) getIconSize.invoke(frame) : 1F;
            String l = layout == null ? "classic" : layout.trim().toLowerCase(Locale.ROOT);
            if (noIcon || stack.isEmpty() || l.equals("floating")) return 0;
            int base = l.equals("compact") ? 16 : 22;
            return Math.max(8, Math.round(base * iconScale)) + 3;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Nullable
    @Override
    public Component headerExtra(ItemStack stack) {
        try {
            Object frame = frame(stack);
            boolean rating = frame != null ? (Boolean) shouldShowRating.invoke(frame) : ratingField.getBoolean(null);
            if (!rating || stack.isEmpty()) return null;
            if (frame != null && (Boolean) hasCustomItemRating.invoke(frame)) {
                String raw = (String) getItemRating.invoke(frame, stack);
                return Component.translatableWithFallback(raw, raw);
            }
            Rarity r = stack.getRarity();
            return Component.translatable("tooltipoverhaul." + r.name().toLowerCase(Locale.ROOT) + "_rarity");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Nullable
    private Object frame(ItemStack stack) throws ReflectiveOperationException {
        Object o = frameOf.invoke(null, stack);
        return o instanceof Optional<?> opt ? opt.orElse(null) : null;
    }
}
