package my.stepss;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The trajectory a simulation run leaves in the working directory, and when
 * it belongs to the last run.
 *
 * <p>RAMSES opens output.trj for writing only once data loading and
 * initialisation have succeeded, so a run it stops before then writes
 * nothing and an earlier run's file would still be there. Run simulation
 * deletes that file before the launch, having asked first when this session
 * did not write it (see {@link SessionFiles}), and Extract curves and Save current
 * trajectory are offered on the file being there afterwards, so the two
 * buttons only ever act on what the last run wrote. A run the engine stops
 * on purpose after initialisation leaves a partial trajectory, which is the
 * last run's and stays usable.
 *
 * <p>Swing-free so that {@link RunOutputsCheck} can exercise it headless.
 */
public final class RunOutputs {

    /** The trajectory file name the command file gives the engine. */
    static final String TRAJECTORY = "output.trj";

    // The trace file names the command file gives the engine.
    static final String INIT_TRACE = "init.trace";
    static final String CONT_TRACE = "cont.trace";
    static final String DISC_TRACE = "disc.trace";

    // The run-time observables and the gnuplot script for them. The names are
    // fixed in the engine.
    static final String RUNTIME_CURVES = "temp_display.cur";
    static final String RUNTIME_SCRIPT = "temp_display.plt";

    private RunOutputs() {
    }

    /**
     * Deletes the previous run's trajectory when this run writes one.
     *
     * <p>A run that writes no trajectory (a small-signal analysis, or Save
     * output trajectories unticked) leaves the last one alone: nothing would
     * replace it, and the working directory may be one the user chose.
     *
     * @return false when the previous trajectory is there and could not be
     *         deleted, so the run must not start
     */
    static boolean clearPreviousRun(File dir, boolean writesTrajectory) {
        if (!writesTrajectory) {
            return true;
        }
        try {
            Files.deleteIfExists(new File(dir, TRAJECTORY).toPath());
            return true;
        } catch (IOException | RuntimeException ex) {
            return false;
        }
    }

    /**
     * The files the engine writes into the working directory during a
     * time-domain run, given what the run is asked to save.
     */
    static List<File> written(File dir, boolean trajectory, boolean initTrace,
            boolean contTrace, boolean discTrace, boolean runtimeCurves) {
        List<File> files = new ArrayList<>();
        if (trajectory) {
            files.add(new File(dir, TRAJECTORY));
        }
        if (initTrace) {
            files.add(new File(dir, INIT_TRACE));
        }
        if (contTrace) {
            files.add(new File(dir, CONT_TRACE));
        }
        if (discTrace) {
            files.add(new File(dir, DISC_TRACE));
        }
        if (runtimeCurves) {
            files.add(new File(dir, RUNTIME_CURVES));
            files.add(new File(dir, RUNTIME_SCRIPT));
        }
        return files;
    }

    /** Whether the working directory holds a trajectory to extract or save. */
    static boolean hasTrajectory(File dir) {
        return new File(dir, TRAJECTORY).isFile();
    }
}
