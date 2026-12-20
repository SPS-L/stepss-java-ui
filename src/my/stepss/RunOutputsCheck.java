package my.stepss;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Headless checks for what a simulation run does with the previous run's
 * trajectory: deleting it before the engine starts, and offering Extract
 * curves and Save current trajectory only when a trajectory is on disk.
 *
 * <p>Run from {@code tools/run-outputs-harness.sh}; this repository has no
 * unit-test framework.
 * See {@link RunOutputs} for why the previous trajectory must go.
 */
public final class RunOutputsCheck {

    private static int failures = 0;

    private RunOutputsCheck() {
    }

    public static void main(String[] args) throws Exception {
        checkARunThatWritesNothingLeavesNoTrajectory();
        checkARunWithoutATrajectoryKeepsTheLastOne();
        checkAnUndeletableTrajectoryIsReported();

        System.out.println(failures == 0 ? "ALL RUN OUTPUTS CHECKS PASSED"
                : failures + " RUN OUTPUTS CHECK(S) FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    /**
     * A working directory as a finished run leaves it: the trajectory, the
     * command file, the engine's traces and a power-flow solution.
     */
    private static File previousRun() throws IOException {
        File dir = Files.createTempDirectory("runout").toFile();
        dir.deleteOnExit();
        for (String name : new String[]{RunOutputs.TRAJECTORY, "cmd.txt",
                "init.trace", "cont.trace", "in_volt_trfo.dat"}) {
            touch(new File(dir, name));
        }
        return dir;
    }

    /**
     * A good run, then a run the engine stops during initialisation: the
     * second writes no trajectory, so none must be offered.
     */
    private static void checkARunThatWritesNothingLeavesNoTrajectory()
            throws IOException {
        File dir = previousRun();
        check("the previous run left a trajectory", RunOutputs.hasTrajectory(dir));

        check("the run may start", RunOutputs.clearPreviousRun(dir, true));
        check("the previous trajectory is deleted",
                !new File(dir, RunOutputs.TRAJECTORY).exists());
        check("with nothing written, no trajectory is offered",
                !RunOutputs.hasTrajectory(dir));
        for (String name : new String[]{"cmd.txt", "init.trace", "cont.trace",
                "in_volt_trfo.dat"}) {
            check(name + " is left alone", new File(dir, name).isFile());
        }

        touch(new File(dir, RunOutputs.TRAJECTORY));
        check("a trajectory written by the run is offered",
                RunOutputs.hasTrajectory(dir));
    }

    /**
     * A small-signal run, or a time-domain run with Save output trajectories
     * unticked, writes no trajectory and so has none to replace: the last
     * one stays.
     */
    private static void checkARunWithoutATrajectoryKeepsTheLastOne()
            throws IOException {
        File dir = previousRun();

        check("the run may start", RunOutputs.clearPreviousRun(dir, false));
        check("the last trajectory is kept",
                new File(dir, RunOutputs.TRAJECTORY).isFile());
        check("the last trajectory is still offered", RunOutputs.hasTrajectory(dir));
    }

    /**
     * An output.trj that cannot be deleted refuses the run rather than
     * letting it start over it; a directory is not a trajectory.
     */
    private static void checkAnUndeletableTrajectoryIsReported() throws IOException {
        File dir = Files.createTempDirectory("runout").toFile();
        dir.deleteOnExit();
        File blocker = new File(dir, RunOutputs.TRAJECTORY);
        check("the blocking directory is created", blocker.mkdir());
        blocker.deleteOnExit();
        touch(new File(blocker, "inside"));

        check("the undeletable trajectory refuses the run",
                !RunOutputs.clearPreviousRun(dir, true));
        check("a directory named output.trj is not offered as a trajectory",
                !RunOutputs.hasTrajectory(dir));
    }

    private static void touch(File f) throws IOException {
        Files.write(f.toPath(), "x\n".getBytes(StandardCharsets.UTF_8));
        f.deleteOnExit();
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
