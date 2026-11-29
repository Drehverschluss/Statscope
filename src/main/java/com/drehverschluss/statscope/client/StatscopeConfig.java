package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.core.compare.CompareView;
import java.util.List;
import net.neoforged.neoforge.common.ModConfigSpec;

/** config/statscope-client.toml (client config, concept 9). */
public final class StatscopeConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.ConfigValue<String> STYLE;
    public static final ModConfigSpec.BooleanValue STYLE_PLAYER_SWITCH;
    public static final ModConfigSpec.BooleanValue DEBUG_KEY;
    public static final ModConfigSpec.BooleanValue KEY_HINT;
    public static final ModConfigSpec.BooleanValue SHOW_SECTION_LABELS;
    public static final ModConfigSpec.ConfigValue<String> COMPARE_MODE;
    public static final ModConfigSpec.BooleanValue COMPARE_PLAYER_SWITCH;
    public static final ModConfigSpec.BooleanValue DISABLE_TOOLTIP_OVERHAUL_COMPARE;
    public static final ModConfigSpec.BooleanValue RARITY_IN_HEADER;
    public static final ModConfigSpec.BooleanValue PINNED_TOOLTIPS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        ENABLED = b.comment("Rebuild the tooltips of equipment into sections. When false, every tooltip stays as it is.")
            .define("enabled", true);
        STYLE = b.comment("Active style: the file name (without .json) of a style in assets/<namespace>/statscope/styles/",
                "or config/statscope/styles/. Built in: hybrid, diablo, poe, vanilla_plus.")
            .define("style", "hybrid");
        STYLE_PLAYER_SWITCH = b.comment("Players may switch the style with the \"Tooltip: style\" key (not bound by default).",
                "It cycles through every loaded style, your own ones in config/statscope/styles/ included.",
                "Pack makers who want a fixed style set this to false.")
            .define("playerCanSwitchStyle", true);
        KEY_HINT = b.comment("Show the key hint ([Alt] Abilities · [Ctrl] Info) at the bottom of the tooltip.",
                "The style file can hide it as well.")
            .define("keyHint", true);
        SHOW_SECTION_LABELS = b.comment("Test aid: show the section name in front of every section and the id of the rule",
                "that placed a line behind every line.")
            .define("showSectionLabels", false);
        DEBUG_KEY = b.comment("The \"Tooltip: debug\" key (not bound by default): while it is held, the tooltip shows for every line",
                "its section, the rule that placed it (id and file), its ident and the mod it comes from, and at the end the",
                "lines that were dropped and why. Set to false to switch the key off.")
            .define("debugKey", true);
        RARITY_IN_HEADER = b.comment("Equipment: show the rarity tier with its stars right under the item name, in Tooltip Overhaul's",
                "rating line (\"Legendary ★★★★★\"), also when Tooltip Overhaul's own rating is off. Each style can switch it off",
                "(rarity.in_header). Without Tooltip Overhaul, or when false, the tier stays at the front of the type line.")
            .define("rarityInHeader", true);
        PINNED_TOOLTIPS = b.comment("Equipment: build Tooltip Overhaul's pinned tooltips like normal ones, so they show Statscope's",
                "sections too. When false, pinned tooltips keep Tooltip Overhaul's raw lines.")
            .define("pinnedTooltips", true);
        b.comment("Comparison with the equipped item (hold the compare key, left Shift by default, while hovering).").push("compare");
        COMPARE_MODE = b.comment("off: no comparison. compact: only the core stats with their difference and a summary.",
                "inline: markers in every line (better, worse, new) and the lost entries. side_by_side: the equipped item's",
                "tooltip next to the hovered one (falls back to inline when there is no room).")
            .defineInList("mode", "inline", new java.util.ArrayList<>(List.of("off", "compact", "inline", "side_by_side")));
        COMPARE_PLAYER_SWITCH = b.comment("Players may switch the mode with the \"Comparison mode\" key (not bound by default).",
                "Pack makers who want a fixed mode set this to false.")
            .define("playerCanSwitchMode", true);
        DISABLE_TOOLTIP_OVERHAUL_COMPARE = b.comment("Switch off Tooltip Overhaul's own comparison, so only Statscope's shows.",
                "When false, Tooltip Overhaul compares as before (both comparisons on the same key).")
            .define("disableTooltipOverhaulCompare", true);
        b.pop();
        SPEC = b.build();
    }

    private StatscopeConfig() {}

    /** Config switch {@code rarityInHeader}; false while the config is not loaded yet. */
    public static boolean rarityInHeader() {
        try {
            return ENABLED.get() && RARITY_IN_HEADER.get();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    /** Config switch {@code pinnedTooltips}; false while the config is not loaded yet. */
    public static boolean pinnedTooltips() {
        try {
            return ENABLED.get() && PINNED_TOOLTIPS.get();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    public static CompareView.Mode compareMode() {
        try {
            return CompareView.Mode.byId(COMPARE_MODE.get());
        } catch (IllegalStateException e) {
            return CompareView.Mode.INLINE; // config not loaded yet
        }
    }
}
