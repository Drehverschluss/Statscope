package com.drehverschluss.statscope.core.model;

/** How a line was assigned to its section. */
public enum Origin {
    /** Built by Statscope from item data. */
    DATA,
    /** Recognized by translation key or tooltip component class. */
    KEY,
    /** Unrecognized line taken along by the block of a recognized line. */
    BLOCK,
    /** Recognized by its style (last resort). */
    STYLE,
    /** Not recognized, ends up in "Other". */
    UNKNOWN
}
