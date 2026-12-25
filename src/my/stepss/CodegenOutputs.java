package my.stepss;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The Fortran files a CODEGEN run writes, where it writes them, and when
 * they belong to the last run.
 *
 * <p>CODEGEN writes one {@code <type>_<name>.f90} per model into the folder
 * it runs in, together with its own temporary files. That folder is one the
 * GUI owns, never the working directory: that may be an opened example's
 * folder, with the user's own Fortran sources in it. Being the GUI's, it is
 * emptied before each run, so what is in it afterwards is what that run wrote.
 *
 * <p>An exit code of 0 is not enough to call a run a success: every file its
 * models should produce has to be there as well, with something in it.
 *
 * <p>Swing-free so that {@link CodegenOutputsCheck} can exercise it headless.
 */
public final class CodegenOutputs {

    private CodegenOutputs() {
    }

    /**
     * The folder CODEGEN runs in, under the GUI's own tool directory.
     *
     * <p>Not named "codegen": the CODEGEN executable is extracted beside it,
     * and the two are one name on a case-insensitive file system.
     */
    static File folder(File toolDir) {
        return new File(toolDir, "codegen-run");
    }

    /**
     * Creates the folder, or deletes everything a previous run left in it.
     *
     * @return false when it could not be created or something in it could not
     *         be deleted, so the run must not start
     */
    static boolean empty(File dir) {
        try {
            Files.createDirectories(dir.toPath());
            for (File old : dir.listFiles()) {
                Files.delete(old.toPath());
            }
            return true;
        } catch (IOException | RuntimeException ex) {
            return false;
        }
    }

    /**
     * The files a run on {@code models} in {@code dir} should produce, each
     * once however many models produce it.
     */
    static List<File> expected(File dir, File[] models) throws IOException {
        Set<File> files = new LinkedHashSet<>();
        for (File model : models) {
            files.add(new File(dir, expectedName(model)));
        }
        return new ArrayList<>(files);
    }

    /**
     * Forms the file name from the first two lines as {@code codegen_main} in
     * CODEGEN's main.f90 does: the type is read into 4 characters, the name
     * into 20 and the two joined by an underscore into 24, all of them
     * dropping trailing blanks and keeping leading ones.
     */
    private static String expectedName(File model) throws IOException {
        // Latin-1 maps each byte to one character, which is how Fortran counts.
        try (BufferedReader in = Files.newBufferedReader(model.toPath(),
                StandardCharsets.ISO_8859_1)) {
            String type = fixed(in.readLine(), 4);
            String name = fixed(in.readLine(), 20);
            return fixed(type + "_" + name, 24) + ".f90";
        }
    }

    /** A line as a Fortran character variable of that length holds it, trimmed. */
    private static String fixed(String line, int length) {
        if (line == null) {
            return "";
        }
        return line.substring(0, Math.min(length, line.length())).replaceFirst(" +$", "");
    }

    /**
     * The names of the expected files that are not there or are empty. A run
     * that exited 0 succeeded only when this is empty.
     */
    static List<String> missing(List<File> expected) {
        List<String> names = new ArrayList<>();
        for (File file : expected) {
            if (!file.isFile() || file.length() == 0) {
                names.add(file.getName());
            }
        }
        return names;
    }
}
