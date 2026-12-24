package my.stepss;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JOptionPane;

/**
 * Headless checks for when a save or a run may replace a file: never without
 * asking, and only on an explicit yes.
 *
 * <p>Run from {@code tools/overwrite-prompt-harness.sh}; this repository has
 * no unit-test framework. See {@link OverwritePrompt} for the rule.
 */
public final class OverwritePromptCheck {

    private static int failures = 0;

    private OverwritePromptCheck() {
    }

    public static void main(String[] args) throws Exception {
        checkOnlyYesReplaces();
        checkANewFileIsNotAskedAbout();
        checkEveryExistingFileIsNamed();
        checkFilesInTwoFoldersAreListedByPath();
        checkEveryFileOfASmallSignalRunIsNamed();
        checkALongListFitsTheScreen();

        System.out.println(failures == 0 ? "ALL OVERWRITE PROMPT CHECKS PASSED"
                : failures + " OVERWRITE PROMPT CHECK(S) FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void checkOnlyYesReplaces() throws IOException {
        File there = file("curves.csv");
        check("yes replaces the file",
                OverwritePrompt.allows(q -> JOptionPane.YES_OPTION, there));
        check("no keeps it",
                !OverwritePrompt.allows(q -> JOptionPane.NO_OPTION, there));
        check("cancel keeps it",
                !OverwritePrompt.allows(q -> JOptionPane.CANCEL_OPTION, there));
        check("Esc or the close button keeps it",
                !OverwritePrompt.allows(q -> JOptionPane.CLOSED_OPTION, there));
    }

    private static void checkANewFileIsNotAskedAbout() throws IOException {
        List<String> asked = new ArrayList<>();
        File absent = new File(file("curves.csv").getParentFile(), "new.csv");
        check("a new file may be written", OverwritePrompt.allows(q -> {
            asked.add(q);
            return JOptionPane.NO_OPTION;
        }, absent));
        check("and nothing is asked", asked.isEmpty());
    }

    private static void checkEveryExistingFileIsNamed() throws IOException {
        List<String> asked = new ArrayList<>();
        File cur = file("run.cur");
        File plt = file("run.plt");
        File absent = new File(cur.getParentFile(), "absent.plt");
        OverwritePrompt.allows(q -> {
            asked.add(q);
            return JOptionPane.YES_OPTION;
        }, cur, absent, plt);
        check("one question for one save: " + asked, asked.size() == 1);
        String question = asked.isEmpty() ? "" : asked.get(0);
        check("it names both files that are there",
                question.contains("run.cur") && question.contains("run.plt"));
        check("and not the one that is not", !question.contains("absent.plt"));
    }

    /** The same name in two folders is two files, which the question must show. */
    private static void checkFilesInTwoFoldersAreListedByPath() throws IOException {
        File one = file("ssa_modes.dat");
        File other = file("ssa_modes.dat");
        String question = question(one, other);
        check("files in two folders are listed by path",
                question.contains(one.getAbsolutePath())
                && question.contains(other.getAbsolutePath()));
    }

    /** A small-signal run replaces up to twelve files. */
    private static void checkEveryFileOfASmallSignalRunIsNamed() throws IOException {
        File[] files = files(12);
        String question = question(files);
        boolean all = true;
        for (File file : files) {
            all &= question.contains(file.getName());
        }
        check("twelve files are all named", all);
        check("by name alone when they share a folder",
                !question.contains(files[0].getParent()));
    }

    private static void checkALongListFitsTheScreen() throws IOException {
        String question = question(files(25));
        String[] lines = question.split("\n");
        int longest = 0;
        for (String line : lines) {
            longest = Math.max(longest, line.length());
        }
        check("a long list is one name a line, " + longest + " characters at most",
                longest <= 60);
        check("and is cut short, at " + lines.length + " lines", lines.length <= 18);
        check("and says how many it leaves out", question.contains("and 13 more"));
    }

    /** The question a save to {@code targets} asks. */
    private static String question(File... targets) {
        String[] asked = new String[1];
        OverwritePrompt.allows(q -> {
            asked[0] = q;
            return JOptionPane.NO_OPTION;
        }, targets);
        return asked[0];
    }

    /** {@code count} empty files in one temporary folder, all removed on exit. */
    private static File[] files(int count) throws IOException {
        File dir = Files.createTempDirectory("overwrite").toFile();
        dir.deleteOnExit();
        File[] files = new File[count];
        for (int i = 0; i < count; i++) {
            files[i] = file(dir, "exc_generated_model_" + i + ".f90");
        }
        return files;
    }

    /** An empty file in a temporary folder of its own, both removed on exit. */
    private static File file(String name) throws IOException {
        File dir = Files.createTempDirectory("overwrite").toFile();
        dir.deleteOnExit();
        return file(dir, name);
    }

    private static File file(File dir, String name) throws IOException {
        File file = new File(dir, name);
        file.deleteOnExit();
        Files.createFile(file.toPath());
        return file;
    }

    private static void check(String what, boolean ok) {
        System.out.println((ok ? "  ok    " : "  FAIL  ") + what);
        if (!ok) {
            failures++;
        }
    }
}
