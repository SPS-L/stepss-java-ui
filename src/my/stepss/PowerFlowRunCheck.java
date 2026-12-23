package my.stepss;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.swing.JTextField;

/**
 * Headless checks for what Run power flow does before it launches Helios:
 * clearing data row ten, writing PFCcmd.txt and deleting the previous run's
 * results.
 *
 * <p>Run from {@code tools/powerflow-harness.sh}; this repository has no
 * unit-test framework.
 *
 * <p>The invariant under test is that the command file never names a file the
 * same preparation deletes. Add Helios results to data points row ten at
 * in_volt_trfo.dat in the working directory, which is also one of the result
 * files a run deletes. Any other field that names a file the run writes or
 * deletes refuses the run, and Save power flow solution
 * neither suggests nor accepts such a file.
 */
public final class PowerFlowRunCheck {

    /** Every file a run writes or deletes in the working directory. */
    private static final List<String> RUN_FILES = List.of(
            "in_net.res", "in_trfo.res", "in_gen.res", "in_bal.res", "in_svc.res",
            "in_flow.res", "in_volt_trfo.dat", "in_diagram.svg", "PFCcmd.txt");

    private static int failures = 0;

    private PowerFlowRunCheck() {
    }

    public static void main(String[] args) throws Exception {
        checkTheRerunAfterAddingResultsNamesOnlyExistingFiles();
        checkARefusedRunKeepsRowTen();
        checkALoadedRunFileRefusesTheRun();
        checkAnotherSpellingOfARunFileRefusesTheRun();
        checkADiagramNamingARunFileRefusesTheRun();
        checkAFileOnlyADynamicRunReadsRefusesTheRun();
        checkTheSameNameInAnotherFolderIsAccepted();
        checkStaleResultsAreCleared();
        checkTheSuggestedSolutionIsNoRunFile();
        checkSavingOverARunFileIsRefused();

        System.out.println(failures == 0 ? "ALL POWER FLOW RUN CHECKS PASSED"
                : failures + " POWER FLOW RUN CHECK(S) FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    /**
     * A working directory holding lf.dat and a previous in_volt_trfo.dat, and
     * ten data rows with lf.dat in row one and the solution in row ten, as
     * Add Helios results to data leaves them.
     */
    private static final class Case {
        final File dir;
        final File lf;
        final File solution;
        final List<JTextField> rows = new ArrayList<>();
        final JTextField other = new JTextField();

        Case() throws IOException {
            dir = Files.createTempDirectory("pfrun").toFile();
            dir.deleteOnExit();
            lf = touch(new File(dir, "lf.dat"));
            solution = touch(new File(dir, "in_volt_trfo.dat"));
            new File(dir, "PFCcmd.txt").deleteOnExit();
            for (int i = 0; i < 10; i++) {
                rows.add(new JTextField());
            }
            rows.get(0).setText(lf.getAbsolutePath());
            rowTen().setText(solution.getAbsolutePath());
        }

        JTextField rowTen() {
            return rows.get(9);
        }
    }

    /**
     * Run power flow, Add Helios results to data, Run power flow: the second
     * run's command file must name lf.dat alone, and name nothing missing.
     */
    private static void checkTheRerunAfterAddingResultsNamesOnlyExistingFiles()
            throws IOException {
        Case c = new Case();

        String problem = StepssUI.preparePowerFlowRun(c.rows, new JTextField(),
                List.of(c.other), c.dir);

        check("the run is not refused", problem == null);
        List<String> lines = Files.readAllLines(new File(c.dir, "PFCcmd.txt").toPath(),
                StandardCharsets.UTF_8);
        List<String> block = lines.subList(0, Math.max(0, lines.indexOf("")));
        check("the data block names lf.dat alone, got " + block,
                block.equals(List.of(c.lf.getAbsolutePath())));
        for (String path : block) {
            check("the data block names a file that exists: " + path,
                    new File(path).isFile());
        }
        check("row ten is empty", c.rowTen().getText().isEmpty());
        check("the previous in_volt_trfo.dat is deleted", !c.solution.exists());
        int vt = lines.indexOf("VT");
        check("the VT export to in_volt_trfo.dat is still written",
                vt >= 0 && vt + 1 < lines.size() && lines.get(vt + 1).equals("in_volt_trfo.dat"));
    }

    /**
     * A refused run changes nothing the user set up: row ten still names the
     * power-flow solution, which the next dynamic run reads, and the file is
     * still on disk.
     */
    private static void checkARefusedRunKeepsRowTen() throws IOException {
        Case c = new Case();
        JTextField diagram = new JTextField(new File(c.dir, "missing.svg").getAbsolutePath());

        String problem = StepssUI.preparePowerFlowRun(c.rows, diagram,
                List.of(c.other), c.dir);

        check("a missing diagram template refuses the run", problem != null);
        check("row ten still names the solution",
                c.rowTen().getText().equals(c.solution.getAbsolutePath()));
        check("the solution is still on disk", c.solution.isFile());
    }

    /** Every run file, and every one of rows one to nine, refuses the run. */
    private static void checkALoadedRunFileRefusesTheRun() throws IOException {
        for (String name : RUN_FILES) {
            checkALoadedRunFileRefusesTheRun(name, 1);
        }
        for (int row = 0; row < 9; row++) {
            checkALoadedRunFileRefusesTheRun("in_volt_trfo.dat", row);
        }
    }

    private static void checkALoadedRunFileRefusesTheRun(String name, int row)
            throws IOException {
        Case c = new Case();
        File loaded = touch(new File(c.dir, name));
        c.rows.get(row).setText(loaded.getAbsolutePath());
        checkRefused(name + " in row " + (row + 1), c, new JTextField(), name);
    }

    /** A relative path, a path through "..", and a link all name the file. */
    private static void checkAnotherSpellingOfARunFileRefusesTheRun() throws IOException {
        Case c = new Case();
        c.rows.get(1).setText("in_volt_trfo.dat");
        checkRefused("a relative path", c, new JTextField(), "in_volt_trfo.dat");

        c = new Case();
        c.rows.get(1).setText(new File(c.dir, "../" + c.dir.getName()
                + "/in_volt_trfo.dat").getPath());
        checkRefused("a path through ..", c, new JTextField(), "in_volt_trfo.dat");

        c = new Case();
        File link = new File(c.dir, "link.dat");
        try {
            Files.createSymbolicLink(link.toPath(), c.solution.toPath());
        } catch (IOException | UnsupportedOperationException ex) {
            System.out.println("  skip  a symbolic link: " + ex);
            return;
        }
        link.deleteOnExit();
        c.rows.get(1).setText(link.getAbsolutePath());
        checkRefused("a symbolic link", c, new JTextField(), "in_volt_trfo.dat");
    }

    private static void checkADiagramNamingARunFileRefusesTheRun() throws IOException {
        for (String name : RUN_FILES) {
            Case c = new Case();
            File template = touch(new File(c.dir, name));
            checkRefused(name + " as the diagram", c,
                    new JTextField(template.getAbsolutePath()), name);
        }
    }

    private static void checkAFileOnlyADynamicRunReadsRefusesTheRun() throws IOException {
        Case c = new Case();
        c.other.setText(touch(new File(c.dir, "in_net.res")).getAbsolutePath());
        checkRefused("in_net.res as the disturbance", c, new JTextField(), "in_net.res");
    }

    private static void checkTheSameNameInAnotherFolderIsAccepted() throws IOException {
        Case c = new Case();
        Case other = new Case();
        c.rows.get(1).setText(other.solution.getAbsolutePath());

        String problem = StepssUI.preparePowerFlowRun(c.rows, new JTextField(),
                List.of(c.other), c.dir);

        check("in_volt_trfo.dat of another folder does not refuse the run", problem == null);
        check("in_volt_trfo.dat of another folder is still on disk", other.solution.isFile());
    }

    private static void checkStaleResultsAreCleared() throws IOException {
        Case c = new Case();
        for (String name : RUN_FILES) {
            touch(new File(c.dir, name));
        }

        String problem = StepssUI.preparePowerFlowRun(c.rows, new JTextField(),
                List.of(c.other), c.dir);

        check("results that are not loaded do not refuse the run", problem == null);
        for (String name : RUN_FILES) {
            if (!name.equals("PFCcmd.txt")) {
                check("the previous " + name + " is deleted", !new File(c.dir, name).exists());
            }
        }
    }

    /** The case folder is the working directory, as after Open Examples. */
    private static void checkTheSuggestedSolutionIsNoRunFile() throws IOException {
        Case c = new Case();
        File suggested = StepssUI.suggestedSolutionFile(c.dir);

        check("the suggested name is no run file, got " + suggested.getName(),
                !RUN_FILES.contains(suggested.getName()));
        check("the suggested folder is the one given", c.dir.equals(suggested.getParentFile()));
        check("the suggested file is accepted",
                StepssUI.solutionTargetProblem(suggested, c.dir) == null);
    }

    private static void checkSavingOverARunFileIsRefused() throws IOException {
        Case c = new Case();
        for (String name : RUN_FILES) {
            String problem = StepssUI.solutionTargetProblem(new File(c.dir, name), c.dir);
            check("saving to " + name + " is refused by name",
                    problem != null && problem.contains(name));
        }
        check("saving to in_volt_trfo.dat through .. is refused",
                StepssUI.solutionTargetProblem(new File(c.dir, "../" + c.dir.getName()
                        + "/in_volt_trfo.dat"), c.dir) != null);
        check("saving to in_volt_trfo.dat in another folder is accepted",
                StepssUI.solutionTargetProblem(new File(new Case().dir, "in_volt_trfo.dat"),
                        c.dir) == null);
    }

    /**
     * Prepares a run of {@code c} and checks that it is refused with a message
     * naming {@code runFile}, and that every file and row is as it was.
     */
    private static void checkRefused(String what, Case c, JTextField diagram, String runFile)
            throws IOException {
        Map<String, String> files = contents(c.dir);
        List<String> rows = texts(c.rows);

        String problem = StepssUI.preparePowerFlowRun(c.rows, diagram,
                List.of(c.other), c.dir);

        check(what + ": the run is refused by name",
                problem != null && problem.contains(runFile));
        check(what + ": no file is written, changed or deleted", files.equals(contents(c.dir)));
        check(what + ": the rows are unchanged", rows.equals(texts(c.rows)));
    }

    private static Map<String, String> contents(File dir) throws IOException {
        Map<String, String> contents = new TreeMap<>();
        for (File f : dir.listFiles()) {
            contents.put(f.getName(),
                    new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        }
        return contents;
    }

    private static List<String> texts(List<JTextField> rows) {
        List<String> texts = new ArrayList<>();
        for (JTextField row : rows) {
            texts.add(row.getText());
        }
        return texts;
    }

    private static File touch(File f) throws IOException {
        Files.write(f.toPath(), "x\n".getBytes(StandardCharsets.UTF_8));
        f.deleteOnExit();
        return f;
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
