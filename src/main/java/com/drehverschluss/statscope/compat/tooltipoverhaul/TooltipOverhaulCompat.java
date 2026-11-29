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

    /**
     * The item preview panel left of the tooltip ({@code SECOND_PANEL_SIZE_X}, 30 by default; drawn about 22 px left of the frame and a little wider, so 30 px are added). Tooltip
     * Overhaul 2.1.1 shows it for armor ({@code ARMOR_ITEMS_RENDERER}) and tiered items ({@code TIERED_ITEMS_RENDERER});
     * a frame of its own can switch it on or off, which is not read here.
     */
    @Override
    public int sidePanelWidth(ItemStack stack) {
        try {
            Class<?> config = Class.forName("dev.xylonity.tooltipoverhaul.config.TooltipsConfig");
            var item = stack.getItem();
            boolean armor = item instanceof net.minecraft.world.item.ArmorItem && !(item instanceof net.minecraft.world.item.AnimalArmorItem);
            boolean shown = armor ? config.getField("ARMOR_ITEMS_RENDERER").getBoolean(null)
                : item instanceof net.minecraft.world.item.TieredItem && config.getField("TIERED_ITEMS_RENDERER").getBoolean(null);
            return shown ? config.getField("SECOND_PANEL_SIZE_X").getInt(null) + 30 : 0;
        } catch (ReflectiveOperationException e) {
            return 36;
        }
    }

    /** {@code TooltipAnimationState.setSuppressCapture}, or null in other versions. */
    @Nullable
    private Method suppressCapture;
    private boolean suppressLooked;

    /**
     * A tooltip drawn inside the hovered one (side by side, phase 4) must not become the tooltip Tooltip Overhaul
     * remembers for pinning and its animation; Tooltip Overhaul's own frame preview switches the capture off the same way.
     */
    @Override
    public void nestedTooltip(boolean begin) {
        if (!suppressLooked) {
            suppressLooked = true;
            try {
                suppressCapture = Class.forName("dev.xylonity.tooltipoverhaul.client.render.TooltipAnimationState").getMethod("setSuppressCapture", boolean.class);
            } catch (ReflectiveOperationException e) {
                suppressCapture = null;
            }
        }
        if (suppressCapture == null) return;
        try {
            suppressCapture.invoke(null, begin);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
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
