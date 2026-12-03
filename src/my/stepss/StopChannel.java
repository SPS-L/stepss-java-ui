package my.stepss;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import org.apache.commons.exec.PumpStreamHandler;

/**
 * The way the Stop button reaches a running engine: the engine's own standard
 * input. A stream handler that keeps that pipe, and that watches the engine's
 * output for the line saying it listens.
 *
 * <p>RAMSES started with {@link #FLAG} writes {@link #MARKER} and then ends its
 * run cleanly when the line {@code stop} arrives on standard input. An engine
 * older than that ignores the flag, writes no marker and never reads the
 * line, so {@link #listening()} is what tells the two apart. No version
 * number is compared anywhere.
 *
 * <p>This replaced a file. The GUI used to create {@code .kill_RAMSES} in the
 * working directory and the engine asked the file system for it at every time
 * step, which on a cluster's network home was thousands of file-server
 * requests per second. Neither the file nor a kill-by-process-name may come
 * back.
 *
 * <p>Commons Exec's own input pump is deliberately not used: it copies into a
 * buffered stream and flushes only when its source is exhausted, so a line
 * written through it would not reach the engine while the run is going.
 */
final class StopChannel extends PumpStreamHandler {

    /** The engine argument that turns its listener on. */
    static final String FLAG = "--stop-on-stdin";

    /** What a listening engine writes before anything else. A contract with stepss-ramses. */
    static final String MARKER = "RAMSES: stop listener active";

    private static final byte[] STOP_LINE = "stop\n".getBytes(StandardCharsets.US_ASCII);

    private final MarkerWatch watch;
    private final Object lock = new Object();
    private OutputStream engineStdin;

    StopChannel(OutputStream out, OutputStream err) {
        this(new MarkerWatch(out), err);
    }

    private StopChannel(MarkerWatch watch, OutputStream err) {
        super(watch, err);
        this.watch = watch;
    }

    /** Whether this run's engine has said that it listens for the stop line. */
    boolean listening() {
        return watch.seen;
    }

    /**
     * Asks the engine to finish its current step and exit. Harmless to an
     * engine that does not listen, and to one that has already exited.
     *
     * @return false when there is no pipe to write to, or the write failed
     *         because the engine is gone; never throws
     */
    boolean requestStop() {
        synchronized (lock) {
            if (engineStdin == null) {
                return false;
            }
            try {
                engineStdin.write(STOP_LINE);
                engineStdin.flush();
                return true;
            } catch (IOException gone) {
                return false;
            }
        }
    }

    /** Keeps the pipe instead of handing it to a pump. */
    @Override
    public void setProcessInputStream(OutputStream os) {
        synchronized (lock) {
            engineStdin = os;
        }
    }

    @Override
    public void stop() throws IOException {
        synchronized (lock) {
            if (engineStdin != null) {
                try {
                    engineStdin.close();
                } catch (IOException ignored) {
                    // The engine has exited; there is nothing left to close.
                }
                engineStdin = null;
            }
        }
        super.stop();
    }

    /** Passes every byte on unchanged and notes when the marker has gone by. */
    private static final class MarkerWatch extends FilterOutputStream {

        private static final byte[] WANTED = MARKER.getBytes(StandardCharsets.US_ASCII);

        volatile boolean seen;
        private int matched;

        MarkerWatch(OutputStream out) {
            super(out);
        }

        @Override
        public void write(int b) throws IOException {
            out.write(b);
            scan((byte) b);
        }

        @Override
        public void write(byte[] buf, int off, int len) throws IOException {
            out.write(buf, off, len);
            if (!seen) {
                for (int i = off; i < off + len; i++) {
                    scan(buf[i]);
                }
            }
        }

        /**
         * A plain prefix match is enough: the marker's first character does
         * not occur again inside it, so a failed match can only restart at
         * the byte that broke it.
         */
        private void scan(byte b) {
            if (seen) {
                return;
            }
            if (b == WANTED[matched]) {
                matched++;
                if (matched == WANTED.length) {
                    seen = true;
                }
            } else {
                matched = (b == WANTED[0]) ? 1 : 0;
            }
        }
    }
}
