package my.stepss;

import java.awt.Component;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import javax.swing.JOptionPane;

/**
 * Asks before a save replaces files that are already there. Every save to a
 * place the user picks goes through it.
 */
public final class OverwritePrompt {

    /** The most file names a question lists, so that it fits the screen. */
    private static final int MOST_NAMES = 10;

    private OverwritePrompt() {
    }

    /**
     * Whether a save may write {@code targets}. True without asking when none
     * of them exists; otherwise only on an explicit yes, so Esc, the close
     * button and No all keep the files. Targets are every file the save
     * writes, those the user did not name themselves included.
     */
    public static boolean allows(Component parent, File... targets) {
        return allows(question -> JOptionPane.showConfirmDialog(parent, question,
                "Replace file", JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE), targets);
    }

    private static String question(List<String> there) {
        if (there.size() == 1) {
            return there.get(0) + " already exists. Replace it?";
        }
        int more = there.size() - MOST_NAMES;
        return "These files already exist:\n\n"
                + String.join("\n", there.subList(0, Math.min(there.size(), MOST_NAMES)))
                + (more > 0 ? "\nand " + more + " more" : "")
                + "\n\nReplace them?";
    }

    /** As above, with {@code ask} putting the question and returning the option. */
    static boolean allows(ToIntFunction<String> ask, File... targets) {
        List<String> there = new ArrayList<>();
        for (File target : targets) {
            if (target.exists()) {
                there.add(target.getName());
            }
        }
        if (there.isEmpty()) {
            return true;
        }
        return ask.applyAsInt(question(there)) == JOptionPane.YES_OPTION;
    }
}
