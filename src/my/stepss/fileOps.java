/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */
package my.stepss;

import java.io.*;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;

/**
 *
 * @author p3tris
 */
public class fileOps {

    public static boolean deleteDirectory(File directory) {

        if (directory == null) {
            return false;
        }
        if (!directory.exists()) {
            return true;
        }
        if (!directory.isDirectory()) {
            return false;
        }

        String[] list = directory.list();

        // Some JVMs return null for File.list() when the
        // directory is empty.
        if (list != null) {
            for (int i = 0; i < list.length; i++) {
                File entry = new File(directory, list[i]);

                if (entry.isDirectory()) {
                    if (!deleteDirectory(entry)) {
                        return false;
                    }
                } else {
                    if (!entry.delete()) {
                        return false;
                    }
                }
            }
        }

        return directory.delete();
    }

    public static void extractToFolder(ZipInputStream zin, File outputFolderRoot)
            throws IOException {

        FileOutputStream fos = null;
        byte[] buf = new byte[1024];
        ZipEntry zipentry;

        for (zipentry = zin.getNextEntry(); zipentry != null; zipentry = zin.getNextEntry()) {

            try {
                String entryName = zipentry.getName();
                int n;

                File newFile = new File(outputFolderRoot, entryName);
                if (zipentry.isDirectory()) {
                    newFile.mkdirs();
                    continue;
                } else {
                    newFile.getParentFile().mkdirs();
                    newFile.createNewFile();
                }

                fos = new FileOutputStream(newFile);

                while ((n = zin.read(buf, 0, 1024)) > -1) {
                    fos.write(buf, 0, n);
                }

                fos.close();
                zin.closeEntry();
            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                if (fos != null) {
                    try {
                        fos.close();
                    } catch (Exception ignore) {
                    }
                }
            }

        }

        zin.close();

    }

    public static void copyFiletoDir(File srcFile, File dstDir) throws IOException {
        if (srcFile.exists()) {
            FileInputStream streamIn = new FileInputStream(srcFile);
            File dstFile = new File(dstDir.getParent() + System.getProperty("file.separator") + srcFile.getName());
            OutputStream streamOut = FileUtils.openOutputStream(dstFile);
            IOUtils.copy(streamIn, streamOut);
            streamIn.close();
            streamOut.close();
        }
    }

    /**
     * Whether two paths name the same file. When both exist the file system
     * decides, so links, relative parts and letter case do not matter.
     * Otherwise canonical paths are compared, and absolute paths when those
     * cannot be had.
     *
     * <p>A false negative costs the user's file, and nothing downstream
     * catches it: the callers use this to keep a run or a copy from
     * overwriting a file it reads.
     */
    public static boolean sameFile(File a, File b) {
        if (a.exists() && b.exists()) {
            try {
                return Files.isSameFile(a.toPath(), b.toPath());
            } catch (IOException ex) {
                // The paths can still be compared.
            }
        }
        try {
            return a.getCanonicalPath().equals(b.getCanonicalPath());
        } catch (IOException ex) {
            return a.getAbsolutePath().equals(b.getAbsolutePath());
        }
    }

    /**
     * Copies {@code srcFile} over {@code dstFile}, and does nothing when the
     * two are one file: opening it for writing would empty it before it is
     * read.
     */
    public static void copyFiletoFile(File srcFile, File dstFile) throws IOException {
        if (srcFile.exists() && !sameFile(srcFile, dstFile)) {
            FileInputStream streamIn = new FileInputStream(srcFile);
            OutputStream streamOut = FileUtils.openOutputStream(dstFile);
            IOUtils.copy(streamIn, streamOut);
            streamIn.close();
            streamOut.close();
        }
    }
}
