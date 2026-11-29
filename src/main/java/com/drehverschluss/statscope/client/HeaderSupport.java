package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.Statscope;
import net.neoforged.fml.ModList;

/**
 * Rarity in the head (phase 6.5, concept 12): can the tooltip renderer show the tier line under the item name? Only
 * with Tooltip Overhaul and only if Statscope's mixins on its rating line applied (checked once at start, one log
 * line). Otherwise the tier stays at the front of the type line.
 */
public final class HeaderSupport {
    private static final String[][] TARGETS = {
        {"dev.xylonity.tooltipoverhaul.client.util.RenderUtils", "statscope$hasRating"},
        {"dev.xylonity.tooltipoverhaul.client.util.TextUtils", "statscope$ratingText"},
    };
    private static boolean available;
    private static boolean checked;

    private HeaderSupport() {}

    /** The tier goes into the head: Tooltip Overhaul there, mixins applied, config switch on. */
    public static boolean active() {
        if (!checked) check();
        return available && StatscopeConfig.rarityInHeader();
    }

    /** At start (and on first use): looks for Statscope's handlers in Tooltip Overhaul's classes and logs the result. */
    static synchronized void check() {
        if (checked) return;
        checked = true;
        if (ModList.get() == null || !ModList.get().isLoaded("tooltipoverhaul")) {
            Statscope.LOGGER.info("Statscope: Tooltip Overhaul is not loaded, the rarity tier stays in the type line");
            return;
        }
        try {
            boolean all = true;
            for (String[] t : TARGETS) all &= hasHandler(t[0], t[1]);
            available = all;
            if (!all) {
                Statscope.LOGGER.warn("Statscope: could not reach Tooltip Overhaul's rating line (this version of Tooltip Overhaul is not"
                    + " supported); the rarity tier stays in the type line");
            } else if (!StatscopeConfig.RARITY_IN_HEADER.get()) {
                Statscope.LOGGER.info("Statscope: rarity in the head is switched off (config rarityInHeader), the tier stays in the type line");
            } else {
                Statscope.LOGGER.info("Statscope: the rarity tier of equipment shows in Tooltip Overhaul's rating line (config rarityInHeader)");
            }
            boolean pinned = hasHandler("dev.xylonity.tooltipoverhaul.client.render.PinnedTooltipState", "statscope$pinnedComponents");
            if (!pinned) {
                Statscope.LOGGER.warn("Statscope: could not reach Tooltip Overhaul's pinned tooltips; they keep Tooltip Overhaul's raw lines");
            }
        } catch (Throwable t) {
            available = false;
            Statscope.LOGGER.warn("Statscope: could not reach Tooltip Overhaul's rating line ({}); the rarity tier stays in the type line", t.toString());
        }
    }

    private static boolean hasHandler(String cls, String name) throws ClassNotFoundException {
        for (var m : Class.forName(cls).getDeclaredMethods()) {
            if (m.getName().contains(name)) return true;
        }
        return false;
    }
}
