package com.drehverschluss.statscope.core.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/** Fixed sections of an equipment tooltip (concept 3). The header (index 0) is not a section and stays untouched. */
public enum SectionId {
    TYPE("type"),
    CORE("core"),
    /** Status lines moved out of the type line by a style ({@code rule_sections}, phase 5); empty unless a style fills it. */
    STATUS("status"),
    BASE("base"),
    AFFIXES("affixes"),
    RESISTANCES("resistances"),
    EFFECTS("effects"),
    LEGENDARY("legendary"),
    SOCKETS("sockets"),
    ENCHANTMENTS("enchantments"),
    SET_BONUS("set_bonus"),
    SPELLS("spells"),
    OTHER("other"),
    MALICE("malice"),
    FOOTER("footer"),
    ADVANCED("advanced");

    public static final Codec<SectionId> CODEC = Codec.STRING.comapFlatMap(s -> {
        SectionId id = byId(s);
        return id == null ? DataResult.error(() -> "Unknown section: " + s) : DataResult.success(id);
    }, SectionId::id);

    private final String id;

    SectionId(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public String langKey() {
        return "statscope.section." + id;
    }

    @Nullable
    public static SectionId byId(String s) {
        String k = s.toLowerCase(Locale.ROOT);
        for (SectionId v : values()) {
            if (v.id.equals(k)) return v;
        }
        return null;
    }
}
