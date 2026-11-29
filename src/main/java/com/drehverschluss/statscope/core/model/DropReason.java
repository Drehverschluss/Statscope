package com.drehverschluss.statscope.core.model;

/** Why an original tooltip line does not appear in the Statscope output. */
public enum DropReason {
    /** Empty line, Statscope sets its own spacing. */
    BLANK,
    /** Replaced by a line built from item data (the data source was active for this item). */
    REPLACED,
    /** Removed by a rule on purpose (e.g. Statscope's own marker line). */
    DROPPED
}
