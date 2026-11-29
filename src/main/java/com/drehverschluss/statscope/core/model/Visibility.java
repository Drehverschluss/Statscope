package com.drehverschluss.statscope.core.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.Locale;

/** When a line is shown. ALT = "abilities" key, CTRL = "info" key. */
public enum Visibility {
    ALWAYS("always"),
    ALT("alt"),
    CTRL("ctrl"),
    /** Shown unless the info key is held (replaced by a more detailed CTRL line). */
    NO_CTRL("no_ctrl"),
    /** Shown unless the abilities key is held (replaced by a more detailed ALT line). */
    NO_ALT("no_alt"),
    OFF("off");

    public static final Codec<Visibility> CODEC = Codec.STRING.comapFlatMap(s -> {
        for (Visibility v : values()) {
            if (v.id.equals(s.toLowerCase(Locale.ROOT))) return DataResult.success(v);
        }
        return DataResult.error(() -> "Unknown visibility: " + s);
    }, Visibility::id);

    private final String id;

    Visibility(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public boolean shown(boolean alt, boolean ctrl) {
        return switch (this) {
            case ALWAYS -> true;
            case ALT -> alt;
            case CTRL -> ctrl;
            case NO_CTRL -> !ctrl;
            case NO_ALT -> !alt;
            case OFF -> false;
        };
    }
}
