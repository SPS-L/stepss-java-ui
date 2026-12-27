package my.stepss.ssa;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import my.stepss.Version;

/**
 * What the engine actually in use can be asked to do, decided from the version
 * it prints in its own banner.
 *
 * <p>Read from the banner rather than from {@code versions.properties},
 * because the pinned version describes the bundled payload and the running
 * engine need not be it: a build adopted from the Codegen tab replaces it for
 * the rest of the session, and the pin says nothing about that build.
 *
 * <p>What it decides is whether the engine's small-signal results can be read
 * at all. From {@link #READABLE_SSA_SINCE} the analysis writes v2 files:
 * participation factors and a mode shape for every mode, with the filtering
 * left to whoever reads them. An older engine writes v1, filtered by a
 * real_limit fixed on the EIG record. v1 is refused rather than read, so this
 * gates the run with a warning instead of letting it finish and fail to open.
 *
 * <p>The record itself needs no check. It is a basename and a time, a form
 * every engine accepts, so what this class gates is the reading and never the
 * writing.
 *
 * <p>A version is text here and everywhere it is shown or stored, and is
 * ordered by {@link Version}, part by part as whole numbers. It is not a
 * decimal: 4.10 follows 4.9, and read as a decimal it would be 4.1, an older
 * release.
 *
 * <p>Deliberately pure: it parses text and compares numbers, and never runs
 * anything. Obtaining the banner needs a process and so lives in the UI, which
 * already launches the engine. That keeps this class loadable by
 * {@code SsaHarness} with only {@code build/classes} on the classpath, which
 * {@code tools/ssa-harness.sh} relies on.
 */
public final class EngineVersion {

    /**
     * First RAMSES whose small-signal results this build can read, i.e. the
     * first that writes v2 files. From here {@code EIG} takes a basename
     * alone, the participation floor is the {@code $PF_THRES} solver setting,
     * and the real part limit is applied when the results are read.
     *
     * <p>Older engines still run every other kind of study. Only their
     * small-signal output is unreadable, because {@code SsaModes} reads v2 and
     * refuses v1 rather than guessing at a column that moved.
     */
    public static final String READABLE_SSA_SINCE = "3.79";

    /** The two parts of an engine version, {@code MAJOR.MINOR}. */
    private static final String NUMBER = "[0-9]+\\.[0-9]+";

    /**
     * Matches the banner's own version line. The label carries a colon, which
     * is what keeps this off the "(Full Version)" suffix on the same line.
     */
    private static final Pattern VERSION_LINE =
            Pattern.compile("Version:\\s*(" + NUMBER + ")");

    /**
     * First RAMSES that analyses a case in whichever reference frame it is
     * given. From here the linearised model carries the centre-of-inertia
     * speed of every island as an algebraic variable with its own equation,
     * under {@code $OMEGA_REF SYN} and {@code $OMEGA_REF COI} alike, so
     * {@code EIG} accepts both and the two give one spectrum, and a
     * {@code JAC} record writes its files under both.
     *
     * <p>Before it {@code EIG} refused {@code COI} and a {@code JAC} record
     * under {@code COI} wrote nothing, which is why a small-signal run on an
     * older engine is still handed {@code $OMEGA_REF SYN}; see
     * {@link SsaSettings}.
     */
    public static final String EITHER_FRAME_SINCE = "3.88";

    private EngineVersion() {
    }

    /**
     * Pulls the version out of banner text.
     *
     * @param banner whatever the engine printed, may be null
     * @return the version exactly as printed, or null if the text carries none
     */
    public static String parseBanner(String banner) {
        if (banner == null) {
            return null;
        }
        Matcher m = VERSION_LINE.matcher(banner);
        return m.find() ? versionOrNull(m.group(1)) : null;
    }

    /**
     * The text unchanged if it is an engine version, null if it is not. A
     * version that passes here always has a {@link Version#key}.
     */
    static String versionOrNull(String text) {
        return text != null && text.matches(NUMBER) && Version.key(text) != null
                ? text : null;
    }

    /**
     * Whether a version writes small-signal results this build can read.
     *
     * <p>An unreadable version is treated as not doing so. That is the safe
     * direction: it warns before a run that a current engine does not need,
     * where the other way round lets an old engine run the analysis and fail
     * only when its results will not open.
     */
    public static boolean writesReadableSsa(String version) {
        return isAtLeast(version, READABLE_SSA_SINCE);
    }

    /**
     * Whether a version runs the analysis under either reference frame.
     *
     * <p>An unreadable version is treated as not doing so, which costs
     * nothing: the run is then given {@code $OMEGA_REF SYN}, and every engine
     * that performs the analysis at all accepts that frame.
     */
    public static boolean analysesEitherFrame(String version) {
        return isAtLeast(version, EITHER_FRAME_SINCE);
    }

    /** False when {@code version} is null or not a version. */
    private static boolean isAtLeast(String version, String since) {
        int[] key = Version.key(version);
        return key != null && Version.compare(key, Version.key(since)) >= 0;
    }
}
