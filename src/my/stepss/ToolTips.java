package my.stepss;

import javax.swing.ToolTipManager;

/**
 * The tooltip settings of the whole application.
 *
 * <p>A class of its own rather than a method of StepssUI so that
 * {@link ChromeCheck} can reach it: loading StepssUI needs the bundled
 * libraries, which that harness runs without.
 */
final class ToolTips {

    private static final int DISMISS_MS = 20_000;

    private ToolTips() {
    }

    /**
     * Turns tooltips on, and keeps each one up long enough to read.
     *
     * <p>Swing's manager is shared by every window in the JVM, so this also
     * governs the coordinate readouts of the curve and s-plane windows, which
     * are tooltips.
     */
    static void configure() {
        ToolTipManager manager = ToolTipManager.sharedInstance();
        manager.setEnabled(true);
        manager.setDismissDelay(DISMISS_MS);
    }
}
