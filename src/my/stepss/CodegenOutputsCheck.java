package my.stepss;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Headless checks for what the Codegen tab does with Fortran files: which
 * ones it may delete, which ones a run must write to count as a success, and
 * which ones it offers to save.
 *
 * <p>Run from {@code tools/codegen-outputs-harness.sh}; this repository has
 * no unit-test framework. See {@link CodegenOutputs} for the rules.
 */
public final class CodegenOutputsCheck {

    private static int failures = 0;

    private CodegenOutputsCheck() {
    }

    public static void main(String[] args) throws Exception {
        checkTheWorkingDirectoryIsLeftAlone();
        checkSuccessNeedsEveryExpectedFile();
        checkARunStartsFromAnEmptyFolder();
        checkAnUnclearableFolderIsReported();
        checkNamesFollowTheModelHeader();

        System.out.println(failures == 0 ? "ALL CODEGEN OUTPUTS CHECKS PASSED"
                : failures + " CODEGEN OUTPUTS CHECK(S) FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    /**
     * With no working directory chosen, the working directory is the tool
     * directory itself, which is the closest the two folders ever get.
     */
    private static void checkTheWorkingDirectoryIsLeftAlone() throws IOException {
        File work = tempDir();
        String[] planted = {"my_solver.f90", "KEEP.F90", "CGcmd.txt", "com.tmp"};
        for (String name : planted) {
            touch(new File(work, name));
        }
        // The extracted executable. Its name differs only in case from the
        // obvious folder name, which is one entry on macOS and Windows.
        touch(new File(work, "CODEGEN"));

        File dir = CodegenOutputs.folder(work);
        check("the run may start", CodegenOutputs.empty(dir));
        check("the run's folder exists", dir.isDirectory());
        touch(new File(dir, "exc_A.f90"));

        for (String name : planted) {
            check(name + " in the working directory survives",
                    new File(work, name).isFile());
        }
        check("the CODEGEN executable survives", new File(work, "CODEGEN").isFile());
        check("the generated file is not in the working directory",
                !new File(work, "exc_A.f90").exists());
    }

    private static void checkSuccessNeedsEveryExpectedFile() throws IOException {
        File dir = tempDir();
        List<File> expected = Arrays.asList(new File(dir, "exc_A.f90"),
                new File(dir, "pss_B.f90"));
        touch(expected.get(0));
        check("the file that is not there is named",
                CodegenOutputs.missing(expected).equals(
                        Collections.singletonList("pss_B.f90")));

        touch(expected.get(1));
        check("nothing is missing with every file there",
                CodegenOutputs.missing(expected).isEmpty());

        Files.write(expected.get(0).toPath(), new byte[0]);
        check("an empty file counts as missing",
                CodegenOutputs.missing(expected).equals(
                        Collections.singletonList("exc_A.f90")));
    }

    private static void checkARunStartsFromAnEmptyFolder() throws IOException {
        File dir = CodegenOutputs.folder(tempDir());
        CodegenOutputs.empty(dir);
        File stale = touch(new File(dir, "exc_OLD.f90"));
        touch(new File(dir, "com.tmp"));

        check("the next run may start", CodegenOutputs.empty(dir));
        check("the next run starts from an empty folder", dir.list().length == 0);
        check("an earlier run's file does not stand in for this run's",
                CodegenOutputs.missing(Collections.singletonList(stale)).size() == 1);
    }

    /** A directory with something in it stands in for an undeletable file. */
    private static void checkAnUnclearableFolderIsReported() throws IOException {
        File dir = tempDir();
        File blocker = new File(dir, "exc_A.f90");
        check("the blocking directory is created", blocker.mkdir());
        blocker.deleteOnExit();
        touch(new File(blocker, "inside"));

        check("a folder that cannot be emptied refuses the run",
                !CodegenOutputs.empty(dir));
        check("a directory is not a generated file",
                !CodegenOutputs.missing(Collections.singletonList(blocker)).isEmpty());
    }

    /** The expected names match what CODEGEN writes for the same headers. */
    private static void checkNamesFollowTheModelHeader() throws IOException {
        checkName("the header names the file, not the .txt", "exc\nST1C\n", "exc_ST1C.f90");
        checkName("case is kept", "tor\nGt1a\n", "tor_Gt1a.f90");
        checkName("CRLF line ends are not part of the name", "exc\r\nST1C\r\n", "exc_ST1C.f90");
        checkName("trailing blanks are dropped", "exc   \nST1C   \n", "exc_ST1C.f90");
        checkName("the type is the first four characters", "exc ! exciter\nST1C\n",
                "exc_ST1C.f90");
        checkName("a name is cut at 20 characters", "exc\nABCDEFGHIJKLMNOPQRSTUVWXYZ\n",
                "exc_ABCDEFGHIJKLMNOPQRST.f90");
        checkName("type and name together are cut at 24", "twop\nABCDEFGHIJKLMNOPQRSTUVWXYZ\n",
                "twop_ABCDEFGHIJKLMNOPQRS.f90");
        checkName("a file with no header still has a name to look for", "", "_.f90");
    }

    private static void checkName(String what, String header, String expected)
            throws IOException {
        File model = new File(tempDir(), "some_model.txt");
        Files.write(model.toPath(), header.getBytes(StandardCharsets.UTF_8));
        model.deleteOnExit();
        File dir = new File("run");
        List<File> files = CodegenOutputs.expected(dir, new File[]{model, model});
        check(what + ": " + files,
                files.equals(Collections.singletonList(new File(dir, expected))));
    }

    private static File tempDir() throws IOException {
        File dir = Files.createTempDirectory("cgout").toFile();
        dir.deleteOnExit();
        return dir;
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
