package my.stepss;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.swing.JOptionPane;
import javax.swing.JTextField;

/**
 * Headless checks for what a simulation run does with the files already in
 * the working directory: asking before it replaces one this session did not
 * write, deleting the previous run's trajectory before the engine starts, and
 * offering Extract curves and Save current trajectory only when a trajectory
 * is on disk.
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
        checkAForeignFileIsAskedAboutOnce();
        checkTheSessionsOwnFilesAreNotAskedAbout();
        checkAFileChangedSinceIsAskedAbout();
        checkAFileTheRunNeverReachedIsStillTheUsers();
        checkALoadedFileRefusesWithoutAQuestion();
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

    /** The six files a run that saves everything writes, none of them there yet. */
    private static List<File> everyOutput(File dir) {
        return RunOutputs.written(dir, true, true, true, true, true);
    }

    /** Asks before a run on {@code written}, and returns what {@code runProblem} says. */
    private static String ask(SessionFiles session, File dir, List<File> written,
            int answer, List<String> asked, JTextField... loaded) {
        return StepssUI.runProblem(List.of(loaded), dir, written,
                files -> OverwritePrompt.allows(question -> {
                    asked.add(question);
                    return answer;
                }, files, session.foreign(files)));
    }

    /** Which of {@code files} the only question in {@code asked} names. */
    private static List<String> named(List<String> asked, List<File> files) {
        return asked.size() != 1 ? List.of() : names(files).stream()
                .filter(asked.get(0)::contains).collect(Collectors.toList());
    }

    /** Writes files that are not there yet, the way a run of this session does. */
    private static void writeAsTheSession(SessionFiles session, List<File> files)
            throws IOException {
        Map<File, SessionFiles.Stamp> before = session.state(files);
        for (File file : files) {
            touch(file);
        }
        session.record(before);
    }

    private static void checkAForeignFileIsAskedAboutOnce() throws IOException {
        File dir = emptyDir();
        List<File> written = everyOutput(dir);
        check("a run that replaces nothing asks nothing", ask(new SessionFiles(), dir,
                written, JOptionPane.NO_OPTION, new ArrayList<>()) == null);
        for (File file : written) {
            Files.write(file.toPath(), ("USER " + file.getName()).getBytes(StandardCharsets.UTF_8));
            file.deleteOnExit();
        }
        SessionFiles session = new SessionFiles();

        for (int answer : new int[]{JOptionPane.NO_OPTION, JOptionPane.CLOSED_OPTION}) {
            List<String> asked = new ArrayList<>();
            String problem = ask(session, dir, written, answer, asked);
            check("answer " + answer + ": one question names all six files",
                    named(asked, written).equals(names(written)));
            check("answer " + answer + ": the run does not start and reports nothing",
                    StepssUI.KEPT.equals(problem));
            boolean same = true;
            for (File file : written) {
                same &= new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)
                        .equals("USER " + file.getName());
            }
            check("answer " + answer + ": every file is as it was", same);
        }
        check("yes lets the run start", ask(session, dir, written,
                JOptionPane.YES_OPTION, new ArrayList<>()) == null);
    }

    private static void checkTheSessionsOwnFilesAreNotAskedAbout() throws IOException {
        File dir = emptyDir();
        List<File> written = everyOutput(dir);
        SessionFiles session = new SessionFiles();
        writeAsTheSession(session, written);
        touch(new File(dir, "notes.txt"));

        List<String> asked = new ArrayList<>();
        check("the session's own files let the run start",
                ask(session, dir, written, JOptionPane.NO_OPTION, asked) == null);
        check("and nothing is asked", asked.isEmpty());
        check("the files are its own by another spelling of the folder",
                session.owns(new File(dir, "../" + dir.getName() + "/output.trj")));
        check("a file next to them that it did not write is not",
                !session.owns(new File(dir, "notes.txt")));
    }

    private static void checkAFileChangedSinceIsAskedAbout() throws IOException {
        File dir = emptyDir();
        List<File> written = everyOutput(dir);
        SessionFiles session = new SessionFiles();
        writeAsTheSession(session, written);
        File trajectory = new File(dir, RunOutputs.TRAJECTORY);
        FileTime time = Files.getLastModifiedTime(trajectory.toPath());

        Files.write(trajectory.toPath(), "another program's\n".getBytes(StandardCharsets.UTF_8));
        Files.setLastModifiedTime(trajectory.toPath(), time);
        List<String> asked = new ArrayList<>();
        ask(session, dir, written, JOptionPane.NO_OPTION, asked);
        check("a file of another size is asked about, alone",
                named(asked, written).equals(List.of("output.trj")));

        File script = new File(dir, RunOutputs.RUNTIME_SCRIPT);
        time = Files.getLastModifiedTime(script.toPath());
        touch(script);
        Files.setLastModifiedTime(script.toPath(), FileTime.fromMillis(time.toMillis() + 5000));
        check("a file rewritten in place at the same size is not the session's any more",
                !session.owns(script));
        check("the script is deleted", script.delete());

        File trace = new File(dir, RunOutputs.CONT_TRACE);
        time = Files.getLastModifiedTime(trace.toPath());
        check("the trajectory and the trace are deleted", trajectory.delete() && trace.delete());
        touch(trace);
        Files.setLastModifiedTime(trace.toPath(), FileTime.fromMillis(time.toMillis() + 5000));
        asked.clear();
        ask(session, dir, written, JOptionPane.NO_OPTION, asked);
        check("a file recreated at another time is asked about, alone",
                named(asked, written).equals(List.of("cont.trace")));
    }

    /** The user agreed to lose the file, but the engine stopped before it opened it. */
    private static void checkAFileTheRunNeverReachedIsStillTheUsers() throws IOException {
        File dir = emptyDir();
        List<File> written = everyOutput(dir);
        touch(new File(dir, RunOutputs.CONT_TRACE));
        SessionFiles session = new SessionFiles();
        Map<File, SessionFiles.Stamp> before = session.state(written);
        touch(new File(dir, RunOutputs.TRAJECTORY));
        session.record(before);

        List<String> asked = new ArrayList<>();
        ask(session, dir, written, JOptionPane.NO_OPTION, asked);
        check("a file the run never reached is asked about again, alone",
                named(asked, written).equals(List.of("cont.trace")));
    }

    private static void checkALoadedFileRefusesWithoutAQuestion() throws IOException {
        File dir = emptyDir();
        File trajectory = new File(dir, RunOutputs.TRAJECTORY);
        touch(trajectory);
        touch(new File(dir, RunOutputs.CONT_TRACE));

        List<String> asked = new ArrayList<>();
        String problem = ask(new SessionFiles(), dir, everyOutput(dir),
                JOptionPane.YES_OPTION, asked, new JTextField(trajectory.getAbsolutePath()));
        check("a loaded file refuses the run and is named",
                problem != null && problem.contains("output.trj"));
        check("without a question about the others", asked.isEmpty());
    }

    private static void checkClearDeletesOnlyTheRunsOwnTraces() throws IOException {
        File dir = emptyDir();
        File init = new File(dir, "init.trace");
        File cont = new File(dir, "cont.trace");
        File disc = new File(dir, "disc.trace");
        File elsewhere = new File(emptyDir(), "init.trace");
        SessionFiles session = new SessionFiles();
        writeAsTheSession(session, List.of(init, cont, elsewhere));
        touch(disc);

        StepssUI.deleteTraces(session, List.of(new JTextField(init.getAbsolutePath())), dir);
        check("a trace the run wrote is deleted", !cont.exists());
        check("a trace loaded since is kept", init.isFile());
        check("a trace no run wrote is kept", disc.isFile());
        check("a trace in a working directory left since is kept", elsewhere.isFile());

        Files.write(init.toPath(), "another program's\n".getBytes(StandardCharsets.UTF_8));
        StepssUI.deleteTraces(session, List.of(), dir);
        check("a trace something else changed since is kept", init.isFile());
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
