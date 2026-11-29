package com.drehverschluss.statscope.compat.tooltipoverhaul;

import com.drehverschluss.statscope.client.StatscopeConfig;
import com.drehverschluss.statscope.client.render.HybridRenderers;
import com.drehverschluss.statscope.core.view.hybrid.HybridLayout;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * The rarity tier in the head of Tooltip Overhaul's tooltip (phase 6.5, concept 12 "rarity in the head"). Tooltip
 * Overhaul 2.1.1 draws a rating line under the title; whether it shows ({@code RenderUtils.hasRating}), its text
 * ({@code TextUtils.getRatingText}) and its alignment ({@code PositionUtils.getRatingTextAlignment}) are asked through
 * three static methods by every caller (size, title text, divider line, compact footer). Statscope's mixins answer
 * them here: only if the tooltip being drawn contains Statscope's own components and their shared layout carries a
 * head line. Every other tooltip (other items, the text view, Tooltip Overhaul's raw tooltips) is left as it is.
 * <p>
 * The tooltip context is only known as {@code Object} (no compile dependency on Tooltip Overhaul); its component list
 * is read through {@code getComponents()} by reflection.
 */
public final class HeaderRating {
    @Nullable
    private static Method getComponents;
    @Nullable
    private static Class<?> contextClass;
    /** The last context asked and its layout: Tooltip Overhaul asks several times per tooltip and frame. */
    private static WeakReference<Object> lastContext = new WeakReference<>(null);
    @Nullable
    private static HybridLayout lastLayout;

    private HeaderRating() {}

    /** The head line for this tooltip context, or null (Tooltip Overhaul then decides itself). */
    @Nullable
    public static Component line(Object context) {
        return StatscopeConfig.rarityInHeader() ? lineOf(context) : null;
    }

    /** The head line for this context without the config check (unit tests). */
    @Nullable
    static Component lineOf(Object context) {
        HybridLayout l = layout(context);
        return l == null ? null : l.headerLine();
    }

    /** Alignment of the head line, or null for Tooltip Overhaul's own setting. */
    @Nullable
    public static String align(Object context) {
        if (!StatscopeConfig.rarityInHeader()) return null;
        HybridLayout l = layout(context);
        if (l == null || l.headerLine() == null || l.headerAlign().isEmpty()) return null;
        return l.headerAlign();
    }

    @Nullable
    private static HybridLayout layout(Object context) {
        if (context == null) return null;
        if (lastContext.get() == context) return lastLayout;
        HybridLayout found = null;
        try {
            if (contextClass != context.getClass()) {
                getComponents = context.getClass().getMethod("getComponents");
                contextClass = context.getClass();
            }
            if (getComponents != null && getComponents.invoke(context) instanceof List<?> list) {
                for (Object c : list) {
                    if (c instanceof HybridRenderers.Owned o) {
                        found = o.layout();
                        break;
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            found = null;
        }
        lastContext = new WeakReference<>(context);
        lastLayout = found;
        return found;
    }
}
