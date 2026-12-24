package my.stepss;

import java.awt.Component;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import javax.swing.JOptionPane;

/**
 * Asks before files that are already there are replaced. Every save to a place
 * the user picks goes through it, and so does a RAMSES run that would replace
 * files this session did not write (see {@link SessionFiles}).
 */
public final class OverwritePrompt {

    /**
     * The most files a question lists, so that it fits the screen. A
     * small-signal run replaces up to twelve, and all of them are named.
     */
    private static final int MOST_NAMES = 12;

    private OverwritePrompt() {
    }

    /**
     * Whether a save may write {@code targets}. True without asking when none
     * of them exists; otherwise only on an explicit yes, so Esc, the close
     * button and No all keep the files. Targets are every file the save
     * writes, those the user did not name themselves included.
     */
    public static boolean allows(Component parent, File... targets) {
        return allows(dialog(parent), targets);
    }

    /**
     * As above, for a run that writes {@code written} and needs to ask about
     * {@code targets} alone, some of the same files.
     *
     * <p>The question gives names alone when everything in {@code written}
     * shares a folder, and whole paths otherwise: the same name may be in
     * both folders, and only one of the two may be asked about.
     */
    static boolean allows(Component parent, List<File> written, File[] targets) {
        return allows(dialog(parent), written, targets);
    }

    private static ToIntFunction<String> dialog(Component parent) {
        return question -> JOptionPane.showConfirmDialog(parent, question,
                "Replace file", JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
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

    /** As the public method, with {@code ask} putting the question and returning the option. */
    static boolean allows(ToIntFunction<String> ask, File... targets) {
        return allows(ask, List.of(targets), targets);
    }

    static boolean allows(ToIntFunction<String> ask, List<File> written, File[] targets) {
        boolean oneFolder = written.stream()
                .allMatch(file -> fileOps.sameFile(folder(written.get(0)), folder(file)));
        List<String> there = new ArrayList<>();
        for (File target : targets) {
            if (target.exists()) {
                there.add(oneFolder ? target.getName() : target.getAbsolutePath());
            }
        }
        if (there.isEmpty()) {
            return true;
        }
        return ask.applyAsInt(question(there)) == JOptionPane.YES_OPTION;
    }

    private static File folder(File file) {
        return file.getAbsoluteFile().getParentFile();
    }
}
