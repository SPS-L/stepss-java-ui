package my.stepss;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The files this session wrote, as it left them, so that a run can tell them
 * from the user's.
 *
 * <p>The working directory may be one the user chose, and the engine's file
 * names are fixed, so a name says nothing about whose a file is. A file is the
 * session's own only while it still has the state it had when the session
 * wrote it: one that something else has changed or replaced since is not.
 *
 * <p>The state is the modification time, the size and the file key, not the
 * contents, because a trajectory can be hundreds of megabytes and the check
 * runs on the event thread.
 *
 * <p>Not thread-safe: for the event thread only. Swing-free so that
 * {@link RunOutputsCheck} can exercise it headless.
 */
final class SessionFiles {

    /** What tells one version of a file from another without reading it. */
    static final class Stamp {

        private final FileTime modified;
        private final long size;
        /** Null on Windows, where the time and the size decide. */
        private final Object key;

        private Stamp(BasicFileAttributes attributes) {
            modified = attributes.lastModifiedTime();
            size = attributes.size();
            key = attributes.fileKey();
        }

        /** The present state of {@code file}, or null when there is none to read. */
        private static Stamp of(File file) {
            try {
                return new Stamp(Files.readAttributes(file.toPath(), BasicFileAttributes.class));
            } catch (IOException | RuntimeException ex) {
                return null;
            }
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Stamp)) {
                return false;
            }
            Stamp that = (Stamp) other;
            return size == that.size && modified.equals(that.modified)
                    && Objects.equals(key, that.key);
        }

        @Override
        public int hashCode() {
            return Objects.hash(modified, size, key);
        }
    }

    /** By {@link #identity}, the state each file was left in. */
    private final Map<File, Stamp> own = new HashMap<>();

    /**
     * The state of each of {@code files}, null for one that does not exist.
     * Taken before an action that may write them, for {@link #record}.
     */
    Map<File, Stamp> state(Collection<File> files) {
        Map<File, Stamp> state = new HashMap<>();
        for (File file : files) {
            state.put(file, Stamp.of(file));
        }
        return state;
    }

    /**
     * Makes every file of {@code before} that the action since then wrote the
     * session's own. One that is as it was before was not written, whatever
     * the action was meant to do, and stays whose it was.
     */
    void record(Map<File, Stamp> before) {
        for (Map.Entry<File, Stamp> entry : before.entrySet()) {
            Stamp left = Stamp.of(entry.getKey());
            if (left != null && !left.equals(entry.getValue())) {
                own.put(identity(entry.getKey()), left);
            }
        }
    }

    /** Whether {@code file} exists and is as this session left it. */
    boolean owns(File file) {
        Stamp present = Stamp.of(file);
        return present != null && present.equals(own.get(identity(file)));
    }

    /**
     * Those of {@code files} that exist and are not the session's own, each
     * once however many ways its path is spelled.
     */
    File[] foreign(Collection<File> files) {
        List<File> foreign = new ArrayList<>();
        Set<File> seen = new HashSet<>();
        for (File file : files) {
            if (file.exists() && !owns(file) && seen.add(identity(file))) {
                foreign.add(file);
            }
        }
        return foreign.toArray(new File[0]);
    }

    /** One path for every spelling of it. */
    private static File identity(File file) {
        try {
            return file.getCanonicalFile();
        } catch (IOException ex) {
            return file.getAbsoluteFile();
        }
    }
}
