package my.stepss;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.stream.Collectors;
import javax.swing.JTextField;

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
        checkOnlyWhatTheRunWritesIsListed();
        checkALoadedFileTheRunWritesRefusesIt();
        checkClearDeletesOnlyTheRunsOwnTraces();
        checkAnExtractionNeverReusesAName();
        checkTheEngineCanReadWhereItsInputIs();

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

    /** A name the run does not write must not refuse it. */
    private static void checkOnlyWhatTheRunWritesIsListed() {
        File dir = new File("work");
        check("a run that saves nothing writes nothing",
                RunOutputs.written(dir, false, false, false, false, false).isEmpty());
        check("the trajectory", names(RunOutputs.written(dir, true, false, false, false, false))
                .equals(List.of("output.trj")));
        check("the traces", names(RunOutputs.written(dir, false, true, true, true, false))
                .equals(List.of("init.trace", "cont.trace", "disc.trace")));
        check("the run-time curves", names(RunOutputs.written(dir, false, false, false, false, true))
                .equals(List.of("temp_display.cur", "temp_display.plt")));
    }

    private static void checkALoadedFileTheRunWritesRefusesIt() throws IOException {
        File dir = previousRun();
        List<File> written = RunOutputs.written(dir, true, true, true, true, true);
        for (File file : written) {
            touch(file);
            JTextField absolute = new JTextField(file.getAbsolutePath());
            String problem = StepssUI.loadedFileProblem(List.of(absolute), dir, written);
            check(file.getName() + " loaded refuses the run and is named",
                    problem != null && problem.contains(file.getName()));
            check(file.getName() + " loaded by bare name refuses the run",
                    StepssUI.loadedFileProblem(List.of(new JTextField(file.getName())),
                            dir, written) != null);
        }
        check("other loaded files and empty fields let the run start",
                StepssUI.loadedFileProblem(List.of(new JTextField(),
                        new JTextField(new File(dir, "cmd.txt").getAbsolutePath())),
                        dir, written) == null);
    }

    private static void checkClearDeletesOnlyTheRunsOwnTraces() throws IOException {
        File dir = previousRun();
        File cont = new File(dir, "cont.trace");
        File init = new File(dir, "init.trace");
        File disc = new File(dir, "disc.trace");
        touch(disc);

        StepssUI.deleteTraces(List.of(cont, init),
                List.of(new JTextField(init.getAbsolutePath())), dir);
        check("a trace the run wrote is deleted", !cont.exists());
        check("a trace loaded since is kept", init.isFile());
        check("a trace no run wrote is kept", disc.isFile());

        StepssUI.deleteTraces(List.of(init), List.of(), new File(dir, "another"));
        check("a trace in a working directory left since is kept", init.isFile());
    }

    /**
     * DYNGRAPH opens both files of an extraction for writing, so one of them
     * being there is enough to pass a name over.
     */
    private static void checkAnExtractionNeverReusesAName() throws IOException {
        File dir = emptyDir();
        check("the first extraction is tempGnupOut",
                StepssUI.extractionBase(dir, 1).equals(new File(dir, "tempGnupOut")));
        check("the second is tempGnupOut-2",
                StepssUI.extractionBase(dir, 2).equals(new File(dir, "tempGnupOut-2")));
        check("an empty folder gives the first name", StepssUI.freeExtraction(dir, 1) == 1);
        check("a name an open window uses is not taken again once its files are gone",
                StepssUI.freeExtraction(dir, 3) == 3);

        touch(new File(dir, "tempGnupOut.cur"));
        check("a .cur alone passes its name over", StepssUI.freeExtraction(dir, 1) == 2);
        touch(new File(dir, "tempGnupOut-2.plt"));
        check("and so does the next name's .plt", StepssUI.freeExtraction(dir, 1) == 3);

        File other = emptyDir();
        touch(new File(other, "tempGnupOut.plt"));
        check("a .plt alone passes its name over", StepssUI.freeExtraction(other, 1) == 2);
    }

    /**
     * The engine cannot open every path outside ASCII on Windows, and the
     * temporary directory there carries the user's name.
     */
    private static void checkTheEngineCanReadWhereItsInputIs() {
        File work = new File("/cases/nordic");
        File plain = new File("/tmp/stepssTools1");
        check("the GUI's directory is used when its path is ASCII",
                StepssUI.engineInput(plain, work, "cmd.txt").equals(new File(plain, "cmd.txt")));
        File greek = new File("/Users/\u03a0\u03ad\u03c4\u03c1\u03bf\u03c2/stepssTools1");
        File used = StepssUI.engineInput(greek, work, "cmd.txt");
        check("the working directory is used when it is not", work.equals(used.getParentFile()));
        check("under a name that is not the user's cmd.txt", !used.getName().equals("cmd.txt"));
    }

    private static File emptyDir() throws IOException {
        File dir = Files.createTempDirectory("runout").toFile();
        dir.deleteOnExit();
        return dir;
    }

    private static List<String> names(List<File> files) {
        return files.stream().map(File::getName).collect(Collectors.toList());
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
