package my.stepss.compile;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

import my.stepss.platform.Platform;
import my.stepss.platform.PlatformLauncher;
import my.stepss.platform.Toolchain;

/**
 * Locates the tools a custom-model build needs and picks a gfortran whose
 * module ABI matches the bundled kit.
 *
 * <p>A GFORTRAN {@code .mod} file can only be read by the compiler generation
 * that wrote it, and the three kits are deliberately not on a common ABI:
 * modules_l is gfortran 13.3 / ABI 15 because it is built on ubuntu-24.04,
 * while modules_m and modules_wg are gfortran 16.1 / ABI 16 because the macOS
 * and Windows runners track newer toolchains. Each platform's default compiler
 * matches its own kit today, so the versioned-compiler scan below is a fallback
 * for hosts where it does not.
 *
 * <p>The definitive check is upstream's {@code make check-deps}, which the
 * caller runs and whose message it surfaces verbatim. This class exists to pick
 * a good {@code FC=} before that runs, so the common "distro ships
 * gfortran-13 but not gfortran" case resolves without user action.
 */
public final class FortranToolchain {

    /** Versioned compilers to try, newest first, when plain gfortran does not fit. */
    private static final int[] CANDIDATE_VERSIONS = {16, 15, 14, 13, 12, 11, 10, 9};

    public static final class Probe {
        public final File make;
        /** The value to pass as {@code FC=}, or null to leave the Makefile default. */
        public final String fc;
        /** Human-readable reason this toolchain is unusable, or null when it is usable. */
        public final String problem;

        Probe(File make, String fc, String problem) {
            this.make = make;
            this.fc = fc;
            this.problem = problem;
        }
    }

    private FortranToolchain() {
    }

    public static Probe probe(File kitDir, Platform p) {
        File make = findMake(p);
        if (make == null) {
            return new Probe(null, null, missingToolMessage("make", p));
        }
        String fc = pickCompiler(kitDir, p);
        if (fc == null) {
            return new Probe(make, null, missingToolMessage("gfortran", p));
        }
        return new Probe(make, fc, null);
    }

    static File findMake(Platform p) {
        File make = PlatformLauncher.findOnPath(p.isWindows() ? "make.exe" : "make");
        if (make != null) {
            return make;
        }
        if (p.isWindows()) {
            List<File> roots = msysRoots();
            for (int i = 0; i < roots.size(); i++) {
                File candidate = new File(roots.get(i), "usr\\bin\\make.exe");
                if (candidate.isFile()) {
                    return candidate;
                }
            }
        }
        return null;
    }

    /** One gfortran found on PATH, carrying enough to let {@link #choose} pick among them. */
    static final class Candidate {
        final String label;
        final boolean plain;
        final int abi;

        Candidate(String label, boolean plain, int abi) {
            this.label = label;
            this.plain = plain;
            this.abi = abi;
        }
    }

    /**
     * Returns the compiler to use, preferring plain {@code gfortran} when its
     * module ABI matches the kit, then scanning versioned binaries. Scanning
     * (PATH lookups and spawning each candidate to read its ABI) lives here;
     * the leniency contract itself is {@link #choose}, kept pure and separate
     * so it is testable without depending on which compilers happen to be
     * installed on the machine running the checks.
     *
     * <p>The lookup searches {@link #extraPathEntries} before PATH, for the
     * same reason {@link #findMake} falls back to MSYS2: on Windows the MSYS2
     * installer does not add {@code C:/msys64/ucrt64/bin} to the system PATH,
     * so a user who installed exactly what the missing-tool dialog and the
     * README tell them to install still has no gfortran on the JVM's PATH.
     * Probing PATH alone told those users to install what they had just
     * installed, and {@code make} never ran. These are the same directories
     * {@code ModelCompiler.buildEnvironment} prepends to the build's own PATH,
     * so the compiler picked here is the compiler the build will resolve.
     */
    static String pickCompiler(File kitDir, Platform p) {
        int kitAbi = kitAbi(kitDir, p);
        List<Candidate> found = new ArrayList<Candidate>();
        List<String> extra = extraPathEntries(p);

        String plain = p.isWindows() ? "gfortran.exe" : "gfortran";
        File plainFile = PlatformLauncher.findOnPath(plain, extra);
        if (plainFile != null) {
            found.add(new Candidate("gfortran", true, compilerAbi(plainFile.getAbsolutePath())));
        }
        for (int i = 0; i < CANDIDATE_VERSIONS.length; i++) {
            String name = "gfortran-" + CANDIDATE_VERSIONS[i] + (p.isWindows() ? ".exe" : "");
            File candidate = PlatformLauncher.findOnPath(name, extra);
            if (candidate != null) {
                found.add(new Candidate("gfortran-" + CANDIDATE_VERSIONS[i], false,
                        compilerAbi(candidate.getAbsolutePath())));
            }
        }
        return choose(kitAbi, found);
    }

    /**
     * Pure selection: returns null only when {@code found} is empty - every
     * other case must return some compiler that actually exists on PATH,
     * matching check_kit.sh's lenient behaviour, since the definitive gate is
     * upstream's {@code make check-deps}.
     *
     * <p>When the kit ABI cannot be read there is nothing to discriminate on,
     * so the first candidate wins (plain first, since {@code found} is built
     * plain-then-versioned-newest-first). When the kit ABI is known, plain is
     * still preferred whenever its own ABI is unreadable or matches;
     * otherwise the versioned candidates are scanned for an exact match; and
     * if nothing matches at all, this still returns the first candidate
     * found rather than null; a wrong {@code FC=} only wastes one
     * {@code check-deps} round-trip, whose message is authoritative and
     * surfaces the real remedy, whereas returning null here would misreport
     * a working compiler as absent.
     */
    static String choose(int kitAbi, List<Candidate> found) {
        if (found.isEmpty()) {
            return null;
        }
        if (kitAbi < 0) {
            return found.get(0).label;
        }
        for (int i = 0; i < found.size(); i++) {
            Candidate c = found.get(i);
            if (c.plain && (c.abi < 0 || c.abi == kitAbi)) {
                return c.label;
            }
        }
        for (int i = 0; i < found.size(); i++) {
            Candidate c = found.get(i);
            if (!c.plain && c.abi == kitAbi) {
                return c.label;
            }
        }
        return found.get(0).label;
    }

    /** The ABI of the kit, read from one of its own .mod files. */
    static int kitAbi(File kitDir, Platform p) {
        File mods = new File(kitDir, Toolchain.moduleKitDir(p));
        File[] found = mods.listFiles(new java.io.FilenameFilter() {
            public boolean accept(File dir, String name) {
                return name.endsWith(".mod");
            }
        });
        if (found == null || found.length == 0) {
            return -1;
        }
        java.util.Arrays.sort(found);
        return moduleAbi(found[0]);
    }

    /**
     * Reads the GFORTRAN module ABI integer out of a .mod file. They are
     * gzipped text whose banner carries {@code module version '15'}.
     */
    public static int moduleAbi(File modFile) {
        InputStream in = null;
        try {
            in = new GZIPInputStream(new java.io.FileInputStream(modFile));
            byte[] buf = new byte[256];
            int n = in.read(buf);
            if (n <= 0) {
                return -1;
            }
            return parseAbi(new String(buf, 0, n, "UTF-8"));
        } catch (IOException ex) {
            return -1;
        } finally {
            closeQuietly(in);
        }
    }

    /**
     * Compiles a probe module and reads the ABI the compiler emits. The
     * compiler's stdout/stderr are redirected to a file rather than piped, so
     * nothing can fill a pipe buffer and block the compiler process while
     * this thread is not reading it - that would leave {@code waitFor}'s
     * 30-second bound unreachable on a hung or misbehaving compiler, which is
     * exactly the unbounded wait this method exists to prevent (it runs on
     * the Swing event thread).
     */
    public static int compilerAbi(String fc) {
        File tmp = null;
        Process proc = null;
        try {
            tmp = File.createTempFile("stepss-abi", "");
            if (!tmp.delete() || !tmp.mkdir()) {
                return -1;
            }
            File src = new File(tmp, "probe.f90");
            writeText(src, "module probe_mod\nend module probe_mod\n");
            proc = new ProcessBuilder(fc, "-c", src.getAbsolutePath(),
                    "-o", new File(tmp, "probe.o").getAbsolutePath(),
                    "-J" + tmp.getAbsolutePath())
                    .redirectErrorStream(true)
                    .redirectOutput(new File(tmp, "probe.log"))
                    .start();
            if (!proc.waitFor(30, TimeUnit.SECONDS)) {
                proc.destroyForcibly();
                return -1;
            }
            File mod = new File(tmp, "probe_mod.mod");
            return mod.isFile() ? moduleAbi(mod) : -1;
        } catch (IOException ex) {
            return -1;
        } catch (InterruptedException ex) {
            if (proc != null) {
                proc.destroyForcibly();
            }
            Thread.currentThread().interrupt();
            return -1;
        } finally {
            deleteRecursively(tmp);
        }
    }

    static int parseAbi(String banner) {
        String key = "module version '";
        int at = banner.indexOf(key);
        if (at < 0) {
            return -1;
        }
        int start = at + key.length();
        int end = banner.indexOf('\'', start);
        if (end < 0) {
            return -1;
        }
        try {
            return Integer.parseInt(banner.substring(start, end).trim());
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    /** First MSYS2 install root that exists on Windows, or null. */
    public static File msysRoot() {
        List<File> roots = msysRoots();
        return roots.isEmpty() ? null : roots.get(0);
    }

    /**
     * Every MSYS2 install root that exists, in preference order. Plural because
     * a machine can genuinely have two: {@code scoop install msys2} does not
     * displace an MSYS2 already at {@code C:\msys64}, and only one of them is
     * likely to have had {@code pacman -S mingw-w64-ucrt-x86_64-gcc-fortran}
     * run in it. Returning only the first would mean a Scoop-installed MSYS2 with no
     * gfortran in it hid a complete toolchain sitting beside it, so
     * {@link #msysToolBin} searches all of them for the compiler.
     */
    static List<File> msysRoots() {
        List<File> out = new ArrayList<File>();
        List<String> candidates = msysCandidates(System.getenv("MSYS2_ROOT"),
                System.getenv("SCOOP"), System.getenv("USERPROFILE"));
        for (int i = 0; i < candidates.size(); i++) {
            File f = new File(candidates.get(i));
            if (f.isDirectory() && !out.contains(f)) {
                out.add(f);
            }
        }
        return out;
    }

    /**
     * Where MSYS2 might be, most specific first, without touching the disk so
     * that the order itself is checkable off Windows. The environment values
     * are passed in rather than read here for the same reason.
     *
     * <p>{@code MSYS2_ROOT} leads because it is the one a user sets by hand to
     * say "this one". The two Scoop locations come next: Scoop installs into
     * the user's own profile and needs no administrator rights, which is how a
     * student on a locked-down laptop gets a toolchain at all, and it lands at
     * {@code ~\scoop\apps\msys2\current}, which no other candidate covers.
     * {@code SCOOP} is set when the user has moved the root; the
     * {@code USERPROFILE} form is the default install and covers the common
     * case, where {@code SCOOP} is not set at all. {@code C:\msys64} is last
     * because it is the fallback guess rather than anything the machine told
     * us, but it is still the msys2.org installer's default and so the one
     * most installations use.
     */
    static List<String> msysCandidates(String msys2Root, String scoop, String userProfile) {
        List<String> out = new ArrayList<String>();
        addIfSet(out, msys2Root, "");
        addIfSet(out, scoop, "\\apps\\msys2\\current");
        addIfSet(out, userProfile, "\\scoop\\apps\\msys2\\current");
        out.add("C:\\msys64");
        return out;
    }

    private static void addIfSet(List<String> out, String base, String suffix) {
        if (base != null && base.trim().length() > 0) {
            String path = base.trim() + suffix;
            if (!out.contains(path)) {
                out.add(path);
            }
        }
    }

    /** Where Homebrew links its executables on Apple silicon. */
    static final String HOMEBREW_BIN = "/opt/homebrew/bin";

    /**
     * Directories prepended to PATH for the build, so the toolchain is found
     * when it sits outside the PATH this process was started with.
     *
     * <p>On Windows these are MSYS2's tool directories, as chosen by
     * {@link #msysPathEntries}. On macOS it is
     * Homebrew's: an application started from Finder or the Dock gets
     * {@code /usr/bin:/bin:/usr/sbin:/sbin} and not the PATH of the user's
     * shell, so gfortran, and the {@code brew} that the kit's Makefile asks
     * for the OpenBLAS prefix, are both invisible without it.
     */
    public static List<String> extraPathEntries(Platform p) {
        List<String> out = new ArrayList<String>();
        if (p.isWindows()) {
            out.addAll(msysPathEntries(msysRoots()));
        } else if (p == Platform.MACOS_ARM64) {
            out.add(HOMEBREW_BIN);
        }
        return out;
    }

    /**
     * The MSYS2 environments that can hold the compiler, in preference order.
     * UCRT64 is the one the kit is built in and the one MSYS2 maintains. An
     * installation that has its gfortran in MINGW64 builds the same kit.
     */
    private static final String[] MSYS_ENVIRONMENTS = {"ucrt64", "mingw64"};

    /**
     * The directory holding gfortran in the given MSYS2 installations, or null
     * if none has it. Every installation is searched for one environment
     * before the next environment is tried.
     */
    static File msysToolBin(List<File> roots) {
        for (String environment : MSYS_ENVIRONMENTS) {
            for (File root : roots) {
                File bin = new File(new File(root, environment), "bin");
                if (new File(bin, "gfortran.exe").isFile()) {
                    return bin;
                }
            }
        }
        return null;
    }

    /**
     * What a build needs on PATH from the given MSYS2 installations: the one
     * directory the compiler is in, then {@code usr\bin} of each for make and
     * bash, the compiler's own installation first. Never the tool directories
     * of two environments, whose runtime and OpenBLAS DLLs share names.
     */
    static List<String> msysPathEntries(List<File> roots) {
        List<String> out = new ArrayList<String>();
        File bin = msysToolBin(roots);
        if (bin != null) {
            out.add(bin.getAbsolutePath());
            out.add(usrBin(bin.getParentFile().getParentFile()));
        }
        for (File root : roots) {
            if (!out.contains(usrBin(root))) {
                out.add(usrBin(root));
            }
        }
        return out;
    }

    private static String usrBin(File root) {
        return new File(new File(root, "usr"), "bin").getAbsolutePath();
    }

    /**
     * The {@code MSYSTEM} value a build has to run under, or null where there
     * is no such variable. An MSYS2 shell sets it, and {@code uname} derives
     * the platform name from it, so a build started from this process has to
     * set it itself: without it the kit's Makefile takes the environment for
     * the plain MSYS shell and refuses to run.
     */
    static String msystem(Platform p) {
        return p.isWindows() ? msystem(msysToolBin(msysRoots())) : null;
    }

    static String msystem(File toolBin) {
        return toolBin == null ? "UCRT64"
                : toolBin.getParentFile().getName().toUpperCase(java.util.Locale.ROOT);
    }

    static String missingToolMessage(String tool, Platform p) {
        switch (p) {
            case WINDOWS_X86_64:
                return tool + " was not found. Compiling custom models on Windows needs "
                        + "MSYS2 with the MinGW-w64 toolchain. Install MSYS2 from "
                        + "https://www.msys2.org/, or with Scoop, which needs no "
                        + "administrator rights:\n"
                        + "    scoop install msys2\n"
                        + "Either way, then run this in an MSYS2 shell:\n"
                        + "    pacman -S mingw-w64-ucrt-x86_64-gcc-fortran "
                        + "mingw-w64-ucrt-x86_64-openblas make\n"
                        + "STEPSS looks for MSYS2 in C:\\msys64, in Scoop's apps directory, "
                        + "or wherever MSYS2_ROOT points.";
            case MACOS_ARM64:
                return tool + " was not found. Compiling custom models on macOS needs "
                        + "Homebrew's GCC and OpenBLAS, plus the Command Line Tools:\n"
                        + "    brew install gcc openblas\n"
                        + "    xcode-select --install";
            case LINUX_X86_64:
            default:
                return tool + " was not found. Compiling custom models needs gfortran, "
                        + "make and OpenBLAS:\n"
                        + "    Debian/Ubuntu: sudo apt install gfortran make libopenblas-dev\n"
                        + "    Fedora/RHEL:   sudo dnf install gcc-gfortran make openblas-devel\n"
                        + "    Arch:          sudo pacman -S gcc-fortran make openblas";
        }
    }

    private static void writeText(File f, String text) throws IOException {
        java.io.OutputStream out = new java.io.FileOutputStream(f);
        try {
            out.write(text.getBytes("UTF-8"));
        } finally {
            out.close();
        }
    }

    private static void closeQuietly(InputStream in) {
        try {
            if (in != null) {
                in.close();
            }
        } catch (IOException ignore) {
        }
    }

    private static void deleteRecursively(File f) {
        if (f == null || !f.exists()) {
            return;
        }
        File[] kids = f.listFiles();
        if (kids != null) {
            for (int i = 0; i < kids.length; i++) {
                deleteRecursively(kids[i]);
            }
        }
        f.delete();
    }
}
