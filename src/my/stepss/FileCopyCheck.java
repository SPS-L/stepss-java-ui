package my.stepss;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Headless checks that copying a file never destroys it: a source and a
 * destination that name one file, however they spell it, leave it as it was.
 */
public final class FileCopyCheck {

    private static final String CONTENT = "trajectory\n";
    private static int failures;

    private FileCopyCheck() {
    }

    public static void main(String[] args) throws IOException {
        checkOntoItself();
        checkOntoItselfByARelativePath();
        checkOntoItselfThroughALink("a symbolic link", true);
        checkOntoItselfThroughALink("a hard link", false);
        checkOntoItselfInOtherLetterCase();
        checkOntoAnotherFile();
        checkOntoANewFile();
        if (failures > 0) {
            System.out.println(failures + " FILE COPY CHECKS FAILED");
            System.exit(1);
        }
        System.out.println("ALL FILE COPY CHECKS PASSED");
    }

    private static void checkOntoItself() throws IOException {
        File file = file("output.trj", CONTENT);
        fileOps.copyFiletoFile(file, file);
        checkContent("a file copied onto itself", file, CONTENT);
    }

    private static void checkOntoItselfByARelativePath() throws IOException {
        File file = file("output.trj", CONTENT);
        File dir = file.getParentFile();
        fileOps.copyFiletoFile(file, new File(new File(dir, "../" + dir.getName()),
                file.getName()));
        checkContent("a file copied onto itself by a path with ..", file, CONTENT);
    }

    private static void checkOntoItselfThroughALink(String what, boolean symbolic)
            throws IOException {
        File file = file("output.trj", CONTENT);
        File link = new File(file.getParentFile(), "link.trj");
        try {
            if (symbolic) {
                Files.createSymbolicLink(link.toPath(), file.toPath());
            } else {
                Files.createLink(link.toPath(), file.toPath());
            }
        } catch (IOException | UnsupportedOperationException ex) {
            System.out.println("  skip  " + what + ": not available here");
            return;
        }
        link.deleteOnExit();
        fileOps.copyFiletoFile(file, link);
        checkContent("a file copied onto " + what + " to it", file, CONTENT);
        fileOps.copyFiletoFile(link, file);
        checkContent("a file copied from " + what + " to it", file, CONTENT);
    }

    private static void checkOntoItselfInOtherLetterCase() throws IOException {
        File file = file("output.trj", CONTENT);
        File other = new File(file.getParentFile(), "OUTPUT.TRJ");
        if (!other.exists()) {
            System.out.println("  skip  another letter case: names are case-sensitive here");
            return;
        }
        fileOps.copyFiletoFile(file, other);
        checkContent("a file copied onto itself in another letter case", file, CONTENT);
    }

    private static void checkOntoAnotherFile() throws IOException {
        File from = file("from.trj", CONTENT);
        File to = file("to.trj", "a longer content that is replaced\n");
        fileOps.copyFiletoFile(from, to);
        checkContent("another file takes the content", to, CONTENT);
        checkContent("the source keeps its content", from, CONTENT);
    }

    private static void checkOntoANewFile() throws IOException {
        File from = file("from.trj", CONTENT);
        File to = new File(from.getParentFile(), "new.trj");
        to.deleteOnExit();
        fileOps.copyFiletoFile(from, to);
        checkContent("a new file takes the content", to, CONTENT);
    }

    /** A file of its own temporary folder, both removed on exit. */
    private static File file(String name, String content) throws IOException {
        File dir = Files.createTempDirectory("filecopy").toFile();
        dir.deleteOnExit();
        File file = new File(dir, name);
        file.deleteOnExit();
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static void checkContent(String what, File file, String expected) throws IOException {
        String found = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        if (found.equals(expected)) {
            System.out.println("  ok    " + what);
        } else {
            failures++;
            System.out.println("  FAIL  " + what + ": " + file.length() + " bytes left");
        }
    }
}
