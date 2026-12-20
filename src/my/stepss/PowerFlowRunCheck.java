package my.stepss;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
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
 * files a run deletes.
 */
public final class PowerFlowRunCheck {

    private static int failures = 0;

    private PowerFlowRunCheck() {
    }

    public static void main(String[] args) throws Exception {
        checkTheRerunAfterAddingResultsNamesOnlyExistingFiles();
        checkARefusedRunKeepsRowTen();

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

        String problem = StepssUI.preparePowerFlowRun(c.rows, new JTextField(), c.dir);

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

        String problem = StepssUI.preparePowerFlowRun(c.rows, diagram, c.dir);

        check("a missing diagram template refuses the run", problem != null);
        check("row ten still names the solution",
                c.rowTen().getText().equals(c.solution.getAbsolutePath()));
        check("the solution is still on disk", c.solution.isFile());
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
