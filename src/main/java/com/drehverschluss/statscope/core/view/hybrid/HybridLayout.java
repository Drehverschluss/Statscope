package com.drehverschluss.statscope.core.view.hybrid;

import java.util.Set;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Shared layout of one tooltip: the inner width all Statscope components report and center against. It is worked out
 * once when the components are built (concept 4.3: a component only knows x/y when it is drawn, not the width of the
 * tooltip). A component that fails to draw marks the layout as failed; the tooltip then falls back to the text view.
 * <p>
 * Phase 6.5: the layout also carries the line for the head of the tooltip ("Legendary ★★★★★"). Tooltip Overhaul asks
 * for its rating line while drawing; Statscope's compat mixin finds this layout among the tooltip's components and
 * answers with this line, so it only shows where Statscope's own components are in the tooltip.
 */
public final class HybridLayout {
    private static final Set<String> LOGGED = ConcurrentHashMap.newKeySet();

    private int width;
    private volatile boolean failed;
    @Nullable
    private Component headerLine;
    private String headerAlign = "";

    /** The line for the head of the tooltip (rarity tier with stars), or null. */
    @Nullable
    public Component headerLine() {
        return headerLine;
    }

    /** Its alignment: "" = the tooltip renderer's own setting, else "left", "middle" or "right". */
    public String headerAlign() {
        return headerAlign;
    }

    void header(Component line, String align) {
        headerLine = line;
        headerAlign = align;
    }

    public int width() {
        return width;
    }

    void width(int w) {
        width = w;
    }

    public boolean failed() {
        return failed;
    }

    /**
     * Marks the layout as failed. The log gets one line per cause (exception class and message), not one per frame.
     *
     * @param log receives the message the first time this cause appears
     */
    public void fail(String where, Throwable t, Consumer<String> log) {
        failed = true;
        String cause = where + ": " + t;
        if (LOGGED.add(cause)) log.accept(cause);
    }
}
