package com.drehverschluss.statscope.client;

import com.drehverschluss.statscope.core.compare.CompareView;
import java.util.List;
import net.neoforged.neoforge.common.ModConfigSpec;

/** config/statscope-client.toml (client config, concept 9). */
public final class StatscopeConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.ConfigValue<String> STYLE;
    public static final ModConfigSpec.BooleanValue KEY_HINT;
    public static final ModConfigSpec.BooleanValue SHOW_SECTION_LABELS;
    public static final ModConfigSpec.ConfigValue<String> COMPARE_MODE;
    public static final ModConfigSpec.BooleanValue COMPARE_PLAYER_SWITCH;
    public static final ModConfigSpec.BooleanValue DISABLE_TOOLTIP_OVERHAUL_COMPARE;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        ENABLED = b.comment("Rebuild the tooltips of equipment into sections. When false, every tooltip stays as it is.")
            .define("enabled", true);
        STYLE = b.comment("Active style: the file name (without .json) of a style in assets/<namespace>/statscope/styles/",
                "or config/statscope/styles/. Built in: hybrid.")
            .define("style", "hybrid");
        KEY_HINT = b.comment("Show the key hint ([Alt] Abilities · [Ctrl] Info) at the bottom of the tooltip.",
                "The style file can hide it as well.")
            .define("keyHint", true);
        SHOW_SECTION_LABELS = b.comment("Test aid: show the section name in front of every section and the id of the rule",
                "that placed a line behind every line.")
            .define("showSectionLabels", false);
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

    public static CompareView.Mode compareMode() {
        try {
            return CompareView.Mode.byId(COMPARE_MODE.get());
        } catch (IllegalStateException e) {
            return CompareView.Mode.INLINE; // config not loaded yet
        }
    }
}
