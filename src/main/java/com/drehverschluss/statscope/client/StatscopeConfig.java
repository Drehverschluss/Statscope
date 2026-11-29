package com.drehverschluss.statscope.client;

import net.neoforged.neoforge.common.ModConfigSpec;

/** config/statscope-client.toml (client config, concept 9). */
public final class StatscopeConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.ConfigValue<String> STYLE;
    public static final ModConfigSpec.BooleanValue KEY_HINT;
    public static final ModConfigSpec.BooleanValue SHOW_SECTION_LABELS;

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
        SPEC = b.build();
    }

    private StatscopeConfig() {}
}
