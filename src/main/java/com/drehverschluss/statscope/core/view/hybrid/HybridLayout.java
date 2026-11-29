package com.drehverschluss.statscope.core.view.hybrid;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Shared layout of one tooltip: the inner width all Statscope components report and center against. It is worked out
 * once when the components are built (concept 4.3: a component only knows x/y when it is drawn, not the width of the
 * tooltip). A component that fails to draw marks the layout as failed; the tooltip then falls back to the text view.
 */
public final class HybridLayout {
    private static final Set<String> LOGGED = ConcurrentHashMap.newKeySet();

    private int width;
    private volatile boolean failed;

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
