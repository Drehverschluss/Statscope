package com.drehverschluss.statscope.core.style;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Order of the style switch key (phase 5): the built-in styles first, then the others by id. */
public final class StyleOrder {
    /** Built-in styles in the order of the key. */
    public static final List<String> BUILT_IN = List.of("hybrid", "diablo", "poe", "vanilla_plus");

    private StyleOrder() {}

    public static List<String> order(Collection<String> ids) {
        List<String> out = new ArrayList<>();
        for (String id : BUILT_IN) if (ids.contains(id)) out.add(id);
        ids.stream().filter(id -> !BUILT_IN.contains(id)).sorted().forEach(out::add);
        return out;
    }

    /** The id after {@code current} (wraps around; an unknown current id starts at the first). */
    public static String next(List<String> ids, String current) {
        if (ids.isEmpty()) return current;
        int i = ids.indexOf(current);
        return ids.get((i + 1) % ids.size());
    }
}
