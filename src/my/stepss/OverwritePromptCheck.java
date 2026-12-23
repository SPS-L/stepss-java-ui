package my.stepss;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JOptionPane;

/**
 * Headless checks for when a save may replace a file: never without asking,
 * and only on an explicit yes.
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

    private static void checkALongListFitsTheScreen() throws IOException {
        List<String> asked = new ArrayList<>();
        File[] files = new File[25];
        for (int i = 0; i < files.length; i++) {
            files[i] = file("exc_generated_model_" + i + ".f90");
        }
        OverwritePrompt.allows(q -> {
            asked.add(q);
            return JOptionPane.NO_OPTION;
        }, files);
        String[] lines = asked.get(0).split("\n");
        int longest = 0;
        for (String line : lines) {
            longest = Math.max(longest, line.length());
        }
        check("a long list is one name a line, " + longest + " characters at most",
                longest <= 60);
        check("and is cut short, at " + lines.length + " lines", lines.length <= 16);
        check("and says how many it leaves out", asked.get(0).contains("and 15 more"));
    }

    /** An empty file in a temporary folder of its own, both removed on exit. */
    private static File file(String name) throws IOException {
        File dir = Files.createTempDirectory("overwrite").toFile();
        dir.deleteOnExit();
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
