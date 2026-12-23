package my.stepss;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.swing.JTextField;
import my.stepss.ssa.SsaArchive;

/**
 * Headless checks for the files a small-signal run writes and deletes: what
 * happens before the engine is launched, and the copy to the results
 * directory afterwards.
 *
 * <p>Run from {@code tools/ssa-run-harness.sh}; this repository has no
 * unit-test framework.
 *
 * <p>The invariant under test is that a run never overwrites or deletes a file
 * the user has loaded, nor its own results, while an earlier run's leftovers
 * still go.
 */
public final class SsaRunCheck {

    private static final String BASE = "ssa";

    private static int failures = 0;

    private SsaRunCheck() {
    }

    public static void main(String[] args) throws Exception {
        List<String> written = new ArrayList<>(Arrays.asList(SsaArchive.members(BASE)));
        written.add(BASE + "Eig.dat");
        written.add(BASE + "Eig.dst");
        for (String name : written) {
            checkALoadedDataFileRefusesTheRun(name);
        }
        checkARelativeRowRefusesTheRun();
        checkALoadedDisturbanceRefusesTheRun();
        checkALoadedFileInTheResultsDirectoryRefusesTheRun();
        checkAFileTheCopyDoesNotReplaceIsAllowed();
        checkUnloadedLeftoversAreCleared();
        checkResultsAreCopiedToAnotherDirectory();
        checkResultsSurviveWhenTheDirectoryIsTheWorkingOne();

        System.out.println(failures == 0 ? "ALL SSA RUN CHECKS PASSED"
                : failures + " SSA RUN CHECK(S) FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    /** A working and a results directory, ten data rows with dyn.dat in row one. */
    private static final class Case {
        final File root = Files.createTempDirectory("ssarun").toFile();
        final File work = new File(root, "work");
        final File results = new File(root, "results");
        final List<JTextField> rows = new ArrayList<>();
        final JTextField disturbance = new JTextField();

        Case() throws IOException {
            work.mkdir();
            results.mkdir();
            for (int i = 0; i < 10; i++) {
                rows.add(new JTextField());
            }
            rows.get(0).setText(write(new File(work, "dyn.dat"), "dynamic data"));
            disturbance.setText(write(new File(work, "case.dst"), "disturbance"));
        }

        String prepare(File resultsDir) throws IOException {
            List<JTextField> loaded = new ArrayList<>(rows);
            loaded.add(disturbance);
            return StepssUI.prepareSsaRun(loaded, work, resultsDir, BASE, 0.001, true);
        }
    }

    private static void checkALoadedDataFileRefusesTheRun(String name) throws IOException {
        Case c = new Case();
        c.rows.get(1).setText(write(new File(c.work, name), "user data"));
        expectRefusal(c, c.work, name, "loaded " + name);
    }

    /** A bare name is what the engine resolves against the working directory. */
    private static void checkARelativeRowRefusesTheRun() throws IOException {
        Case c = new Case();
        write(new File(c.work, "ssa_val.dat"), "user data");
        c.rows.get(1).setText("ssa_val.dat");
        expectRefusal(c, c.work, "ssa_val.dat", "ssa_val.dat loaded by bare name");
    }

    private static void checkALoadedDisturbanceRefusesTheRun() throws IOException {
        Case c = new Case();
        c.disturbance.setText(write(new File(c.work, "ssaEig.dst"), "user events"));
        expectRefusal(c, c.work, "ssaEig.dst", "ssaEig.dst loaded as the disturbance");
    }

    private static void checkALoadedFileInTheResultsDirectoryRefusesTheRun()
            throws IOException {
        for (String suffix : SsaArchive.RESULT_SUFFIXES) {
            Case c = new Case();
            c.rows.get(1).setText(write(new File(c.results, BASE + suffix), "user data"));
            expectRefusal(c, c.results, BASE + suffix,
                    BASE + suffix + " loaded from the results directory");
        }
    }

    /** Only the three results files are copied, so any other name there is safe. */
    private static void checkAFileTheCopyDoesNotReplaceIsAllowed() throws IOException {
        Case c = new Case();
        c.rows.get(1).setText(write(new File(c.results, "ssa_val.dat"), "user data"));
        check("ssa_val.dat loaded from the results directory does not refuse the run",
                c.prepare(c.results) == null);
    }

    private static void checkUnloadedLeftoversAreCleared() throws IOException {
        Case c = new Case();
        for (String name : SsaArchive.members(BASE)) {
            write(new File(c.work, name), "earlier run");
        }
        write(new File(c.work, "other_modes.dat"), "another run");

        check("unloaded leftovers do not refuse the run", c.prepare(c.work) == null);
        for (String name : SsaArchive.members(BASE)) {
            check("the leftover " + name + " is cleared", !new File(c.work, name).exists());
        }
        check("other_modes.dat is kept", new File(c.work, "other_modes.dat").isFile());
        check("the settings file is written", new File(c.work, "ssaEig.dat").isFile());
        check("the disturbance is written", new File(c.work, "ssaEig.dst").isFile());
    }

    /** The pair the engine left is copied, and a stale third file goes. */
    private static void checkResultsAreCopiedToAnotherDirectory() throws IOException {
        Case c = new Case();
        write(new File(c.work, "ssa_modes.dat"), "this run");
        write(new File(c.work, "ssa_pf.dat"), "this run");
        write(new File(c.results, "ssa_modes.dat"), "earlier run");
        write(new File(c.results, "ssa_ms.dat"), "earlier run");

        List<String> notReplaced = StepssUI.copySsaResults(c.work, c.results, BASE);

        check("every result is replaced", notReplaced.isEmpty());
        check("the results directory holds this run alone",
                snapshot(c.results).equals(List.of("ssa_modes.dat=this run",
                        "ssa_pf.dat=this run")));
        check("the working directory keeps its copy",
                new File(c.work, "ssa_modes.dat").isFile());
    }

    /** The same folder spelled another way must count as the same folder. */
    private static void checkResultsSurviveWhenTheDirectoryIsTheWorkingOne()
            throws IOException {
        for (String spelling : new String[]{"work", "results/../work"}) {
            Case c = new Case();
            for (String suffix : SsaArchive.RESULT_SUFFIXES) {
                write(new File(c.work, BASE + suffix), "this run");
            }
            List<String> before = snapshot(c.work);

            List<String> notReplaced = StepssUI.copySsaResults(c.work,
                    new File(c.root, spelling), BASE);

            check("results directory " + spelling + ": nothing is reported stuck",
                    notReplaced.isEmpty());
            check("results directory " + spelling + ": the results are kept",
                    snapshot(c.work).equals(before));
        }
    }

    private static void expectRefusal(Case c, File resultsDir, String name, String what)
            throws IOException {
        List<String> before = snapshot(c.root);
        String problem = c.prepare(resultsDir);
        check(what + ": the run is refused", problem != null);
        check(what + ": the message names the file",
                problem != null && problem.contains(name));
        check(what + ": nothing is written, changed or deleted",
                snapshot(c.root).equals(before));
    }

    /** Every file under {@code dir} with its contents, in name order. */
    private static List<String> snapshot(File dir) throws IOException {
        try (Stream<Path> files = Files.walk(dir.toPath())) {
            List<Path> found = files.filter(Files::isRegularFile).sorted()
                    .collect(Collectors.toList());
            List<String> lines = new ArrayList<>();
            for (Path p : found) {
                lines.add(dir.toPath().relativize(p) + "="
                        + new String(Files.readAllBytes(p), StandardCharsets.UTF_8));
            }
            return lines;
        }
    }

    private static String write(File f, String text) throws IOException {
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return f.getAbsolutePath();
    }

    private static void check(String what, boolean ok) {
        if (ok) {
            System.out.println("  ok    " + what);
        } else {
            System.out.println("  FAIL  " + what);
            failures++;
        }
    }
}
