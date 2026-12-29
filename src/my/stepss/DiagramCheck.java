package my.stepss;

import my.stepss.diagram.DiagramView;
import my.stepss.diagram.SvgImage;

/**
 * Headless checks for the annotated one-line diagram: the Helios exit-status
 * decision, the zoom and pan arithmetic, and the Batik rendering path.
 *
 * <p>Run from {@code tools/diagram-harness.sh}; this repository has no
 * unit-test framework.
 *
 * <p>The rendering checks matter more than they look. Batik reaches this
 * application through {@code batik-all}, which bundles {@code batik-script},
 * whose Rhino interpreter factory is registered through
 * {@code META-INF/services} while Rhino itself is not shipped. That is expected
 * to be harmless, and expected is not verified, so these run with exactly the
 * classpath the application has.
 */
public final class DiagramCheck {

    private static int failures = 0;

    private DiagramCheck() {
    }

    public static void main(String[] args) throws Exception {
        checkConvergedIsSilent();
        checkNotConvergedWarns();
        checkNotConvergedCarriesItsReason();
        checkInputErrorIsAnError();
        checkUndocumentedStatusIsAnError();
        checkUnreadableDataFileIsNamed();
        checkTheReasonHeliosGivesIsShown();
        checkAMissingDataFileIsReportedAsMissing();
        checkWindowsPathShortensToItsName();
        checkAPlainInputErrorKeepsItsWording();
        checkMissingStatusLineLeavesTheHeadlineAlone();
        checkRenderFailureIsItsOwnOutcome();
        checkTheLauncherDoesNotForceATextEditor();
        checkTheEditorLauncherStillForcesOne();
        checkTheDiagramCommandBlock();
        checkHeliosDiagramLinesReachTheConsole();
        checkASvgRendersAtAll();
        checkCopyToSavesTheOriginalBytes();
        checkZoomCostsNothingExtra();
        checkPanMovesTheRegion();
        checkAMalformedSvgRaises();
        checkADegenerateViewBoxIsRefused();
        checkExternalResourcesAreRefused();
        checkAnUnknownElementDoesNotLoseTheDocument();
        checkFitShowsTheWholeDocument();
        checkTheAoiKeepsTheViewportAspect();
        checkZoomShrinksTheAoi();
        checkZoomIsAnchoredAtThePointer();
        checkPanMovesTheAoiByTheDeviceDelta();
        checkZoomIsClamped();
        checkPanIsClamped();
        checkFitComesBack();

        System.out.println(failures == 0 ? "ALL DIAGRAM CHECKS PASSED"
                : failures + " DIAGRAM CHECK(S) FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void checkConvergedIsSilent() {
        HeliosOutcome outcome = HeliosOutcome.of(0, "helios: status: CONVERGED (2 iterations)\n");
        check("exit 0 is OK", outcome.severity() == HeliosOutcome.Severity.OK);
        check("exit 0 has no headline", outcome.headline().isEmpty());
    }

    private static void checkNotConvergedWarns() {
        HeliosOutcome outcome = HeliosOutcome.of(2, "");
        check("exit 2 warns", outcome.severity() == HeliosOutcome.Severity.WARNING);
        check("exit 2 says so", outcome.headline().contains("did NOT converge"));
        check("exit 2 warns off the values",
                outcome.detail().contains("Do not use these values"));
    }

    private static void checkNotConvergedCarriesItsReason() {
        HeliosOutcome outcome = HeliosOutcome.of(2,
                "helios: status: NOT_CONVERGED (max iterations)\n");
        check("exit 2 carries the reason Helios gave",
                outcome.headline().contains("(max iterations)"));
    }

    private static void checkInputErrorIsAnError() {
        HeliosOutcome outcome = HeliosOutcome.of(1, "");
        check("exit 1 errors", outcome.severity() == HeliosOutcome.Severity.ERROR);
        check("exit 1 names the input", outcome.headline().contains("could not process"));
    }

    /**
     * The real Nordic failure: the power-flow tab was handed dyn_A.dat, which
     * is the dynamic form of the network, and Helios reported a file it had
     * opened and could not parse as one it could not open.
     */
    private static void checkUnreadableDataFileIsNamed() {
        HeliosOutcome outcome = HeliosOutcome.of(1,
                "helios: /home/u/ieee-nordic/PFCcmd.txt:1: cannot open data file"
                + " '/home/u/ieee-nordic/dyn_A.dat'\n");
        check("an unreadable data file errors",
                outcome.severity() == HeliosOutcome.Severity.ERROR);
        check("and the headline names the file, not the path",
                outcome.headline().contains("dyn_A.dat")
                && !outcome.headline().contains("/home/u"));
        check("and the detail says the file may well be there",
                outcome.detail().contains("there on disk"));
        check("and points at the load-flow file",
                outcome.detail().contains("load-flow file"));
    }

    /**
     * Helios from the release that appends its reason to the message. The
     * record is the 5-bus case's LTC-V with two fields too many.
     */
    private static void checkTheReasonHeliosGivesIsShown() {
        HeliosOutcome outcome = HeliosOutcome.of(1,
                "helios: PFCcmd.txt:1: cannot open data file 'C:\\cases\\lf1solv.dat':"
                + " LTC-V '2-3' expected 7 fields, got 9\r\nhelios: other\r\n");
        check("a refused record still names the file",
                outcome.headline().contains("lf1solv.dat"));
        check("and the detail gives the reason",
                outcome.detail().contains("LTC-V '2-3' expected 7 fields, got 9"));
        check("and stops at the end of that line",
                !outcome.detail().contains("other")
                && !outcome.detail().contains("\r"));
        check("and does not say the file cannot be opened",
                !outcome.detail().contains("cannot open"));
    }

    private static void checkAMissingDataFileIsReportedAsMissing() {
        HeliosOutcome outcome = HeliosOutcome.of(1,
                "helios: PFCcmd.txt:1: cannot open data file '/c/lf1.dat':"
                + " cannot open file: /c/lf1.dat\n");
        check("a missing data file is not described as a refused record",
                !outcome.detail().contains("record"));
        check("and the detail gives the path to look at",
                outcome.detail().contains("/c/lf1.dat"));
    }

    private static void checkWindowsPathShortensToItsName() {
        HeliosOutcome outcome = HeliosOutcome.of(1,
                "helios: cmd.txt:1: cannot open data file 'C:\\cases\\dyn_A.dat'\n");
        check("a Windows path shortens to its file name",
                outcome.headline().contains("dyn_A.dat")
                && !outcome.headline().contains("C:"));
    }

    private static void checkAPlainInputErrorKeepsItsWording() {
        HeliosOutcome outcome = HeliosOutcome.of(1, "helios: status: ERROR (usage)\n");
        check("an input error with no data file keeps the general wording",
                outcome.headline().contains("could not process"));
    }

    private static void checkUndocumentedStatusIsAnError() {
        HeliosOutcome outcome = HeliosOutcome.of(3, "");
        check("exit 3 errors", outcome.severity() == HeliosOutcome.Severity.ERROR);
        check("exit 3 names its value", outcome.headline().contains("3"));
    }

    private static void checkMissingStatusLineLeavesTheHeadlineAlone() {
        // The engine before the status contract never wrote the line, so the
        // headline has to stand on its own without a dangling "()".
        HeliosOutcome outcome = HeliosOutcome.of(2, "some unrelated stderr\n");
        check("a missing status line leaves no empty parentheses",
                !outcome.headline().contains("()"));
    }

    private static void checkRenderFailureIsItsOwnOutcome() {
        HeliosOutcome outcome = HeliosOutcome.renderFailed("6bus.svg");
        check("a render failure warns",
                outcome.severity() == HeliosOutcome.Severity.WARNING);
        check("a render failure names the template",
                outcome.headline().contains("6bus.svg")
                        || outcome.detail().contains("6bus.svg"));
    }

    private static void checkTheLauncherDoesNotForceATextEditor() {
        java.io.File svg = new java.io.File("/tmp/6bus.svg");
        for (my.stepss.platform.Platform platform : my.stepss.platform.Platform.values()) {
            org.apache.commons.exec.CommandLine cmd =
                    my.stepss.platform.PlatformLauncher.defaultApplicationCommand(platform, svg);
            String line = cmd.getExecutable() + " "
                    + String.join(" ", cmd.getArguments());
            // "open -t" forces TextEdit and "notepad.exe" forces Notepad, which
            // is right for a .dat and shows an SVG as XML source.
            check(platform + " does not force a text editor",
                    !line.contains(" -t ") && !line.contains("notepad"));
            check(platform + " passes the file",
                    line.contains(svg.getAbsolutePath()));
        }
    }

    private static void checkTheEditorLauncherStillForcesOne() {
        // The twelve data-file buttons keep the behaviour they have. This check
        // is what stops a future tidy-up merging the two launchers.
        java.io.File dat = new java.io.File("/tmp/lf.dat");
        org.apache.commons.exec.CommandLine cmd =
                my.stepss.platform.PlatformLauncher.editorCommand(
                        my.stepss.platform.Platform.WINDOWS_X86_64, dat);
        check("the editor launcher still opens Notepad on Windows",
                cmd.getExecutable().contains("notepad"));

        // Windows and Linux differ obviously (notepad.exe vs. cmd /c start;
        // xdg-open vs. xdg-open). macOS is the one platform where the two
        // launchers differ by a single argument, "-t", which is exactly the
        // kind of thing an accidental merge would drop without either method
        // changing its executable.
        org.apache.commons.exec.CommandLine macEditor =
                my.stepss.platform.PlatformLauncher.editorCommand(
                        my.stepss.platform.Platform.MACOS_ARM64, dat);
        org.apache.commons.exec.CommandLine macDefault =
                my.stepss.platform.PlatformLauncher.defaultApplicationCommand(
                        my.stepss.platform.Platform.MACOS_ARM64, dat);
        check("the editor launcher still forces TextEdit on macOS",
                java.util.Arrays.asList(macEditor.getArguments()).contains("-t"));
        check("the default-application launcher still does not",
                !java.util.Arrays.asList(macDefault.getArguments()).contains("-t"));
    }

    private static void checkTheDiagramCommandBlock() {
        String block = StepssUI.diagramCommands("/case/6bus.svg", "in_diagram.svg");
        check("the block starts with the main-menu command",
                block.startsWith("1\n"));
        check("the block names the template",
                block.contains("\n/case/6bus.svg\n"));
        check("the block names the output",
                block.endsWith("in_diagram.svg\n"));
        check("the block is exactly three lines",
                block.split("\n", -1).length == 4);
    }

    private static void checkHeliosDiagramLinesReachTheConsole() {
        // cmd_diagram writes all of these to stdout, which HeliosLog filters
        // against a fixed prefix list. Without them a failed render is silent.
        String[] lines = {
            "Open in_diagram.svg in your browser",
            "This file does not exist !",
            "output file must be different from input file !",
            "DiagramRenderer: cannot open template: /case/6bus.svg"
        };
        for (String line : lines) {
            check("the console keeps: " + line, HeliosLog.isProgressLine(line));
        }
        check("a table row is still dropped",
                !HeliosLog.isProgressLine("  A      6.000   1.0210    0.00"));
    }

    /** A minimal document with known bounds and one black square in the corner. */
    private static final String TEST_SVG
            = "<?xml version=\"1.0\"?>\n"
            + "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"200\" height=\"100\""
            + " viewBox=\"0 0 200 100\">\n"
            + "  <rect x=\"0\" y=\"0\" width=\"20\" height=\"20\" fill=\"black\"/>\n"
            + "</svg>\n";

    private static java.io.File writeTestSvg(String body) throws java.io.IOException {
        java.io.File file = java.io.File.createTempFile("stepss-diagram", ".svg");
        file.deleteOnExit();
        java.nio.file.Files.write(file.toPath(),
                body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return file;
    }

    /** A pixel count, for asserting that a region actually drew something. */
    private static int inkedPixels(java.awt.image.BufferedImage image) {
        int inked = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                boolean opaque = ((argb >>> 24) & 0xff) > 0;
                boolean dark = (argb & 0xffffff) != 0xffffff;
                if (opaque && dark) {
                    inked++;
                }
            }
        }
        return inked;
    }

    /**
     * The end-to-end check, and the one that answers the Rhino question.
     *
     * <p>batik-all registers a Rhino interpreter factory through
     * META-INF/services and Rhino is not shipped. If that were not harmless,
     * this is where it would surface, on the classpath the application has.
     */
    private static void checkASvgRendersAtAll() throws Exception {
        java.io.File file = writeTestSvg(TEST_SVG);
        SvgImage image = SvgImage.load(file);
        check("the document bounds are read",
                Math.abs(image.documentBounds().getWidth() - 200.0) < 0.5
                        && Math.abs(image.documentBounds().getHeight() - 100.0) < 0.5);
        java.awt.image.BufferedImage rendered = image.renderWhole(400);
        check("the whole document renders at the width asked for",
                rendered.getWidth() == 400);
        check("it renders at the document's aspect ratio", rendered.getHeight() == 200);
        check("something was drawn", inkedPixels(rendered) > 0);
    }

    /**
     * The regression guard for the Save-as-SVG data-loss bug: {@code copyTo}
     * must write back what was loaded, not whatever now sits at the path it
     * was loaded from.
     *
     * <p>The source path for a real run is {@code myTempDir/in_diagram.svg},
     * which the very next Run Power Flow deletes and rewrites while an older
     * window showing the first run's diagram is still open. A {@code copyTo}
     * that re-read that path at save time would silently hand the user the
     * second run's diagram under the belief it was the first's, with no error
     * to say so. This overwrites the file on disk after loading and asserts
     * {@code copyTo} still produces the bytes read at load time.
     */
    private static void checkCopyToSavesTheOriginalBytes() throws Exception {
        java.io.File file = writeTestSvg(TEST_SVG);
        SvgImage image = SvgImage.load(file);

        String overwritten = TEST_SVG.replace("black", "red");
        java.nio.file.Files.write(file.toPath(),
                overwritten.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        java.io.File target = java.io.File.createTempFile("stepss-diagram-copy", ".svg");
        target.deleteOnExit();
        image.copyTo(target);

        String saved = new String(java.nio.file.Files.readAllBytes(target.toPath()),
                java.nio.charset.StandardCharsets.UTF_8);
        check("copyTo saves the run the window was opened for", saved.equals(TEST_SVG));
        check("not whatever overwrote the source path meanwhile",
                !saved.equals(overwritten));
    }

    /** Zoom is a smaller AOI at the same pixel size, not a bigger image. */
    private static void checkZoomCostsNothingExtra() throws Exception {
        SvgImage image = SvgImage.load(writeTestSvg(TEST_SVG));
        java.awt.image.BufferedImage wide = image.render(
                new java.awt.geom.Rectangle2D.Double(0, 0, 200, 100), 400, 200);
        java.awt.image.BufferedImage tight = image.render(
                new java.awt.geom.Rectangle2D.Double(0, 0, 20, 10), 400, 200);
        check("a tenfold zoom renders the same number of pixels",
                tight.getWidth() == wide.getWidth()
                        && tight.getHeight() == wide.getHeight());
        check("and it is not the same picture",
                inkedPixels(tight) != inkedPixels(wide));
        check("zooming into the square fills more of the frame",
                inkedPixels(tight) > inkedPixels(wide));
    }

    /** Panning off the square leaves an empty frame. */
    private static void checkPanMovesTheRegion() throws Exception {
        SvgImage image = SvgImage.load(writeTestSvg(TEST_SVG));
        java.awt.image.BufferedImage onIt = image.render(
                new java.awt.geom.Rectangle2D.Double(0, 0, 20, 10), 200, 100);
        java.awt.image.BufferedImage offIt = image.render(
                new java.awt.geom.Rectangle2D.Double(150, 50, 20, 10), 200, 100);
        check("the region with the square has ink", inkedPixels(onIt) > 0);
        check("the region without it does not", inkedPixels(offIt) == 0);
    }

    /** A file that is not an SVG raises rather than producing a blank image. */
    private static void checkAMalformedSvgRaises() throws Exception {
        java.io.File file = writeTestSvg("this is not markup at all");
        try {
            SvgImage.load(file);
            check("a malformed SVG is refused", false);
        } catch (java.io.IOException expected) {
            check("a malformed SVG is refused", true);
        }
    }

    /**
     * A zero or negative {@code viewBox} is refused rather than accepted as an
     * empty document.
     *
     * <p>{@code viewBox="0 0 0 0"} parses cleanly as four numbers, so without
     * this check {@code documentBounds()} would hand back an empty rectangle
     * despite promising never to, every area of interest built from it would
     * be degenerate, and the window would open blank with nothing on screen
     * saying why.
     */
    private static void checkADegenerateViewBoxIsRefused() throws Exception {
        for (String viewBox : new String[] {"0 0 0 0", "0 0 -200 100"}) {
            String svg = TEST_SVG.replace("viewBox=\"0 0 200 100\"",
                    "viewBox=\"" + viewBox + "\"");
            java.io.File file = writeTestSvg(svg);
            try {
                SvgImage.load(file);
                check("a viewBox of \"" + viewBox + "\" is refused", false);
            } catch (java.io.IOException expected) {
                check("a viewBox of \"" + viewBox + "\" is refused", true);
            }
        }
    }

    /**
     * An external reference is refused rather than fetched.
     *
     * <p>Batik's default transcoder user agent both declines the fetch and
     * aborts the render, so the refusal surfaces as an IOException naming the
     * resource. Asserting the message rather than merely "it threw" is what
     * distinguishes a refused fetch from a broken file, which is the other
     * thing that throws here.
     */
    private static void checkExternalResourcesAreRefused() throws Exception {
        String hostile = TEST_SVG.replace("</svg>",
                "  <image xlink:href=\"http://127.0.0.1:1/should-not-be-fetched.png\""
                + " x=\"0\" y=\"0\" width=\"10\" height=\"10\"/>\n</svg>")
                .replace("<svg xmlns=\"http://www.w3.org/2000/svg\"",
                        "<svg xmlns=\"http://www.w3.org/2000/svg\""
                        + " xmlns:xlink=\"http://www.w3.org/1999/xlink\"");
        SvgImage image = SvgImage.load(writeTestSvg(hostile));
        try {
            image.renderWhole(200);
            check("an external reference is refused", false);
        } catch (java.io.IOException refused) {
            check("an external reference is refused", true);
            check("and the refusal names the resource",
                    String.valueOf(refused.getMessage()).contains("127.0.0.1")
                            || String.valueOf(refused.getCause()).contains("127.0.0.1"));
        }
    }

    /**
     * A metadata element the SVG DOM does not know does not lose the document.
     *
     * <p>The case this exists for is real and is the bundled example: WinFIG
     * writes {@code <version>1.0</version>} inside {@code <desc>}, which
     * inherits the SVG default namespace, and the strict DOM refuses the whole
     * drawing over it. Browsers ignore such elements, and so must a viewer of
     * files it did not author.
     */
    private static void checkAnUnknownElementDoesNotLoseTheDocument() throws Exception {
        String withCruft = TEST_SVG.replace("<rect",
                "<desc> METADATA <version id=\"v8\">1.0</version></desc>\n  <rect");
        SvgImage image = SvgImage.load(writeTestSvg(withCruft));
        java.awt.image.BufferedImage rendered = image.renderWhole(400);
        check("an unknown element in the SVG namespace is tolerated",
                rendered.getWidth() == 400);
        check("and the rest of the drawing still draws",
                inkedPixels(rendered) > 0);
    }

    private static DiagramView view() {
        DiagramView v = new DiagramView(new java.awt.geom.Rectangle2D.Double(0, 0, 200, 100));
        v.setViewport(400, 200);
        return v;
    }

    private static void checkFitShowsTheWholeDocument() {
        java.awt.geom.Rectangle2D aoi = view().aoi();
        check("fit spans the document width", Math.abs(aoi.getWidth() - 200) < 0.01);
        check("fit spans the document height", Math.abs(aoi.getHeight() - 100) < 0.01);
        check("fit starts at the origin",
                Math.abs(aoi.getX()) < 0.01 && Math.abs(aoi.getY()) < 0.01);
    }

    private static void checkTheAoiKeepsTheViewportAspect() {
        DiagramView v = new DiagramView(new java.awt.geom.Rectangle2D.Double(0, 0, 200, 100));
        v.setViewport(400, 400);
        java.awt.geom.Rectangle2D aoi = v.aoi();
        check("a square viewport gets a square area of interest",
                Math.abs(aoi.getWidth() - aoi.getHeight()) < 0.01);
        check("and the document still fits inside it",
                aoi.getWidth() >= 200 - 0.01 && aoi.getHeight() >= 100 - 0.01);
    }

    private static void checkZoomShrinksTheAoi() {
        DiagramView v = view();
        v.zoomAt(2.0, 200, 100);
        check("zooming doubles the magnification", Math.abs(v.zoom() - 2.0) < 0.01);
        check("which halves the area of interest",
                Math.abs(v.aoi().getWidth() - 100) < 0.01);
    }

    private static void checkZoomIsAnchoredAtThePointer() {
        DiagramView v = view();
        // The document point under the top-left corner of the viewport.
        double beforeX = v.aoi().getX();
        double beforeY = v.aoi().getY();
        v.zoomAt(2.0, 0, 0);
        check("zooming at the top-left leaves that point where it was",
                Math.abs(v.aoi().getX() - beforeX) < 0.01
                        && Math.abs(v.aoi().getY() - beforeY) < 0.01);
    }

    private static void checkPanMovesTheAoiByTheDeviceDelta() {
        DiagramView v = view();
        v.setZoom(2.0);
        double beforeX = v.aoi().getX();
        // At zoom 2 the viewport is 400 px across showing 100 user units, so
        // one user unit is four pixels and dragging 40 px moves 10 units.
        v.panBy(-40, 0);
        check("panning moves the area of interest by the scaled delta",
                Math.abs((v.aoi().getX() - beforeX) - 10.0) < 0.01);
    }

    private static void checkZoomIsClamped() {
        DiagramView v = view();
        v.setZoom(10000.0);
        check("zoom is clamped at the top", v.zoom() <= 50.0 + 0.01);
        v.setZoom(0.0001);
        check("zoom is clamped at the bottom", v.zoom() >= 0.05 - 0.001);
    }

    private static void checkPanIsClamped() {
        DiagramView v = view();
        v.setZoom(4.0);
        v.panBy(-100000, -100000);
        check("the document cannot be pushed off to the left",
                v.aoi().intersects(new java.awt.geom.Rectangle2D.Double(0, 0, 200, 100)));
        v.panBy(200000, 200000);
        check("or off to the right",
                v.aoi().intersects(new java.awt.geom.Rectangle2D.Double(0, 0, 200, 100)));
    }

    private static void checkFitComesBack() {
        DiagramView v = view();
        v.setZoom(20.0);
        v.panBy(-300, -300);
        v.fit();
        check("fit returns to the whole document", Math.abs(v.zoom() - 1.0) < 0.01);
        check("and to the origin", Math.abs(v.aoi().getX()) < 0.01);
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
