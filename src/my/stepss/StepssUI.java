/*
 * To change this template, choose Tools | Templates
 * and open the template in the editor.
 */

/*
 * StepssUI.java
 *
 * Created on Dec 3, 2011, 10:17:03 AM
 */
package my.stepss;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.SplashScreen;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyEvent;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.prefs.Preferences;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultCaret;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Highlighter;
import javax.swing.text.Utilities;
import my.stepss.compile.ModelCompiler;
import my.stepss.config.DisturbanceFile;
import my.stepss.config.Scenario;
import my.stepss.config.ScenarioBinding;
import my.stepss.config.ScenarioFile;
import my.stepss.dyngraph.DyngraphRunner;
import my.stepss.dyngraph.ObservableIndex;
import my.stepss.dyngraph.ObservablePicker;
import my.stepss.dyngraph.ReplayFile;
import my.stepss.dyngraph.Selection;
import my.stepss.examples.Example;
import my.stepss.examples.ExampleCatalog;
import my.stepss.examples.ExampleInstaller;
import my.stepss.examples.ExamplesDialog;
import my.stepss.obs.ObservableCategory;
import my.stepss.obs.ObservableWizard;
import my.stepss.platform.Platform;
import my.stepss.platform.PlatformLauncher;
import my.stepss.platform.Toolchain;
import my.stepss.platform.UnsupportedPlatformException;
import org.apache.commons.exec.*;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.io.output.TeeOutputStream;

/**
 *
 * @author p3tris
 */
public class StepssUI extends javax.swing.JFrame {

    /**
     * The one observable type that names no equipment, so it is written even
     * with the name field blank and its line is "RT RT" rather than the
     * keyword followed by whatever the field holds.
     */
    private static final String WALL_TIME = "Wall Time";

    /** The display types that name no equipment, so a blank field is normal. */
    private static final String SOLUTIONS = "Injector solutions";

    /**
     * Every runtime observable type, in the order the Observables tab lists
     * them, mapped to the keyword RAMSES reads for it in the command file.
     *
     * <p>Read from both ends: {@link #fillObservableTypes()} builds the three
     * dropdowns out of the labels, {@link #writeObservable} turns the label
     * the user picked back into its keyword. One map, because the two halves
     * have to agree character for character: a label that differs between a
     * dropdown and its lookup matches nothing, so the row falls through to the
     * failure return and the observable is dropped rather than plotted.
     */
    private static final Map<String, String> OBSERVABLE_TYPES = observableTypes();

    private static Map<String, String> observableTypes() {
        Map<String, String> types = new LinkedHashMap<>();
        types.put("Bus Voltage", "BV");
        types.put("Machine Speed", "MS");
        types.put("Omega-delta of machine", "o-d");
        types.put("Active power-delta of machine", "P-d");
        types.put("Center of Inertia", "COI");
        types.put(WALL_TIME, "RT");
        types.put(SOLUTIONS, "SOL");
        types.put("Latency", "LAT");
        types.put("Branch Active Power Origin", "BPO");
        types.put("Branch Active Power Extremity", "BPE");
        types.put("Branch Reactive Power Origin", "BQO");
        types.put("Branch Reactive Power Extremity", "BQE");
        types.put("Injector Observable", "ON");
        types.put("Two-port injector Observable", "TO");
        return Collections.unmodifiableMap(types);
    }

    private Rectangle pos;

    /**
     * The startup card to report extraction progress on, or null when this
     * launch has none: a first run, where the card was closed to make way for
     * the licence, or a JVM started without one, as an IDE does.
     */
    private final Splash splash;

    /**
     * The controls Save and Load configuration persist, named once.
     *
     * <p>Field references, handed over at construction, rather than a walk of
     * {@code jPanel2} and {@code jPanel4} matching on {@code getName()}. A walk
     * ties the file format to the layout: {@code applyModernChrome()} reparents
     * every one of those controls into a scroll pane or a wrapper panel, so it
     * would find none of the twenty-four and Save configuration would write a
     * file holding nothing but a date comment. Naming the set is what makes a
     * relayout a non-event.
     */
    private final ScenarioBinding scenarioBinding;

    /**
     * The Observables tab, named once.
     *
     * <p>Field references and eight rows this builds, handed over at
     * construction, so what Clear clears does not depend on the layout: a walk
     * of jPanel7 matching on widget type would stop clearing without a word
     * the day applyModernChrome() rewraps that panel.
     */
    private final ObservableWizard observables;

    /**
     * Creates new form StepssUI
     */
    public StepssUI() {
        this(null);
    }

    /**
     * Creates new form StepssUI, reporting startup progress on a splash.
     *
     * @param splash the card {@code main} opened, or null for no reporting
     */
    public StepssUI(Splash splash) {
        this.splash = splash;
        initComponents();
        fillObservableTypes();
        scenarioBinding = bindScenario();
        observables = bindObservables();
        fileDiagram.setEditable(false);
        fileDiagram.setMinimumSize(new java.awt.Dimension(0, 24));
        loadDiagram.addActionListener(evt -> loadDiagramActionPerformed(evt));
        nppDiagramButton.addActionListener(evt -> nppOpenDefault(fileDiagram.getText()));
        applyModernChrome();
        // PlatformLauncher's launches (editor/terminal/file manager) run via
        // Commons Exec's async execute(), which hands a launch failure (e.g.
        // a missing xdg-open or terminal emulator) to this listener instead
        // of throwing it back to the caller. Without a listener registered,
        // such a failure is silent. Registered once, here, for the process
        // lifetime; called back off the EDT, so it hops back with invokeLater.
        PlatformLauncher.setLaunchFailureListener((description, cause) -> {
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this,
                    "Could not " + description + ".\n\n" + cause.getMessage(),
                    "Launch failed", JOptionPane.ERROR_MESSAGE));
        });
        // The same arrangement for URLs, which get their own dialog because
        // the address is the one thing the user still needs when no browser
        // could be reached, and a JOptionPane message cannot be copied.
        PlatformLauncher.setUrlFailureListener((url, cause) -> {
            SwingUtilities.invokeLater(() -> showUrlFailure(url, cause));
        });
        this_version = getVersion();
        versionLabel.setText("<html><b>Version:</b> " + this_version + "</html>");
        prefs = preferences();
        if (prefs.getBoolean(FIRST_RUN, true)) {
            // Nothing is shown here. main() shows the licence before this
            // constructor runs and exits if it is declined, so reaching this
            // line means it was accepted. All that is left is to record that
            // the flag has been dealt with, so a later launch does not treat
            // this one as the first.
            prefs.putBoolean(FIRST_RUN, false);
        }

        ToolTipManager.sharedInstance().setDismissDelay(6000000);
        ToolTipManager.sharedInstance().setEnabled(false);
        DefaultCaret caret = (DefaultCaret) simulationOutput.getCaret();
        caret.setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);
        ssaPane.setEditable(false);
        ssaPane.setName("ssaPane"); // NOI18N
        ((DefaultCaret) ssaPane.getCaret())
                .setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);
        dataFileList.add(fileData1);
        dataFileList.add(fileData2);
        dataFileList.add(fileData3);
        dataFileList.add(fileData4);
        dataFileList.add(fileData5);
        dataFileList.add(fileData6);
        dataFileList.add(fileData7);
        dataFileList.add(fileData8);
        dataFileList.add(fileData9);
        dataFileList.add(fileData10);
        try {
            outputstream = new TextareaOutputStream(simulationOutput);
            outputstreamCG = new TextareaOutputStream(codegenPane);
            outputstreamPFC = new TextareaOutputStream(pfcPane);
            // A second sink per pane, for the child's stderr. Commons Exec
            // pumps stdout and stderr on separate threads, so passing one
            // sink to both would put two threads on a single line buffer and
            // weave their characters together mid-word. Each stream buffers
            // its own partial line; they share the text area safely because
            // appends are marshalled onto the EDT.
            outputstreamErr = new TextareaOutputStream(simulationOutput);
            outputstreamCGErr = new TextareaOutputStream(codegenPane);
            outputstreamPFCErr = new TextareaOutputStream(pfcPane);
            outputstreamSSA = new TextareaOutputStream(ssaPane);
            outputstreamSSAErr = new TextareaOutputStream(ssaPane);
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }

        if (!initRamses()) {
            // initRamses() already showed a dialog naming the specific tool
            // and path that failed; a second, generic dialog here would just
            // repeat the failure without adding information.
            System.exit(1);
        }

        // Not from here, and not from main either: from the window actually
        // appearing. This constructor stopped being the end of startup when
        // the reveal timer arrived, and a check started here raises a banner
        // into a frame that is still up to three seconds from being shown.
        // WINDOW_OPENED is delivered once, the first time the frame is made
        // visible, whoever made it visible, so no construction path loses the
        // check and no path can run it twice. See checkForUpdatesAtStartup.
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowOpened(java.awt.event.WindowEvent event) {
                checkForUpdatesAtStartup();
                showExamplesAtStartup();
            }
        });
    }

    /**
     * Everything about the window's chrome that the NetBeans form cannot
     * express, applied once, immediately after {@code initComponents()}.
     *
     * <p>Lives here rather than in the generated block on purpose. The form is
     * still the source of truth for what exists and where it sits; this is the
     * source of truth for how it is presented and what it is bound to. Reopening
     * StepssUI.form in the designer and letting it regenerate cannot undo any of
     * it, because all of it runs afterwards.
     */
    private void applyModernChrome() {
        // FlatLaf embeds the menu bar into the title bar by default wherever it
        // draws one. Refused here: File, Tools and Help stay where a decade of
        // users expect to find them.
        getRootPane().putClientProperty("JRootPane.menuBarEmbedded", false);
        MenuShortcuts.applyPlatformModifier(menuBar);
        fileMenu.setMnemonic(KeyEvent.VK_F);
        toolsMenu.setMnemonic(KeyEvent.VK_T);
        helpMenu.setMnemonic(KeyEvent.VK_H);
        styleEditButtons();
        styleConsoles();
        labelsShareTheirFieldsTooltips();
        addThemeToggle();
        addUpdateToggle();
        applyBranding();
        layoutTabs();
        addStatusBar();
        expireTheBannerOnEveryAction();
    }

    /**
     * Ends the banner's message when the user starts doing something else.
     *
     * <p>The fault this fixes: a banner had no lifetime at all, so "No system
     * data files are loaded" was still sitting above the tabs after the files
     * had been loaded and the simulation had run. The status bar said the run
     * had finished while the banner said it could not start.
     *
     * <p>One listener on the event queue rather than one per control, and it
     * watches presses rather than actions. A press strictly precedes the
     * action event a click generates, so the banner is always told the gesture
     * has begun <em>before</em> the handler for it gets the chance to raise a
     * new message. Hanging listeners off each button instead makes the outcome
     * depend on the order Swing happens to call two listeners on the same
     * button in, which is undocumented, and getting it backwards means every
     * warning is cleared on its way out of the click that raised it, so none
     * of them is ever seen. That is not a thing to leave to luck, and an
     * attempt at it here did get it backwards.
     */
    private void expireTheBannerOnEveryAction() {
        java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            if (event.getID() == java.awt.event.MouseEvent.MOUSE_PRESSED
                    || event.getID() == KeyEvent.KEY_PRESSED) {
                banner.newAction();
            }
        }, java.awt.AWTEvent.MOUSE_EVENT_MASK | java.awt.AWTEvent.KEY_EVENT_MASK);
    }


    /**
     * Puts the status bar along the bottom of the frame, below the tabs rather
     * than inside any of them, because what it reports is true of the
     * application rather than of whichever tab happens to be open.
     */
    private void addStatusBar() {
        // The content pane carries a GroupLayout holding jPanel1 alone, which
        // has no room in it for a second child. Replaced wholesale, the same
        // way each tab's layout is, rather than edited.
        java.awt.Container content = getContentPane();
        content.removeAll();
        content.setLayout(new BorderLayout());
        content.add(banner, BorderLayout.NORTH);
        content.add(jPanel1, BorderLayout.CENTER);
        content.add(statusBar, BorderLayout.SOUTH);
    }

    /**
     * Replaces each tab's layout, leaving the form owning which controls exist.
     *
     * <p>The generated GroupLayout packs everything to the top left: on a
     * maximised window the System Data tab would use the top 400px and leave
     * three quarters of the screen grey, with only the console panes growing.
     *
     * <p>Every tab is BorderLayout: what you set at the top, what you read in
     * the middle carrying the weight, what you do along the bottom. That is
     * the shape SsaResultsWindow has too.
     *
     * <p>Done here rather than in the designer because hand-editing 196KB of
     * generated layout across six tabs is impractical. Setting a new layout discards the generated
     * one along with its groups; the components are the panel's children either
     * way, so they survive. No control is added, removed or reordered: this
     * moves them, and the sequence a study runs in is untouched.
     */
    private void layoutTabs() {
        layoutPowerFlowTab();
        layoutDynamicSimulationTab();
        layoutCodegenTab();
        layoutSystemDataTab();
        layoutObservablesTab();
        layoutAnalysisTab();
    }

    /**
     * Observables, regrouped as well as relaid.
     *
     * <p>Three blocks: what to plot while the run goes, what to write to file,
     * and which observables file to use. Save Continuous trace, Save Discrete
     * trace and the plot refresh interval have nothing to do with the runtime
     * observable rows, so they do not share a baseline with them; proximity is
     * the strongest grouping signal an interface has.
     *
     * <p>jPanel7, the inline picker the wizard checkbox reveals, keeps its own
     * layout and takes the centre, so it has room when it is shown and costs
     * nothing while it is not.
     *
     * <p>The four recording checkboxes share one row. They are four independent
     * toggles of equal weight, so a 2 x 2 grid would claim a pairing that is
     * not there. Keep their labels short: {@code leftRow} is a FlowLayout,
     * which wraps once the row is wider than the panel, and this panel sits in
     * BorderLayout.NORTH, so its height is fixed at the one row GridBagLayout
     * asked for and whatever wraps onto a second line is clipped away
     * entirely. At 632px the row is under the 679px the Analysis tab's SSA row
     * needs and far under the 1,355px its own action bar does, so it is never
     * the thing that runs out of width first. Detail belongs in the tooltips.
     */
    private void layoutObservablesTab() {
        JPanel settings = new JPanel(new GridBagLayout());
        settings.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        int row = 0;
        settings.add(heading(jLabel30, "the observables plotted while a run goes",
                Docs.RUNTIME_OBSERVABLES), span(row++));
        settings.add(observableRow(runtimeObsType, runtimeObsName), stretch(row++));
        settings.add(observableRow(runtimeObsType1, runtimeObsName1), stretch(row++));
        settings.add(observableRow(runtimeObsType2, runtimeObsName2), stretch(row++));

        settings.add(heading(new JLabel("Recording to file"),
                "what a run writes to disk", Docs.RECORDING_TO_FILE), span(row++));
        settings.add(leftRow(saveContTrace, saveDiscTrace, saveOutputTrajButton,
                saveInitButton), span(row++));

        settings.add(heading(jLabel10, "the observables file",
                Docs.OBSERVABLES_FILE_ROW), span(row++));
        settings.add(fileRow("", loadObsButton, fileObs, nppObsButton), stretch(row++));
        settings.add(leftRow(observFileWizButton), span(row++));

        jPanel4.removeAll();
        jPanel4.setLayout(new BorderLayout());
        jPanel4.add(settings, BorderLayout.NORTH);
        jPanel7.removeAll();
        jPanel7.setLayout(new GridBagLayout());
        int pickerRow = 0;
        for (ObservableCategory category : observables.categories()) {
            jPanel7.add(pickerRow(category), stretch(pickerRow++));
        }
        jPanel4.add(jPanel7, BorderLayout.CENTER);
        jPanel4.add(ActionBar.create().toTheEnd().add(clearObsFileButton).build(),
                BorderLayout.SOUTH);
    }

    /**
     * Analysis: section headings, and a bar per section rather than buttons
     * wrapped two wide then three then one.
     *
     * <p>Two actions are marked rather than one, against the rule the other
     * tabs follow. The tab carries two independent tools, and marking neither
     * would leave the tab with no answer to what it is for while marking one
     * would claim the other is secondary, which it is not.
     */
    private void layoutAnalysisTab() {
        ActionBar.markPrimary(runDyngraphButton);
        ActionBar.markPrimary(ssaButton1);
        clearSsaOutput.setToolTipText("Empties the output above.");
        clearSsaOutput.addActionListener(evt -> clearSsaOutputActionPerformed(evt));
        saveSsaOutput.setToolTipText("Writes the output above to a file.");
        saveSsaOutput.addActionListener(evt -> saveSsaOutputActionPerformed(evt));

        JPanel content = new JPanel(new GridBagLayout());
        content.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        int row = 0;
        content.add(heading(jLabel4, "turning a trajectory into curves",
                Docs.TIME_DOMAIN_ANALYSIS), span(row++));
        content.add(ActionBar.create()
                .add(runDyngraphButton)
                .separate()
                .add(saveTrajToFileButton)
                .add(loadTrajToFileButton)
                .toTheEnd()
                .add(closeCurveWindowsButton)
                .build(), stretch(row++));

        content.add(heading(jLabel8, "small-signal stability analysis",
                Docs.SMALL_SIGNAL_ANALYSIS), span(row++));
        content.add(pathRow(loadSSADir, ssaDirectory), stretch(row++));
        content.add(leftRow(ssaBasenameLabel, ssaBasename, ssaTimeLabel, ssaTime),
                span(row++));
        content.add(ssaTimeHint, span(row++));
        content.add(ssaEngineNote, span(row++));
        content.add(ActionBar.create()
                .add(ssaButton1)
                .separate()
                .add(saveDynJac)
                .add(loadDynJac)
                .build(), stretch(row++));

        // The engine's console, in the shape the other three tabs use: the
        // output takes the middle and its bar sits under it. The heading is
        // the last row of `content` rather than part of the console, so it
        // reads as a third section of this tab and lines up with the two
        // above it; the console tabs need no heading because their pane is
        // the whole tab.
        content.add(heading(ssaOutputHeading, "what the tools on this tab said",
                Docs.SMALL_SIGNAL_ANALYSIS), span(row++));

        jPanel8.removeAll();
        jPanel8.setLayout(new BorderLayout());
        jPanel8.add(content, BorderLayout.NORTH);
        jPanel8.add(ssaScrollPane, BorderLayout.CENTER);
        jPanel8.add(ActionBar.create()
                .toTheEnd()
                .add(saveSsaOutput)
                .add(clearSsaOutput)
                .build(), BorderLayout.SOUTH);
    }

    /**
     * Writes one block to this tab's console, if it is up.
     *
     * <p>Everything on the Analysis tab reports through here, so a reader has
     * one place to look and the blocks arrive in the order they happened. The
     * sink marshals its appends onto the EDT, so callers may be on it or off
     * it; DYNGRAPH's plot listener is off it, the rest are on it.
     *
     * <p>Trailing whitespace is trimmed because a captured stderr usually
     * ends in a newline and {@link TextareaOutputStream#message} adds one of
     * its own, which would leave a blank line between every block and its
     * successor. Empty text writes nothing at all: a quiet run should not
     * produce an empty paragraph.
     */
    private void analysisMessage(String text) {
        if (outputstreamSSA == null || text == null) {
            return;
        }
        String trimmed = stripTrailing(text);
        if (!trimmed.isEmpty()) {
            outputstreamSSA.message(trimmed);
        }
    }

    /** String.stripTrailing(), which needs Java 11 and this targets 11. */
    private static String stripTrailing(String text) {
        int end = text.length();
        while (end > 0 && Character.isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end);
    }

    /**
     * Empties the small-signal console.
     *
     * <p>Unlike the Dynamic Simulation tab's clear, this disables nothing:
     * that one also greys out the trace buttons, because the traces it loads
     * are the run whose output it just discarded. Nothing on this tab reads
     * back from this pane, and the results window holds the run itself.
     */
    private void clearSsaOutputActionPerformed(java.awt.event.ActionEvent evt) {
        ssaPane.setText("");
    }

    /** Writes the small-signal console to a file the user picks. */
    private void saveSsaOutputActionPerformed(java.awt.event.ActionEvent evt) {
        JFileChooser chooser = new JFileChooser(myTempDir);
        chooser.setSelectedFile(new File(ssaBasename.getText().trim().isEmpty()
                ? "ssa_output.txt" : ssaBasename.getText().trim() + "_output.txt"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION
                || !OverwritePrompt.allows(this, chooser.getSelectedFile())) {
            return;
        }
        try (FileWriter out = new FileWriter(chooser.getSelectedFile())) {
            out.write(ssaPane.getText());
        } catch (IOException ex) {
            banner.warn("The output could not be written to "
                    + chooser.getSelectedFile().getAbsolutePath() + ":\n\n"
                    + ex.getMessage());
        }
    }

    /** A chooser and the path it fills, the path taking the width. */
    private static JPanel pathRow(JButton chooser, JTextField path) {
        JPanel line = new JPanel(new BorderLayout(6, 0));
        line.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        line.add(chooser, BorderLayout.WEST);
        line.add(path, BorderLayout.CENTER);
        return line;
    }

    /**
     * A section heading: bold, with a rule under it to carry the width.
     *
     * <p>A label that already carries HTML is left to it. Those use it to bold
     * a file's name inside a longer line, and deriving a bold font over the top
     * would make the whole line shout instead.
     */
    private static JPanel heading(JLabel label) {
        return heading(label, null);
    }

    /**
     * The same heading with a ? on the end of the title, opening the pages
     * that document the section it names.
     *
     * <p>Beside the title rather than at the right-hand edge of the rule. The
     * heading spans the tab, so an EAST placement would put the mark most of a
     * maximised window away from the words it belongs to, where it reads as
     * something to do with whatever row happens to be under it.
     *
     * @param subject the noun phrase {@link Docs#helpButton} completes
     * @param pages   what the ? offers, in menu order
     */
    private static JPanel heading(JLabel label, String subject, Docs.Page... pages) {
        return heading(label, Docs.helpButton(subject, pages));
    }

    private static JPanel heading(JLabel label, JButton help) {
        if (!label.getText().toLowerCase(java.util.Locale.ROOT).startsWith("<html")) {
            label.setFont(label.getFont().deriveFont(java.awt.Font.BOLD));
        }
        JPanel block = new JPanel(new BorderLayout(0, 3));
        block.setBorder(BorderFactory.createEmptyBorder(14, 0, 4, 0));
        if (help == null) {
            block.add(label, BorderLayout.NORTH);
        } else {
            // FlowLayout rather than a Box, which was the first attempt and
            // put the mark at the far right edge of a maximised window: a
            // BoxLayout shares slack out among whatever will take it, and a
            // JLabel and a JButton both claim an unbounded maximum, so the two
            // of them split about 1,900px of it between them. FlowLayout gives
            // each its preferred size and packs them left, which is the whole
            // requirement. The gap goes in as a strut rather than as the
            // layout's hgap, because FlowLayout lays that down before the
            // first component too and would indent every heading 6px past the
            // rows beneath it.
            JPanel title = new JPanel(
                    new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 0, 0));
            title.setOpaque(false);
            title.add(label);
            title.add(Box.createRigidArea(new Dimension(6, 1)));
            title.add(help);
            block.add(title, BorderLayout.NORTH);
        }
        block.add(new javax.swing.JSeparator(), BorderLayout.CENTER);
        return block;
    }

    /**
     * Fills the three runtime observable dropdowns from
     * {@link #OBSERVABLE_TYPES}.
     *
     * <p>The dropdowns carry no model of their own in {@code StepssUI.form},
     * so this is the only thing that puts anything in them. A form-owned list
     * would store the twelve labels three times over and generate them into
     * {@code initComponents()}, a block a person is not supposed to edit,
     * where the code that has to recognise those exact labels cannot reach
     * them.
     *
     * <p>One array for the three models is safe: {@code DefaultComboBoxModel}
     * copies the items it is handed rather than keeping the array.
     */
    private void fillObservableTypes() {
        String[] labels = OBSERVABLE_TYPES.keySet().toArray(new String[0]);
        runtimeObsType.setModel(new DefaultComboBoxModel(labels));
        runtimeObsType1.setModel(new DefaultComboBoxModel(labels));
        runtimeObsType2.setModel(new DefaultComboBoxModel(labels));
    }

    /**
     * The one place that says which controls a saved scenario is made of.
     *
     * <p>The set is not a judgement call: it is exactly what
     * {@link #createCommandFile()} and {@link #createPFCCommandFile} read to
     * write {@code cmd.txt} and {@code PFCcmd.txt}, so a scenario that
     * round-trips is a run that reproduces. Adding a control to either writer
     * without adding it here is how a scenario silently stops describing the
     * run it came from, and this call is the only thing to keep in step.
     *
     * <p>{@code observFileWizButton} is the one control both writers read that
     * is deliberately absent. It selects between the observables file and the
     * list built in the picker, and the picked list itself is session state no
     * {@code .cfg} carries, so saving the tick alone restored a choice whose
     * other half was gone. Do not add it back without the eight picker lists.
     *
     * <p>Runs before {@code applyModernChrome()} and would work just as well
     * after it. That is the point.
     */
    private ScenarioBinding bindScenario() {
        return new ScenarioBinding(
                new JTextField[]{fileData1, fileData2, fileData3, fileData4, fileData5,
                    fileData6, fileData7, fileData8, fileData9, fileData10},
                fileDist, fileObs, fileDiagram,
                new JComboBox<?>[]{runtimeObsType, runtimeObsType1, runtimeObsType2},
                new JTextField[]{runtimeObsName, runtimeObsName1, runtimeObsName2},
                saveOutputTrajButton, saveContTrace, saveDiscTrace, saveInitButton);
    }

    /**
     * The Observables tab's controls, and the eight picker rows built beside
     * them. Runs before {@code applyModernChrome()} because
     * {@code layoutObservablesTab} builds jPanel7 out of these rows.
     */
    private ObservableWizard bindObservables() {
        ObservableWizard wizard = new ObservableWizard(fileObs,
                new JComboBox<?>[]{runtimeObsType, runtimeObsType1, runtimeObsType2},
                new JTextField[]{runtimeObsName, runtimeObsName1, runtimeObsName2},
                observFileWizButton, saveOutputTrajButton, saveContTrace,
                saveDiscTrace, saveInitButton);
        for (ObservableCategory category : wizard.categories()) {
            category.install(banner::warn);
        }
        return wizard;
    }

    /**
     * One picker row: what to name on the left of centre, what has been named
     * on the right, so the two halves keep the same width down the panel.
     */
    private static JPanel pickerRow(ObservableCategory category) {
        JPanel line = new JPanel(new BorderLayout(6, 0));
        line.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        JLabel name = category.nameLabel();
        name.setPreferredSize(new Dimension(150, name.getPreferredSize().height));
        line.add(name, BorderLayout.WEST);

        JPanel entry = new JPanel(new BorderLayout(6, 0));
        entry.add(category.field(), BorderLayout.CENTER);
        entry.add(leftRow(category.addButton(), category.allBox()), BorderLayout.EAST);

        JPanel chosen = new JPanel(new BorderLayout(6, 0));
        chosen.add(category.list(), BorderLayout.CENTER);
        chosen.add(category.removeButton(), BorderLayout.EAST);

        JPanel middle = new JPanel(new java.awt.GridLayout(1, 2, 12, 0));
        middle.add(entry);
        middle.add(chosen);
        line.add(middle, BorderLayout.CENTER);
        return line;
    }

    /** One runtime observable: what kind, and which one. */
    private static JPanel observableRow(JComboBox<?> type, JTextField name) {
        JPanel line = new JPanel(new BorderLayout(6, 0));
        line.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        type.setPreferredSize(new Dimension(190, type.getPreferredSize().height));
        line.add(type, BorderLayout.WEST);
        line.add(name, BorderLayout.CENTER);
        return line;
    }

    /** Controls in a row at their own width, left aligned. */
    private static JPanel leftRow(JComponent... controls) {
        JPanel line = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 2));
        for (JComponent control : controls) {
            line.add(control);
        }
        return line;
    }

    /** Console in the middle, run and inspect along the bottom. */
    private void layoutPowerFlowTab() {
        ActionBar.markPrimary(runPF);
        JPanel bar = ActionBar.create()
                .add(runPF)
                .add(loadLFRESV2DAT)
                .add(savePFSolution)
                .separate()
                .add(loadBusOverview)
                .add(loadFlows)
                .add(loadGens)
                .add(loadTrfos)
                .add(loadPow)
                .toTheEnd()
                .add(clearPFCOutput)
                .add(Docs.helpButton("the Power Flow Simulation tab",
                        Docs.POWER_FLOW_TAB))
                .build();
        console(jPanel6, jScrollPane3, bar);
    }

    /**
     * The same, plus the console search, which sits at the right-hand end
     * because it acts on what is above it rather than on the case.
     */
    private void layoutDynamicSimulationTab() {
        ActionBar.markPrimary(runSimulation);
        JPanel bar = ActionBar.create()
                .add(runSimulation)
                .add(stopSimulationButton)
                .separate()
                .add(loadOutput)
                .add(loadContTrace)
                .add(loadDiscTrace)
                .add(loadInitTraceButton)
                .add(saveSimulOutput)
                .toTheEnd()
                .add(searchTextField)
                .add(clearSimulOutput)
                .add(Docs.helpButton("the Dynamic Simulation tab",
                        Docs.DYNAMIC_SIMULATION_TAB))
                .build();
        // The search field would otherwise stretch to fill the glue it follows.
        searchTextField.setMaximumSize(new Dimension(220, 28));
        console(jPanel5, jScrollPane1, bar);
    }

    /**
     * Codegen's bar sits at the bottom of the tab, below its console, as on
     * every other tab.
     */
    private void layoutCodegenTab() {
        ActionBar.markPrimary(execCodegen);
        JPanel bar = ActionBar.create()
                .add(loadCodegenFiles)
                .add(execCodegen)
                .separate()
                .add(displayCGfiles)
                .add(saveCGFiles)
                .separate()
                .add(Compile)
                .add(savedynsim)
                .toTheEnd()
                .add(Docs.helpButton("the Codegen tab", Docs.CODEGEN_TAB))
                .build();
        console(jPanel3, jScrollPane2, bar);
    }

    /** The shape the three console tabs share. */
    private void console(JPanel tab, JScrollPane output, JPanel bar) {
        tab.removeAll();
        tab.setLayout(new BorderLayout());
        tab.add(output, BorderLayout.CENTER);
        tab.add(bar, BorderLayout.SOUTH);
    }

    /**
     * The file rows become a column that grows with the window, each row
     * numbered because the order they are read in is the order they are listed
     * in.
     *
     * <p>Row ten carries no Load File button: the form has fileData1 through
     * fileData10 and loadData1 through loadData9, so the last row can only be
     * typed into or opened in an editor.
     */
    private void layoutSystemDataTab() {
        JPanel rows = new JPanel(new GridBagLayout());
        rows.setBorder(BorderFactory.createEmptyBorder(4, 8, 8, 8));
        JTextField[] fields = {fileData1, fileData2, fileData3, fileData4, fileData5,
            fileData6, fileData7, fileData8, fileData9, fileData10};
        JButton[] loaders = {loadData1, loadData2, loadData3, loadData4, loadData5,
            loadData6, loadData7, loadData8, loadData9, null};
        JButton[] editors = {nppData1Button, nppData2Button, nppData3Button,
            nppData4Button, nppData5Button, nppData6Button, nppData7Button,
            nppData8Button, nppData9Button, nppData10Button};

        int row = 0;
        rows.add(heading(jLabel1, "the system data files",
                Docs.SYSTEM_DATA_FILES), span(row++));
        for (int i = 0; i < fields.length; i++) {
            rows.add(fileRow(String.valueOf(i + 1), loaders[i], fields[i], editors[i]),
                    stretch(row++));
        }
        rows.add(Box.createVerticalStrut(10), span(row++));
        rows.add(heading(jLabel9, "the disturbance file",
                Docs.DISTURBANCE_FILE), span(row++));
        rows.add(fileRow("", loadDist, fileDist, nppDstButton), stretch(row++));
        rows.add(Box.createVerticalStrut(10), span(row++));
        rows.add(heading(new JLabel(
                "<html><b>One-line diagram annotated SVG</b> (optional)</html>"),
                "the annotated one-line diagram", Docs.DIAGRAM_FILE),
                span(row++));
        rows.add(fileRow("", loadDiagram, fileDiagram, nppDiagramButton), stretch(row++));
        // Absorbs the leftover height so the rows stay together at the top
        // instead of spreading out over a tall window.
        GridBagConstraints filler = new GridBagConstraints();
        filler.gridy = row;
        filler.weighty = 1.0;
        filler.fill = GridBagConstraints.VERTICAL;
        rows.add(Box.createGlue(), filler);

        JPanel bar = ActionBar.create().toTheEnd().add(clearDataFiles).build();

        jPanel2.removeAll();
        jPanel2.setLayout(new BorderLayout());
        JScrollPane scroller = new JScrollPane(rows,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroller.setBorder(BorderFactory.createEmptyBorder());
        scroller.getVerticalScrollBar().setUnitIncrement(16);
        jPanel2.add(scroller, BorderLayout.CENTER);
        jPanel2.add(bar, BorderLayout.SOUTH);
    }

    /** One numbered file row: index, loader, path, editor. */
    private JPanel fileRow(String index, JButton loader, JTextField field, JButton editor) {
        JPanel line = new JPanel(new BorderLayout(6, 0));
        line.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));

        JPanel lead = new JPanel(new BorderLayout(6, 0));
        JLabel number = new JLabel(index, SwingConstants.RIGHT);
        number.setForeground(UIManager.getColor("Label.disabledForeground"));
        number.setPreferredSize(new Dimension(18, 1));
        lead.add(number, BorderLayout.WEST);
        if (loader != null) {
            lead.add(loader, BorderLayout.CENTER);
        } else {
            // Keeps row ten's field aligned with the nine above it.
            lead.add(Box.createRigidArea(
                    new Dimension(loadData1.getPreferredSize().width, 1)),
                    BorderLayout.CENTER);
        }

        line.add(lead, BorderLayout.WEST);
        line.add(field, BorderLayout.CENTER);
        line.add(editor, BorderLayout.EAST);
        return line;
    }

    private static GridBagConstraints span(int row) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row;
        c.gridx = 0;
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1.0;
        c.insets = new Insets(4, 0, 2, 0);
        return c;
    }

    private static GridBagConstraints stretch(int row) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row;
        c.gridx = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1.0;
        return c;
    }

    // Nothing is remembered from one launch to the next except the licence
    // flag and the three settings the user ticked a box for; see
    // preferences().
    //
    // Do not restore the window geometry or the working directory at launch:
    // a fresh window that has silently reopened on the last case's directory
    // reads as a case that is loaded. The title bar and the status bar both
    // name that directory, no data file row does, and every run then reads and
    // writes inside a folder full of another study's output, so an analysis
    // of one network can be presented under the name of another (see also
    // SsaArchive.clearPreviousRun). A plain comment and not a doc comment,
    // deliberately: there is no member here for it to document.

    /**
     * Points the window icon and the About drawing at the variant that matches
     * the current theme. Re-run by the theme toggle, which is why it is a method
     * rather than three lines in the constructor: the light mark on a dark
     * dialog is invisible, and it is the same drawing either way.
     */
    private void applyBranding() {
        boolean dark = preferences().getBoolean(DARK_THEME_KEY, false);
        setIconImages(Branding.windowIcons(dark));
        aboutBox.setIconImages(Branding.windowIcons(dark));
        // The lockup carries the wordmark and the tagline, so the form has no
        // labels repeating them.
        logo.setIcon(Branding.logo(dark));
    }

    /**
     * Puts the painted pencil on the twelve "edit this file" buttons and takes
     * Notepad++ out of their tooltips.
     *
     * <p>The buttons are pinned to 27px wide by the layout, so they are also
     * given the toolbar-button treatment and no margin: at the stock button
     * insets a 16px icon needs about 44px and the glyph would be clipped. The
     * client property is a no-op under a look and feel that does not know it,
     * which is what the fallback path in {@link #installTheme} leaves behind.
     */
    private void styleEditButtons() {
        JButton[] editButtons = {
            nppData1Button, nppData2Button, nppData3Button, nppData4Button,
            nppData5Button, nppData6Button, nppData7Button, nppData8Button,
            nppData9Button, nppData10Button, nppDstButton, nppObsButton,
            nppDiagramButton};
        for (JButton button : editButtons) {
            button.setIcon(EditIcon.SMALL);
            button.setToolTipText("Open this file in your default editor");
            button.putClientProperty("JButton.buttonType", "toolBarButton");
            button.setMargin(new Insets(0, 0, 0, 0));
        }
        nppDiagramButton.setToolTipText(
                "Open this diagram in your default SVG viewer or editor");
    }

    /**
     * Puts each Analysis field's tooltip on the label beside it.
     *
     * <p>A label is the larger target and the likelier place to hover when the
     * question is what the field is for, and Swing gives a label no tooltip of
     * its own. Copied rather than written twice so the two cannot drift; the
     * real-part and PF-threshold pair are left out here because
     * {@link #applyEngineCapabilities} rewrites theirs on every engine change
     * and sets the labels in the same breath.
     */
    private void labelsShareTheirFieldsTooltips() {
        ssaBasenameLabel.setToolTipText(ssaBasename.getToolTipText());
        ssaTimeLabel.setToolTipText(ssaTime.getToolTipText());
    }

    /**
     * Gives the three console panes a monospaced font at the size the rest of
     * the interface is using.
     *
     * <p>Sized from the theme's own font rather than a fixed
     * {@code Monospaced 12}, which ignores the platform's text scale and comes
     * out small on a 4K panel and unreadable at 150%. All three panes get it,
     * so none is proportionally spaced beside a monospaced one.
     */
    private void styleConsoles() {
        java.awt.Font base = UIManager.getFont("defaultFont");
        int size = base != null ? base.getSize()
                : new JLabel().getFont().getSize();
        java.awt.Font mono = new java.awt.Font(java.awt.Font.MONOSPACED,
                java.awt.Font.PLAIN, size);
        simulationOutput.setFont(mono);
        pfcPane.setFont(mono);
        codegenPane.setFont(mono);
        ssaPane.setFont(mono);
    }

    /**
     * Adds the theme toggle to the end of the Tools menu.
     *
     * <p>Added here rather than in the form because it is the one control in
     * the window that has to survive being rebuilt by the thing it switches:
     * {@code FlatLaf.updateUI()} re-creates every component's UI delegate, and
     * an item the designer owns would be the same object either way, whereas
     * this one is created after the look and feel is already up.
     */
    private void addThemeToggle() {
        final JCheckBoxMenuItem darkTheme = new JCheckBoxMenuItem("Dark theme");
        darkTheme.setSelected(preferences().getBoolean(DARK_THEME_KEY, false));
        darkTheme.addActionListener(event -> {
            boolean dark = darkTheme.isSelected();
            preferences().putBoolean(DARK_THEME_KEY, dark);
            try {
                // Preferences writes back on its own schedule, so without this
                // a choice made and then followed by a kill or a crash is lost,
                // and the next launch silently contradicts the menu.
                preferences().flush();
            } catch (java.util.prefs.BackingStoreException ex) {
                Logger.getLogger(StepssUI.class.getName()).log(Level.WARNING,
                        "Theme choice could not be saved", ex);
            }
            installTheme(dark);
            com.formdev.flatlaf.FlatLaf.updateUI();
            // After updateUI, not before: it rebuilds every UI delegate, and a
            // JLabel's icon is not one of the things it rebuilds, but the About
            // dialog is re-laid-out around whatever the label holds when it is
            // next packed.
            applyBranding();
        });
        toolsMenu.addSeparator();
        toolsMenu.add(darkTheme);
    }

    /**
     * Lets a user stop the application contacting a server when it starts.
     *
     * <p>Added programmatically, next to the theme toggle and for the same
     * reason: reopening StepssUI.form in the designer cannot regenerate away
     * something the form never knew about.
     */
    private void addUpdateToggle() {
        final JCheckBoxMenuItem check = new JCheckBoxMenuItem("Check for updates at startup");
        check.setSelected(preferences().getBoolean(CHECK_UPDATES_KEY, true));
        check.addActionListener(event -> {
            preferences().putBoolean(CHECK_UPDATES_KEY, check.isSelected());
            try {
                // Preferences writes back on its own schedule, so without this
                // a choice made and then followed by a kill or a crash is lost,
                // and the next launch silently contradicts the menu.
                preferences().flush();
            } catch (java.util.prefs.BackingStoreException ex) {
                Logger.getLogger(StepssUI.class.getName()).log(Level.WARNING,
                        "Update check choice could not be saved", ex);
            }
        });
        toolsMenu.add(check);
    }

    /**
     * Puts the working directory in the title bar, so two STEPSS windows on two
     * networks are told apart in a taskbar, in an alt-tab switcher, and in the
     * screenshot someone sends when a run will not converge. Called from
     * {@code initRamses()}, which re-runs on every working-directory change.
     */
    private void updateWindowTitle() {
        // Only a directory the user chose. Before they choose one the working
        // directory is the extracted toolchain's temp directory, and
        // "STEPSS - stepssTools4821" would be noise dressed as context.
        String name = (selWorkDir == null) ? "" : selWorkDir.getName();
        setTitle(name.isEmpty() ? "STEPSS" : "STEPSS - " + name);
    }

    private String getVersion() {
        return getVersionFromResource();
    }

    /** The bundled version, readable before any instance exists. */
    static String getVersionFromResource() {
        InputStream in = StepssUI.class.getResourceAsStream("version.txt");
        if (in == null) {
            return "0.0";
        }
        BufferedReader reader = new BufferedReader(new InputStreamReader(in));
        try {
            String line = reader.readLine();
            return (line == null || line.trim().isEmpty()) ? "0.0" : line.trim();
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            return "0.0";
        } finally {
            try {
                reader.close();
            } catch (IOException ignore) {
            }
        }
    }


    /**
     * This method is called from within the constructor to initialize the form.
     * WARNING: Do NOT modify this code. The content of this method is always
     * regenerated by the Form Editor.
     */
    @SuppressWarnings("unchecked")
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {
        java.awt.GridBagConstraints gridBagConstraints;

        fileChooser = new javax.swing.JFileChooser(new File ("."));
        aboutBox = new javax.swing.JDialog();
        logo = new javax.swing.JLabel();
        versionLabel = new javax.swing.JLabel();
        jLabel5 = new javax.swing.JLabel();
        webpageLabel = new javax.swing.JLabel();
        showApacheLicenseButton = new javax.swing.JButton();
        showKLULicenseButton = new javax.swing.JButton();
        versionLabel1 = new javax.swing.JLabel();
        showRAMSESLicenseButton = new javax.swing.JButton();
        showPFCLicenseButton = new javax.swing.JButton();
        showCODEGENLicenseButton = new javax.swing.JButton();
        versionLabel2 = new javax.swing.JLabel();
        buttonGroup1 = new javax.swing.ButtonGroup();
        jPanel1 = new javax.swing.JPanel();
        jTabbedPane1 = new javax.swing.JTabbedPane();
        jPanel2 = new javax.swing.JPanel();
        loadData1 = new javax.swing.JButton();
        fileData1 = new javax.swing.JTextField();
        fileData2 = new javax.swing.JTextField();
        loadData2 = new javax.swing.JButton();
        fileData3 = new javax.swing.JTextField();
        loadData3 = new javax.swing.JButton();
        fileData4 = new javax.swing.JTextField();
        loadData4 = new javax.swing.JButton();
        jLabel1 = new javax.swing.JLabel();
        clearDataFiles = new javax.swing.JButton();
        fileData5 = new javax.swing.JTextField();
        loadData5 = new javax.swing.JButton();
        nppData1Button = new javax.swing.JButton();
        nppData2Button = new javax.swing.JButton();
        nppData3Button = new javax.swing.JButton();
        nppData4Button = new javax.swing.JButton();
        nppData5Button = new javax.swing.JButton();
        nppDstButton = new javax.swing.JButton();
        fileDist = new javax.swing.JTextField();
        loadDist = new javax.swing.JButton();
        jLabel9 = new javax.swing.JLabel();
        loadData6 = new javax.swing.JButton();
        fileData6 = new javax.swing.JTextField();
        nppData6Button = new javax.swing.JButton();
        loadData7 = new javax.swing.JButton();
        fileData7 = new javax.swing.JTextField();
        nppData7Button = new javax.swing.JButton();
        loadData8 = new javax.swing.JButton();
        fileData8 = new javax.swing.JTextField();
        nppData8Button = new javax.swing.JButton();
        loadData9 = new javax.swing.JButton();
        fileData9 = new javax.swing.JTextField();
        nppData9Button = new javax.swing.JButton();
        fileData10 = new javax.swing.JTextField();
        nppData10Button = new javax.swing.JButton();
        jPanel4 = new javax.swing.JPanel();
        clearObsFileButton = new javax.swing.JButton();
        saveOutputTrajButton = new javax.swing.JCheckBox();
        loadObsButton = new javax.swing.JButton();
        fileObs = new javax.swing.JTextField();
        jLabel10 = new javax.swing.JLabel();
        saveInitButton = new javax.swing.JCheckBox();
        observFileWizButton = new javax.swing.JCheckBox();
        jPanel7 = new javax.swing.JPanel();
        runtimeObsType = new javax.swing.JComboBox();
        runtimeObsName = new javax.swing.JTextField();
        jLabel30 = new javax.swing.JLabel();
        nppObsButton = new javax.swing.JButton();
        saveContTrace = new javax.swing.JCheckBox();
        saveDiscTrace = new javax.swing.JCheckBox();
        runtimeObsType1 = new javax.swing.JComboBox();
        runtimeObsName1 = new javax.swing.JTextField();
        runtimeObsType2 = new javax.swing.JComboBox();
        runtimeObsName2 = new javax.swing.JTextField();
        jPanel6 = new javax.swing.JPanel();
        jScrollPane3 = new javax.swing.JScrollPane();
        pfcPane = new javax.swing.JTextArea();
        runPF = new javax.swing.JButton();
        loadBusOverview = new javax.swing.JButton();
        loadFlows = new javax.swing.JButton();
        loadLFRESV2DAT = new javax.swing.JButton();
        savePFSolution = new javax.swing.JButton();
        loadGens = new javax.swing.JButton();
        loadTrfos = new javax.swing.JButton();
        loadPow = new javax.swing.JButton();
        clearPFCOutput = new javax.swing.JButton();
        jPanel5 = new javax.swing.JPanel();
        jScrollPane1 = new javax.swing.JScrollPane();
        simulationOutput = new javax.swing.JTextArea();
        runSimulation = new javax.swing.JButton();
        saveSimulOutput = new javax.swing.JButton();
        loadOutput = new javax.swing.JButton();
        loadContTrace = new javax.swing.JButton();
        loadDiscTrace = new javax.swing.JButton();
        clearSimulOutput = new javax.swing.JButton();
        loadInitTraceButton = new javax.swing.JButton();
        stopSimulationButton = new javax.swing.JButton();
        searchTextField = new javax.swing.JTextField();
        jPanel8 = new javax.swing.JPanel();
        runDyngraphButton = new javax.swing.JButton();
        saveTrajToFileButton = new javax.swing.JButton();
        closeCurveWindowsButton = new javax.swing.JButton();
        loadTrajToFileButton = new javax.swing.JButton();
        saveDynJac = new javax.swing.JButton();
        loadDynJac = new javax.swing.JButton();
        jLabel4 = new javax.swing.JLabel();
        jLabel8 = new javax.swing.JLabel();
        ssaButton1 = new javax.swing.JButton();
        ssaDirectory = new javax.swing.JTextField();
        loadSSADir = new javax.swing.JButton();
        ssaBasenameLabel = new javax.swing.JLabel();
        ssaBasename = new javax.swing.JTextField();
        ssaTimeLabel = new javax.swing.JLabel();
        ssaTime = new javax.swing.JTextField();
        ssaEngineNote = new javax.swing.JLabel();
        jPanel3 = new javax.swing.JPanel();
        jScrollPane2 = new javax.swing.JScrollPane();
        codegenPane = new javax.swing.JTextArea();
        loadCodegenFiles = new javax.swing.JButton();
        execCodegen = new javax.swing.JButton();
        displayCGfiles = new javax.swing.JButton();
        saveCGFiles = new javax.swing.JButton();
        Compile = new javax.swing.JButton();
        savedynsim = new javax.swing.JButton();
        menuBar = new javax.swing.JMenuBar();
        fileMenu = new javax.swing.JMenu();
        saveConfigMenuItem = new javax.swing.JMenuItem();
        loadConfigMenuItem = new javax.swing.JMenuItem();
        openExamplesMenuItem = new javax.swing.JMenuItem();
        exitMenuItem = new javax.swing.JMenuItem();
        toolsMenu = new javax.swing.JMenu();
        loadExtSimButton = new javax.swing.JMenuItem();
        closeCurveWindowsMenuItem = new javax.swing.JMenuItem();
        helpMenu = new javax.swing.JMenu();
        showChangeLogButton = new javax.swing.JMenuItem();
        showUserGuideButton = new javax.swing.JMenuItem();
        checkUpdateButton = new javax.swing.JMenuItem();
        showAboutBox = new javax.swing.JMenuItem();

        fileChooser.setName("fileChooser"); // NOI18N

        aboutBox.setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        aboutBox.setTitle("About");
        aboutBox.setName("aboutBox"); // NOI18N

        logo.setName("logo"); // NOI18N



        versionLabel.setText("<html><b>Version:</b> 1.0</html>");
        versionLabel.setName("versionLabel"); // NOI18N

        jLabel5.setText("<html><b>Creators:</b> Petros Aristidou and Thierry Van Cutsem</html>");
        jLabel5.setName("jLabel5"); // NOI18N

        webpageLabel.setText("<html><b>Webpage:</b> <a href=\"https://stepss.sps-lab.org/\">https://stepss.sps-lab.org/</a></html>");
        webpageLabel.setName("webpageLabel"); // NOI18N
        webpageLabel.addMouseListener(new java.awt.event.MouseAdapter() {
            public void mouseClicked(java.awt.event.MouseEvent evt) {
                webpageLabelMouseClicked(evt);
            }
        });

        showApacheLicenseButton.setText("Apache");
        showApacheLicenseButton.setName("showApacheLicenseButton"); // NOI18N
        showApacheLicenseButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                showApacheLicenseButtonActionPerformed(evt);
            }
        });

        showKLULicenseButton.setText("KLU solver");
        showKLULicenseButton.setName("showKLULicenseButton"); // NOI18N
        showKLULicenseButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                showKLULicenseButtonActionPerformed(evt);
            }
        });

        versionLabel1.setText("<html><b>Third party licenses:</b></html>");
        versionLabel1.setName("versionLabel1"); // NOI18N

        showRAMSESLicenseButton.setText("RAMSES");
        showRAMSESLicenseButton.setName("showRAMSESLicenseButton"); // NOI18N
        showRAMSESLicenseButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                showRAMSESLicenseButtonActionPerformed(evt);
            }
        });

        showPFCLicenseButton.setText("Helios");
        showPFCLicenseButton.setName("showPFCLicenseButton"); // NOI18N
        showPFCLicenseButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                showPFCLicenseButtonActionPerformed(evt);
            }
        });

        showCODEGENLicenseButton.setText("CODEGEN");
        showCODEGENLicenseButton.setName("showCODEGENLicenseButton"); // NOI18N
        showCODEGENLicenseButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                showCODEGENLicenseButtonActionPerformed(evt);
            }
        });

        versionLabel2.setText("<html><b>Licenses:</b></html>");
        versionLabel2.setName("versionLabel2"); // NOI18N

        javax.swing.GroupLayout aboutBoxLayout = new javax.swing.GroupLayout(aboutBox.getContentPane());
        aboutBox.getContentPane().setLayout(aboutBoxLayout);
        aboutBoxLayout.setHorizontalGroup(
            aboutBoxLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(aboutBoxLayout.createSequentialGroup()
                .addContainerGap()
                .addGroup(aboutBoxLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(logo)
                    .addComponent(versionLabel)
                    .addComponent(jLabel5)
                    .addComponent(webpageLabel)
                    .addGroup(aboutBoxLayout.createSequentialGroup()
                        .addGroup(aboutBoxLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addGroup(aboutBoxLayout.createSequentialGroup()
                                .addGroup(aboutBoxLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                    .addGroup(aboutBoxLayout.createSequentialGroup()
                                        .addComponent(showKLULicenseButton)
                                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                        .addComponent(showApacheLicenseButton))
                                    .addComponent(versionLabel1)))
                            .addGroup(aboutBoxLayout.createSequentialGroup()
                                .addGroup(aboutBoxLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                    .addGroup(aboutBoxLayout.createSequentialGroup()
                                        .addComponent(showRAMSESLicenseButton)
                                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                        .addComponent(showPFCLicenseButton)
                                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                        .addComponent(showCODEGENLicenseButton))
                                    .addComponent(versionLabel2))))
                        .addGap(0, 0, Short.MAX_VALUE)))
                .addContainerGap())
        );
        aboutBoxLayout.setVerticalGroup(
            aboutBoxLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(aboutBoxLayout.createSequentialGroup()
                .addContainerGap()
                .addComponent(logo, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(18, 18, 18)
                .addComponent(versionLabel, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(jLabel5, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(webpageLabel, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(18, 18, 18)
                .addComponent(versionLabel2, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addGroup(aboutBoxLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(showRAMSESLicenseButton)
                    .addComponent(showPFCLicenseButton)
                    .addComponent(showCODEGENLicenseButton))
                .addGap(18, 18, 18)
                .addComponent(versionLabel1, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(aboutBoxLayout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(showApacheLicenseButton)
                    .addComponent(showKLULicenseButton))
                .addContainerGap(javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
        );

        setDefaultCloseOperation(javax.swing.WindowConstants.DO_NOTHING_ON_CLOSE);
        setTitle("STEPSS");
        setName("Form"); // NOI18N
        addWindowListener(new java.awt.event.WindowAdapter() {
            public void windowClosing(java.awt.event.WindowEvent evt) {
                formWindowClosing(evt);
            }
        });

        jPanel1.setName("jPanel1"); // NOI18N

        jTabbedPane1.setName("jTabbedPane1"); // NOI18N

        jPanel2.setName("jPanel2"); // NOI18N

        loadData1.setText("Load file");
        loadData1.setToolTipText("Click to load a data file of the network.");
        loadData1.setName("loadData1"); // NOI18N
        loadData1.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadData1ActionPerformed(evt);
            }
        });

        fileData1.setEditable(false);
        fileData1.setMinimumSize(new java.awt.Dimension(0, 24));
        fileData1.setName("fileData1"); // NOI18N

        fileData2.setEditable(false);
        fileData2.setMinimumSize(new java.awt.Dimension(0, 24));
        fileData2.setName("fileData2"); // NOI18N

        loadData2.setText("Load file");
        loadData2.setToolTipText("Click to load a data file of the network.");
        loadData2.setName("loadData2"); // NOI18N
        loadData2.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadData2ActionPerformed(evt);
            }
        });

        fileData3.setEditable(false);
        fileData3.setMinimumSize(new java.awt.Dimension(0, 24));
        fileData3.setName("fileData3"); // NOI18N

        loadData3.setText("Load file");
        loadData3.setToolTipText("Click to load a data file of the network.");
        loadData3.setName("loadData3"); // NOI18N
        loadData3.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadData3ActionPerformed(evt);
            }
        });

        fileData4.setEditable(false);
        fileData4.setMinimumSize(new java.awt.Dimension(0, 24));
        fileData4.setName("fileData4"); // NOI18N

        loadData4.setText("Load file");
        loadData4.setToolTipText("Click to load a data file of the network.");
        loadData4.setName("loadData4"); // NOI18N
        loadData4.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadData4ActionPerformed(evt);
            }
        });

        jLabel1.setText("<html><b>System data files</b> (required)</html>");
        jLabel1.setName("jLabel1"); // NOI18N

        clearDataFiles.setText("Clear files");
        clearDataFiles.setToolTipText("Empties every row on this tab: the ten data files, the disturbance file and the one-line diagram.");
        clearDataFiles.setName("clearDataFiles"); // NOI18N
        clearDataFiles.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                clearDataFilesActionPerformed(evt);
            }
        });

        fileData5.setEditable(false);
        fileData5.setMinimumSize(new java.awt.Dimension(0, 24));
        fileData5.setName("fileData5"); // NOI18N

        loadData5.setText("Load file");
        loadData5.setToolTipText("Click to load a data file of the network.");
        loadData5.setName("loadData5"); // NOI18N
        loadData5.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadData5ActionPerformed(evt);
            }
        });

        nppData1Button.setName("nppData1Button"); // NOI18N
        nppData1Button.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                nppData1ButtonActionPerformed(evt);
            }
        });

        nppData2Button.setName("nppData2Button"); // NOI18N
        nppData2Button.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                nppData2ButtonActionPerformed(evt);
            }
        });

        nppData3Button.setName("nppData3Button"); // NOI18N
        nppData3Button.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                nppData3ButtonActionPerformed(evt);
            }
        });

        nppData4Button.setName("nppData4Button"); // NOI18N
        nppData4Button.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                nppData4ButtonActionPerformed(evt);
            }
        });

        nppData5Button.setName("nppData5Button"); // NOI18N
        nppData5Button.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                nppData5ButtonActionPerformed(evt);
            }
        });

        nppDstButton.setName("nppDstButton"); // NOI18N
        nppDstButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                nppDstButtonActionPerformed(evt);
            }
        });

        fileDist.setEditable(false);
        fileDist.setMinimumSize(new java.awt.Dimension(0, 24));
        fileDist.setName("fileDist"); // NOI18N

        loadDist.setText("Load file");
        loadDist.setToolTipText("Click to load the disturbance file with the description of the fault to be simulated.");
        loadDist.setName("loadDist"); // NOI18N
        loadDist.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadDistActionPerformed(evt);
            }
        });

        jLabel9.setText("<html><b>Disturbance file</b> (optional)</html>");
        jLabel9.setName("jLabel9"); // NOI18N

        loadData6.setText("Load file");
        loadData6.setToolTipText("Click to load a data file of the network.");
        loadData6.setName("loadData6"); // NOI18N
        loadData6.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadData6ActionPerformed(evt);
            }
        });

        fileData6.setEditable(false);
        fileData6.setMinimumSize(new java.awt.Dimension(0, 24));
        fileData6.setName("fileData6"); // NOI18N

        nppData6Button.setName("nppData6Button"); // NOI18N
        nppData6Button.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                nppData6ButtonActionPerformed(evt);
            }
        });

        loadData7.setText("Load file");
        loadData7.setToolTipText("Click to load a data file of the network.");
        loadData7.setName("loadData7"); // NOI18N
        loadData7.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadData7ActionPerformed(evt);
            }
        });

        fileData7.setEditable(false);
        fileData7.setMinimumSize(new java.awt.Dimension(0, 24));
        fileData7.setName("fileData7"); // NOI18N

        nppData7Button.setName("nppData7Button"); // NOI18N
        nppData7Button.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                nppData7ButtonActionPerformed(evt);
            }
        });

        loadData8.setText("Load file");
        loadData8.setToolTipText("Click to load a data file of the network.");
        loadData8.setName("loadData8"); // NOI18N
        loadData8.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadData8ActionPerformed(evt);
            }
        });

        fileData8.setEditable(false);
        fileData8.setMinimumSize(new java.awt.Dimension(0, 24));
        fileData8.setName("fileData8"); // NOI18N

        nppData8Button.setName("nppData8Button"); // NOI18N
        nppData8Button.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                nppData8ButtonActionPerformed(evt);
            }
        });

        loadData9.setText("Load file");
        loadData9.setToolTipText("Click to load a data file of the network.");
        loadData9.setName("loadData9"); // NOI18N
        loadData9.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadData9ActionPerformed(evt);
            }
        });

        fileData9.setEditable(false);
        fileData9.setMinimumSize(new java.awt.Dimension(0, 24));
        fileData9.setName("fileData9"); // NOI18N

        nppData9Button.setName("nppData9Button"); // NOI18N
        nppData9Button.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                nppData9ButtonActionPerformed(evt);
            }
        });

        fileData10.setEditable(false);
        fileData10.setMinimumSize(new java.awt.Dimension(0, 24));
        fileData10.setName("fileData10"); // NOI18N

        nppData10Button.setName("nppData10Button"); // NOI18N
        nppData10Button.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                nppData10ButtonActionPerformed(evt);
            }
        });

        javax.swing.GroupLayout jPanel2Layout = new javax.swing.GroupLayout(jPanel2);
        jPanel2.setLayout(jPanel2Layout);
        jPanel2Layout.setHorizontalGroup(
            jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel2Layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel2Layout.createSequentialGroup()
                        .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addComponent(jLabel1, javax.swing.GroupLayout.DEFAULT_SIZE, 1849, Short.MAX_VALUE)
                            .addGroup(jPanel2Layout.createSequentialGroup()
                                .addComponent(loadData5)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(fileData5, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
                            .addGroup(jPanel2Layout.createSequentialGroup()
                                .addComponent(loadData3)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(fileData3, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
                            .addGroup(jPanel2Layout.createSequentialGroup()
                                .addComponent(loadData4)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(fileData4, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)))
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addComponent(nppData3Button, javax.swing.GroupLayout.Alignment.TRAILING, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE)
                            .addComponent(nppData4Button, javax.swing.GroupLayout.Alignment.TRAILING, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE)
                            .addComponent(nppData5Button, javax.swing.GroupLayout.Alignment.TRAILING, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE)))
                    .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, jPanel2Layout.createSequentialGroup()
                        .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addComponent(loadData1)
                            .addComponent(loadData2))
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addComponent(fileData2, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                            .addComponent(fileData1, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
                        .addGap(12, 12, 12)
                        .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addComponent(nppData1Button, javax.swing.GroupLayout.Alignment.TRAILING, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE)
                            .addComponent(nppData2Button, javax.swing.GroupLayout.Alignment.TRAILING, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE)))
                    .addComponent(jLabel9, javax.swing.GroupLayout.DEFAULT_SIZE, 1890, Short.MAX_VALUE)
                    .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, jPanel2Layout.createSequentialGroup()
                        .addComponent(loadData6)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(fileData6, javax.swing.GroupLayout.DEFAULT_SIZE, 1763, Short.MAX_VALUE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(nppData6Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addGroup(jPanel2Layout.createSequentialGroup()
                        .addComponent(loadData7)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(fileData7, javax.swing.GroupLayout.DEFAULT_SIZE, 1763, Short.MAX_VALUE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(nppData7Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addGroup(jPanel2Layout.createSequentialGroup()
                        .addComponent(loadData8)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(fileData8, javax.swing.GroupLayout.DEFAULT_SIZE, 1763, Short.MAX_VALUE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(nppData8Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addGroup(jPanel2Layout.createSequentialGroup()
                        .addComponent(loadDist)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(fileDist, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(nppDstButton, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addGroup(jPanel2Layout.createSequentialGroup()
                        .addComponent(loadData9)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addGroup(jPanel2Layout.createSequentialGroup()
                                .addComponent(fileData10, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(nppData10Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                            .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, jPanel2Layout.createSequentialGroup()
                                .addComponent(fileData9, javax.swing.GroupLayout.DEFAULT_SIZE, 1763, Short.MAX_VALUE)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(nppData9Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))))
                    .addGroup(jPanel2Layout.createSequentialGroup()
                        .addComponent(clearDataFiles)
                        .addGap(0, 0, Short.MAX_VALUE)))
                .addContainerGap())
        );
        jPanel2Layout.setVerticalGroup(
            jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel2Layout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jLabel1, javax.swing.GroupLayout.PREFERRED_SIZE, 23, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(9, 9, 9)
                .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                    .addComponent(nppData1Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(loadData1, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addComponent(fileData1, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                        .addComponent(loadData2)
                        .addComponent(fileData2, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addComponent(nppData2Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                        .addComponent(loadData3)
                        .addComponent(fileData3, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addComponent(nppData3Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                        .addComponent(loadData4)
                        .addComponent(fileData4, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addComponent(nppData4Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                        .addComponent(loadData5)
                        .addComponent(fileData5, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addComponent(nppData5Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                        .addComponent(loadData6)
                        .addComponent(fileData6, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addComponent(nppData6Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                        .addComponent(loadData7)
                        .addComponent(fileData7, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addComponent(nppData7Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                        .addComponent(loadData8)
                        .addComponent(fileData8, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addComponent(nppData8Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                        .addComponent(loadData9)
                        .addComponent(fileData9, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                    .addComponent(nppData9Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(fileData10, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(nppData10Button, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addGap(18, 18, 18)
                .addComponent(jLabel9, javax.swing.GroupLayout.PREFERRED_SIZE, 23, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(nppDstButton, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addGroup(jPanel2Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                        .addComponent(loadDist)
                        .addComponent(fileDist, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED, 422, Short.MAX_VALUE)
                .addComponent(clearDataFiles)
                .addContainerGap())
        );

        jTabbedPane1.addTab("System Data", jPanel2);

        jPanel4.setName("jPanel4"); // NOI18N

        clearObsFileButton.setText("Clear files");
        clearObsFileButton.setToolTipText("<html>Empties the whole tab: the three runtime rows, the four recording checkboxes,<br>\nthe observables file, and anything chosen in the dialog.</html>");
        clearObsFileButton.setName("clearObsFileButton"); // NOI18N
        clearObsFileButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                clearObsFileButtonActionPerformed(evt);
            }
        });

        saveOutputTrajButton.setText("Save output trajectory");
        saveOutputTrajButton.setToolTipText("<html>Click to save the trajectories of certain observables during the simulation. <br>\nThese observables need to be specified in a file and loaded below, or built with Show observable dialog.</html>");
        saveOutputTrajButton.setName("saveOutputTrajButton"); // NOI18N
        saveOutputTrajButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                saveOutputTrajButtonActionPerformed(evt);
            }
        });

        loadObsButton.setText("Load file");
        loadObsButton.setToolTipText("<html>Click to load the file listing the observables saved during the simulation.<br><br>\nOne request per line: a type, then the equipment's name, or * for every one of that type.<br>\nThe eight types are BUS, SHUNT, IMPLOAD, BRANCH, SYNC, INJEC, TWOP and DCTL.<br><br>\nFor example:<br><br>\nBUS b7<br>\nSYNC g1<br>\nSYNC g2<br>\nBRANCH *<br><br>\nBUS-REC and BRANCH-CUR record rectangular voltages and currents instead.<br>\nThe ? beside this row opens the full reference.</html>");
        loadObsButton.setName("loadObsButton"); // NOI18N
        loadObsButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadObsButtonActionPerformed(evt);
            }
        });

        fileObs.setEditable(false);
        fileObs.setName("fileObs"); // NOI18N

        jLabel10.setText("<html><b>Observables file</b> (required when a trajectory is saved)</html>");
        jLabel10.setName("jLabel10"); // NOI18N

        saveInitButton.setText("Save initialization data");
        saveInitButton.setToolTipText("<html>Activate to write the settings, the comments and the initialization data to init.trace. <br>\nUseful for debugging reasons.</html>");
        saveInitButton.setName("saveInitButton"); // NOI18N

        observFileWizButton.setText("Show observable dialog");
        observFileWizButton.setToolTipText("Builds an observables file by picking equipment from the case, instead of writing one by hand.");
        observFileWizButton.setName("observFileWizButton"); // NOI18N
        observFileWizButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                observFileWizButtonActionPerformed(evt);
            }
        });

        jPanel7.setVisible(false);
        jPanel7.setName("jPanel7"); // NOI18N
        jPanel7.setLayout(new java.awt.GridBagLayout());

        runtimeObsType.setToolTipText("<html>Click to choose the kind of observable you want to see in run-time during the simulation</html>");
        runtimeObsType.setName("runtimeObsType"); // NOI18N

        runtimeObsName.setToolTipText("<html>Here you clarify the name of the equipment you want to observe. For example:<br>\n1) if you selected Bus Voltage as the type of observable, here you should put the name of the bus.<br>\n2) if you selected Machine Speed or Center of Inertia as the type of observable, here you should put the name of the synchronous machine.<br>\n3) if you selected Wall Time as the type of observable, here you should put RT, as it will plot wall time VS Simulation time.<br>\n4) if you selected Injector Observable or Two-port injector Observable, put two names: the equipment, then the observable within its model, separated by a space.</html>");
        runtimeObsName.setName("runtimeObsName"); // NOI18N

        jLabel30.setText("<html><b>Runtime observables</b></html>");
        jLabel30.setName("jLabel30"); // NOI18N

        nppObsButton.setName("nppObsButton"); // NOI18N
        nppObsButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                nppObsButtonActionPerformed(evt);
            }
        });

        saveContTrace.setText("Save continuous trace");
        saveContTrace.setToolTipText("<html>Activate to record how the Newton solver converged at each step, in cont.trace. <br>\nUseful for debugging, and it can slow the simulation down.</html>");
        saveContTrace.setName("saveContTrace"); // NOI18N

        saveDiscTrace.setSelected(true);
        saveDiscTrace.setText("Save discrete trace");
        saveDiscTrace.setToolTipText("<html>Activate to record the discrete events in disc.trace: the switching in the disturbance file, <br>\nthe discrete controllers, and the discrete variables of injector, torque, exciter and two-port models.</html>");
        saveDiscTrace.setName("saveDiscTrace"); // NOI18N

        runtimeObsType1.setToolTipText("<html>Click to choose the kind of observable you want to see in run-time during the simulation</html>");
        runtimeObsType1.setName("runtimeObsType1"); // NOI18N

        runtimeObsName1.setToolTipText("<html>Here you clarify the name of the equipment you want to observe. For example:<br>\n1) if you selected Bus Voltage as the type of observable, here you should put the name of the bus.<br>\n2) if you selected Machine Speed or Center of Inertia as the type of observable, here you should put the name of the synchronous machine.<br>\n3) if you selected Wall Time as the type of observable, here you should put RT, as it will plot wall time VS Simulation time.<br>\n4) if you selected Injector Observable or Two-port injector Observable, put two names: the equipment, then the observable within its model, separated by a space.</html>");
        runtimeObsName1.setName("runtimeObsName1"); // NOI18N

        runtimeObsType2.setToolTipText("<html>Click to choose the kind of observable you want to see in run-time during the simulation</html>");
        runtimeObsType2.setName("runtimeObsType2"); // NOI18N

        runtimeObsName2.setToolTipText("<html>Here you clarify the name of the equipment you want to observe. For example:<br>\n1) if you selected Bus Voltage as the type of observable, here you should put the name of the bus.<br>\n2) if you selected Machine Speed or Center of Inertia as the type of observable, here you should put the name of the synchronous machine.<br>\n3) if you selected Wall Time as the type of observable, here you should put RT, as it will plot wall time VS Simulation time.<br>\n4) if you selected Injector Observable or Two-port injector Observable, put two names: the equipment, then the observable within its model, separated by a space.</html>");
        runtimeObsName2.setName("runtimeObsName2"); // NOI18N

        javax.swing.GroupLayout jPanel4Layout = new javax.swing.GroupLayout(jPanel4);
        jPanel4.setLayout(jPanel4Layout);
        jPanel4Layout.setHorizontalGroup(
            jPanel4Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel4Layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(jPanel4Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel4Layout.createSequentialGroup()
                        .addGroup(jPanel4Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, jPanel4Layout.createSequentialGroup()
                                .addGroup(jPanel4Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                                    .addComponent(jLabel10)
                                    .addComponent(jLabel30)
                                    .addGroup(jPanel4Layout.createSequentialGroup()
                                        .addComponent(runtimeObsType, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                        .addComponent(runtimeObsName, javax.swing.GroupLayout.PREFERRED_SIZE, 337, javax.swing.GroupLayout.PREFERRED_SIZE)
                                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                        .addComponent(saveContTrace))
                                    .addGroup(jPanel4Layout.createSequentialGroup()
                                        .addComponent(loadObsButton)
                                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                        .addComponent(fileObs, javax.swing.GroupLayout.DEFAULT_SIZE, 1763, Short.MAX_VALUE)))
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(nppObsButton, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE))
                            .addGroup(jPanel4Layout.createSequentialGroup()
                                .addComponent(runtimeObsType2, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                .addComponent(runtimeObsName2, javax.swing.GroupLayout.PREFERRED_SIZE, 337, javax.swing.GroupLayout.PREFERRED_SIZE)
                                .addGap(0, 0, Short.MAX_VALUE)))
                        .addContainerGap())
                    .addGroup(jPanel4Layout.createSequentialGroup()
                        .addGroup(jPanel4Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addGroup(jPanel4Layout.createSequentialGroup()
                                .addComponent(runtimeObsType1, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                .addComponent(runtimeObsName1, javax.swing.GroupLayout.PREFERRED_SIZE, 337, javax.swing.GroupLayout.PREFERRED_SIZE)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                .addComponent(saveDiscTrace))
                            .addGroup(jPanel4Layout.createSequentialGroup()
                                .addComponent(saveOutputTrajButton)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                .addComponent(saveInitButton))
                            .addComponent(observFileWizButton)
                            .addComponent(jPanel7, javax.swing.GroupLayout.PREFERRED_SIZE, 988, javax.swing.GroupLayout.PREFERRED_SIZE)
                            .addComponent(clearObsFileButton))
                        .addGap(0, 0, Short.MAX_VALUE))))
        );
        jPanel4Layout.setVerticalGroup(
            jPanel4Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel4Layout.createSequentialGroup()
                .addGap(14, 14, 14)
                .addComponent(jLabel30, javax.swing.GroupLayout.PREFERRED_SIZE, 23, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(jPanel4Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(runtimeObsType, javax.swing.GroupLayout.PREFERRED_SIZE, 20, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addGroup(jPanel4Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                        .addComponent(runtimeObsName, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addComponent(saveContTrace)))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addGroup(jPanel4Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(runtimeObsName1, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(runtimeObsType1, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(saveDiscTrace))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addGroup(jPanel4Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(runtimeObsName2, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(runtimeObsType2, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addGroup(jPanel4Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(saveOutputTrajButton)
                    .addComponent(saveInitButton))
                .addGap(9, 9, 9)
                .addComponent(jLabel10, javax.swing.GroupLayout.PREFERRED_SIZE, 23, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(2, 2, 2)
                .addGroup(jPanel4Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                    .addComponent(loadObsButton, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addComponent(nppObsButton, javax.swing.GroupLayout.Alignment.TRAILING, javax.swing.GroupLayout.PREFERRED_SIZE, 27, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(fileObs, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addGap(28, 28, 28)
                .addComponent(observFileWizButton)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addComponent(jPanel7, javax.swing.GroupLayout.PREFERRED_SIZE, 187, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED, 394, Short.MAX_VALUE)
                .addComponent(clearObsFileButton)
                .addContainerGap())
        );

        jTabbedPane1.addTab("Observables", jPanel4);

        jPanel6.setName("jPanel6"); // NOI18N

        jScrollPane3.setName("jScrollPane3"); // NOI18N

        pfcPane.setColumns(20);
        pfcPane.setRows(5);
        pfcPane.setName("pfcPane"); // NOI18N
        jScrollPane3.setViewportView(pfcPane);

        runPF.setText("Run power flow");
        runPF.setToolTipText("Solves the power flow with Helios, giving the operating point the dynamic simulation starts from.");
        runPF.setName("runPF"); // NOI18N
        runPF.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                runPFActionPerformed(evt);
            }
        });

        loadBusOverview.setText("Bus overview");
        loadBusOverview.setToolTipText("<html>Shows the solved bus voltages and angles in the pane above.<br>\nRead back from in_net.res.</html>");
        loadBusOverview.setEnabled(false);
        loadBusOverview.setName("loadBusOverview"); // NOI18N
        loadBusOverview.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadBusOverviewActionPerformed(evt);
            }
        });

        loadFlows.setText("Branch flows");
        loadFlows.setToolTipText("<html>Click to see the branch flow table.<br>\nP and Q at each end, losses, and loading as a percentage of rated MVA.</html>");
        loadFlows.setEnabled(false);
        loadFlows.setName("loadFlows"); // NOI18N
        loadFlows.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadFlowsActionPerformed(evt);
            }
        });

        loadLFRESV2DAT.setText("Add Helios results to data");
        loadLFRESV2DAT.setToolTipText("<html>Puts this run's in_volt_trfo.dat into system data row 10.<br>\nThe dynamic simulation then starts from the operating point just solved.</html>");
        loadLFRESV2DAT.setEnabled(false);
        loadLFRESV2DAT.setName("loadLFRESV2DAT"); // NOI18N
        loadLFRESV2DAT.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadLFRESV2DATActionPerformed(evt);
            }
        });

        savePFSolution.setText("Save power flow solution");
        savePFSolution.setToolTipText("<html>Click to keep this run's in_volt_trfo.dat.<br>\nThe next power flow overwrites the one in the temporary directory; a saved copy can be loaded as a data file later.</html>");
        savePFSolution.setEnabled(false);
        savePFSolution.setName("savePFSolution"); // NOI18N
        savePFSolution.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                savePFSolutionActionPerformed(evt);
            }
        });

        loadGens.setText("Generators & SVCs");
        loadGens.setToolTipText("<html>Shows generator and SVC output against their limits, in the pane above.<br>\nRead back from in_gen.res and in_svc.res.</html>");
        loadGens.setEnabled(false);
        loadGens.setName("loadGens"); // NOI18N
        loadGens.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadGensActionPerformed(evt);
            }
        });

        loadTrfos.setText("Adjustable transformers");
        loadTrfos.setToolTipText("<html>Shows the transformer ratios in the pane above, including any Helios adjusted.<br>\nRead back from in_trfo.res.</html>");
        loadTrfos.setEnabled(false);
        loadTrfos.setName("loadTrfos"); // NOI18N
        loadTrfos.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadTrfosActionPerformed(evt);
            }
        });

        loadPow.setText("Global power balance");
        loadPow.setToolTipText("<html>Shows generation, load, shunts and network losses in the pane above.<br>\nRead back from in_bal.res.</html>");
        loadPow.setEnabled(false);
        loadPow.setName("loadPow"); // NOI18N
        loadPow.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadPowActionPerformed(evt);
            }
        });

        clearPFCOutput.setText("Clear all");
        clearPFCOutput.setToolTipText("Click to clear the above pane.");
        clearPFCOutput.setEnabled(false);
        clearPFCOutput.setName("clearPFCOutput"); // NOI18N
        clearPFCOutput.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                clearPFCOutputActionPerformed(evt);
            }
        });

        javax.swing.GroupLayout jPanel6Layout = new javax.swing.GroupLayout(jPanel6);
        jPanel6.setLayout(jPanel6Layout);
        jPanel6Layout.setHorizontalGroup(
            jPanel6Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel6Layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(jPanel6Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(jScrollPane3)
                    .addGroup(jPanel6Layout.createSequentialGroup()
                        .addComponent(runPF)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(loadLFRESV2DAT)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(savePFSolution)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(loadBusOverview)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(loadFlows)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(loadGens)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(loadTrfos, javax.swing.GroupLayout.PREFERRED_SIZE, 162, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(loadPow)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(clearPFCOutput)
                        .addGap(0, 945, Short.MAX_VALUE)))
                .addContainerGap())
        );
        jPanel6Layout.setVerticalGroup(
            jPanel6Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel6Layout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jScrollPane3, javax.swing.GroupLayout.DEFAULT_SIZE, 845, Short.MAX_VALUE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addGroup(jPanel6Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(runPF, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addComponent(loadLFRESV2DAT)
                    .addComponent(savePFSolution)
                    .addComponent(loadBusOverview)
                    .addComponent(loadFlows)
                    .addComponent(loadGens)
                    .addComponent(loadTrfos)
                    .addComponent(loadPow)
                    .addComponent(clearPFCOutput))
                .addGap(17, 17, 17))
        );

        jTabbedPane1.addTab("Power Flow Simulation", jPanel6);

        jPanel5.setName("jPanel5"); // NOI18N

        jScrollPane1.setName("jScrollPane1"); // NOI18N

        simulationOutput.setEditable(false);
        simulationOutput.setColumns(20);
        simulationOutput.setRows(5);
        simulationOutput.setName("simulationOutput"); // NOI18N
        jScrollPane1.setViewportView(simulationOutput);

        runSimulation.setText("Run dynamic simulation");
        runSimulation.setToolTipText("Click to run the simulation.");
        runSimulation.setName("runSimulation"); // NOI18N
        runSimulation.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                runSimulationActionPerformed(evt);
            }
        });

        saveSimulOutput.setText("Save current output");
        saveSimulOutput.setToolTipText("Click to save the information shown above to a txt file.");
        saveSimulOutput.setEnabled(false);
        saveSimulOutput.setName("saveSimulOutput"); // NOI18N
        saveSimulOutput.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                saveSimulOutputActionPerformed(evt);
            }
        });

        loadOutput.setText("Load output");
        loadOutput.setToolTipText("Click to load the output of the simulation.");
        loadOutput.setEnabled(false);
        loadOutput.setName("loadOutput"); // NOI18N
        loadOutput.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadOutputActionPerformed(evt);
            }
        });

        loadContTrace.setText("Load continuous trace");
        loadContTrace.setToolTipText("<html>Click to see the continuous trace of the simulation.<br>\nThis involves a detailed view on the Newton iterations and the time-step evolution.</html>");
        loadContTrace.setEnabled(false);
        loadContTrace.setName("loadContTrace"); // NOI18N
        loadContTrace.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadContTraceActionPerformed(evt);
            }
        });

        loadDiscTrace.setText("Load discrete trace");
        loadDiscTrace.setToolTipText("<html>Click to see the discrete trace of the simulation.<br>\nThis involves a detailed view on the discrete changes happening during the simulation.</html>");
        loadDiscTrace.setEnabled(false);
        loadDiscTrace.setName("loadDiscTrace"); // NOI18N
        loadDiscTrace.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadDiscTraceActionPerformed(evt);
            }
        });

        clearSimulOutput.setText("Clear all");
        clearSimulOutput.setToolTipText("Click to clear the above pane.");
        clearSimulOutput.setEnabled(false);
        clearSimulOutput.setName("clearSimulOutput"); // NOI18N
        clearSimulOutput.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                clearSimulOutputActionPerformed(evt);
            }
        });

        loadInitTraceButton.setText("Load initialization");
        loadInitTraceButton.setToolTipText("<html>Click to see the initialization data of the simulation.<br>\nThis involves a detailed view of the initial state of the simulation.</html>");
        loadInitTraceButton.setEnabled(false);
        loadInitTraceButton.setName("loadInitTraceButton"); // NOI18N
        loadInitTraceButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadInitTraceButtonActionPerformed(evt);
            }
        });

        stopSimulationButton.setText("Stop simulation");
        stopSimulationButton.setToolTipText("Click to end the simulation before reaching the horizon (as defined in the disturbance file).");
        stopSimulationButton.setEnabled(false);
        stopSimulationButton.setName("stopSimulationButton"); // NOI18N
        stopSimulationButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                stopSimulationButtonActionPerformed(evt);
            }
        });

        searchTextField.setText("Search...");
        searchTextField.setToolTipText("<html>Finds text in the pane above.<br>\nEnter highlights the next match, and starts again from the top once there are no more.</html>");
        searchTextField.setName("searchTextField"); // NOI18N
        searchTextField.addFocusListener(new java.awt.event.FocusAdapter() {
            public void focusGained(java.awt.event.FocusEvent evt) {
                searchTextFieldFocusGained(evt);
            }
            public void focusLost(java.awt.event.FocusEvent evt) {
                searchTextFieldFocusLost(evt);
            }
        });
        searchTextField.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                searchTextFieldActionPerformed(evt);
            }
        });

        javax.swing.GroupLayout jPanel5Layout = new javax.swing.GroupLayout(jPanel5);
        jPanel5.setLayout(jPanel5Layout);
        jPanel5Layout.setHorizontalGroup(
            jPanel5Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel5Layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(jPanel5Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                    .addComponent(saveSimulOutput, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addComponent(loadOutput, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addGroup(jPanel5Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                    .addComponent(loadContTrace, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                    .addComponent(runSimulation))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(jPanel5Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(stopSimulationButton)
                    .addGroup(jPanel5Layout.createSequentialGroup()
                        .addComponent(loadDiscTrace)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addComponent(loadInitTraceButton)))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addGroup(jPanel5Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                    .addComponent(searchTextField)
                    .addComponent(clearSimulOutput, javax.swing.GroupLayout.PREFERRED_SIZE, 151, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addContainerGap(1142, Short.MAX_VALUE))
            .addComponent(jScrollPane1)
        );
        jPanel5Layout.setVerticalGroup(
            jPanel5Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, jPanel5Layout.createSequentialGroup()
                .addComponent(jScrollPane1, javax.swing.GroupLayout.DEFAULT_SIZE, 836, Short.MAX_VALUE)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addGroup(jPanel5Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel5Layout.createSequentialGroup()
                        .addGroup(jPanel5Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING, false)
                            .addComponent(saveSimulOutput, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                            .addComponent(searchTextField))
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(jPanel5Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                            .addComponent(loadOutput)
                            .addComponent(clearSimulOutput, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)))
                    .addGroup(jPanel5Layout.createSequentialGroup()
                        .addGroup(jPanel5Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                            .addComponent(runSimulation, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                            .addComponent(stopSimulationButton))
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                        .addGroup(jPanel5Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                            .addComponent(loadContTrace)
                            .addComponent(loadDiscTrace)
                            .addComponent(loadInitTraceButton))))
                .addContainerGap())
        );

        jTabbedPane1.addTab("Dynamic Simulation", jPanel5);

        jPanel8.setEnabled(false);
        jPanel8.setName("jPanel8"); // NOI18N

        runDyngraphButton.setText("Extract curves");
        runDyngraphButton.setToolTipText("Click to initiate dialog for selecting the observables you want to plot.");
        runDyngraphButton.setEnabled(false);
        runDyngraphButton.setName("runDyngraphButton"); // NOI18N
        runDyngraphButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                runDyngraphButtonActionPerformed(evt);
            }
        });

        saveTrajToFileButton.setText("Save current trajectory");
        saveTrajToFileButton.setToolTipText("Click to save the trajectory file of the last simulation.");
        saveTrajToFileButton.setEnabled(false);
        saveTrajToFileButton.setName("saveTrajToFileButton"); // NOI18N
        saveTrajToFileButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                saveTrajToFileButtonActionPerformed(evt);
            }
        });

        closeCurveWindowsButton.setText("Close all curve windows");
        closeCurveWindowsButton.setToolTipText("Closes every run-time and extracted-curve window this session opened.");
        closeCurveWindowsButton.setName("closeCurveWindowsButton"); // NOI18N
        closeCurveWindowsButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                closeCurveWindowsButtonActionPerformed(evt);
            }
        });


        loadTrajToFileButton.setText("Load trajectory");
        loadTrajToFileButton.setToolTipText("Click to load a trajectory file that you saved from a previous simulation.");
        loadTrajToFileButton.setName("loadTrajToFileButton"); // NOI18N
        loadTrajToFileButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadTrajToFileButtonActionPerformed(evt);
            }
        });

        saveDynJac.setText("Save dynamic Jacobian...");
        saveDynJac.setToolTipText("Saves the last analysis as one archive: the Jacobian it reduced, taken at the same instant as the eigenvalues, and the results it produced");
        saveDynJac.setEnabled(false);
        saveDynJac.setName("saveDynJac"); // NOI18N
        saveDynJac.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                saveDynJacActionPerformed(evt);
            }
        });

        loadDynJac.setText("Load dynamic Jacobian...");
        loadDynJac.setToolTipText("Opens an archive saved by the button beside this one, on this machine or another");
        loadDynJac.setName("loadDynJac"); // NOI18N
        loadDynJac.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadDynJacActionPerformed(evt);
            }
        });

        jLabel4.setText("Time-domain analysis");
        jLabel4.setName("jLabel4"); // NOI18N

        jLabel8.setText("Small-signal stability analysis");
        jLabel8.setName("jLabel8"); // NOI18N

        ssaButton1.setText("Run small-signal stability analysis");
        ssaButton1.setToolTipText("<html>Linearises the case at the analysis time and computes its eigenvalues.<br>\nEach run opens its own results window; the engine's own output goes to the Dynamic Simulation pane.</html>");
        ssaButton1.setName("ssaButton1"); // NOI18N
        ssaButton1.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                ssaButton1ActionPerformed(evt);
            }
        });

        ssaDirectory.setEditable(false);
        ssaDirectory.setName("ssaDirectory"); // NOI18N

        loadSSADir.setText("Select results directory");
        loadSSADir.setToolTipText("Directory the Jacobian and small-signal results are copied to");
        loadSSADir.setName("loadSSADir"); // NOI18N
        loadSSADir.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadSSADirActionPerformed(evt);
            }
        });

        ssaBasenameLabel.setText("Results basename");
        ssaBasenameLabel.setName("ssaBasenameLabel"); // NOI18N

        ssaBasename.setText("ssa");
        ssaBasename.setToolTipText("Names the three results files, so several runs can share one directory");
        ssaBasename.setName("ssaBasename"); // NOI18N

        ssaTimeLabel.setText("Analysis time t [s]");
        ssaTimeLabel.setName("ssaTimeLabel"); // NOI18N

        ssaTime.setText("0.001");
        ssaTime.setToolTipText("When to linearise: the run simulates with no disturbances up to this time, then analyses the point reached. Use a later time when the model does not start in steady state.");
        ssaTime.setName("ssaTime"); // NOI18N

        ssaEngineNote.setText("This engine writes the older results format; only its dominant modes get participation factors and mode shapes.");
        ssaEngineNote.setName("ssaEngineNote"); // NOI18N

        javax.swing.GroupLayout jPanel8Layout = new javax.swing.GroupLayout(jPanel8);
        jPanel8.setLayout(jPanel8Layout);
        jPanel8Layout.setHorizontalGroup(
            jPanel8Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel8Layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(jPanel8Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addGroup(jPanel8Layout.createSequentialGroup()
                        .addComponent(loadSSADir)
                        .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                        .addComponent(ssaDirectory))
                    .addGroup(jPanel8Layout.createSequentialGroup()
                        .addGroup(jPanel8Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                            .addComponent(runDyngraphButton)
                            .addComponent(closeCurveWindowsButton)
                            .addGroup(jPanel8Layout.createSequentialGroup()
                                .addComponent(saveTrajToFileButton)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(loadTrajToFileButton))
                            .addComponent(jLabel4, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                            .addComponent(jLabel8, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                            .addGroup(jPanel8Layout.createSequentialGroup()
                                .addComponent(ssaButton1)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(saveDynJac)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(loadDynJac))
                            .addGroup(jPanel8Layout.createSequentialGroup()
                                .addComponent(ssaBasenameLabel)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(ssaBasename, javax.swing.GroupLayout.PREFERRED_SIZE, 120, javax.swing.GroupLayout.PREFERRED_SIZE)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                                .addComponent(ssaTimeLabel)
                                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                                .addComponent(ssaTime, javax.swing.GroupLayout.PREFERRED_SIZE, 70, javax.swing.GroupLayout.PREFERRED_SIZE))
                            .addComponent(ssaEngineNote))
                        .addGap(0, 1492, Short.MAX_VALUE)))
                .addContainerGap())
        );
        jPanel8Layout.setVerticalGroup(
            jPanel8Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel8Layout.createSequentialGroup()
                .addContainerGap()
                .addComponent(jLabel4, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(11, 11, 11)
                .addGroup(jPanel8Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(saveTrajToFileButton)
                    .addComponent(loadTrajToFileButton))
                .addGap(12, 12, 12)
                .addGroup(jPanel8Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(runDyngraphButton))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addComponent(closeCurveWindowsButton)
                .addGap(18, 18, 18)
                .addComponent(jLabel8, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                .addGap(18, 18, 18)
                .addGroup(jPanel8Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(ssaDirectory, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(loadSSADir))
                .addGap(14, 14, 14)
                .addGroup(jPanel8Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(ssaBasenameLabel)
                    .addComponent(ssaBasename, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE)
                    .addComponent(ssaTimeLabel)
                    .addComponent(ssaTime, javax.swing.GroupLayout.PREFERRED_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.PREFERRED_SIZE))
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.RELATED)
                .addComponent(ssaEngineNote)
                .addPreferredGap(javax.swing.LayoutStyle.ComponentPlacement.UNRELATED)
                .addGroup(jPanel8Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(ssaButton1)
                    .addComponent(saveDynJac)
                    .addComponent(loadDynJac))
                .addContainerGap(657, Short.MAX_VALUE))
        );

        jTabbedPane1.addTab("Analysis", jPanel8);

        jPanel3.setName("jPanel3"); // NOI18N

        jScrollPane2.setName("jScrollPane2"); // NOI18N

        codegenPane.setColumns(20);
        codegenPane.setRows(5);
        codegenPane.setName("codegenPane"); // NOI18N
        jScrollPane2.setViewportView(codegenPane);

        loadCodegenFiles.setText("Load files for Codegen");
        loadCodegenFiles.setToolTipText("Takes one or more model descriptions written in the CODEGEN language, as .txt files.");
        loadCodegenFiles.setName("loadCodegenFiles"); // NOI18N
        loadCodegenFiles.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadCodegenFilesActionPerformed(evt);
            }
        });

        execCodegen.setText("Run Codegen");
        execCodegen.setToolTipText("Translates the loaded descriptions into Fortran, reporting each block with its equation and state counts.");
        execCodegen.setEnabled(false);
        execCodegen.setName("execCodegen"); // NOI18N
        execCodegen.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                execCodegenActionPerformed(evt);
            }
        });

        displayCGfiles.setText("Display loaded files");
        displayCGfiles.setToolTipText("Lists the Fortran files Run Codegen generated from the loaded models.");
        displayCGfiles.setEnabled(false);
        displayCGfiles.setName("displayCGfiles"); // NOI18N
        displayCGfiles.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                displayCGfilesActionPerformed(evt);
            }
        });

        saveCGFiles.setText("Save converted files");
        saveCGFiles.setToolTipText("Copies the generated .f90 files into a directory of your choosing.");
        saveCGFiles.setEnabled(false);
        saveCGFiles.setName("saveCGFiles"); // NOI18N
        saveCGFiles.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                saveCGFilesActionPerformed(evt);
            }
        });

        Compile.setText("Compile");
        Compile.setToolTipText("<html>Builds and links the generated Fortran against the engine, giving a custom simulator.<br>\nNeeds a Fortran toolchain on the machine; translating a model does not.</html>");
        Compile.setEnabled(false);
        Compile.setName("Compile"); // NOI18N
        Compile.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                CompileActionPerformed(evt);
            }
        });

        savedynsim.setText("Save executable");
        savedynsim.setToolTipText("Keeps the compiled simulator as a file, rather than rebuilding it next time.");
        savedynsim.setEnabled(false);
        savedynsim.setName("savedynsim"); // NOI18N
        savedynsim.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                savedynsimActionPerformed(evt);
            }
        });

        javax.swing.GroupLayout jPanel3Layout = new javax.swing.GroupLayout(jPanel3);
        jPanel3.setLayout(jPanel3Layout);
        jPanel3Layout.setHorizontalGroup(
            jPanel3Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(jPanel3Layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(jPanel3Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
                    .addComponent(jScrollPane2)
                    .addGroup(jPanel3Layout.createSequentialGroup()
                        .addComponent(loadCodegenFiles)
                        .addGap(18, 18, 18)
                        .addComponent(execCodegen, javax.swing.GroupLayout.PREFERRED_SIZE, 136, javax.swing.GroupLayout.PREFERRED_SIZE)
                        .addGap(18, 18, 18)
                        .addComponent(displayCGfiles)
                        .addGap(18, 18, 18)
                        .addComponent(saveCGFiles)
                        .addGap(18, 18, 18)
                        .addComponent(Compile)
                        .addGap(18, 18, 18)
                        .addComponent(savedynsim)
                        .addGap(0, 1034, Short.MAX_VALUE)))
                .addContainerGap())
        );
        jPanel3Layout.setVerticalGroup(
            jPanel3Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addGroup(javax.swing.GroupLayout.Alignment.TRAILING, jPanel3Layout.createSequentialGroup()
                .addContainerGap()
                .addGroup(jPanel3Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.BASELINE)
                    .addComponent(loadCodegenFiles)
                    .addComponent(execCodegen)
                    .addComponent(displayCGfiles)
                    .addComponent(saveCGFiles)
                    .addComponent(Compile)
                    .addComponent(savedynsim))
                .addGap(18, 18, 18)
                .addComponent(jScrollPane2, javax.swing.GroupLayout.DEFAULT_SIZE, 844, Short.MAX_VALUE)
                .addContainerGap())
        );

        jTabbedPane1.addTab("Codegen", jPanel3);

        javax.swing.GroupLayout jPanel1Layout = new javax.swing.GroupLayout(jPanel1);
        jPanel1.setLayout(jPanel1Layout);
        jPanel1Layout.setHorizontalGroup(
            jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(jTabbedPane1)
        );
        jPanel1Layout.setVerticalGroup(
            jPanel1Layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(jTabbedPane1)
        );

        menuBar.setName("menuBar"); // NOI18N

        fileMenu.setText("File");
        fileMenu.setName("fileMenu"); // NOI18N

        saveConfigMenuItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_S, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        saveConfigMenuItem.setText("Save configuration");
        saveConfigMenuItem.setName("saveConfigMenuItem"); // NOI18N
        saveConfigMenuItem.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                saveConfigMenuItemActionPerformed(evt);
            }
        });
        fileMenu.add(saveConfigMenuItem);

        loadConfigMenuItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_L, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        loadConfigMenuItem.setText("Load configuration");
        loadConfigMenuItem.setName("loadConfigMenuItem"); // NOI18N
        loadConfigMenuItem.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadConfigMenuItemActionPerformed(evt);
            }
        });
        fileMenu.add(loadConfigMenuItem);

        openExamplesMenuItem.setText("Open Examples");
        openExamplesMenuItem.setName("openExamplesMenuItem"); // NOI18N
        openExamplesMenuItem.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                openExamplesMenuItemActionPerformed(evt);
            }
        });
        fileMenu.add(openExamplesMenuItem);

        exitMenuItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_Q, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        exitMenuItem.setText("Exit");
        exitMenuItem.setName("exitMenuItem"); // NOI18N
        exitMenuItem.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                exitMenuItemActionPerformed(evt);
            }
        });
        fileMenu.add(exitMenuItem);

        menuBar.add(fileMenu);

        toolsMenu.setText("Tools");
        toolsMenu.setName("toolsMenu"); // NOI18N

        loadExtSimButton.setAccelerator(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_R, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        loadExtSimButton.setText("Select external simulator");
        loadExtSimButton.setName("loadExtSimButton"); // NOI18N
        loadExtSimButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                loadExtSimButtonActionPerformed(evt);
            }
        });
        toolsMenu.add(loadExtSimButton);

        closeCurveWindowsMenuItem.setAccelerator(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_G, java.awt.event.InputEvent.CTRL_DOWN_MASK));
        closeCurveWindowsMenuItem.setText("Close all curve windows");
        closeCurveWindowsMenuItem.setName("closeCurveWindowsMenuItem"); // NOI18N
        closeCurveWindowsMenuItem.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                closeCurveWindowsMenuItemActionPerformed(evt);
            }
        });
        toolsMenu.add(closeCurveWindowsMenuItem);

        menuBar.add(toolsMenu);

        helpMenu.setText("Help");
        helpMenu.setName("helpMenu"); // NOI18N

        showChangeLogButton.setAccelerator(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F2, 0));
        showChangeLogButton.setText("Changelog");
        showChangeLogButton.setName("showChangeLogButton"); // NOI18N
        showChangeLogButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                showChangeLogButtonActionPerformed(evt);
            }
        });
        helpMenu.add(showChangeLogButton);

        showUserGuideButton.setAccelerator(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F1, 0));
        showUserGuideButton.setText("User guide");
        showUserGuideButton.setName("showUserGuideButton"); // NOI18N
        showUserGuideButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                showUserGuideButtonActionPerformed(evt);
            }
        });
        helpMenu.add(showUserGuideButton);

        checkUpdateButton.setAccelerator(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F3, 0));
        checkUpdateButton.setText("Check for updates");
        checkUpdateButton.setName("checkUpdateButton"); // NOI18N
        checkUpdateButton.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                checkUpdateButtonActionPerformed(evt);
            }
        });
        helpMenu.add(checkUpdateButton);

        showAboutBox.setAccelerator(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_F4, 0));
        showAboutBox.setText("About");
        showAboutBox.setName("showAboutBox"); // NOI18N
        showAboutBox.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                showAboutBoxActionPerformed(evt);
            }
        });
        helpMenu.add(showAboutBox);

        menuBar.add(helpMenu);

        setJMenuBar(menuBar);

        javax.swing.GroupLayout layout = new javax.swing.GroupLayout(getContentPane());
        getContentPane().setLayout(layout);
        layout.setHorizontalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(jPanel1, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
        );
        layout.setVerticalGroup(
            layout.createParallelGroup(javax.swing.GroupLayout.Alignment.LEADING)
            .addComponent(jPanel1, javax.swing.GroupLayout.DEFAULT_SIZE, javax.swing.GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
        );

        setSize(new java.awt.Dimension(1928, 1002));
        setLocationRelativeTo(null);
    }// </editor-fold>//GEN-END:initComponents

    private void exitMenuItemActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_exitMenuItemActionPerformed
        formWindowClosing(null);
    }//GEN-LAST:event_exitMenuItemActionPerformed

    private void showAboutBoxActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_showAboutBoxActionPerformed
        // pack() first, and it has to be here rather than in initComponents:
        // without it the dialog opens at whatever size it was last given, which
        // was the 500x350 minimum, and 500x350 is smaller than the layout's own
        // minimum, so GroupLayout clipped the third-party licence row off the
        // bottom edge where nothing could reach it. The logo label's inherited
        // 763x545 preferred size had to go for the same reason, or packing to
        // preferred would have produced an 800px dialog around a 152px image.
        aboutBox.pack();
        aboutBox.setLocationRelativeTo(this);
        aboutBox.setVisible(true);
    }//GEN-LAST:event_showAboutBoxActionPerformed

    /**
     * A path from one of the file fields, resolved the way the engine will.
     *
     * <p>The engine runs with {@code workDir} as its working directory (see
     * {@link #runSimulationActionPerformed}), so a relative name in the command
     * file resolves against that and not against the JVM's own directory. The
     * fields hold both forms: an absolute path when the user picked the file,
     * a bare name for a generated one such as the SSA disturbance.
     *
     * @param workDir the run's working directory
     * @param path the field's text
     * @return the file the engine will open
     */
    private static File inWorkingDir(File workDir, String path) {
        File named = new File(path);
        return named.isAbsolute() ? named : new File(workDir, path);
    }

    /**
     * Writes the simulation command file, or returns why it could not be.
     *
     * <p>Returns null on success and a sentence on failure, rather than a
     * boolean and a dialog of its own, so the caller can say it once, in
     * the banner, instead of two dialogs for one mistake.
     */
    private String createCommandFile() {
        try {
            FileWriter ryt = new FileWriter(engineInput("cmd.txt"));
            BufferedWriter out = new BufferedWriter(ryt);
            out.write("");
            out.flush();
            if (noSystemDataLoaded(dataFileList)) {
                out.close();
                return "No system data files are loaded. Add at least one on the System Data tab.";
            }
            for (JTextField s : dataFileList) {
                if (!s.getText().equals("")) {
                    out.append(s.getText());
                    out.newLine();
                }
            }
            // Last, which is what makes it an override. The engine restores
            // its defaults and then applies the $ records in the order the
            // files were read, keeping the last of each, so a file listed
            // after the case's own decides the settings the run uses. The
            // records in it are the ones the analysis refuses to run without,
            // and writing them here rather than asking the user to edit their
            // solver settings is why the button works on any case. Non-null
            // only for the duration of an SSA run; see the EIG button.
            if (ssaSettings != null) {
                out.append(ssaSettings);
                out.newLine();
            }

            out.newLine();

            if (saveInitButton.isSelected() && !ssa) {
                out.append(RunOutputs.INIT_TRACE);
                out.newLine();
            } else {
                out.newLine();
            }

            if (fileDist.getText().equals("")) {
                out.close();
                return "No disturbance file is loaded. Add one on the System Data tab.";
            }
            // Checked here rather than when the file is chosen, because the
            // .dst can be edited in between: the button beside the field opens
            // it in an editor.
            String distProblem = DisturbanceFile.problem(inWorkingDir(myTempDir, fileDist.getText()));
            if (distProblem != null) {
                out.close();
                return distProblem;
            }
            out.append(fileDist.getText());
            out.newLine();
            if (saveOutputTrajButton.isSelected() && !ssa) {
                if (!fileObs.getText().equals("") && !observFileWizButton.isSelected()) {
                    out.append(RunOutputs.TRAJECTORY);
                    out.newLine();
                    out.append(fileObs.getText());
                    out.newLine();
                } else if (fileObs.getText().equals("") && observFileWizButton.isSelected()) {
                    if (createCustomObsFile()) {
                        out.append(RunOutputs.TRAJECTORY);
                        out.newLine();
                        out.append(nameForEngine(engineInput("customObs.txt")));
                        out.newLine();
                    } else {
                        out.close();
                        return "The observables file could not be written.";
                    }
                } else if (!fileObs.getText().equals("") && observFileWizButton.isSelected()) {
                    if (createCustomObsFile()) {
                        FileReader obsFile = new FileReader(fileObs.getText());
                        StringBuilder fileData = new StringBuilder(1000);
                        BufferedReader bufreader = new BufferedReader(obsFile);
                        String line;
                        while ((line = bufreader.readLine()) != null) {
                            if (line.trim().length() != 0) {
                                fileData.append(line).append("\n");
                            }
                        }
                        bufreader.close();
                        obsFile = new FileReader(engineInput("customObs.txt"));
                        bufreader = new BufferedReader(obsFile);
                        while ((line = bufreader.readLine()) != null) {
                            if (line.trim().length() != 0) {
                                fileData.append(line).append("\n");
                            }
                        }
                        FileWriter tmpFileWriter = new FileWriter(engineInput("customObs.txt"));
                        tmpFileWriter.write(fileData.toString());
                        tmpFileWriter.close();
                        out.append(RunOutputs.TRAJECTORY);
                        out.newLine();
                        out.append(nameForEngine(engineInput("customObs.txt")));
                        out.newLine();
                    } else {
                        out.close();
                        return "The observables file could not be written.";
                    }
                } else {
                    out.close();
                    return "A trajectory will be saved, so an observables file is needed. Load one on the Observables tab, or use the observable dialog.";
                }
            } else {
                out.newLine();
            }
            if (saveContTrace.isSelected() && !ssa) {
                out.append(RunOutputs.CONT_TRACE);
                out.newLine();
                loadContTrace.setEnabled(true);
            } else {
                out.newLine();
                loadContTrace.setEnabled(false);
            }
            if (saveDiscTrace.isSelected() && !ssa) {
                out.append(RunOutputs.DISC_TRACE);
                out.newLine();
                loadDiscTrace.setEnabled(true);
            } else {
                out.newLine();
                loadDiscTrace.setEnabled(false);
            }

            if (!ssa) {
                String failure = writeObservable(out, runtimeObsType, runtimeObsName);
                if (failure == null) {
                    failure = writeObservable(out, runtimeObsType1, runtimeObsName1);
                }
                if (failure == null) {
                    failure = writeObservable(out, runtimeObsType2, runtimeObsName2);
                }
                if (failure != null) {
                    out.close();
                    return failure;
                }
            }

            out.newLine();
            out.flush();
            out.close();
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            return "The command file could not be written.";
        }
        return null;
    }

    /**
     * True when every system data row is empty, which is the one thing both
     * command files refuse to be written without.
     *
     * <p>Over all ten rows, because the loop that writes them does. This was
     * a hand-unrolled test of rows one to four sitting three lines above a
     * {@code for} over {@code dataFileList}, so a case loaded into row five or
     * later was refused with "No system data files are loaded" while the row
     * plainly showed its path. Add Helios results to data writes row ten and
     * nothing else, so it could produce that refusal on its own.
     */
    private static boolean noSystemDataLoaded(List<JTextField> rows) {
        for (JTextField s : rows) {
            if (!s.getText().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Writes one runtime observable row into the command file and returns
     * null, or returns why it could not be, on the same convention as
     * {@link #createCommandFile()}.
     *
     * <p>A blank name is how a row says it is unused, so a blank row writes
     * nothing at all. Wall Time is the exception on both counts: it names no
     * equipment, so it is written whether the field is filled or not, and its
     * line is a fixed "RT RT".
     *
     * <p>One method for all three rows, taking the row's own name field as an
     * argument, so no row can read another row's field (picking "Omega-delta
     * of machine" on row two must plot the machine row two names).
     */
    private String writeObservable(BufferedWriter out, JComboBox type, JTextField name) throws IOException {
        String label = String.valueOf(type.getSelectedItem());
        // RT and SOL name no equipment. RAMSES treats both as a "Special
        // Display" reading a single token, so a blank field is how they are
        // normally left and must not be read as an unused row.
        boolean noEquipment = WALL_TIME.equals(label) || SOLUTIONS.equals(label);
        if (name.getText().isEmpty() && !noEquipment) {
            return null;
        }
        String keyword = OBSERVABLE_TYPES.get(label);
        if (keyword == null) {
            return "The command file could not be written.";
        }
        out.append(noEquipment ? keyword + " " + keyword
                : keyword + " " + name.getText());
        out.newLine();
        return null;
    }

    /**
     * Whether any run-time observable row is filled in.
     *
     * <p>The same three rows and the same "blank means unused" rule
     * {@link #writeObservable} applies, including its exception: Wall Time and
     * Solutions name no equipment, so a selected row of either counts as
     * configured with an empty name field.
     */
    private boolean anyRuntimeObservable() {
        JComboBox<?>[] types = {runtimeObsType, runtimeObsType1, runtimeObsType2};
        JTextField[] names = {runtimeObsName, runtimeObsName1, runtimeObsName2};
        for (int i = 0; i < types.length; i++) {
            String label = String.valueOf(types[i].getSelectedItem());
            if (WALL_TIME.equals(label) || SOLUTIONS.equals(label)) {
                return true;
            }
            if (!names[i].getText().isEmpty() && OBSERVABLE_TYPES.containsKey(label)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Where Helios' {@code 1} command writes the annotated diagram.
     *
     * <p>A bare name, so it lands in the run's working directory, which
     * {@code simulExecutor.setWorkingDirectory(myTempDir)} has already set.
     */
    static final String DIAGRAM_OUTPUT = "in_diagram.svg";

    /** The power-flow command file, in the working directory. */
    private static final String PFC_COMMAND_FILE = "PFCcmd.txt";

    /**
     * The three command-file lines that render one template.
     *
     * <p>{@code 1} is a main-menu command like {@code VT}, so it sits outside
     * the {@code D} display sub-menu block. {@code cmd_diagram} then reads two
     * lines: the template and the output name.
     *
     * <p>Static and returning a string so the harness can check it without a
     * live frame, which is the same reason {@code describeHeliosExit} is
     * separable from the run that calls it.
     */
    static String diagramCommands(String templatePath, String outputName) {
        return "1\n" + templatePath + "\n" + outputName + "\n";
    }

    /** The first of {@code targets} that a filled field names, or null. */
    private static File loadedAmong(List<JTextField> fields, File workDir, List<File> targets) {
        for (JTextField field : fields) {
            if (field.getText().isEmpty()) {
                continue;
            }
            File file = inWorkingDir(workDir, field.getText());
            for (File target : targets) {
                if (fileOps.sameFile(file, target)) {
                    return target;
                }
            }
        }
        return null;
    }

    /**
     * Why a run may not write {@code written}: one of them is a loaded file,
     * which is the user's. Null when none is.
     */
    static String loadedFileProblem(List<JTextField> loaded, File workDir, List<File> written) {
        File clash = loadedAmong(loaded, workDir, written);
        if (clash == null) {
            return null;
        }
        return "The run needs to write " + clash.getName()
                + ", which is one of the loaded files.\n\n"
                + "Load a copy of that file under another name, so the run does"
                + " not overwrite it.";
    }

    /**
     * What stops a run whose files the user chose to keep. There is nothing to
     * report, unlike every other reason a run does not start.
     */
    static final String KEPT = "";

    /**
     * Why a run may not write {@code written}: the sentence of
     * {@link #loadedFileProblem}, {@link #KEPT} when {@code mayReplace} is
     * false, or null when it may. A loaded file refuses the run without the
     * question, since no answer to it would let the run start.
     */
    static String runProblem(List<JTextField> loaded, File workDir, List<File> written,
            Predicate<List<File>> mayReplace) {
        String problem = loadedFileProblem(loaded, workDir, written);
        if (problem != null) {
            return problem;
        }
        return mayReplace.test(written) ? null : KEPT;
    }

    /** Asks about those of {@code files} that exist and this session did not write. */
    private boolean mayReplace(List<File> files) {
        return OverwritePrompt.allows(this, files, sessionFiles.foreign(files));
    }

    /**
     * Deletes the traces in {@code workDir} that this session wrote, except
     * any loaded since. Any other file of a trace's name is not the GUI's to
     * delete.
     */
    static void deleteTraces(SessionFiles session, List<JTextField> loaded, File workDir) {
        for (String name : List.of(RunOutputs.INIT_TRACE, RunOutputs.CONT_TRACE,
                RunOutputs.DISC_TRACE)) {
            File trace = new File(workDir, name);
            if (session.owns(trace) && loadedAmong(loaded, workDir, List.of(trace)) == null) {
                trace.delete();
            }
        }
    }

    /**
     * Writes the power-flow command file, or returns why it could not be.
     *
     * <p>Returns null on success and a sentence on failure, rather than a
     * boolean and a dialog of its own, so the caller can say it once, in
     * the banner, instead of two dialogs for one mistake.
     */
    private static String createPFCCommandFile(List<JTextField> rows, JTextField diagram,
            File workDir) {
        try {
            FileWriter ryt = new FileWriter(workDir.getAbsolutePath() + System.getProperty("file.separator") + PFC_COMMAND_FILE);
            BufferedWriter out = new BufferedWriter(ryt);
            out.write("");
            out.flush();
            if (noSystemDataLoaded(rows)) {
                out.close();
                return "No system data files are loaded. Add at least one on the System Data tab.";
            }
            for (JTextField s : rows) {
                if (!s.getText().equals("")) {
                    out.append(s.getText());
                    out.newLine();
                }
            }

            out.newLine();
            // helios has no working output redirection ("O" on the main menu is a
            // stub), so results are captured with the display sub-menu's "X"
            // eXport command: build a table, leave its item sub-menu with a blank
            // line, then "X" plus the target file name. "X" overwrites, so every
            // table needs its own file. A single "D" keeps us in the display
            // sub-menu for all six exports.
            //
            // The order here is the order the buttons appear in, because it is
            // also the order helios prints its "Exported to:" lines in, and
            // those lines are all the console shows of a run (see HeliosLog).
            out.append("D\n");
            out.append("O\n");           // bus Overview
            out.append("A\n");           // all buses
            out.newLine();               // leave the item sub-menu
            out.append("X\n");
            out.append("in_net.res\n");
            out.append("F\n");           // branch Flows
            out.append("A\n");
            out.newLine();
            out.append("X\n");
            out.append("in_flow.res\n");
            out.append("T\n");           // adjustable Transformers
            out.append("A\n");
            out.newLine();
            out.append("X\n");
            out.append("in_trfo.res\n");
            out.append("G\n");           // Generators
            out.append("A\n");
            out.newLine();
            out.append("X\n");
            out.append("in_gen.res\n");
            out.append("S\n");           // SVCs
            out.append("A\n");
            out.newLine();
            out.append("X\n");
            out.append("in_svc.res\n");
            out.append("P\n");           // global Power balance (no item sub-menu)
            out.append("X\n");
            out.append("in_bal.res\n");
            out.newLine();               // leave the display sub-menu
            // Before VT, not after. The completion thread in
            // runPFActionPerformed waits for in_volt_trfo.dat, which VT writes,
            // and treats its appearance as the run being finished. Rendering
            // after it would fire that sentinel while the diagram was still
            // being written.
            String template = diagram.getText();
            if (!template.isEmpty()) {
                File templateFile = new File(template);
                // Checked here rather than left to Helios, because Helios
                // handles it by desynchronising the command file. cmd_diagram
                // prints "This file does not exist !" and returns WITHOUT
                // consuming the output-name line, so Helios reads that line as
                // a main-menu command, fails on it, and aborts the whole run
                // with exit 1. Everything after the diagram block is lost,
                // including the VT export the completion thread waits on.
                // Refusing before the file is written costs the user a sentence
                // instead of a dead run.
                if (!templateFile.isFile()) {
                    out.close();
                    return "The one-line diagram file " + templateFile.getName()
                            + " does not exist. Choose another on the System Data tab,"
                            + " or clear the slot.";
                }
                out.append(diagramCommands(templateFile.getAbsolutePath(), DIAGRAM_OUTPUT));
            }
            out.append("VT\n");
            out.append("in_volt_trfo.dat\n");
            out.append("E\n");
            out.newLine();
            out.flush();
            out.close();
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            return "The command file could not be written.";
        }
        return null;
    }

    /**
     * Writes the Codegen command file, or returns why it could not be.
     *
     * <p>Returns null on success and a sentence on failure, rather than a
     * boolean and a dialog of its own, so the caller can say it once, in
     * the banner, instead of two dialogs for one mistake.
     */
    private String createCGCommandFile() {
        File runDir = CodegenOutputs.folder(toolDir);
        if (!CodegenOutputs.empty(runDir)) {
            return "The previous Codegen run's files are still in "
                    + runDir.getAbsolutePath() + " and could not be removed.";
        }
        try {
            FileWriter ryt = new FileWriter(new File(runDir, "CGcmd.txt"));
            BufferedWriter out = new BufferedWriter(ryt);
            out.write("");
            out.flush();

            if (codeGenFiles == null) {
                out.close();
                return "No Codegen files are loaded. Load them on the Codegen tab.";
            }
            for (File temp : codeGenFiles) {
                out.append(temp.getAbsolutePath());
                out.newLine();
            }
            out.flush();
            out.close();
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            return "The command file could not be written.";
        }
        return null;
    }


    private void formWindowClosing(java.awt.event.WindowEvent evt) {//GEN-FIRST:event_formWindowClosing
        Object[] options = {"Yes",
            "Yes (clear all open windows)",
            "Cancel"};
        int confirmed = JOptionPane.showOptionDialog(this, "Are you sure you want to exit? All simulation data will be lost!", "Exit Confirmation", JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[2]);
        if (confirmed == JOptionPane.YES_OPTION) {
            if (toolDir == null) {
            } else {
                fileOps.deleteDirectory(toolDir);
            }
            System.exit(0);
        } else if (confirmed == JOptionPane.NO_OPTION) {
            if (toolDir == null) {
            } else {
                closeCurveWindowsButtonActionPerformed(null);
                stopSimulationButtonActionPerformed(null);
                fileOps.deleteDirectory(toolDir);
            }
            System.exit(0);
        }
    }//GEN-LAST:event_formWindowClosing

    /**
     * Writes the current case to a {@code .cfg} the user chooses.
     *
     * <p>Saving reads the form and never writes to it. Data row ten in
     * particular is the row Add Helios results to data fills with
     * in_volt_trfo.dat; clearing it here, even on Cancel, would make the next
     * run write a valid cmd.txt with the power-flow initialisation file
     * silently missing from it.
     */
    private void saveConfigMenuItemActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_saveConfigMenuItemActionPerformed
        Scenario scenario = scenarioBinding.read();
        if (scenario.isEmpty()) {
            banner.warn("There is no case to save yet. Add system data files on the"
                    + " System Data tab first.");
            return;
        }
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setDialogTitle("Save configuration");
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        fileChooser.setFileFilter(new FileNameExtensionFilter("STEPSS configuration", "cfg"));
        int returnVal = fileChooser.showSaveDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File file = fileChooser.getSelectedFile();
        if (!file.getPath().toLowerCase(java.util.Locale.ROOT).endsWith(".cfg")) {
            file = new File(file.getPath() + ".cfg");
        }
        if (!OverwritePrompt.allows(this, file)) {
            return;
        }
        try {
            // myTempDir, not the .cfg's directory: it is the base the engines
            // resolve against, so it is what a hand-typed relative path in a
            // form field already means.
            ScenarioFile.save(scenario, file, myTempDir, this_version);
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            JOptionPane.showMessageDialog(this,
                    "Could not write " + file.getAbsolutePath() + "\n\n" + ex.getMessage(),
                    "Configuration not saved", JOptionPane.ERROR_MESSAGE);
            return;
        }
        final File written = file;
        banner.notice("Configuration saved to " + written.getAbsolutePath(),
                "Open folder", () -> {
                    try {
                        PlatformLauncher.openFileManager(written.getParentFile());
                    } catch (IOException ex) {
                        Logger.getLogger(StepssUI.class.getName())
                                .log(Level.SEVERE, null, ex);
                    }
                });
    }//GEN-LAST:event_saveConfigMenuItemActionPerformed

    /**
     * Fills the case from a {@code .cfg} the user chooses.
     *
     * <p>Everything that can go wrong is said out loud. A file this build
     * cannot interpret at all - one from before the format existed, one from a
     * newer STEPSS - is refused in a dialog naming the reason; anything
     * smaller, such as a key nobody knows or a file the scenario names that is
     * not there, is applied as far as it can be and then listed.
     */
    private void loadConfigMenuItemActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadConfigMenuItemActionPerformed
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setDialogTitle("Load configuration");
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        fileChooser.setFileFilter(new FileNameExtensionFilter("STEPSS configuration", "cfg"));
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File file = fileChooser.getSelectedFile();
        ScenarioFile.Loaded loaded;
        try {
            loaded = ScenarioFile.load(file);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                    "Configuration not loaded", JOptionPane.ERROR_MESSAGE);
            return;
        }
        java.util.List<String> problems = new ArrayList<>(loaded.problems());
        problems.addAll(scenarioBinding.apply(loaded.scenario()));
        // Show observable dialog is deliberately not touched here, because it is
        // not in the file. The dialog's eight picker lists are session state
        // that no .cfg carries, so restoring the tick would leave it set over
        // eight empty lists, and the next run would write a customObs.txt of
        // blank lines and plot nothing. A tick the user set themselves, over
        // lists they can see, is the honest state to leave the tab in.
        if (problems.isEmpty()) {
            banner.confirm(file.getName() + " loaded.");
            return;
        }
        JOptionPane.showMessageDialog(this,
                file.getName() + " was loaded, with " + problems.size()
                + (problems.size() == 1 ? " problem:\n\n" : " problems:\n\n")
                + listed(problems),
                "Configuration loaded", JOptionPane.WARNING_MESSAGE);
    }//GEN-LAST:event_loadConfigMenuItemActionPerformed

    /**
     * The problems, as many as fit in a dialog somebody will read.
     *
     * <p>Capped because the count is not bounded by anything the user did: a
     * file that is not a scenario at all but still carries a plausible
     * {@code stepss.format} contributes one line per key it holds, and
     * {@code JOptionPane} grows to fit its message, so a few hundred of them
     * produce a dialog taller than the screen with its buttons off the bottom
     * edge and no way to dismiss it.
     */
    private static String listed(java.util.List<String> problems) {
        int shown = Math.min(problems.size(), 10);
        String text = String.join("\n\n", problems.subList(0, shown));
        if (shown < problems.size()) {
            text += "\n\nand " + (problems.size() - shown) + " more.";
        }
        return text;
    }

    private void openExamplesMenuItemActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_openExamplesMenuItemActionPerformed
        showExamples();
    }//GEN-LAST:event_openExamplesMenuItemActionPerformed

    /**
     * Opens the examples panel on launch unless the user has turned it off.
     *
     * <p>From the frame's first {@code windowOpened}, beside the update check
     * and for the same reason: the splash holds the window back for up to three
     * seconds, and a modal dialog raised before that would sit in front of a
     * frame nobody can see yet.
     *
     * <p>Queued rather than called straight, so {@code windowOpened} returns and
     * the frame finishes painting behind the dialog instead of being blocked
     * mid-delivery by a modal window.
     */
    private void showExamplesAtStartup() {
        if (!preferences().getBoolean(SHOW_EXAMPLES_KEY, true)) {
            return;
        }
        SwingUtilities.invokeLater(this::showExamples);
    }

    /**
     * Offers the bundled test systems, and opens the one that is chosen.
     *
     * <p>Reached from File &gt; Open Examples and, unless the user has turned it
     * off, once at startup. A new user otherwise has a working STEPSS and
     * nothing to run in it: they have to know stepss-test-systems exists, find
     * it, clone it, and work out which file goes in which of the ten slots.
     */
    private void showExamples() {
        java.util.List<Example> examples;
        try {
            examples = ExampleCatalog.load();
        } catch (IOException ex) {
            // The descriptor and the payloads are both build outputs verified by
            // ExamplesPack and PayloadManifestCheck, so this is a broken jar
            // rather than anything the user did or can fix.
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE,
                    "The bundled examples could not be read", ex);
            JOptionPane.showMessageDialog(this,
                    "The bundled examples could not be read.\n\n" + ex.getMessage(),
                    "Examples unavailable", JOptionPane.ERROR_MESSAGE);
            return;
        }

        boolean dark = preferences().getBoolean(DARK_THEME_KEY, false);
        ExamplesDialog.Choice choice = ExamplesDialog.show(this, examples,
                Branding.logo(dark),
                preferences().getBoolean(SHOW_EXAMPLES_KEY, true),
                PlatformLauncher::openUrl);

        rememberExamplesAtStartup(choice.showAtStartup());
        if (choice.example() != null) {
            openExample(choice.example());
        }
    }

    /**
     * Stores the startup checkbox.
     *
     * <p>Flushed here rather than on close, for the reason the theme and update
     * toggles give: Preferences writes back on its own schedule, so a choice
     * followed by a kill or a crash is lost and the next launch silently
     * contradicts what the user ticked. Flushing on the way out of the dialog
     * also means closing it with the window button honours the choice.
     */
    private void rememberExamplesAtStartup(boolean show) {
        preferences().putBoolean(SHOW_EXAMPLES_KEY, show);
        try {
            preferences().flush();
        } catch (java.util.prefs.BackingStoreException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.WARNING,
                    "Examples-at-startup choice could not be saved", ex);
        }
    }

    /**
     * Extracts one example beside its siblings and loads it as the current case.
     *
     * <p>Never into {@code toolDir}: that is the temporary directory the
     * toolchain unpacks into and {@code formWindowClosing} deletes on exit, so
     * anything the user changed would be gone without warning. The second thing
     * a user does with an example is edit it.
     */
    private void openExample(Example example) {
        File root = examplesRoot();
        if (root == null) {
            return;
        }
        File target = new File(root, example.dir());

        if (target.exists()) {
            // Never silently overwritten. Reuse is first and is the default,
            // because an existing directory usually means the user has been
            // working in it.
            Object[] options = {"Reuse my copy", "Fresh copy", "Cancel"};
            int answer = JOptionPane.showOptionDialog(this,
                    "<html>This example is already extracted at:<br><b>"
                    + escapeHtml(target.getAbsolutePath()) + "</b><br><br>"
                    + "Reuse that copy, or replace it with a fresh one?<br>"
                    + "A fresh copy deletes anything you changed there.</html>",
                    "Example already extracted", JOptionPane.DEFAULT_OPTION,
                    JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
            if (answer != 0 && answer != 1) {
                return;
            }
            if (answer == 1 && !ExampleInstaller.deleteRecursively(target)) {
                JOptionPane.showMessageDialog(this,
                        "Could not remove the existing copy at\n"
                        + target.getAbsolutePath()
                        + "\n\nCheck that nothing else has the files open.",
                        "Example not replaced", JOptionPane.ERROR_MESSAGE);
                return;
            }
            if (answer == 0) {
                // Reuse, so nothing is written. A file the user deleted from
                // their own copy would leave a slot pointing at nothing, so say
                // so rather than let the run fail with an engine error.
                java.util.List<String> missing =
                        ExampleInstaller.missingFrom(example, target);
                if (!missing.isEmpty()) {
                    JOptionPane.showMessageDialog(this,
                            "Your copy of this example is missing:\n\n  "
                            + String.join("\n  ", missing)
                            + "\n\nOpen it again and choose Fresh copy to restore it.",
                            "Example incomplete", JOptionPane.WARNING_MESSAGE);
                }
                applyExample(example, target, root);
                return;
            }
        }

        try {
            ExampleInstaller.install(example, target);
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            JOptionPane.showMessageDialog(this,
                    "Could not extract " + example.name() + " to\n"
                    + target.getAbsolutePath() + "\n\n" + ex.getMessage(),
                    "Example not opened", JOptionPane.ERROR_MESSAGE);
            return;
        }
        applyExample(example, target, root);
    }

    /**
     * Loads the example's own scenario file and makes its directory the
     * working directory.
     *
     * <p>Through {@link my.stepss.config.ScenarioFile}, exactly as File &gt;
     * Load configuration reads any other {@code .cfg}. Each example ships a
     * scenario file whose paths are stored relative to its own folder and
     * resolved against wherever that folder was extracted, which is the
     * property {@link my.stepss.config.ScenarioPaths} exists for. So an
     * example that opens wrong is a scenario file that is wrong, in the
     * repository that owns the case, where it is fixed once for the Python
     * interface and the GUI alike; do not generate the configuration here.
     *
     * <p>Problems are reported rather than fatal, the same way a hand-loaded
     * configuration reports them. A payload cannot normally produce any -
     * {@code ExamplesPack} refuses at build time to ship a scenario naming a
     * file the payload does not carry - but a Reuse-my-copy open reads whatever
     * the user has since done to their own copy.
     */
    private void applyExample(Example example, File dir, File root) {
        File cfg = new File(dir, example.cfg());
        ScenarioFile.Loaded loaded;
        try {
            loaded = ScenarioFile.load(cfg);
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            JOptionPane.showMessageDialog(this,
                    "Could not read the scenario file for " + example.name() + ":\n\n"
                    + ex.getMessage(),
                    "Example not opened", JOptionPane.ERROR_MESSAGE);
            return;
        }
        java.util.List<String> problems = new ArrayList<>(loaded.problems());
        problems.addAll(scenarioBinding.apply(loaded.scenario()));
        if (!problems.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    example.name() + " was opened, with " + problems.size()
                    + (problems.size() == 1 ? " problem:\n\n" : " problems:\n\n")
                    + listed(problems),
                    "Example opened", JOptionPane.WARNING_MESSAGE);
        }

        // Held so the next example in this session lands beside this one
        // rather than inside it. Noted before the working directory moves,
        // because that is what the root would otherwise be derived from next
        // time. A field and not a preference: it is where this session put
        // things, and the next launch asks again.
        examplesDir = root;

        File previous = selWorkDir;
        selWorkDir = dir;
        if (!initRamses()) {
            // Unlike the Select-working-directory path, this does not exit. The
            // toolchain was already extracted successfully for this session, so
            // a failure here is not the unusable-install case that one guards
            // against, and quitting would throw away the user's session over an
            // example. initRamses has already explained itself in a dialog.
            selWorkDir = previous;
            return;
        }
        banner.notice(example.name() + " opened in " + dir.getAbsolutePath(),
                "Open folder", () -> {
                    try {
                        PlatformLauncher.openFileManager(dir);
                    } catch (IOException ex) {
                        Logger.getLogger(StepssUI.class.getName())
                                .log(Level.SEVERE, null, ex);
                    }
                });
    }

    /**
     * The directory examples are kept in, asking for one if there is none yet.
     *
     * <p>Three sources, in order: this session's root, the current working
     * directory, and the user. The middle one is what makes the first open of
     * a session land somewhere the user has already chosen, and the last is
     * for the launch that has neither yet.
     *
     * @return the root, or null if the user cancelled
     */
    private File examplesRoot() {
        if (examplesDir != null && examplesDir.isDirectory()) {
            return examplesDir;
        }
        if (selWorkDir != null && selWorkDir.isDirectory()) {
            return selWorkDir;
        }
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fileChooser.setDialogTitle("Choose a directory to keep examples in");
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal != JFileChooser.APPROVE_OPTION) {
            return null;
        }
        File chosen = fileChooser.getSelectedFile();
        if (!chosen.isDirectory() && !chosen.mkdirs()) {
            JOptionPane.showMessageDialog(this,
                    "Could not create " + chosen.getAbsolutePath(),
                    "Examples directory", JOptionPane.ERROR_MESSAGE);
            return null;
        }
        return chosen;
    }

    private void nppOpen(java.awt.event.ActionEvent evt, String filename) {
        File target = filename.isEmpty() ? myTempDir : new File(filename);
        if (!target.exists()) {
            banner.warn("<html>The file <B>" + target.getName() + "</B> does not exist.</html>");
            return;
        }
        try {
            PlatformLauncher.openInEditor(target);
        } catch (IOException ex) {
            banner.warn("Could not open an editor for " + target.getAbsolutePath()
                    + "\n\n" + ex.getMessage());
        }
    }

    private void loadExtSimButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadExtSimButtonActionPerformed
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        if (platform == Platform.WINDOWS_X86_64) {
            FileNameExtensionFilter filter = new FileNameExtensionFilter("Executable", "exe");
            fileChooser.setFileFilter(filter);
        } else {
            fileChooser.setSelectedFile(new File("dynsim"));
        }
        fileChooser.setDialogTitle("Choose External Simulator");
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            File srcFile = fileChooser.getSelectedFile();
            if (!srcFile.exists()) {
                JOptionPane.showConfirmDialog(null, "File does not exist!", "File not found.", JOptionPane.OK_OPTION, JOptionPane.ERROR_MESSAGE);
                return;
            }
            ramsesExec = srcFile;
            ramsesExec.setExecutable(true);
        }
    }//GEN-LAST:event_loadExtSimButtonActionPerformed

    private void showChangeLogButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_showChangeLogButtonActionPerformed
        // The releases page rather than stepss.sps-lab.org/changelog.txt: that
        // file is the RAMSES changelog (it mirrors SPS-L/stepss-ramses) and
        // describes the bundled engine, not this application. The release
        // notes composed by tools/ci/release.py are this repo's changelog, and
        // they embed each bumped component's upstream notes, so the RAMSES
        // history is reachable from here too.
        PlatformLauncher.openUrl(RELEASES_URL);
    }//GEN-LAST:event_showChangeLogButtonActionPerformed

    /**
     * Reports an update-check result and offers to open the release it names.
     *
     * <p>A dialog is where the user is when they want the page, so the link
     * belongs in it rather than in a "look under Help" instruction. It is a
     * button and not an HTML anchor because JOptionPane renders its message
     * through a JLabel, which draws anchors as blue underlined text that
     * cannot be clicked - an invitation the dialog cannot honour.
     *
     * @param message     HTML message body
     * @param releaseUrl  page to open, or null to offer no link at all
     * @param messageType a JOptionPane message type, for the icon
     */
    private void showUpdateResult(String message, String releaseUrl, int messageType) {
        if (releaseUrl == null) {
            JOptionPane.showMessageDialog(this, message, "Update Manager", messageType);
            return;
        }
        Object[] options = {"Open release page", "Close"};
        int choice = JOptionPane.showOptionDialog(this, message, "Update Manager",
                JOptionPane.DEFAULT_OPTION, messageType, null, options, options[0]);
        if (choice == 0) {
            PlatformLauncher.openUrl(releaseUrl);
        }
    }

    /**
     * Reports a URL that no browser could be reached for, and hands the
     * address back to the user.
     *
     * <p>A plain message dialog is not enough. JOptionPane draws its message
     * through a JLabel, so the one thing the user needs here - the address, to
     * paste somewhere themselves - would be the one thing they cannot select.
     * The read-only text field can be, and the Copy button spares them having
     * to.
     *
     * <p>{@code cause} is shown as well rather than logged: the failure that
     * matters happens on machines whose owner never sees a console, so a
     * report of "the page does not open" otherwise arrives with nothing to go
     * on.
     *
     * @param url   the address that could not be opened
     * @param cause what the last attempt failed with; may be null
     */
    private void showUrlFailure(String url, Throwable cause) {
        JTextField address = new JTextField(url);
        address.setEditable(false);
        address.setCaretPosition(0);

        java.util.List<Object> message = new ArrayList<>();
        message.add("STEPSS could not open a browser for this address:");
        message.add(address);
        if (cause != null && cause.getMessage() != null) {
            message.add(" ");
            message.add(cause.getMessage());
        }

        Object[] options = {"Copy address", "Close"};
        int choice = JOptionPane.showOptionDialog(this, message.toArray(),
                "Could not open the page", JOptionPane.DEFAULT_OPTION,
                JOptionPane.ERROR_MESSAGE, null, options, options[0]);
        if (choice == 0) {
            Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(url), null);
        }
    }

    private void showUserGuideButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_showUserGuideButtonActionPerformed
        PlatformLauncher.openUrl(Docs.SITE);
    }//GEN-LAST:event_showUserGuideButtonActionPerformed

    private void checkUpdateButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_checkUpdateButtonActionPerformed
        try {
            // Not stepss.sps-lab.org/version.txt, which carries the RAMSES
            // version and so answers a question about the bundled engine
            // rather than about this application. The releases page is the
            // same source Help->Changelog opens, so the version offered here
            // and the notes describing it cannot disagree.
            //
            // The request itself lives in UpdateCheck, which the startup check
            // uses too, so the two cannot drift apart over what they ask for or
            // over what counts as newer.
            String location = UpdateCheck.latestLocation(RELEASES_LATEST_URL);
            String current_version = Version.fromReleaseUrl(location);
            int[] published = current_version == null ? null : Version.key(current_version);
            int[] running = Version.key(this_version);
            String msg;

            if (published == null || running == null) {
                // A null here means a number was never understood - no release
                // has been published yet, or one of the two is not a dotted
                // integer - and neither answer this dialog otherwise gives is
                // then true. Saying so is the honest outcome: reporting "you
                // already have the newest version" off a number nobody read is
                // how a stale install stays stale.
                msg = "<html>Could not work out which version is the latest.<br />Installed: " + this_version
                        + "<br />Published: " + (current_version == null ? "not reported" : current_version)
                        + "<br /><br />The releases page lists every published version.</html>";
                // The index rather than `location`: whatever that header held,
                // it did not name a release this code could read.
                showUpdateResult(msg, RELEASES_URL, JOptionPane.WARNING_MESSAGE);
            } else if (Version.compare(published, running) > 0) {
                msg = "<html>New version " + current_version + " is now available!<br />Current version: " + this_version
                        + "<br /><br />The release page lists what has changed and carries the download.</html>";
                versionLabel.setText("<html><b>Version:</b> " + this_version + " (latest version available: " + current_version + ")</html>");
                // `location` is the redirect target, so it is the page for this
                // exact release rather than for whatever is newest whenever the
                // link is followed.
                showUpdateResult(msg, location, JOptionPane.INFORMATION_MESSAGE);
            } else {
                msg = "<html>You already have the newest version (" + this_version + ").<br /><br />"
                        + "The release page lists what changed in it.</html>";
                showUpdateResult(msg, location, JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (IOException ex) {
            // Logged and shown. Left silent, an unreachable network made the
            // menu item look like it did nothing at all when the user pressed
            // it, which is the one moment they are waiting for an answer.
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            JOptionPane.showMessageDialog(this,
                    "<html>Could not reach the releases page to check for updates.<br />"
                    + "If you are sure you have internet access, please report this.</html>",
                    "Update Manager", JOptionPane.ERROR_MESSAGE);
        }
    }//GEN-LAST:event_checkUpdateButtonActionPerformed

    /**
     * Asks github.com whether there is a newer STEPSS, and says so on the
     * banner if there is.
     *
     * <p>Silent about everything else. A user who did not ask for this does
     * not want an error about it: no network, a proxy, a redirect that names
     * no release, all end here with nothing said and a FINE log line. The
     * manual check under Help keeps its dialogs and its SEVERE logging,
     * because there somebody asked.
     *
     * <p>A daemon thread, so a slow DNS lookup can never hold the JVM open
     * after the user has quit, and never the EDT, so a machine with no network
     * does not pay the connect timeout before its window appears. Nothing
     * waits on it: startup is finished by the time it is even started.
     *
     * <p>Started from the frame's first {@code windowOpened}, not from the
     * constructor, and the difference is two bugs rather than a preference.
     * The splash holds the window back for up to three seconds, so a check
     * started at the end of the constructor runs against a frame nobody can
     * see yet. And the banner's twelve second expiry runs from the call, not
     * from first paint, so an early notice spent a quarter of its life behind
     * a hidden window. Both go away once the check begins after the window is
     * up.
     */
    private void checkForUpdatesAtStartup() {
        if (!preferences().getBoolean(CHECK_UPDATES_KEY, true)) {
            return;
        }
        Thread check = new Thread(() -> {
            final String location;
            try {
                location = UpdateCheck.latestLocation(RELEASES_LATEST_URL);
            } catch (IOException ex) {
                Logger.getLogger(StepssUI.class.getName())
                        .log(Level.FINE, "Startup update check could not reach github.com", ex);
                return;
            }
            final String notice = UpdateCheck.noticeFor(this_version, location);
            if (notice == null) {
                return;
            }
            final String published = Version.fromReleaseUrl(location);
            SwingUtilities.invokeLater(() -> {
                banner.notice(notice, "Open release page",
                        () -> PlatformLauncher.openUrl(location));
                // The banner clears on the user's next click, so the About box
                // keeps the fact after it has gone.
                versionLabel.setText("<html><b>Version:</b> " + this_version
                        + " (latest version available: " + published + ")</html>");
            });
        }, "stepss-update-check");
        check.setDaemon(true);
        check.start();
    }

    /** Whether to ask github.com for a newer release at startup. */
    static final String CHECK_UPDATES_KEY = "checkUpdatesAtStartup";

    private void webpageLabelMouseClicked(java.awt.event.MouseEvent evt) {//GEN-FIRST:event_webpageLabelMouseClicked
        PlatformLauncher.openUrl(Docs.SITE);
    }//GEN-LAST:event_webpageLabelMouseClicked

    private void showApacheLicenseButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_showApacheLicenseButtonActionPerformed
        try {
            InputStream in;
            in = StepssUI.class.getResourceAsStream("apacheLicense.txt");
            File licenseFile = ownFile("apacheLicense.txt");
            OutputStream streamOut = FileUtils.openOutputStream(licenseFile);
            IOUtils.copy(in, streamOut);
            in.close();
            streamOut.close();
            PlatformLauncher.openInEditor(licenseFile);
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_showApacheLicenseButtonActionPerformed

    private void closeCurveWindowsMenuItemActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_closeCurveWindowsMenuItemActionPerformed
        closeCurveWindowsButtonActionPerformed(evt);
    }//GEN-LAST:event_closeCurveWindowsMenuItemActionPerformed

    private void showKLULicenseButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_showKLULicenseButtonActionPerformed
        try {
            InputStream in;
            in = StepssUI.class.getResourceAsStream("KLULicense.txt");
            File kluCopyrightFile = ownFile("KLULicense.txt");
            OutputStream streamOut = FileUtils.openOutputStream(kluCopyrightFile);
            IOUtils.copy(in, streamOut);
            in.close();
            streamOut.close();
            PlatformLauncher.openInEditor(kluCopyrightFile);
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_showKLULicenseButtonActionPerformed

    private void loadSSADirActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadSSADirActionPerformed

        fileChooser.setSelectedFile(new File(""));
        fileChooser.setDialogTitle("Choose SSA Working Directory");
        fileChooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        int returnVal = fileChooser.showOpenDialog(this);
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            ssaDirectory.setText(file.getAbsolutePath());
        } else {
            ssaDirectory.setText("");
        }
    }//GEN-LAST:event_loadSSADirActionPerformed

    /**
     * The files a small-signal run writes or deletes: the settings and the
     * disturbance, everything the engine writes under {@code base} in
     * {@code workDir}, and the results copied to {@code resultsDir}. When the
     * two folders are one, the results are listed twice.
     */
    static List<File> ssaRunFiles(File workDir, File resultsDir, String base) {
        List<File> files = new ArrayList<>();
        files.add(new File(workDir, my.stepss.ssa.SsaSettings.fileName(base)));
        files.add(new File(workDir, my.stepss.ssa.SsaDisturbance.fileName(base)));
        for (String name : my.stepss.ssa.SsaArchive.members(base)) {
            files.add(new File(workDir, name));
        }
        for (String suffix : my.stepss.ssa.SsaArchive.RESULT_SUFFIXES) {
            files.add(new File(resultsDir, base + suffix));
        }
        return files;
    }

    /**
     * Gets {@code workDir} ready for a small-signal run: writes the
     * disturbance and the settings file, and deletes the previous run's
     * results under {@code base}. Returns null on success, or why the run
     * must not start, on the convention of {@link #createPFCCommandFile}, or
     * {@link #KEPT} when {@code mayReplace} is false. Nothing is written or
     * deleted before {@code mayReplace} is asked.
     *
     * @param loaded every field that names a file the user loaded
     * @param workDir the run's working directory
     * @param resultsDir where the results are copied, {@code workDir} for none
     * @param base the results basename, already validated
     * @param analysisTime when to linearise, in seconds
     * @param forceSyn whether the engine needs $OMEGA_REF SYN
     * @param mayReplace whether the run may replace the files of
     *        {@link #ssaRunFiles}
     */
    static String prepareSsaRun(List<JTextField> loaded, File workDir,
            File resultsDir, String base, double analysisTime, boolean forceSyn,
            Predicate<List<File>> mayReplace)
            throws IOException {
        // Refused before anything is written or deleted: a loaded file of one
        // of these names is the user's, and the run would destroy it and then
        // hand the engine what is left. The fields the analysis does not read
        // count too, because the next time-domain run does read them.
        List<File> replaced = ssaRunFiles(workDir, resultsDir, base);
        File clash = loadedAmong(loaded, workDir, replaced);
        if (clash != null) {
            return "The run needs to write " + clash.getName()
                    + ", which is one of the loaded files.\n\n"
                    + "Choose a different results basename, or load a copy of"
                    + " that file under another name, so the analysis does not"
                    + " overwrite it.";
        }
        if (!mayReplace.test(replaced)) {
            return KEPT;
        }

        // The record carries a basename and a time and nothing else,
        // which every engine reads, so there is no capability gate here.
        File dstFile = new File(workDir, my.stepss.ssa.SsaDisturbance.fileName(base));
        FileUtils.writeStringToFile(dstFile,
                my.stepss.ssa.SsaDisturbance.text(base, analysisTime), "UTF-8");

        // An engine older than 3.88 refuses the analysis under
        // $OMEGA_REF COI, which is the engine's default, and one that
        // still has the integrated scheme refuses it under $SCHEME IN, so
        // a case that says nothing about either lands on a refusal. The
        // settings the run needs are generated the way the disturbance
        // above is and appended to the data files, where being last makes
        // them win; see SsaSettings. A current engine analyses the case in
        // the frame the case set, so it is given $SCHEME DE alone. The
        // user's own solver settings file is never touched, so the next
        // time-domain run is unaffected by having analysed the case.
        File settingsFile = new File(workDir, my.stepss.ssa.SsaSettings.fileName(base));
        FileUtils.writeStringToFile(settingsFile,
                my.stepss.ssa.SsaSettings.text(forceSyn), "UTF-8");

        // Last, after every refusal above, because it destroys the
        // previous run under this basename: a run that never starts must
        // leave that run intact. From here on the directory holds no
        // small-signal results, which is what lets the caller's modes-file
        // test mean this run rather than any earlier one. See
        // SsaArchive.clearPreviousRun for what a leftover would report.
        List<String> stuck = my.stepss.ssa.SsaArchive.clearPreviousRun(workDir, base);
        if (!stuck.isEmpty()) {
            return "A previous \"" + base + "\" run's results are still in\n"
                    + workDir.getAbsolutePath() + " and could not be removed:\n\n"
                    + String.join(", ", stuck) + "\n\n"
                    + "They would be read as this run's, so the analysis was not"
                    + " started. Delete them, or choose another results basename.";
        }
        return null;
    }

    /**
     * Copies a small-signal run's three results files from {@code workDir} to
     * {@code resultsDir}, replacing an earlier run's. Returns the names that
     * could not be replaced, empty on success.
     *
     * <p>Does nothing when the two are one folder: the results are already
     * there, and clearing the destination would delete them.
     */
    static List<String> copySsaResults(File workDir, File resultsDir, String base)
            throws IOException {
        List<String> notReplaced = new ArrayList<>();
        if (fileOps.sameFile(workDir, resultsDir)) {
            return notReplaced;
        }
        for (String suffix : my.stepss.ssa.SsaArchive.RESULT_SUFFIXES) {
            File srcFile = new File(workDir, base + suffix);
            File dstCopy = new File(resultsDir, base + suffix);
            // Cleared whether or not there is one to put in its place.
            // A _pf.dat this run did not write is some earlier run's,
            // and leaving it beside the new modes file is the same
            // substitution SsaArchive.clearPreviousRun exists to stop,
            // one directory further out: a v1 engine writes _pf and _ms
            // only when a mode passed its filter, so "the run produced
            // none" and "the copy skipped it" look identical here.
            if (dstCopy.exists() && !dstCopy.delete()) {
                notReplaced.add(dstCopy.getName());
                continue;
            }
            if (srcFile.exists()) {
                fileOps.copyFiletoFile(srcFile, dstCopy);
            }
        }
        return notReplaced;
    }

    private void ssaButton1ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_ssaButton1ActionPerformed
        // Runs the analysis in the engine. RAMSES reduces the linearised model
        // to a state matrix, solves the eigenproblem and writes the three
        // results files itself, so nothing external is invoked.
        //
        // The .dst is generated rather than copied from a bundled resource,
        // because the basename is the user's to choose: the EIG argument
        // names all three output files, so a per-run basename is what lets
        // several runs share one directory.

        // What the run's files were before it, once it may replace them.
        Map<File, SessionFiles.Stamp> replaced = Map.of();
        try {
            // First, before anything is written or deleted. createCommandFile
            // refuses this too, but it does so from inside the run, which is
            // past the point where the previous results under this basename
            // have already been cleared; see prepareSsaRun for why they
            // have to be.
            if (noSystemDataLoaded(dataFileList)) {
                banner.warn("No system data files are loaded."
                        + " Add at least one on the System Data tab.");
                return;
            }
            String base = ssaBasename.getText().trim();
            if (base.isEmpty()) {
                base = "ssa";
                ssaBasename.setText(base);
            }
            // The basename becomes both a filename and a Fortran record, so it
            // is checked before either is written. An apostrophe closes the EIG
            // argument early and the engine then writes nothing, which would
            // surface as the "No results were produced" dialog below, sending
            // the user to look for an engine message that was never about the
            // basename. A path separator writes the files somewhere the loader
            // will not look.
            if (!my.stepss.ssa.SsaDisturbance.validBasename(base)) {
                banner.warn("The results basename \"" + base + "\" cannot be used.\n\n"
                        + "It names the three results files and is written into the\n"
                        + "EIG disturbance record, so it may contain only letters,\n"
                        + "digits, dot, underscore and hyphen.");
                return;
            }

            // When to linearise. The default analyses the initial operating
            // point. A later time runs the simulation to that point with no
            // events first, which is why the generated file below carries none:
            // the engine linearises about whatever state it is in when EIG
            // fires, so an event in between would describe that instant rather
            // than an operating point.
            double analysisTime;
            try {
                analysisTime = my.stepss.ssa.SsaDisturbance.parseTime(ssaTime.getText());
            } catch (IllegalArgumentException ex) {
                banner.warn(ex.getMessage());
                return;
            }

            boolean forceSyn = !my.stepss.ssa.EngineVersion
                    .analysesEitherFrame(engineVersion);
            File resultsDir = ssaDirectory.getText().isEmpty()
                    ? myTempDir : new File(ssaDirectory.getText());
            Map<File, SessionFiles.Stamp> before =
                    sessionFiles.state(ssaRunFiles(myTempDir, resultsDir, base));
            String problem = prepareSsaRun(loadedFileFields(), myTempDir, resultsDir, base,
                    analysisTime, forceSyn, this::mayReplace);
            if (KEPT.equals(problem)) {
                return;
            }
            replaced = before;
            if (problem != null) {
                banner.warn(problem);
                return;
            }
            // Whatever that button would have archived has just been deleted,
            // and "the last run" is now this one, however it turns out. A
            // successful run switches it back on below.
            saveDynJac.setEnabled(false);
            lastRunDir = null;
            lastRunManifest = null;

            String tmpString = fileDist.getText();
            fileDist.setText(my.stepss.ssa.SsaDisturbance.fileName(base));
            ssaSettings = my.stepss.ssa.SsaSettings.fileName(base);
            ssa = true;
            // The console keeps what earlier analyses wrote, so each run says
            // where it starts. Without this a run that produced nothing leaves
            // a reason that reads as part of the previous run's tail.
            if (outputstreamSSA != null) {
                outputstreamSSA.message("--- small-signal stability analysis: "
                        + base + " ---");
            }
            try {
                runSimulationActionPerformed(evt);
                simulExecutorResultHandler.waitFor();
            } finally {
                // In a finally because all three outlive this handler if they
                // are not put back: the disturbance field is the user's, and
                // the other two decide what the *next* command file says.
                // Clearing the ssa flag inside runSimulation instead would
                // leave it set on every path that returns before the engine
                // is launched, and the next ordinary run would have its
                // observables silently suppressed.
                fileDist.setText(tmpString);
                ssaSettings = null;
                ssa = false;
            }

            // The analysis refuses rather than guessing when it cannot produce a
            // result it can justify, and says so through the exit code, so a
            // missing modes file is reported instead of failing silently later.
            File modes = new File(myTempDir.getAbsolutePath()
                    + System.getProperty("file.separator") + base + "_modes.dat");
            if (!modes.exists()) {
                // The settings the analysis needs are not worth naming as
                // the cause: the run was given them itself, so a failure is
                // something else and pointing at the solver settings would
                // send the user to edit a file that is already correct.
                banner.warn("No results were produced. The run was given $SCHEME DE"
                        + (forceSyn ? " and\n$OMEGA_REF SYN" : "") + ", so the\n"
                        + "reason is elsewhere: usually a system with more states than\n"
                        + "$EIG_MAX_STATES allows, or one with no differential states at\n"
                        + "all. The engine says which, at the end of the output below.");
                return;
            }

            java.util.List<String> notReplaced =
                    copySsaResults(myTempDir, resultsDir, base);
            if (!notReplaced.isEmpty()) {
                // Shown from where the engine wrote it instead, which is
                // the one copy known to be all of one run.
                resultsDir = myTempDir;
                banner.warn("An earlier run's results are still in "
                        + ssaDirectory.getText() + "\nand could not be replaced: "
                        + String.join(", ", notReplaced) + "\n\n"
                        + "This run was left in " + myTempDir.getAbsolutePath()
                        + " and is what the results window below shows.");
            }

            // Opened from wherever the files actually are. With no results
            // directory set they stay in the tool directory, and the window
            // header names that path, so a successful run cannot look
            // identical to a no-op.
            // The Jacobian stays where the run wrote it. Only the results are
            // copied out automatically, because the Jacobian is large and most
            // runs never want it; the button below is the deliberate step.
            //
            // No thresholds in the manifest. There are none on the record to
            // record, and the one floor the engine does apply is $PF_THRES,
            // which it writes into the modes file itself as pf_floor. Putting
            // a copy here would be a second place for it to be wrong.
            lastRunDir = new File(myTempDir.getAbsolutePath());
            lastRunManifest = new my.stepss.ssa.SsaArchive.Manifest(base,
                    Double.isNaN(engineVersion) ? null : Double.valueOf(engineVersion),
                    Double.valueOf(analysisTime), getVersion());
            saveDynJac.setEnabled(true);

            showSsaResults(resultsDir, base);
        } catch (InterruptedException | IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        } finally {
            // However the analysis ended: the generated disturbance and
            // settings are the session's own even when the engine refused.
            sessionFiles.record(replaced);
        }
    }//GEN-LAST:event_ssaButton1ActionPerformed

    /** Loads one run and shows it, reporting a parse failure rather than swallowing it. */
    private void showSsaResults(File dir, String basename) {
        try {
            my.stepss.ssa.SsaResultsWindow.open(this,
                    my.stepss.ssa.SsaResults.load(dir, basename));
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this,
                    "Could not read the results in " + dir + "\n\n" + ex.getMessage(),
                    "Small-signal results", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void saveDynJacActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_saveDynJacActionPerformed
        // Saves the last analysis as one file: the Jacobian it reduced, the
        // modes, participation factors and mode shapes it produced, and a
        // manifest naming the run. The same run wrote all of it, the Jacobian
        // from a JAC record at the same instant as the EIG record, so the
        // matrix in the archive is necessarily the one behind the eigenvalues
        // that were displayed rather than one a later run might have taken
        // from an edited case or a different time. That is why this button is
        // enabled by a successful analysis rather than standing on its own.
        //
        // What is deliberately NOT in it: the data files, the solver settings
        // and the disturbance. The archive is a record of a result, which is
        // what the button is named after, not an input someone else can re-run.
        if (lastRunDir == null || lastRunManifest == null) {
            return;
        }
        javax.swing.filechooser.FileFilter zip =
                extensionFilter(my.stepss.ssa.SsaArchive.Format.ZIP);
        javax.swing.filechooser.FileFilter tar =
                extensionFilter(my.stepss.ssa.SsaArchive.Format.TAR_GZ);
        fileChooser.resetChoosableFileFilters();
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        fileChooser.setDialogTitle("Save the small-signal run as one archive");
        fileChooser.addChoosableFileFilter(zip);
        fileChooser.addChoosableFileFilter(tar);
        fileChooser.setFileFilter(zip);
        fileChooser.setSelectedFile(new File(lastRunManifest.basename()
                + my.stepss.ssa.SsaArchive.Format.ZIP.extension()));
        int chose = fileChooser.showSaveDialog(this);
        javax.swing.filechooser.FileFilter picked = fileChooser.getFileFilter();
        File selected = fileChooser.getSelectedFile();
        // Left as the rest of the window expects to find it. A chooser that
        // keeps two archive filters would offer them to the next handler that
        // opens a .cfg or a .trj.
        fileChooser.resetChoosableFileFilters();
        if (chose != JFileChooser.APPROVE_OPTION) {
            return;
        }

        // A name that already spells a format wins over the filter: someone
        // who typed "run.tar.gz" has said what they want more plainly than the
        // drop-down they never touched. Otherwise the filter decides and the
        // extension is appended, so the file always says what it is.
        my.stepss.ssa.SsaArchive.Format format =
                my.stepss.ssa.SsaArchive.formatOfName(selected.getName());
        if (format == null) {
            format = picked == tar
                    ? my.stepss.ssa.SsaArchive.Format.TAR_GZ
                    : my.stepss.ssa.SsaArchive.Format.ZIP;
        }
        File target = my.stepss.ssa.SsaArchive.named(selected, format);
        if (!OverwritePrompt.allows(this, target)) {
            return;
        }

        java.util.List<String> absent;
        try {
            absent = my.stepss.ssa.SsaArchive.save(target, format, lastRunDir,
                    lastRunManifest);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this,
                    "Could not write " + target + "\n\n" + ex.getMessage(),
                    "Save dynamic Jacobian", JOptionPane.ERROR_MESSAGE);
            return;
        }
        // An absent _pf or _ms is a result, not a fault: the engine writes
        // neither when no mode passed real_limit, so a run that filtered
        // everything is complete without them. A missing Jacobian file is a
        // different matter, since one JAC record writes all four. Reporting
        // both the same way would put a warning dialog in front of an entirely
        // ordinary analysis, which is how a warning stops being read.
        StringBuilder faults = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        for (String name : absent) {
            if (my.stepss.ssa.SsaArchive.isOptional(name)) {
                expected.append(expected.length() == 0 ? "" : " and ").append(name);
            } else {
                faults.append("\n    ").append(name);
            }
        }
        if (faults.length() > 0) {
            JOptionPane.showMessageDialog(this,
                    "Saved the run \"" + lastRunManifest.basename() + "\" to\n"
                    + target + "\n\nThese were not in " + lastRunDir
                    + ", so they are not in the archive:" + faults,
                    "Save dynamic Jacobian", JOptionPane.WARNING_MESSAGE);
        } else if (expected.length() > 0) {
            banner.confirm("Saved the run \"" + lastRunManifest.basename()
                    + "\" to " + target + ". No mode passed real_limit, so the"
                    + " engine wrote no " + expected + " to archive.");
        } else {
            banner.confirm("Saved the run \"" + lastRunManifest.basename()
                    + "\" to " + target + ", Jacobian and results together.");
        }
    }//GEN-LAST:event_saveDynJacActionPerformed

    /** One archive format, as the save chooser offers it. */
    private static javax.swing.filechooser.FileFilter extensionFilter(
            final my.stepss.ssa.SsaArchive.Format format) {
        // Not FileNameExtensionFilter: that one matches the last dot only, so
        // ".tar.gz" reaches it as "gz" and the description would name a format
        // this application does not write on its own.
        return new javax.swing.filechooser.FileFilter() {
            @Override
            public boolean accept(File file) {
                return file.isDirectory() || file.getName()
                        .toLowerCase(java.util.Locale.ROOT)
                        .endsWith(format.extension());
            }

            @Override
            public String getDescription() {
                return format.description();
            }
        };
    }

    private void loadDynJacActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadDynJacActionPerformed
        // The other half of the button beside this one, and the reason the
        // archive carries a manifest at all: this opens a file that came from
        // somewhere else, so it has to be able to tell one of ours from a
        // holiday photo album and say which it got.
        fileChooser.resetChoosableFileFilters();
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        fileChooser.setDialogTitle("Open a small-signal archive");
        fileChooser.setSelectedFile(new File(""));
        // One filter over both formats, and All Files left in the drop-down
        // beside it. What makes a file one of ours is its first two bytes, not
        // its name, so an archive that came back from a mail client as
        // "archive.dat" opens perfectly well and has to remain reachable.
        javax.swing.filechooser.FileFilter archives =
                new javax.swing.filechooser.FileFilter() {
            @Override
            public boolean accept(File file) {
                return file.isDirectory()
                        || my.stepss.ssa.SsaArchive.formatOfName(file.getName()) != null;
            }

            @Override
            public String getDescription() {
                return "Small-signal archive (*.zip, *.tar.gz)";
            }
        };
        fileChooser.addChoosableFileFilter(archives);
        fileChooser.setFileFilter(archives);
        int chose = fileChooser.showOpenDialog(this);
        File archive = fileChooser.getSelectedFile();
        fileChooser.resetChoosableFileFilters();
        if (chose != JFileChooser.APPROVE_OPTION) {
            return;
        }

        // Unpacked under the tool directory, never over the current run: an
        // archive of a run called "ssa" would otherwise overwrite the "ssa" on
        // disk, and any results window already open on it would be describing
        // files that no longer exist. toolDir is also what the exit path
        // deletes, so nothing outlives the session.
        //
        // It is null only when initRamses() could not make it, which it
        // reports and then carries on from; without this the archive would be
        // refused by a stack trace rather than by a sentence.
        if (toolDir == null) {
            banner.warn("There is nowhere to unpack the archive: the toolchain"
                    + " directory could not be created when STEPSS started.");
            return;
        }
        my.stepss.ssa.SsaArchive.Loaded loaded;
        try {
            loaded = my.stepss.ssa.SsaArchive.load(archive, toolDir);
        } catch (IOException ex) {
            banner.warn(ex.getMessage());
            return;
        }

        my.stepss.ssa.SsaResultsWindow.open(this, loaded.results());
        banner.confirm(my.stepss.ssa.SsaArchive.describe(loaded.manifest(),
                archive.getName(), engineVersion));
    }//GEN-LAST:event_loadDynJacActionPerformed

    private void loadTrajToFileButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadTrajToFileButtonActionPerformed
        try {
            if (!savedOutputBool) {
                FileWriter outwriter;
                outwriter = new FileWriter(ownFile("output.trace"));
                outwriter.write(simulationOutput.getText());
                outwriter.close();
                savedOutputBool = true;
            }
            fileChooser.setSelectedFile(new File(""));
            fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
            FileNameExtensionFilter filter = new FileNameExtensionFilter("Ramses Trajectory File", "trj");
            fileChooser.setFileFilter(filter);
            fileChooser.setDialogTitle("Choose Output Trajectory File");
            int returnVal = fileChooser.showOpenDialog(this);
            fileChooser.resetChoosableFileFilters();
            if (returnVal == JFileChooser.APPROVE_OPTION) {
                File srcFile = fileChooser.getSelectedFile();
                if (!srcFile.exists()) {
                    JOptionPane.showConfirmDialog(null, "File does not exist!", "File not found.", JOptionPane.OK_OPTION, JOptionPane.ERROR_MESSAGE);
                    return;
                }
                File destFile = new File(myTempDir.getAbsolutePath() + System.getProperty("file.separator") + "output.trj");
                if (!fileOps.sameFile(srcFile, destFile) && !OverwritePrompt.allows(this, destFile)) {
                    return;
                }
                // The copy is the session's own: the user has the original. The
                // folder's own output.trj is not copied and stays the user's.
                Map<File, SessionFiles.Stamp> before = sessionFiles.state(List.of(destFile));
                fileOps.copyFiletoFile(srcFile, destFile);
                sessionFiles.record(before);
                saveTrajToFileButton.setEnabled(true);
                runDyngraphButton.setEnabled(true);
            }
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_loadTrajToFileButtonActionPerformed


    private void closeCurveWindowsButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_closeCurveWindowsButtonActionPerformed
        for (java.awt.Window window : curveWindows) {
            window.dispose();
        }
        curveWindows.clear();
        liveCurves = null;
    }//GEN-LAST:event_closeCurveWindowsButtonActionPerformed

    private void saveTrajToFileButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_saveTrajToFileButtonActionPerformed
        try {
            if (!savedOutputBool) {
                FileWriter outwriter;
                outwriter = new FileWriter(ownFile("output.trace"));
                outwriter.write(simulationOutput.getText());
                outwriter.close();
                savedOutputBool = true;
            }
            fileChooser.setSelectedFile(new File(""));
            fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
            FileNameExtensionFilter filter = new FileNameExtensionFilter("Ramses Trajectory File", "trj");
            fileChooser.setFileFilter(filter);
            fileChooser.setDialogTitle("Choose Output Trajectory File");
            int returnVal = fileChooser.showSaveDialog(this);
            fileChooser.resetChoosableFileFilters();
            if (returnVal == JFileChooser.APPROVE_OPTION) {
                File destFile = fileChooser.getSelectedFile();
                String filePath = destFile.getPath();
                if (!filePath.toLowerCase().endsWith(".trj")) {
                    destFile = new File(filePath + ".trj");
                }
                File srcFile = new File(myTempDir, RunOutputs.TRAJECTORY);
                if (fileOps.sameFile(srcFile, destFile)) {
                    banner.warn("That is the working trajectory itself, which the next run"
                            + " replaces. Choose another name or folder.");
                    return;
                }
                if (!OverwritePrompt.allows(this, destFile)) {
                    return;
                }
                if (!srcFile.exists()) {
                    JOptionPane.showMessageDialog(this, "<html>Trajectory file not found. Sorry. Report this.</html>", "Error", JOptionPane.ERROR_MESSAGE);
                } else {
                    fileOps.copyFiletoFile(srcFile, destFile);
                }
            }
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_saveTrajToFileButtonActionPerformed

    private void runDyngraphButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_runDyngraphButtonActionPerformed
        if (dyngraphExec == null || !dyngraphExec.exists()) {
            JOptionPane.showMessageDialog(this, "<html>The file <B>dyngraph</B> does not exist.</html>", "Executable not found!", JOptionPane.ERROR_MESSAGE);
            return;
        }
        // The single trajectory contract: a saved .trj is copied here on
        // load, so the picker needs no file chooser of its own.
        final File trajectory = new File(myTempDir, RunOutputs.TRAJECTORY);
        if (!trajectory.exists()) {
            // Checked before --list ever runs, not inferred from its exit
            // status afterwards: a missing trajectory and a too-old
            // DYNGRAPH binary both exit non-zero with empty stdout (see
            // openPickerFromListing), so without this upfront check a
            // missing trajectory would be misreported as an unsupported
            // binary. The button is enabled only when output.trj is on
            // disk, and this check stays for a file removed since.
            JOptionPane.showMessageDialog(this,
                    "<html>No trajectory was found to extract curves from:<br>"
                    + escapeHtml(trajectory.getAbsolutePath())
                    + "<br>Run a simulation with <B>Save output trajectories</B> enabled first.</html>",
                    "Extract Curves failed", JOptionPane.ERROR_MESSAGE);
            return;
        }
        final DyngraphRunner runner = new DyngraphRunner(dyngraphExec, myTempDir);
        analysisMessage("--- extract curves: " + trajectory.getName() + " ---");

        // get_observ_name rewinds the trajectory several times, so --list
        // scales with file size and must not run on the EDT: a SwingWorker
        // with a wait cursor, and the picker opens from done() on the EDT.
        runDyngraphButton.setEnabled(false);
        setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR));
        new SwingWorker<DyngraphRunner.ListResult, Void>() {
            @Override
            protected DyngraphRunner.ListResult doInBackground() throws IOException {
                return runner.list(trajectory);
            }

            @Override
            protected void done() {
                setCursor(java.awt.Cursor.getDefaultCursor());
                runDyngraphButton.setEnabled(true);
                DyngraphRunner.ListResult listing;
                try {
                    listing = get();
                } catch (Exception ex) {
                    Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
                    JOptionPane.showMessageDialog(StepssUI.this,
                            "<html>Could not run <B>dyngraph --list</B>:<br>"
                            + escapeHtml(String.valueOf(ex.getMessage())) + "</html>",
                            "Extract Curves failed", JOptionPane.ERROR_MESSAGE);
                    return;
                }
                openPickerFromListing(runner, trajectory, listing);
            }
        }.execute();
    }//GEN-LAST:event_runDyngraphButtonActionPerformed

    /**
     * Continues Extract Curves on the EDT once {@code --list} has returned.
     * Only reached once {@code runDyngraphButtonActionPerformed} has
     * confirmed the trajectory exists, so a non-zero exit with empty stdout
     * here is the genuine "binary too old" case, not a missing trajectory:
     * an old DYNGRAPH ignores {@code --list}, writes its filename prompt to
     * stderr (main.f90 sets {@code log=0}), hits EOF on its closed stdin and
     * exits non-zero with stdout empty.
     *
     * <p>Detection stays exit-status-first, not header-first: the header
     * check (inside ObservableIndex.parse) only catches a zero-exit program
     * that printed something unexpected, never a non-zero exit. Every
     * failure is a modal dialog leaving no partial state; the picker never
     * opens on one.
     */
    private void openPickerFromListing(DyngraphRunner runner, File trajectory,
            DyngraphRunner.ListResult listing) {
        // stderr only, never stdout: --list puts the observable index on
        // stdout for ObservableIndex.parse below, and echoing a few thousand
        // index lines into the console would bury the counts DYNGRAPH prints
        // on stderr, which are the part a reader wants. The exit status is
        // added only when it is not 0, so a clean run reads as its own output
        // rather than as a status line.
        analysisMessage(listing.stderr);
        if (listing.exitCode != 0) {
            analysisMessage("dyngraph --list exited " + listing.exitCode);
            String reason;
            if (listing.stdout.trim().isEmpty()) {
                reason = "The bundled DYNGRAPH does not support <B>--list</B>."
                        + "<br>It reported:<br>" + escapeHtml(listing.stderr);
            } else {
                reason = "<B>dyngraph --list</B> failed (exit " + listing.exitCode
                        + "):<br>" + escapeHtml(listing.stderr);
            }
            JOptionPane.showMessageDialog(this, "<html>" + reason + "</html>",
                    "Extract Curves failed", JOptionPane.ERROR_MESSAGE);
            return;
        }
        ObservableIndex index;
        try {
            index = ObservableIndex.parse(listing.stdout);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this,
                    "<html>The observable index could not be read:<br>"
                    + escapeHtml(String.valueOf(ex.getMessage())) + "</html>",
                    "Extract Curves failed", JOptionPane.ERROR_MESSAGE);
            return;
        }
        if (index.isEmpty()) {
            banner.warn("<html>The trajectory file carries no observables to plot.</html>");
            return;
        }
        java.util.List<Selection> selections = ObservablePicker.show(this, index);
        if (selections == null || selections.isEmpty()) {
            return; // cancelled; nothing changed
        }
        startPlotRun(runner, trajectory, selections);
    }

    /** The path of extraction {@code number}'s files in {@code dir}, without their extension. */
    static File extractionBase(File dir, int number) {
        return new File(dir, number == 1 ? "tempGnupOut" : "tempGnupOut-" + number);
    }

    /**
     * The first extraction number from {@code from} on whose names are both
     * free in {@code dir}. DYNGRAPH replaces its output files without asking,
     * and the working directory may hold a user's, or an earlier session's.
     */
    static int freeExtraction(File dir, int from) {
        int number = from;
        while (new File(extractionBase(dir, number) + ".cur").exists()
                || new File(extractionBase(dir, number) + ".plt").exists()) {
            number++;
        }
        return number;
    }

    /**
     * Writes the replay file and starts the non-interactive {@code -t} run.
     *
     * <p>The output base is per-extraction, because several extractions can
     * stay open in their own windows at once and each needs files the next
     * extraction will not overwrite. Saving the gnuplot pair is a window
     * action rather than a tab-bar one for the same reason: each window knows
     * the .cur it parsed, so it cannot save a different extraction's files.
     *
     * <p>Line 1 of the replay file is the trajectory's bare name
     * ({@code trajectory.getName()}, always {@code "output.trj"}), not its
     * absolute path: DyngraphRunner runs with {@code myTempDir} as the
     * working directory, so the relative name resolves the same way, and
     * being pure ASCII it survives {@link ReplayFile#CHARSET}
     * (ISO-8859-1) untouched. An absolute path here would mangle to '?' on
     * any byte outside Latin-1 - a working directory such as
     * {@code .../Πέτρος/} - leaving DYNGRAPH unable to open the trajectory
     * and the plot run failing with a raw Fortran backtrace.
     */
    private void startPlotRun(DyngraphRunner runner, File trajectory,
            java.util.List<Selection> selections) {
        File selCmd = engineInput("sel.cmd");
        // One basename per extraction, so a second extraction cannot overwrite
        // the files a window opened on the first is still showing, and so Save
        // in that window keeps meaning its own data. Counting on from the last
        // number keeps a window's name its own even when its files are deleted,
        // and names already in the working directory are passed over.
        extractionCount = freeExtraction(myTempDir, extractionCount + 1);
        File outputBase = extractionBase(myTempDir.getAbsoluteFile(), extractionCount);
        lastExtractionBase = outputBase;
        try {
            // Left in place after the run: it is the first thing worth
            // looking at when a plot comes out wrong.
            ReplayFile.write(selCmd, trajectory.getName(), selections);
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            JOptionPane.showMessageDialog(this,
                    "<html>Could not write the selection file:<br>"
                    + escapeHtml(String.valueOf(ex.getMessage())) + "</html>",
                    "Extract Curves failed", JOptionPane.ERROR_MESSAGE);
            return;
        }
        // Disabled before the run starts, not merely left alone: after a
        // previous successful extraction it is enabled, and a failed
        // re-run must not leave it pointing at a stale .plt and .cur pair
        // that DYNGRAPH may have truncated or half-written.
        runDyngraphButton.setEnabled(false);
        try {
            runner.plot(selCmd, outputBase, new DyngraphRunner.PlotListener() {
                public void onFinished(final int exitCode, final String stderr) {
                    SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            runDyngraphButton.setEnabled(true);
                            // Reported before either branch, so the console
                            // carries what DYNGRAPH said whichever way the run
                            // went. Success opens the window without a dialog,
                            // but still leaves a trace in the console.
                            analysisMessage(stderr);
                            if (exitCode == 0) {
                                openCurveWindow(outputBase, selections);
                            } else {
                                analysisMessage("dyngraph exited " + exitCode);
                                JOptionPane.showMessageDialog(StepssUI.this,
                                        "<html>Curve extraction failed (exit " + exitCode
                                        + "):<br>" + escapeHtml(stderr) + "</html>",
                                        "Extract Curves failed", JOptionPane.ERROR_MESSAGE);
                            }
                        }
                    });
                }
            });
        } catch (IOException ex) {
            runDyngraphButton.setEnabled(true);
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            JOptionPane.showMessageDialog(this,
                    "<html>Could not start <B>dyngraph</B>:<br>"
                    + escapeHtml(String.valueOf(ex.getMessage())) + "</html>",
                    "Extract Curves failed", JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Shows one extraction natively. Every successful extraction opens a new
     * window rather than replacing the last, because two are opened precisely
     * in order to compare them; WindowCascade keeps them from landing on top
     * of each other.
     *
     * <p>The labels come from the selection list the picker returned, not from
     * the generated .plt. Selection.label() reproduces DYNGRAPH's desc_obs
     * curve titles byte for byte, and selection order is column order in the
     * .cur, so the .plt carries nothing this does not already have.
     */
    private void openCurveWindow(File outputBase, java.util.List<Selection> selections) {
        java.util.List<String> labels = new java.util.ArrayList<String>();
        for (Selection selection : selections) {
            labels.add(selection.label());
        }
        File cur = new File(outputBase.getAbsolutePath() + ".cur");
        // Reading and parsing every row of a .cur scales with the run's
        // length and its observable count, so it must not run on the EDT -
        // the same rule the spec states for the live viewer's poll loop.
        // This callback is Swing's own guarantee of running on the EDT
        // (it is posted from DyngraphRunner.PlotListener via
        // invokeLater), so the read runs in a SwingWorker and only the
        // finished CurveData comes back to the EDT, in done().
        new javax.swing.SwingWorker<my.stepss.curves.CurveData, Void>() {
            @Override
            protected my.stepss.curves.CurveData doInBackground() throws IOException {
                return my.stepss.curves.CurReader.read(cur, labels);
            }

            @Override
            protected void done() {
                try {
                    trackCurveWindow(my.stepss.curves.CurveWindow.open(
                            StepssUI.this, get(),
                            "Curves - " + outputBase.getName() + " - "
                            + labels.size() + " observable(s)"));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException failed) {
                    // Fall back to the wrapper rather than logging and
                    // displaying a null cause: an ExecutionException with no
                    // cause would otherwise log a null throwable, which
                    // records nothing, and show the user the word "null".
                    Throwable cause = failed.getCause() != null
                            ? failed.getCause() : failed;
                    Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, cause);
                    JOptionPane.showMessageDialog(StepssUI.this,
                            "<html>Curves were extracted but could not be read back:<br>"
                            + escapeHtml(String.valueOf(cause.getMessage()))
                            + "<br><br>The file is " + escapeHtml(cur.getAbsolutePath())
                            + "</html>",
                            "Show curves failed", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void searchTextFieldActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_searchTextFieldActionPerformed
        try {
            highlighterIndex = simulationOutput.getText().indexOf(searchTextField.getText(), highlighterIndex + highlighterLen);
            if (highlighterIndex >= 0) {
                highlighterLen = searchTextField.getText().length();
                highlighter.addHighlight(highlighterIndex, highlighterIndex + highlighterLen, DefaultHighlighter.DefaultPainter);
                caretToFirstWordOfLine(highlighterIndex);
            } else {
                if (highlighterLen == 0) {
                    banner.warn("\"" + searchTextField.getText() + "\" is not in the output.");
                    highlighterIndex = 0;
                    highlighterLen = 0;
                    highlighter.removeAllHighlights();
                } else {
                    banner.warn("No more matches. Press Enter to search from the top again.");
                    highlighterIndex = 0;
                    highlighter.removeAllHighlights();
                }
            }
        } catch (BadLocationException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_searchTextFieldActionPerformed

    /**
     * Puts the caret on the first word of the line holding {@code offset},
     * which is what scrolls that line into view: the highlight the search has
     * just painted is of no use to anyone while it sits off-screen.
     *
     * <p>The caret lands on the line's first non-blank character where the
     * line has one, and on the line start otherwise. {@code getNextWord}
     * reports "there is no next word" by throwing, which is what a match
     * inside the trailing whitespace of the output produces, and the line
     * start is the right place to stop there rather than something the caller
     * should be logging as a fault.
     */
    private void caretToFirstWordOfLine(int offset) throws BadLocationException {
        int lineStart = simulationOutput.getLineStartOffset(simulationOutput.getLineOfOffset(offset));
        simulationOutput.setCaretPosition(lineStart);
        if (lineStart < simulationOutput.getDocument().getLength()
                && Character.isWhitespace(simulationOutput.getText(lineStart, 1).charAt(0))) {
            try {
                simulationOutput.setCaretPosition(Utilities.getNextWord(simulationOutput, lineStart));
            } catch (BadLocationException noNextWord) {
                // Nothing to move to; the caret stays where the line starts.
            }
        }
    }

    private void searchTextFieldFocusLost(java.awt.event.FocusEvent evt) {//GEN-FIRST:event_searchTextFieldFocusLost
        if ("".equals(searchTextField.getText())) {
            searchTextField.setText("Search...");
        }
    }//GEN-LAST:event_searchTextFieldFocusLost

    private void searchTextFieldFocusGained(java.awt.event.FocusEvent evt) {//GEN-FIRST:event_searchTextFieldFocusGained
        if (highlighterLen == 0) {
            searchTextField.setText("");
        }
        highlighterIndex = 0;
        highlighterLen = 0;
        highlighter = simulationOutput.getHighlighter();
        highlighter.removeAllHighlights();
    }//GEN-LAST:event_searchTextFieldFocusGained

    private void stopSimulationButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_stopSimulationButtonActionPerformed
        // Two presses, the same for every engine. The first asks the engine
        // to finish its step and exit (exit 0) through its standard input;
        // the second terminates the one process this run launched (non-zero).
        // Neither is the engine's failure. See StopChannel for why this is a
        // pipe and not a file in the working directory.
        final StopChannel stop = runStop;
        final StopChannel.Terminator watchdog = runWatchdog;
        if (stop == null || watchdog == null) {
            return;
        }
        if (!stopRequested) {
            stopRequested = true;
            stop.requestStop();
            if (stop.listening()) {
                userStoppedRun = true;
            } else {
                // An engine from before the listener: it ignored the flag and
                // will never read the line. Say so instead of leaving the
                // button looking broken; nothing is terminated on this press,
                // and the run is not marked as stopped: left alone it ends by
                // itself, and its own outcome is the one to report.
                banner.warn("This engine cannot stop cleanly. Press Stop again to terminate it.");
            }
            return;
        }
        userStoppedRun = true;
        watchdog.terminate();
        if (!stop.listening()) {
            // The request to press again has been answered.
            banner.clear();
        }
        runSimulation.setEnabled(true);
        // The watcher thread will not get here until the process is gone and
        // Run is enabled now, so freeze this run's window before another
        // run can open its own. finish() is idempotent enough for the
        // watcher to call it again on the same window.
        if (liveCurves != null) {
            liveCurves.finish();
            liveCurves = null;
        }
    }//GEN-LAST:event_stopSimulationButtonActionPerformed

    private void loadInitTraceButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadInitTraceButtonActionPerformed
        try {
            if (!savedOutputBool) {
                FileWriter outwriter;
                outwriter = new FileWriter(ownFile("output.trace"));
                outwriter.write(simulationOutput.getText());
                outwriter.close();
                savedOutputBool = true;
            }
            simulationOutput.setText("");
            BufferedReader initTraceFileBufReader;
            initTraceFileBufReader = new BufferedReader(new FileReader(new File(myTempDir, RunOutputs.INIT_TRACE)));
            String line;
            while ((line = initTraceFileBufReader.readLine()) != null) {
                simulationOutput.append(line);
                simulationOutput.append("\n");
            }
            initTraceFileBufReader.close();
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_loadInitTraceButtonActionPerformed

    private void clearSimulOutputActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_clearSimulOutputActionPerformed
        simulationOutput.setText("");
        loadContTrace.setEnabled(false);
        loadDiscTrace.setEnabled(false);
        loadOutput.setEnabled(false);
        loadInitTraceButton.setEnabled(false);
        clearSimulOutput.setEnabled(false);
        saveSimulOutput.setEnabled(false);
        stopSimulationButton.setEnabled(false);
        savedOutputBool = false;
        deleteTraces(sessionFiles, loadedFileFields(), myTempDir);
        ownFile("output.trace").delete();
        runSimulation.setEnabled(true);
    }//GEN-LAST:event_clearSimulOutputActionPerformed

    private void loadDiscTraceActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadDiscTraceActionPerformed
        try {
            if (!savedOutputBool) {
                File outfile = ownFile("output.trace");
                FileWriter outwriter = new FileWriter(outfile);
                outwriter.write(simulationOutput.getText());
                outwriter.close();
                savedOutputBool = true;
            }
            simulationOutput.setText("");
            File traceFile = new File(myTempDir, RunOutputs.DISC_TRACE);
            BufferedReader traceFileBufReader = new BufferedReader(new FileReader(traceFile));
            String line;
            while ((line = traceFileBufReader.readLine()) != null) {
                simulationOutput.append(line);
                simulationOutput.append("\n");
            }
            traceFileBufReader.close();
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_loadDiscTraceActionPerformed

    private void loadContTraceActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadContTraceActionPerformed
        try {
            if (!savedOutputBool) {
                File outfile = ownFile("output.trace");
                FileWriter outwriter = new FileWriter(outfile);
                outwriter.write(simulationOutput.getText());
                outwriter.close();
                savedOutputBool = true;
            }
            simulationOutput.setText("");
            File traceFile = new File(myTempDir, RunOutputs.CONT_TRACE);
            BufferedReader traceFileBufReader = new BufferedReader(new FileReader(traceFile));
            String line;
            while ((line = traceFileBufReader.readLine()) != null) {
                simulationOutput.append(line);
                simulationOutput.append("\n");
            }
            traceFileBufReader.close();
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_loadContTraceActionPerformed

    private void loadOutputActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadOutputActionPerformed
        try {
            if (!savedOutputBool) {
                File outfile = ownFile("output.trace");
                FileWriter outwriter = new FileWriter(outfile);
                outwriter.write(simulationOutput.getText());
                outwriter.close();
                savedOutputBool = true;
            } else {
                simulationOutput.setText("");
                File traceFile = ownFile("output.trace");
                BufferedReader traceFileBufReader = new BufferedReader(new FileReader(traceFile));
                String line;
                while ((line = traceFileBufReader.readLine()) != null) {
                    simulationOutput.append(line);
                    simulationOutput.append("\n");
                }
                traceFileBufReader.close();
            }
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_loadOutputActionPerformed

    private void saveSimulOutputActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_saveSimulOutputActionPerformed
        try {
            if (!savedOutputBool) {
                File outfile = ownFile("output.trace");
                FileWriter outwriter = new FileWriter(outfile);
                outwriter.write(simulationOutput.getText());
                outwriter.close();
                savedOutputBool = true;
            }
            fileChooser.setSelectedFile(new File(""));
            fileChooser.setDialogTitle("Choose File");
            fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
            int returnVal = fileChooser.showSaveDialog(this);
            if (returnVal == JFileChooser.APPROVE_OPTION) {
                File file = fileChooser.getSelectedFile();
                if (!OverwritePrompt.allows(this, file)) {
                    return;
                }
                FileWriter ryt = new FileWriter(file);
                BufferedWriter out = new BufferedWriter(ryt);
                out.write(simulationOutput.getText());
                out.flush();
                out.close();
            }
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_saveSimulOutputActionPerformed

    private void runSimulationActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_runSimulationActionPerformed
        // Captured here, not at the point of use. Small-signal analysis reaches
        // this method with the ssa flag set (see the EIG button, which sets it
        // and then calls this) and createCommandFile writes no observable rows
        // when it is set, so a live curve window opened for such a run would
        // wait for data the engine was told not to write. Reading the flag
        // once, before any of the work below, is what keeps the two decisions
        // from disagreeing; the button clears it when its run is over.
        final boolean runtimeCurves = !ssa && anyRuntimeObservable();
        final List<File> written = ssa ? List.of() : RunOutputs.written(myTempDir,
                saveOutputTrajButton.isSelected(), saveInitButton.isSelected(),
                saveContTrace.isSelected(), saveDiscTrace.isSelected(), runtimeCurves);
        // Before createCommandFile, which writes the command file and switches
        // the trace buttons: a run the user declines changes neither.
        String problem = runProblem(loadedFileFields(), myTempDir, written, this::mayReplace);
        if (KEPT.equals(problem)) {
            return;
        }
        if (problem == null) {
            problem = createCommandFile();
        }
        if (problem != null) {
            banner.warn(problem);
            return;
        }
        CommandLine command;
        loadOutputActionPerformed(evt);
        savedOutputBool = false;
        // The console keeps earlier runs' text, so where this run's starts is
        // noted here and the outcome below reads only what follows it. A
        // small-signal run writes to the Analysis tab instead and reports its
        // own outcome, so only a time-domain run is judged by RamsesOutcome.
        final int outputStart = simulationOutput.getDocument().getLength();
        final boolean timeDomain = !ssa;
        userStoppedRun = false;

        if (ramsesExec == null || !ramsesExec.exists()) {
            JOptionPane.showMessageDialog(this, "<html>The file <B>dynsim</B> does not exist. .</html>", "Executable not found!", JOptionPane.ERROR_MESSAGE);
            return;
        } else {
            command = new CommandLine(ramsesExec.getAbsolutePath());
        }

        // Before anything below records this run as the one in progress. See
        // RunOutputs. Read once, so that the box changing during the run does
        // not change which trajectory the buttons are offered on afterwards.
        final boolean saveTrajectory = saveOutputTrajButton.isSelected();
        if (!RunOutputs.clearPreviousRun(myTempDir, timeDomain && saveTrajectory)) {
            banner.warn("The previous run's " + RunOutputs.TRAJECTORY + " is still in\n"
                    + myTempDir.getAbsolutePath() + " and could not be removed.\n\n"
                    + "It would be read as this run's, so the simulation was not"
                    + " started. Delete it, or close what holds it open, and run again.");
            return;
        }
        runDyngraphButton.setEnabled(false);
        saveTrajToFileButton.setEnabled(false);

        command.addArgument("-t" + engineInput("cmd.txt").getAbsolutePath());
        // Turns on the engine's stop listener; an older engine ignores it.
        command.addArgument(StopChannel.FLAG);

        simulExecutorResultHandler = new DefaultExecuteResultHandler();
        simulExecutor = new DefaultExecutor();
        simulExecutor.setExitValue(1);
        ShutdownHookProcessDestroyer processDestroyer = new ShutdownHookProcessDestroyer();
        // On every run, small-signal included. A run launched with no stream
        // handler does not discard the engine's output so much as hide it:
        // Commons Exec then falls back to the JVM's own stdout, which a
        // windowed application has no view of. The engine has no log file to
        // fall back on either -- run as an executable it writes to the
        // terminal (ramses.f90 sets log to OUTPUT_UNIT; only the C API takes a
        // file) -- so the reason a refused analysis gives would reach nowhere.
        //
        // Safe from the EIG button, which blocks the event thread in waitFor()
        // until the engine exits: the sink marshals its appends with
        // invokeLater, so the pump threads never wait on the blocked thread,
        // and the queued text lands as soon as the handler returns.
        // The same engine, on whichever tab asked for it. An analysis is
        // launched through this method too, so the destination is chosen here
        // rather than duplicating the launch: with `ssa` set the output
        // belongs beside the button that started it, on the Analysis tab.
        final StopChannel streamHandler = ssa
                ? new StopChannel(outputstreamSSA, outputstreamSSAErr)
                : new StopChannel(outputstream, outputstreamErr);
        simulExecutor.setStreamHandler(streamHandler);
        simulExecutor.setWorkingDirectory(myTempDir);
        simulExecutor.setProcessDestroyer(processDestroyer);
        // What the Stop button acts on: this run's pipe for the first press,
        // this run's process for the second, which is a forced kill and not a
        // request the engine could answer by finishing its step.
        final StopChannel.Terminator watchdog = new StopChannel.Terminator();
        simulExecutor.setWatchdog(watchdog);
        runStop = streamHandler;
        runWatchdog = watchdog;
        stopRequested = false;
        final File runtimeCur = new File(myTempDir, RunOutputs.RUNTIME_CURVES);
        if (runtimeCurves) {
            // Before the launch, not after it. execute() returns before the
            // child is forked, so deleting afterwards races the engine: if the
            // engine won, the unlink would take a file it already holds open,
            // the reader would see no file for the whole run, and the window
            // would sit on "no data yet" and then freeze. Java wins by a wide
            // margin in practice, because the engine only opens this file after
            // parsing settings, data and disturbances, but the ordering costs
            // nothing to get right.
            //
            // Deleting at all: the poller's first read happens immediately,
            // while the engine is still starting, so a file left by an earlier
            // run would be read as though it belonged to this one.
            if (runtimeCur.exists() && !runtimeCur.delete()) {
                Logger.getLogger(StepssUI.class.getName()).log(Level.WARNING,
                        "Could not delete the previous run''s {0}; the run-time"
                        + " window may briefly show the previous run.",
                        runtimeCur.getName());
            }
        }
        // After the deletions above and before the engine can write anything, so
        // that what differs once it has exited is what this run wrote.
        final Map<File, SessionFiles.Stamp> before = sessionFiles.state(written);
        boolean started = false;
        try {
            simulExecutor.execute(command, simulExecutorResultHandler);
            started = true;
            statusBar.running("Simulating");
            runSimulation.setEnabled(false);
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
        // Whether there is a process to wait for at all. execute() only throws
        // synchronously when the working directory is missing, and in that case
        // the result handler is never completed: a watcher waiting on it would
        // block for the rest of the session and never re-enable Run.
        final boolean launched = started;
        clearSimulOutput.setEnabled(true);
        loadOutput.setEnabled(true);
        saveSimulOutput.setEnabled(true);
        stopSimulationButton.setEnabled(true);
        savedOutputBool = false;
        if (saveInitButton.isSelected()) {
            loadInitTraceButton.setEnabled(true);
        } else {
            loadInitTraceButton.setEnabled(false);
        }
        my.stepss.curves.LiveCurveWindow opened = null;
        // One window per run. Opened whenever the engine was asked for
        // observables, even if it then writes nothing: a window that says the
        // engine has produced no data yet is more useful than a run that
        // silently plots nothing.
        if (runtimeCurves) {
            opened = my.stepss.curves.LiveCurveWindow.open(this, runtimeCur,
                    "Run-time curves");
            trackCurveWindow(opened);
        }
        liveCurves = opened;
        // The watcher thread below must finish THIS run's window, so it captures
        // it here rather than reading the field later. Pressing Stop twice
        // re-enables Run directly on the EDT without waiting for the watcher, so
        // a second run can start and overwrite the field while the first
        // watcher is still sleeping: reading the field then would finish the new
        // run's window and leave the old one polling forever.
        final my.stepss.curves.LiveCurveWindow myCurves = opened;
        // This run's handler, captured like myCurves: a second run replaces the
        // field, and this thread must wait for the process it was started for.
        final DefaultExecuteResultHandler myHandler = simulExecutorResultHandler;
        // And this run's stop handle, so the end of this run clears the fields
        // only while they are still its own.
        final StopChannel myStop = streamHandler;
        (new Thread() {
            @Override
            public void run() {
                try {
                    // The process itself, not a sentinel file: the engine
                    // writes no lock file, so the only reliable signal that
                    // its output is complete is its exit. waitFor() returns when the child has exited and its
                    // output pumps have been joined, so the file on disk is
                    // complete and closed before anything below reads it.
                    if (launched) {
                        myHandler.waitFor();
                    }
                } catch (InterruptedException ex) {
                    Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
                    Thread.currentThread().interrupt();
                }
                // Read here, once the process is gone. A run that never
                // launched has no exit value and is not judged.
                final int exitValue = launched && myHandler.hasResult()
                        ? myHandler.getExitValue() : 0;
                final boolean stoppedByUser = userStoppedRun;
                // After the engine has exited, so its final flush has landed.
                // LiveCurveWindow.finish does one last read on its own thread
                // rather than here, and never throws, which matters because
                // the invokeLater below is what re-enables the Run button: see
                // the contract on finish().
                //
                // myCurves, not the liveCurves field. This thread belongs to one
                // run and must finish that run's window even if another run has
                // replaced the field in the meantime.
                if (myCurves != null) {
                    myCurves.finish();
                }
                // Marshalled rather than called straight from this thread.
                // Swing is not thread safe and these are Swing calls; they
                // have always been made from here, which mostly worked and
                // was never right.
                SwingUtilities.invokeLater(() -> {
                    // The exit value decides the message: a run the engine
                    // stopped early (a voltage guard, a divergence, a numerical
                    // failure) must not say "Simulation finished" like one that
                    // reached STOP. The console text is read here, on the EDT, after
                    // the sink's queued appends: waitFor() joined the pumps
                    // first, so every line of this run is already queued ahead.
                    if (timeDomain) {
                        String text = simulationOutput.getText();
                        RamsesOutcome outcome = RamsesOutcome.of(exitValue, stoppedByUser,
                                text.substring(Math.min(outputStart, text.length())));
                        if (outcome.severity() == RamsesOutcome.Severity.ERROR) {
                            statusBar.failed(outcome.headline());
                            banner.warn(outcome.detail());
                        } else {
                            statusBar.finished(outcome.headline());
                        }
                    } else {
                        statusBar.finished("Simulation finished");
                    }
                    if (runStop == myStop) {
                        if (stopRequested && !myStop.listening()) {
                            // The run ended by itself after the banner asked
                            // for a second press; the request is moot.
                            banner.clear();
                        }
                        // Nothing left for Stop to act on, which also keeps the
                        // window-closing path from addressing a finished run.
                        runStop = null;
                        runWatchdog = null;
                    }
                    // Before Run is offered again, so that the next run does
                    // not ask about this one's files.
                    sessionFiles.record(before);
                    runSimulation.setEnabled(true);
                    // On the file, not on how the run ended. See RunOutputs.
                    boolean trajectory = saveTrajectory
                            && RunOutputs.hasTrajectory(myTempDir);
                    saveTrajToFileButton.setEnabled(trajectory);
                    runDyngraphButton.setEnabled(trajectory);
                });
            }
        }).start();
    }//GEN-LAST:event_runSimulationActionPerformed

    private void nppObsButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_nppObsButtonActionPerformed
        nppOpen(evt, fileObs.getText());
    }//GEN-LAST:event_nppObsButtonActionPerformed

    private void observFileWizButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_observFileWizButtonActionPerformed
        if (observFileWizButton.isSelected()) {
            jPanel7.setVisible(true);
            saveOutputTrajButton.setSelected(true);
        } else {
            jPanel7.setVisible(false);
            if (fileObs.getText().equals("")) {
                saveOutputTrajButton.setSelected(false);
            }
        }
    }//GEN-LAST:event_observFileWizButtonActionPerformed

    private void loadObsButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadObsButtonActionPerformed
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        FileNameExtensionFilter filter = new FileNameExtensionFilter("Ramses Data File", "dat");
        fileChooser.setFileFilter(filter);
        fileChooser.setDialogTitle("Choose Observables File");
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            fileObs.setText(file.getAbsolutePath());
        } else {
            fileObs.setText("");
        }
        if (!fileObs.getText().equals("")) {
            saveOutputTrajButton.setSelected(true);
        }
    }//GEN-LAST:event_loadObsButtonActionPerformed

    private void saveOutputTrajButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_saveOutputTrajButtonActionPerformed
        if (!saveOutputTrajButton.isSelected()) {
            clearObsFileButtonActionPerformed(evt);
        } else {
            banner.warn("A trajectory will be saved, so an observables file is"
                    + " needed. Load one on the Observables tab, or use the"
                    + " observable dialog.");
        }
    }//GEN-LAST:event_saveOutputTrajButtonActionPerformed

    private void clearObsFileButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_clearObsFileButtonActionPerformed
        observables.reset();
        observFileWizButtonActionPerformed(null);
    }//GEN-LAST:event_clearObsFileButtonActionPerformed

    private void nppData10ButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_nppData10ButtonActionPerformed
        nppOpen(evt, fileData10.getText());
    }//GEN-LAST:event_nppData10ButtonActionPerformed

    private void nppData9ButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_nppData9ButtonActionPerformed
        nppOpen(evt, fileData9.getText());
    }//GEN-LAST:event_nppData9ButtonActionPerformed

    private void loadData9ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadData9ActionPerformed
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        FileNameExtensionFilter filter = new FileNameExtensionFilter("Ramses Data File", "dat");
        fileChooser.setFileFilter(filter);
        fileChooser.setDialogTitle("Choose Data File");
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            fileData9.setText(file.getAbsolutePath());
        } else {
            fileData9.setText("");
        }
    }//GEN-LAST:event_loadData9ActionPerformed

    private void nppData8ButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_nppData8ButtonActionPerformed
        nppOpen(evt, fileData8.getText());
    }//GEN-LAST:event_nppData8ButtonActionPerformed

    private void loadData8ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadData8ActionPerformed
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        FileNameExtensionFilter filter = new FileNameExtensionFilter("Ramses Data File", "dat");
        fileChooser.setFileFilter(filter);
        fileChooser.setDialogTitle("Choose Data File");
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            fileData8.setText(file.getAbsolutePath());
        } else {
            fileData8.setText("");
        }
    }//GEN-LAST:event_loadData8ActionPerformed

    private void nppData7ButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_nppData7ButtonActionPerformed
        nppOpen(evt, fileData7.getText());
    }//GEN-LAST:event_nppData7ButtonActionPerformed

    private void loadData7ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadData7ActionPerformed
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        FileNameExtensionFilter filter = new FileNameExtensionFilter("Ramses Data File", "dat");
        fileChooser.setFileFilter(filter);
        fileChooser.setDialogTitle("Choose Data File");
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            fileData7.setText(file.getAbsolutePath());
        } else {
            fileData7.setText("");
        }
    }//GEN-LAST:event_loadData7ActionPerformed

    private void nppData6ButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_nppData6ButtonActionPerformed
        nppOpen(evt, fileData6.getText());
    }//GEN-LAST:event_nppData6ButtonActionPerformed

    private void loadData6ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadData6ActionPerformed
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        FileNameExtensionFilter filter = new FileNameExtensionFilter("Ramses Data File", "dat");
        fileChooser.setFileFilter(filter);
        fileChooser.setDialogTitle("Choose Data File");
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            fileData6.setText(file.getAbsolutePath());
        } else {
            fileData6.setText("");
        }
    }//GEN-LAST:event_loadData6ActionPerformed

    private void loadDistActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadDistActionPerformed
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        FileNameExtensionFilter filter = new FileNameExtensionFilter("Ramses Disturbance File", "dst");
        fileChooser.setFileFilter(filter);
        fileChooser.setDialogTitle("Choose Disturbance File");
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            fileDist.setText(file.getAbsolutePath());
        } else {
            fileDist.setText("");
        }
    }//GEN-LAST:event_loadDistActionPerformed

    private void nppDstButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_nppDstButtonActionPerformed
        nppOpen(evt, fileDist.getText());
    }//GEN-LAST:event_nppDstButtonActionPerformed

    private void loadDiagramActionPerformed(java.awt.event.ActionEvent evt) {
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        FileNameExtensionFilter filter =
                new FileNameExtensionFilter("Annotated one-line diagram", "svg");
        fileChooser.setFileFilter(filter);
        fileChooser.setDialogTitle("Choose One-Line Diagram SVG");
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            fileDiagram.setText(file.getAbsolutePath());
        } else {
            fileDiagram.setText("");
        }
    }

    /**
     * Opens a file in the platform's application for its type, rather than in a
     * text editor.
     *
     * <p>The sibling of {@link #nppOpen}, and separate from it on purpose. That
     * one falls back to Notepad and to {@code open -t}, which shows an SVG as
     * XML source; this one falls back to the shell's own open, so a drawing
     * reaches a drawing program.
     */
    private void nppOpenDefault(String filename) {
        if (filename.isEmpty()) {
            banner.warn("No one-line diagram is loaded. Add one on the System Data tab.");
            return;
        }
        File target = new File(filename);
        if (!target.exists()) {
            banner.warn("<html>The file <B>" + target.getName()
                    + "</B> does not exist.</html>");
            return;
        }
        try {
            PlatformLauncher.openInDefaultApplication(target);
        } catch (IOException ex) {
            banner.warn("<html>Could not open " + target.getAbsolutePath()
                    + "<br><br>" + ex.getMessage() + "</html>");
        }
    }

    private void nppData5ButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_nppData5ButtonActionPerformed
        nppOpen(evt, fileData5.getText());
    }//GEN-LAST:event_nppData5ButtonActionPerformed

    private void nppData4ButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_nppData4ButtonActionPerformed
        nppOpen(evt, fileData4.getText());
    }//GEN-LAST:event_nppData4ButtonActionPerformed

    private void nppData3ButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_nppData3ButtonActionPerformed
        nppOpen(evt, fileData3.getText());
    }//GEN-LAST:event_nppData3ButtonActionPerformed

    private void nppData2ButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_nppData2ButtonActionPerformed
        nppOpen(evt, fileData2.getText());
    }//GEN-LAST:event_nppData2ButtonActionPerformed

    private void nppData1ButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_nppData1ButtonActionPerformed
        nppOpen(evt, fileData1.getText());
    }//GEN-LAST:event_nppData1ButtonActionPerformed

    private void loadData5ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadData5ActionPerformed
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        FileNameExtensionFilter filter = new FileNameExtensionFilter("Ramses Data File", "dat");
        fileChooser.setFileFilter(filter);
        fileChooser.setDialogTitle("Choose Data File");
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            fileData5.setText(file.getAbsolutePath());
        } else {
            fileData5.setText("");
        }
    }//GEN-LAST:event_loadData5ActionPerformed

    private void clearDataFilesActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_clearDataFilesActionPerformed
        for (JTextField s : dataFileList) {
            s.setText("");
        }
        fileDist.setText("");
        fileDiagram.setText("");
    }//GEN-LAST:event_clearDataFilesActionPerformed

    private void loadData4ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadData4ActionPerformed
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        FileNameExtensionFilter filter = new FileNameExtensionFilter("Ramses Data File", "dat");
        fileChooser.setFileFilter(filter);
        fileChooser.setDialogTitle("Choose Data File");
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            fileData4.setText(file.getAbsolutePath());
        } else {
            fileData4.setText("");
        }
    }//GEN-LAST:event_loadData4ActionPerformed

    private void loadData3ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadData3ActionPerformed
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        FileNameExtensionFilter filter = new FileNameExtensionFilter("Ramses Data File", "dat");
        fileChooser.setFileFilter(filter);
        fileChooser.setDialogTitle("Choose Data File");
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            fileData3.setText(file.getAbsolutePath());
        } else {
            fileData3.setText("");
        }
    }//GEN-LAST:event_loadData3ActionPerformed

    private void loadData2ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadData2ActionPerformed
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        FileNameExtensionFilter filter = new FileNameExtensionFilter("Ramses Data File", "dat");
        fileChooser.setFileFilter(filter);
        fileChooser.setDialogTitle("Choose Data File");
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            fileData2.setText(file.getAbsolutePath());
        } else {
            fileData2.setText("");
        }
    }//GEN-LAST:event_loadData2ActionPerformed

    private void loadData1ActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadData1ActionPerformed
        fileChooser.setSelectedFile(new File(""));
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        FileNameExtensionFilter filter = new FileNameExtensionFilter("Ramses Data File", "dat");
        fileChooser.setFileFilter(filter);
        fileChooser.setDialogTitle("Choose Data File");
        int returnVal = fileChooser.showOpenDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            File file = fileChooser.getSelectedFile();
            fileData1.setText(file.getAbsolutePath());
        } else {
            fileData1.setText("");
        }
    }//GEN-LAST:event_loadData1ActionPerformed

    /**
     * The results a power-flow run leaves in its working directory: the four
     * legacy-named .res exports, the in_svc.res and in_flow.res exports added
     * for helios' per-table export mechanism, the in_volt_trfo.dat file whose
     * appearance signals a completed run (see the completion thread in
     * {@link #runPFActionPerformed}), and {@link #DIAGRAM_OUTPUT}.
     */
    private static final List<String> PFC_RESULT_FILES = List.of(
            "in_net.res", "in_trfo.res", "in_gen.res", "in_bal.res",
            "in_svc.res", "in_flow.res", "in_volt_trfo.dat", DIAGRAM_OUTPUT);

    /** The files a power-flow run writes or deletes in {@code workDir}. */
    private static List<File> powerFlowRunFiles(File workDir) {
        List<File> files = new ArrayList<>();
        for (String name : PFC_RESULT_FILES) {
            files.add(new File(workDir, name));
        }
        files.add(new File(workDir, PFC_COMMAND_FILE));
        return files;
    }

    /**
     * Deletes every file of {@link #PFC_RESULT_FILES} from {@code workDir}.
     * Called at the start of a run so a run that helios aborts partway through
     * cannot leave any of the previous run's results, diagram included,
     * looking like they belong to the run just made.
     */
    private static void deletePFCResultFiles(File workDir) {
        for (String name : PFC_RESULT_FILES) {
            Path p = Paths.get(workDir.getAbsolutePath(), name);
            if (Files.exists(p)) {
                try {
                    Files.delete(p);
                } catch (IOException ex) {
                    Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
                }
            }
        }
    }

    /**
     * Gets {@code workDir} ready for a power-flow run: empties the last of
     * {@code rows}, writes PFCcmd.txt from them, and deletes the previous
     * run's results. Returns null on success, or why the run is refused, on
     * the convention of {@link #createPFCCommandFile}.
     *
     * <p>A run is refused before anything is written or deleted when another
     * row, the diagram slot or one of {@code others} names one of
     * {@link #powerFlowRunFiles}. That file is the user's, and the run would
     * destroy it. {@code others} are the fields the power flow does not read
     * and a dynamic run does.
     *
     * <p>The command file must not name a file this method deletes. The last
     * row is row ten, which Add Helios results to data points at
     * in_volt_trfo.dat in {@code workDir}, and {@link #deletePFCResultFiles}
     * removes that file, so the row is emptied before the command file is
     * written, or Helios is handed a data file that is gone by the time it
     * starts.
     *
     * <p>A refused run puts the row back. It holds the power-flow
     * initialisation file the next dynamic run reads, and a refusal must not
     * drop it from that run unnoticed.
     */
    static String preparePowerFlowRun(List<JTextField> rows, JTextField diagram,
            List<JTextField> others, File workDir) {
        List<JTextField> filled = new ArrayList<>(rows.subList(0, rows.size() - 1));
        filled.add(diagram);
        filled.addAll(others);
        File loaded = loadedAmong(filled, workDir, powerFlowRunFiles(workDir));
        if (loaded != null) {
            return "The power flow overwrites or deletes " + loaded.getName()
                    + " in the working directory, and that file is one of the loaded"
                    + " files. Load a copy under another name, then run again.";
        }
        JTextField solutionRow = rows.get(rows.size() - 1);
        String solution = solutionRow.getText();
        solutionRow.setText("");
        String problem = createPFCCommandFile(rows, diagram, workDir);
        if (problem != null) {
            solutionRow.setText(solution);
            return problem;
        }
        deletePFCResultFiles(workDir);
        return null;
    }

    private void runPFActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_runPFActionPerformed
        // Before preparePowerFlowRun, which empties row ten and deletes the
        // previous results: a run refused here leaves both as they were.
        if (heliosExec == null || !heliosExec.exists()) {
            JOptionPane.showMessageDialog(this, "<html>The file <B>helios</B> does not exist.</html>", "Executable not found!", JOptionPane.ERROR_MESSAGE);
            return;
        }
        String problem = preparePowerFlowRun(dataFileList, fileDiagram,
                List.of(fileDist, fileObs), myTempDir);
        if (problem != null) {
            banner.warn(problem);
            return;
        }
        CommandLine command = new CommandLine(heliosExec.getAbsolutePath());

        // No loadOutputActionPerformed / savedOutputBool here. That pair
        // belongs to runSimulationActionPerformed: both act on the Dynamic
        // Simulation console and its output.trace backup, which a power-flow
        // run has nothing to do with. Called here, Run power flow would
        // rewrite output.trace with the simulation console's text and refill
        // that console on a tab the user is not looking at. This tab's own
        // reset is clearPFCOutputActionPerformed, below.

        // helios exits 0 even when it fails to converge, and can abort before
        // its final VT export; without this, a leftover .res/.dat file from
        // the previous run would still be sitting there for the load buttons
        // to display as if it belonged to the run just made. Clearing the
        // pane and disabling every result-loading button up front (reusing
        // the same reset the "Clear All" button performs), together with
        // preparePowerFlowRun deleting every prior result file above, means
        // nothing stale can survive into this run;
        // the completion thread below re-enables the buttons once helios'
        // own export produces fresh files.
        clearPFCOutputActionPerformed(evt);
        powerFlowRun++;

        // helios prints its banner only on the interactive path, so a -t run
        // opens the console on whatever the first data file has to say. Put it
        // back here, where the console is already ours and already empty.
        pfcPane.append(HeliosLog.BANNER);

        // helios matches "-t" as its own argv token and takes the path as the next
        // one; the concatenated Fortran form "-t<path>" is never recognised.
        command.addArgument("-t");
        command.addArgument(myTempDir.getAbsolutePath() + System.getProperty("file.separator") + PFC_COMMAND_FILE);

        simulExecutorResultHandler = new DefaultExecuteResultHandler();
        simulExecutor = new DefaultExecutor();
        // helios' documented exit-status contract (../stepss-helios/README.md,
        // docs/tui-guide.md#exit-status): 0 is the only success value. 1 and 2
        // are both failures as far as Commons Exec is concerned; the distinction
        // between them is reported to the user by reportHeliosExitStatus below.
        simulExecutor.setExitValue(0);
        ShutdownHookProcessDestroyer processDestroyer = new ShutdownHookProcessDestroyer();
        // stderr also goes through a tee into heliosStderr so the completion
        // thread can look for the "helios: status: ..." line without disturbing
        // what already gets shown, merged with stdout, in pfcPane. Every line
        // of it is progress, so it reaches the pane unfiltered.
        final ByteArrayOutputStream heliosStderr = new ByteArrayOutputStream();
        // stdout is the stream carrying the six result tables, which the six
        // buttons below the console exist to show on demand; HeliosLog.Filter
        // keeps helios' progress lines out of it and drops the tables. Its tee
        // holds the unfiltered text so reportHeliosExitStatus can produce all
        // of it when helios exits non-zero - see HeliosLog for why that matters.
        final ByteArrayOutputStream heliosStdout = new ByteArrayOutputStream();
        PumpStreamHandler streamHandler = new PumpStreamHandler(
                new TeeOutputStream(new HeliosLog.Filter(outputstreamPFC), heliosStdout),
                new TeeOutputStream(outputstreamPFCErr, heliosStderr));
        simulExecutor.setStreamHandler(streamHandler);

        simulExecutor.setWorkingDirectory(myTempDir);
        simulExecutor.setProcessDestroyer(processDestroyer);
        // Captured so the completion thread below reports on the run this
        // invocation started, even if the shared simulExecutorResultHandler
        // field is reassigned by another action before the thread wakes up.
        final DefaultExecuteResultHandler resultHandler = simulExecutorResultHandler;
        // Read on the EDT and captured, so the completion thread reports on the
        // run this invocation started even if the field is edited meanwhile.
        final String diagramTemplate = fileDiagram.getText();
        final int runNumber = powerFlowRun;
        try {
            simulExecutor.execute(command, simulExecutorResultHandler);
            statusBar.running("Solving power flow");
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
        (new Thread() {
            @Override
            public void run() {
                File f = new File(myTempDir.getAbsolutePath() + System.getProperty("file.separator") + "in_volt_trfo.dat");
                try {
                    Thread.sleep(2000);
                    // Also bail out once helios has exited: on exit 1 (input/usage
                    // error) there may be no results at all, so in_volt_trfo.dat can
                    // legitimately never appear and this loop must not wait forever.
                    while (!f.exists() && !resultHandler.hasResult()) {
                        Thread.sleep(1000);
                    }
                    if (f.exists()) {
                        Thread.sleep(1000);
                    }
                } catch (InterruptedException ex) {
                    Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
                }

                if (f.exists()) {
                    // No loadOutput here. That is the Dynamic Simulation tab's
                    // "Load output" button, pasted in along with the
                    // output.trace block the comment above loadBusOverview
                    // describes, and it made a power-flow run offer to load the
                    // output of a simulation that never happened.
                    // runSimulationActionPerformed enables it and
                    // clearSimulOutputActionPerformed disables it; that tab
                    // owns the whole of its lifecycle.
                    SwingUtilities.invokeLater(() -> {
                        loadBusOverview.setEnabled(true);
                        loadFlows.setEnabled(true);
                        savePFSolution.setEnabled(true);
                        loadGens.setEnabled(true);
                        loadTrfos.setEnabled(true);
                        loadPow.setEnabled(true);
                        loadLFRESV2DAT.setEnabled(true);
                    });
                    statusBar.finished("Power flow finished");
                } else {
                    statusBar.failed("Power flow produced no results");
                }

                reportHeliosExitStatus(resultHandler, heliosStderr, heliosStdout);
                showDiagram(diagramTemplate, runNumber, resultHandler, heliosStderr);
            }
        }).start();
        clearPFCOutput.setEnabled(true);

    }//GEN-LAST:event_runPFActionPerformed

    /**
     * Reports the outcome of the helios run started by
     * {@link #runPFActionPerformed} per its normative exit-status contract
     * (../stepss-helios/README.md, docs/tui-guide.md#exit-status,
     * docs/api-reference.md#shared-status-contract-api-and-cli):
     * <ul>
     * <li>0 (converged): silent.</li>
     * <li>2 (did not converge): a prominent warning, since helios still
     * exported result files and the GUI will display them, but they are not a
     * valid solution.</li>
     * <li>1 (input/usage error): an error explaining there may be no results
     * at all.</li>
     * <li>anything else: a generic failure naming the exit value.</li>
     * </ul>
     * A helios that always exits 0 and never writes the status line makes
     * this method a no-op.
     * <p>
     * Called off the EDT (from the completion thread above); every dialog is
     * dispatched with {@code invokeLater}, following the pattern used by the
     * launch-failure listener registered in the constructor.
     *
     * Also closes the console out, and is the right place to do it: Commons
     * Exec stops the stream pumps before completing the result handler, so by
     * the time {@code waitFor()} returns every line helios wrote has already
     * reached the pane and nothing this method appends can land mid-output.
     *
     * @param resultHandler the result handler for the run being reported on
     * @param heliosStderr the run's captured stderr, searched for the
     * {@code helios: status: ...} line
     * @param heliosStdout the run's captured stdout, unfiltered, shown in full
     * when helios exits non-zero
     */
    private void reportHeliosExitStatus(DefaultExecuteResultHandler resultHandler,
            ByteArrayOutputStream heliosStderr, ByteArrayOutputStream heliosStdout) {
        try {
            resultHandler.waitFor();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return;
        }
        if (!resultHandler.hasResult()) {
            return;
        }
        // HeliosLog.Filter judges stdout against a list of helios' progress
        // lines, so a line a future helios adds is one it drops. That is a fair
        // trade on a run that worked - the tables it hides are all a button
        // press away - and a bad one on a run that did not, where the
        // unrecognised line is likely to be the thing worth reading. So a
        // non-zero exit gets the whole of stdout, table text and all.
        final boolean failed = resultHandler.getExitValue() != 0;
        // Empty whenever helios stopped before displaying anything, which is
        // the common shape of an exit 1: the heading alone, with nothing under
        // it, would say there was output to see and be wrong.
        final String fullStdout = heliosStdout.toString();
        SwingUtilities.invokeLater(() -> {
            if (failed && !fullStdout.trim().isEmpty()) {
                pfcPane.append("\n--- helios output in full ---\n");
                pfcPane.append(fullStdout);
            }
            pfcPane.append("\nDONE\n");
        });
        final HeliosStatusDialog dialog = describeHeliosExit(resultHandler.getExitValue(), heliosStderr.toString());
        if (dialog == null) {
            return;
        }
        SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, dialog.message, dialog.title, dialog.messageType));
    }

    /**
     * Opens the run's one-line diagram, if the case has one.
     *
     * <p>Every run gets its own window, converged or not. A run that failed
     * still shows the template, because a diagram the user can see the shape of
     * is easier to reason about than an error message on its own, and the
     * banner says plainly that the numbers are not there.
     *
     * <p>Called off the EDT, from the completion thread, so the window is
     * opened through invokeLater, as every dialog on this path is.
     *
     * @param templatePath the diagram slot's contents, captured when the run
     * started
     * @param runNumber which run of this session this is, for the title
     */
    private void showDiagram(String templatePath, int runNumber,
            DefaultExecuteResultHandler resultHandler,
            ByteArrayOutputStream heliosStderr) {
        if (templatePath.isEmpty()) {
            return;
        }
        final File template = new File(templatePath);
        final File annotated = new File(myTempDir, DIAGRAM_OUTPUT);
        final boolean drawn = annotated.isFile();

        HeliosOutcome exitOutcome = resultHandler.hasResult()
                ? HeliosOutcome.of(resultHandler.getExitValue(), heliosStderr.toString())
                : HeliosOutcome.of(1, "");
        // A converged run that still drew nothing is not an exit status: Helios'
        // 1 command catches its own exceptions and leaves the run successful,
        // so the missing file is the only signal there is.
        final HeliosOutcome outcome
                = (!drawn && exitOutcome.severity() == HeliosOutcome.Severity.OK)
                ? HeliosOutcome.renderFailed(template.getName())
                : exitOutcome;
        final File toShow = drawn ? annotated : template;

        if (!toShow.isFile()) {
            banner.warn("The one-line diagram " + template.getName()
                    + " could not be found, so no diagram was shown.");
            return;
        }
        SwingUtilities.invokeLater(() -> {
            try {
                my.stepss.diagram.DiagramWindow.open(this, toShow,
                        template.getName(), runNumber, outcome);
            } catch (IOException ex) {
                Logger.getLogger(StepssUI.class.getName())
                        .log(Level.WARNING, "The diagram could not be opened", ex);
                banner.warn("<html>The one-line diagram could not be opened.<br><br>"
                        + ex.getMessage() + "</html>");
            }
        });
    }

    /**
     * Immutable description of the dialog {@link #reportHeliosExitStatus}
     * should show for a given helios exit status. A plain field holder
     * rather than a record: StepssUI targets Java 11 syntax.
     */
    static final class HeliosStatusDialog {

        final String title;
        final String message;
        final int messageType;

        HeliosStatusDialog(String title, String message, int messageType) {
            this.title = title;
            this.message = message;
            this.messageType = messageType;
        }
    }

    /**
     * Pure decision logic behind {@link #reportHeliosExitStatus}: given a
     * completed helios run's exit value and its raw captured stderr, decides
     * what to tell the user, per the normative exit-status contract in
     * ../stepss-helios/README.md and docs/tui-guide.md#exit-status. Touches
     * no Swing state, so it is exercised directly by tests without needing a
     * live GUI. Package-visible for that reason.
     *
     * <p>The decision itself lives in {@link HeliosOutcome}, because the
     * diagram window's banner has to say the same thing and two copies would
     * agree only until one of them was edited. This method is the dialog
     * rendering of that decision.
     *
     * @param exitValue the process exit value ({@link DefaultExecuteResultHandler#getExitValue()})
     * @param heliosStderrText the run's captured stderr, searched for the
     * {@code helios: status: ...} line
     * @return the dialog to show, or {@code null} for exit 0 (converged:
     * show nothing)
     */
    static HeliosStatusDialog describeHeliosExit(int exitValue, String heliosStderrText) {
        HeliosOutcome outcome = HeliosOutcome.of(exitValue, heliosStderrText);
        if (outcome.severity() == HeliosOutcome.Severity.OK) {
            return null;
        }
        boolean warning = outcome.severity() == HeliosOutcome.Severity.WARNING;
        String title = warning ? "Power Flow Did NOT Converge!"
                : (exitValue == 1 ? "Helios Could Not Process The Input!"
                        : "Helios Exited Abnormally!");
        // HeliosOutcome states what is true of the run; what is true only of
        // this dialog's own surface belongs here instead. The buttons below
        // the console are a fact about this window, not about helios, and
        // would be false on the diagram window's banner that renders the
        // same outcome with no such buttons.
        String detail = outcome.detail();
        if (exitValue == 2) {
            detail += " The buttons below the console still display them.";
        }
        return new HeliosStatusDialog(title,
                "<html><body style='width: 350px'>"
                + (warning ? "<b><font color='red'>" + escapeHtml(outcome.headline())
                        + "</font></b>" : escapeHtml(outcome.headline()))
                + "<br><br>" + escapeHtml(detail)
                + "</body></html>",
                warning ? JOptionPane.WARNING_MESSAGE : JOptionPane.ERROR_MESSAGE);
    }

    // This and the four below it, loadFlows, loadGens, loadTrfos and loadPow,
    // each clear pfcPane and fill it from one of helios' .res exports. None of
    // them backs the pane up first, and none of them should.
    //
    // output.trace is the Dynamic Simulation console's file:
    // loadOutputActionPerformed is the only thing that reads it,
    // savedOutputBool is the only thing that says whether it is current, and
    // clearSimulOutput lists it as a file it owns. So these five neither write
    // pfcPane into it nor set savedOutputBool: power-flow text in output.trace
    // with the flag claiming it is the simulation console's would make the
    // next Load output print helios' log into the simulation pane. For the
    // same reason this tab does not touch loadOutput.setEnabled.
    //
    // The six .res files survive in myTempDir until the next run, so every
    // table here can be shown again at will. Only helios' run log is lost when
    // the pane is cleared, because it is streamed straight into pfcPane and
    // written nowhere; Run power flow is what brings it back.
    private void loadBusOverviewActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadBusOverviewActionPerformed
        try {
            pfcPane.setText("");
            File traceFile = new File(myTempDir.getAbsolutePath() + System.getProperty("file.separator") + "in_net.res");
            BufferedReader traceFileBufReader = new BufferedReader(new FileReader(traceFile));
            String line;
            while ((line = traceFileBufReader.readLine()) != null) {
                pfcPane.append(line);
                pfcPane.append("\n");
            }
            traceFileBufReader.close();
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_loadBusOverviewActionPerformed

    private void loadFlowsActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadFlowsActionPerformed
        try {
            pfcPane.setText("");
            File traceFile = new File(myTempDir.getAbsolutePath() + System.getProperty("file.separator") + "in_flow.res");
            BufferedReader traceFileBufReader = new BufferedReader(new FileReader(traceFile));
            String line;
            while ((line = traceFileBufReader.readLine()) != null) {
                pfcPane.append(line);
                pfcPane.append("\n");
            }
            traceFileBufReader.close();
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_loadFlowsActionPerformed

    private void loadGensActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadGensActionPerformed
        try {
            pfcPane.setText("");

            File traceFile = new File(myTempDir.getAbsolutePath() + System.getProperty("file.separator") + "in_gen.res");

            BufferedReader traceFileBufReader = new BufferedReader(new FileReader(traceFile));
            String line;
            while ((line = traceFileBufReader.readLine()) != null) {
                pfcPane.append(line);
                pfcPane.append("\n");
            }
            traceFileBufReader.close();

            // helios' export command overwrites, so the SVC table cannot share a
            // file with the generators the way it did under PFC; show it here.
            File svcFile = new File(myTempDir.getAbsolutePath() + System.getProperty("file.separator") + "in_svc.res");
            if (svcFile.exists() && svcFile.length() > 0) {
                BufferedReader svcBufReader = new BufferedReader(new FileReader(svcFile));
                pfcPane.append("\n");
                while ((line = svcBufReader.readLine()) != null) {
                    pfcPane.append(line);
                    pfcPane.append("\n");
                }
                svcBufReader.close();
            }
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_loadGensActionPerformed

    private void loadLFRESV2DATActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadLFRESV2DATActionPerformed
        fileData10.setText(myTempDir.getAbsolutePath() + System.getProperty("file.separator") + "in_volt_trfo.dat");
    }//GEN-LAST:event_loadLFRESV2DATActionPerformed

    /**
     * Copies the run's in_volt_trfo.dat out of {@code myTempDir} to somewhere
     * the user keeps.
     *
     * <p>That file is the power-flow solution in the form the dynamic
     * simulation consumes - bus voltages and transformer ratios - and
     * "Add Helios results to data" points data slot 10 straight at the copy in
     * the temp directory. That copy does not survive: the next Run power flow
     * deletes it (deletePFCResultFiles) before helios writes a new one, so a
     * solution worth keeping has to leave the temp directory to survive, and
     * without this button the only way to reuse one was to solve it again.
     *
     * <p>Suggests {@link #suggestedSolutionFile} in the folder the case was
     * loaded from. Several solutions of one case are kept by editing the name
     * in the dialog: in_volt_trfo_intact.dat, in_volt_trfo_n1.dat, and so on.
     * Nothing downstream depends on the name - slot 10 holds whatever path
     * it is given. The one target refused is a file the run itself writes or
     * deletes, see {@link #solutionTargetProblem}.
     */
    private void savePFSolutionActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_savePFSolutionActionPerformed
        File solution = new File(myTempDir.getAbsolutePath()
                + System.getProperty("file.separator") + "in_volt_trfo.dat");
        if (!solution.exists()) {
            banner.warn("There is no power flow solution to save. Run the power flow first.");
            return;
        }
        File suggested = suggestedSolutionFile(caseDirectory());
        fileChooser.setSelectedFile(suggested);
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        fileChooser.setDialogTitle("Save power flow solution");
        int returnVal = fileChooser.showSaveDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File target = fileChooser.getSelectedFile();
        String problem = solutionTargetProblem(target, myTempDir);
        if (problem != null) {
            banner.warn(problem);
            return;
        }
        if (!OverwritePrompt.allows(this, target)) {
            return;
        }
        try {
            Files.copy(solution.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            banner.confirm("Power flow solution saved to " + target.getAbsolutePath());
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            JOptionPane.showMessageDialog(this,
                    "Could not write " + target.getAbsolutePath(),
                    "Save failed", JOptionPane.ERROR_MESSAGE);
        }
    }//GEN-LAST:event_savePFSolutionActionPerformed

    /**
     * The file the save dialog above suggests in {@code folder}. Its name is
     * none of the names a power-flow run writes or deletes, because the folder
     * is often the working directory itself.
     */
    static File suggestedSolutionFile(File folder) {
        return new File(folder, "in_volt_trfo_saved.dat");
    }

    /**
     * Why the power-flow solution cannot be saved to {@code target}, or null
     * when it can: a file the run writes or deletes in {@code workDir} does
     * not outlive the next run.
     */
    static String solutionTargetProblem(File target, File workDir) {
        for (File runFile : powerFlowRunFiles(workDir)) {
            if (fileOps.sameFile(target, runFile)) {
                return "The solution cannot be saved as " + runFile.getName()
                        + " in the working directory, because the next power flow"
                        + " overwrites or deletes that file. Choose another name or folder.";
            }
        }
        return null;
    }

    /**
     * Where a case's own files live, used as the starting point for the save
     * dialog above.
     *
     * <p>The first loaded data file's folder rather than the working directory,
     * because that is the folder the case was actually read from, and the two
     * differ whenever a case is loaded from somewhere other than the working
     * directory. Falls back to the working directory, and then to whatever the
     * chooser was last showing, so it always has an answer.
     */
    private File caseDirectory() {
        for (JTextField field : dataFileList) {
            String path = field.getText();
            if (!path.isEmpty()) {
                File parent = new File(path).getParentFile();
                if (parent != null && parent.isDirectory()) {
                    return parent;
                }
            }
        }
        if (selWorkDir != null && selWorkDir.isDirectory()) {
            return selWorkDir;
        }
        return fileChooser.getCurrentDirectory();
    }

    private void loadTrfosActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadTrfosActionPerformed
        try {
            pfcPane.setText("");

            File traceFile = new File(myTempDir.getAbsolutePath() + System.getProperty("file.separator") + "in_trfo.res");

            BufferedReader traceFileBufReader = new BufferedReader(new FileReader(traceFile));
            String line;
            while ((line = traceFileBufReader.readLine()) != null) {
                pfcPane.append(line);
                pfcPane.append("\n");
            }
            traceFileBufReader.close();
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_loadTrfosActionPerformed

    private void loadPowActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadPowActionPerformed
        try {
            pfcPane.setText("");

            File traceFile = new File(myTempDir.getAbsolutePath() + System.getProperty("file.separator") + "in_bal.res");

            BufferedReader traceFileBufReader = new BufferedReader(new FileReader(traceFile));
            String line;
            while ((line = traceFileBufReader.readLine()) != null) {
                pfcPane.append(line);
                pfcPane.append("\n");
            }
            traceFileBufReader.close();
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_loadPowActionPerformed

    private void loadCodegenFilesActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_loadCodegenFilesActionPerformed
        mfileChooser.setSelectedFile(new File(""));
        mfileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        FileNameExtensionFilter filter = new FileNameExtensionFilter("Codegen TXT File", "txt");
        mfileChooser.setFileFilter(filter);
        mfileChooser.setDialogTitle("Choose Data File");
        mfileChooser.setMultiSelectionEnabled(true);
        int returnVal = mfileChooser.showOpenDialog(this);
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            codeGenFiles = mfileChooser.getSelectedFiles();
            codegenPane.setText("Loading Codegen Files:\n");
            for (File temp : codeGenFiles) {
                codegenPane.append(temp.getAbsolutePath()+"\n");
            }
            updateRunCodegen();
            displayCGfiles.setEnabled(true);
            // What is generated belongs to the models loaded before these.
            generatedCGFiles = new ArrayList<>();
            saveCGFiles.setEnabled(false);
            Compile.setEnabled(false);
        } else {
            codegenPane.setText("Error loading files.");
        }
    }//GEN-LAST:event_loadCodegenFilesActionPerformed

    private void displayCGfilesActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_displayCGfilesActionPerformed
        codegenPane.setText("Loaded Codegen Files:\n");
        for (File temp : generatedCGFiles) {
            codegenPane.append(temp.getAbsolutePath()+"\n");
        }
    }//GEN-LAST:event_displayCGfilesActionPerformed

    private void execCodegenActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_execCodegenActionPerformed

    if (codegenExec == null) {
        codegenExec = toolchain.codegen();
    }

    saveCGFiles.setEnabled(false);
    Compile.setEnabled(false);
    final List<File> generated = new ArrayList<>();
    generatedCGFiles = generated;
    String problem = createCGCommandFile();
    if (problem != null) {
        banner.warn(problem);
        return;
    }
    final File runDir = CodegenOutputs.folder(toolDir);
    final List<File> expected;
    try {
        expected = CodegenOutputs.expected(runDir, codeGenFiles);
    } catch (IOException ex) {
        banner.warn("A loaded model file could not be read:\n\n" + ex.getMessage());
        return;
    }
    codegenPane.setText("");

    CommandLine command;
    if (!codegenExec.exists()) {
        JOptionPane.showMessageDialog(this, "<html>The file <B>CODEGEN</B> does not exist.</html>", "Executable not found!", JOptionPane.ERROR_MESSAGE);
        return;
    } else {
        command = new CommandLine(codegenExec.getAbsolutePath());
    }

    command.addArgument("-l" + new File(runDir, "CGcmd.txt").getAbsolutePath());

    // Compile and Save are enabled from onProcessComplete below, once CODEGEN
    // has actually finished successfully, rather than unconditionally right
    // after execute() starts it - an immediate Compile press would
    // otherwise find no .f90 yet, or a half-written one. Exit code 0 is not
    // enough for that (see CodegenOutputs), and a run whose models are no
    // longer the current ones enables nothing. onProcessComplete
    // runs on Commons Exec's own watchdog thread, so the enable is
    // marshalled through invokeLater. No build can be going then: Run Codegen
    // is off during one, and Compile is off during a run.
    // onProcessFailed mirrors that on the failure side, so a CODEGEN run
    // that genuinely fails leaves both disabled and says why, instead
    // of failing silently.
    simulExecutorResultHandler = new DefaultExecuteResultHandler() {
        @Override
        public void onProcessComplete(int exitValue) {
            super.onProcessComplete(exitValue);
            SwingUtilities.invokeLater(new Runnable() {
                public void run() {
                    codegenInProgress = false;
                    updateRunCodegen();
                    if (generatedCGFiles != generated) {
                        return;
                    }
                    List<String> missing = CodegenOutputs.missing(expected);
                    if (!missing.isEmpty()) {
                        codegenPane.append("\nCODEGEN did not generate "
                                + String.join(", ", missing) + ".\n");
                        return;
                    }
                    generated.addAll(expected);
                    saveCGFiles.setEnabled(true);
                    Compile.setEnabled(true);
                }
            });
        }

        @Override
        public void onProcessFailed(final ExecuteException ex) {
            super.onProcessFailed(ex);
            SwingUtilities.invokeLater(new Runnable() {
                public void run() {
                    codegenInProgress = false;
                    updateRunCodegen();
                    if (generatedCGFiles != generated) {
                        return;
                    }
                    codegenPane.append("\nCODEGEN failed (exit " + ex.getExitValue() + ").\n");
                }
            });
        }
    };
    simulExecutor = new DefaultExecutor();
    // CODEGEN's success exit code is 0, so that is what this executor must
    // treat as success, as for the helios power-flow run (see
    // runPFActionPerformed). With setExitValue(1) a successful CODEGEN run
    // (exit 0) would dispatch to onProcessFailed instead of
    // onProcessComplete, and Compile could never be enabled.
    //
    // runSimulationActionPerformed uses setExitValue(1), and that is
    // harmless: the only thing done with that handler is waitFor(), so
    // nothing there reads the complete/failed dispatch this value decides.
    simulExecutor.setExitValue(0);
    ShutdownHookProcessDestroyer processDestroyer = new ShutdownHookProcessDestroyer();
    PumpStreamHandler streamHandler = new PumpStreamHandler(outputstreamCG, outputstreamCGErr);
    simulExecutor.setStreamHandler(streamHandler);

    simulExecutor.setWorkingDirectory(runDir);
    simulExecutor.setProcessDestroyer(processDestroyer);
    codegenInProgress = true;
    updateRunCodegen();
    try {
        simulExecutor.execute(command, simulExecutorResultHandler);
    } catch (IOException ex) {
        // Nothing was started, so the handler above is never called.
        codegenInProgress = false;
        updateRunCodegen();
        Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
    }
    }//GEN-LAST:event_execCodegenActionPerformed

    /**
     * Offers Run Codegen when models are loaded and nothing is using the
     * folder CODEGEN runs in, which each run empties first: neither a run nor
     * a build, which copies the generated files out of it.
     */
    private void updateRunCodegen() {
        execCodegen.setEnabled(codeGenFiles != null && !codegenInProgress && !compileInProgress);
    }

    /** Offers Compile and Run Codegen again once a build is over, however it ended. */
    private void buildEnded() {
        compileInProgress = false;
        Compile.setEnabled(true);
        updateRunCodegen();
    }

    private void saveCGFilesActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_saveCGFilesActionPerformed
        fileChooser.setDialogTitle("Choose File Location");
        fileChooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        // Selected rather than only shown, so that pressing Save at once
        // saves into it.
        fileChooser.setSelectedFile(selWorkDir != null ? selWorkDir : caseDirectory());
        int returnVal = fileChooser.showSaveDialog(this);
        codegenPane.setText("");
        if (returnVal == JFileChooser.APPROVE_OPTION) {
            try {
                File folder = fileChooser.getSelectedFile();
                if (fileOps.sameFile(folder, CodegenOutputs.folder(toolDir))) {
                    codegenPane.append("The files are already in " + folder + ".\n");
                    return;
                }
                File[] destinations = generatedCGFiles.stream()
                        .map(file -> new File(folder, file.getName())).toArray(File[]::new);
                // One question for the whole set, before any of it is copied.
                if (!OverwritePrompt.allows(this, destinations)) {
                    return;
                }
                for (int i = 0; i < destinations.length; i++) {
                    codegenPane.append("Copying " + destinations[i].getName()
                            + " to " + destinations[i] + " ... ");
                    fileOps.copyFiletoFile(generatedCGFiles.get(i), destinations[i]);
                    codegenPane.append("Complete.\n");
                }
            } catch (IOException ex) {
                Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            }

        }
    }//GEN-LAST:event_saveCGFilesActionPerformed

    
    
    private void CompileActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_CompileActionPerformed
        if (compileInProgress) {
            banner.warn("<html>A build is already running. Wait for it to finish before"
                    + " starting another.</html>");
            return;
        }
        // The end of a build enables Compile whatever was loaded meanwhile.
        if (generatedCGFiles.isEmpty()) {
            banner.warn("<html>No generated models to compile. Run Codegen first.</html>");
            return;
        }

        final List<File> generated = generatedCGFiles;

        compileInProgress = true;
        updateRunCodegen();
        codegenPane.setText("Preparing the build kit...\n");
        Compile.setEnabled(false);
        // A stale success from an earlier compile must not look current
        // while this one is running, and must not survive if this one fails.
        savedynsim.setEnabled(false);
        // Remembered so every failure path below can restore the user's own
        // choice (e.g. one picked via Load External Simulator) instead of
        // discarding it. restoreExecOnFailure falls back to the bundled
        // engine only when previousExec itself was a previous compile's own
        // output inside the kit directory - a file prepare() is about to
        // delete regardless of whether this run succeeds.
        final File previousExec = ramsesExec;
        if (isInsideKitDirectory(previousExec)) {
            // prepare() is about to delete and rebuild the kit that
            // previousExec lives inside; point back at the bundled engine
            // right away, so a simulation launched mid-build (before this
            // compile has even succeeded or failed) can never target a
            // half-rebuilt or already-deleted tree.
            File bundled = toolchain.ramses();
            if (bundled != null) {
                ramsesExec = bundled;
            }
        }

        final ModelCompiler compiler = new ModelCompiler(toolchain.platform(), toolchain);
        modelCompiler = compiler;

        // prepare() re-unpacks the ~12 MB kit, and build() opens by probing
        // for a Fortran toolchain, which can spawn several gfortran
        // subprocesses each bounded at 30s - both block for long enough
        // that running them on the EDT would freeze the GUI with no
        // repaint (the "Preparing..." text above would never even appear).
        // The whole sequence therefore runs on a background thread, and
        // every Swing touch is marshalled back through invokeLater.
        //
        // prepare() and build() only throw the checked IOException, but an
        // unchecked RuntimeException escaping either would otherwise die on
        // this thread silently (no uncaught-exception handler is installed
        // here) with compileInProgress stuck true, wedging Compile behind
        // the "build is already running" guard for the rest of the session.
        // Both calls below are therefore also guarded by a RuntimeException
        // catch that clears the flag and reports the failure instead of
        // swallowing it, even though nothing in the current call graph is
        // known to throw one.
        new Thread("stepss-compile") {
            @Override
            public void run() {
                try {
                    compiler.prepare(generated);
                } catch (final IOException ex) {
                    SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            buildEnded();
                            ramsesExec = restoreExecOnFailure(previousExec);
                            codegenPane.append(ex.getMessage() + "\n");
                            JOptionPane.showMessageDialog(StepssUI.this,
                                    "<html>Could not prepare the build:<br>"
                                    + escapeHtml(ex.getMessage()) + "</html>",
                                    "Compilation failed", JOptionPane.ERROR_MESSAGE);
                        }
                    });
                    return;
                } catch (final RuntimeException ex) {
                    SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            buildEnded();
                            ramsesExec = restoreExecOnFailure(previousExec);
                            String detail = describe(ex);
                            codegenPane.append("Unexpected error: " + detail + "\n");
                            JOptionPane.showMessageDialog(StepssUI.this,
                                    "<html>An unexpected error interrupted the build:<br>"
                                    + escapeHtml(detail) + "</html>",
                                    "Compilation failed", JOptionPane.ERROR_MESSAGE);
                        }
                    });
                    return;
                }

                SwingUtilities.invokeLater(new Runnable() {
                    public void run() {
                        codegenPane.append("Building custom simulator with gfortran...\n\n");
                    }
                });

                try {
                    compiler.build(new ModelCompiler.Listener() {
                        public void onOutput(final String line) {
                            SwingUtilities.invokeLater(new Runnable() {
                                public void run() {
                                    codegenPane.append(line + "\n");
                                }
                            });
                        }

                        public void onFinished(final int exitCode, final File dynsim,
                                final String problem) {
                            SwingUtilities.invokeLater(new Runnable() {
                                public void run() {
                                    reportCompileOutcome(exitCode, dynsim, problem, previousExec);
                                }
                            });
                        }
                    });
                } catch (final IOException ex) {
                    SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            buildEnded();
                            ramsesExec = restoreExecOnFailure(previousExec);
                            JOptionPane.showMessageDialog(StepssUI.this,
                                    "<html>Could not start the build:<br>"
                                    + escapeHtml(ex.getMessage()) + "</html>",
                                    "Compilation failed", JOptionPane.ERROR_MESSAGE);
                        }
                    });
                } catch (final RuntimeException ex) {
                    SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            buildEnded();
                            ramsesExec = restoreExecOnFailure(previousExec);
                            String detail = describe(ex);
                            codegenPane.append("Unexpected error: " + detail + "\n");
                            JOptionPane.showMessageDialog(StepssUI.this,
                                    "<html>An unexpected error interrupted the build:<br>"
                                    + escapeHtml(detail) + "</html>",
                                    "Compilation failed", JOptionPane.ERROR_MESSAGE);
                        }
                    });
                }
            }
        }.start();
    }//GEN-LAST:event_CompileActionPerformed

    /**
     * Adopts a freshly built simulator, or reports why there is not one. Always
     * runs on the EDT (see {@link ModelCompiler.Listener#onFinished}'s callers,
     * both wrapped in {@code invokeLater}). On any failure {@code ramsesExec} is
     * restored via {@link #restoreExecOnFailure}, so a failed compile never
     * leaves the app unable to simulate, and never silently discards a
     * simulator the user loaded themselves.
     *
     * @param previousExec what {@code ramsesExec} held before this compile
     *        started, as captured by {@link #CompileActionPerformed}
     */
    private void reportCompileOutcome(int exitCode, File dynsim, String problem, File previousExec) {
        buildEnded();
        if (problem != null || dynsim == null) {
            ramsesExec = restoreExecOnFailure(previousExec);
            codegenPane.append("\n" + (problem == null ? "Compilation failed." : problem) + "\n");
            JOptionPane.showMessageDialog(this,
                    "<html>" + (problem == null ? "Compilation failed." : escapeHtml(problem))
                    + "</html>", "Compilation failed", JOptionPane.ERROR_MESSAGE);
            return;
        }
        ramsesExec = dynsim;
        savedynsim.setEnabled(true);
        codegenPane.append("\nBuild succeeded: " + dynsim.getAbsolutePath() + "\n");
        codegenPane.append("Simulations will now run on this custom simulator.\n");
        banner.confirm("Custom simulator built. Simulations will run on it"
                + " instead of the bundled engine.");
    }

    /**
     * True when {@code file} lives inside the uramses kit directory that
     * {@link ModelCompiler#prepare} deletes and re-extracts on every
     * compile, so a value that can only ever have been a previous compile's
     * own output is never mistaken for something still on disk once that
     * step has run.
     *
     * <p>The kit path comes from {@link Toolchain#uramsesKitDirectory()},
     * which {@link ModelCompiler#prepare} also uses, so this test and the
     * directory actually deleted cannot drift apart.
     */
    private boolean isInsideKitDirectory(File file) {
        if (file == null || toolchain == null) {
            return false;
        }
        File kitDir = toolchain.uramsesKitDirectory();
        return file.getAbsolutePath().startsWith(kitDir.getAbsolutePath() + File.separator);
    }

    /**
     * The value to restore {@code ramsesExec} to when a compile fails: what
     * it held before this compile touched anything, unless that was itself
     * inside the kit directory {@code prepare()} has just deleted (a
     * previous compile's own output) - in which case the bundled engine is
     * the only thing guaranteed to still exist. Never returns null when
     * {@code toolchain.ramses()} does not either, so every failure path
     * that assigns its result upholds the binding constraint: a failed
     * build must never leave {@code ramsesExec} pointing at a file that no
     * longer exists.
     */
    private File restoreExecOnFailure(File previousExec) {
        if (previousExec == null || isInsideKitDirectory(previousExec)) {
            return toolchain.ramses();
        }
        return previousExec;
    }

    /** A throwable's message, falling back to its class name when the message is null. */
    private static String describe(Throwable t) {
        String message = t.getMessage();
        return message != null ? message : t.toString();
    }

    /** Renders a multi-line plain-text message safely inside an HTML dialog. */
    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                   .replace("\n", "<br>");
    }

    private void clearPFCOutputActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_clearPFCOutputActionPerformed
        pfcPane.setText("");
        // No loadOutput: it belongs to the Dynamic Simulation tab, and
        // disabling it from here took away a button for results this console
        // has nothing to do with. See the comment above loadBusOverview.
        loadBusOverview.setEnabled(false);
        loadFlows.setEnabled(false);
        loadGens.setEnabled(false);
        loadTrfos.setEnabled(false);
        loadPow.setEnabled(false);
        loadLFRESV2DAT.setEnabled(false);
        savePFSolution.setEnabled(false);
    }//GEN-LAST:event_clearPFCOutputActionPerformed

    private void showRAMSESLicenseButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_showRAMSESLicenseButtonActionPerformed
        try {
            InputStream in;
            in = StepssUI.class.getResourceAsStream("ramsesLicense.txt");
            File kluCopyrightFile = ownFile("ramsesLicense.txt");
            OutputStream streamOut;
            streamOut = FileUtils.openOutputStream(kluCopyrightFile);
            IOUtils.copy(in, streamOut);
            in.close();
            streamOut.close();
            PlatformLauncher.openInEditor(kluCopyrightFile);
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_showRAMSESLicenseButtonActionPerformed

    private void showPFCLicenseButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_showPFCLicenseButtonActionPerformed
        try {
            InputStream in;
            in = StepssUI.class.getResourceAsStream("heliosLicense.txt");
            File kluCopyrightFile = ownFile("heliosLicense.txt");
            OutputStream streamOut = FileUtils.openOutputStream(kluCopyrightFile);
            IOUtils.copy(in, streamOut);
            in.close();
            streamOut.close();
            PlatformLauncher.openInEditor(kluCopyrightFile);
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_showPFCLicenseButtonActionPerformed

    private void showCODEGENLicenseButtonActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_showCODEGENLicenseButtonActionPerformed
        try {
            InputStream in;
            in = StepssUI.class.getResourceAsStream("codegenLicense.txt");
            File kluCopyrightFile = ownFile("codegenLicense.txt");
            OutputStream streamOut = FileUtils.openOutputStream(kluCopyrightFile);
            IOUtils.copy(in, streamOut);
            in.close();
            streamOut.close();
            PlatformLauncher.openInEditor(kluCopyrightFile);
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
        }
    }//GEN-LAST:event_showCODEGENLicenseButtonActionPerformed

    private void savedynsimActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_savedynsimActionPerformed
        if (modelCompiler == null || modelCompiler.builtExecutable() == null) {
            banner.warn("<html>No compiled simulator to save. Compile first.</html>");
            return;
        }
        File source = modelCompiler.builtExecutable();
        fileChooser.setSelectedFile(new File(source.getName()));
        fileChooser.setDialogTitle("Save Compiled Simulator");
        fileChooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        int returnVal = fileChooser.showSaveDialog(this);
        fileChooser.resetChoosableFileFilters();
        if (returnVal != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File dest = fileChooser.getSelectedFile();
        if (fileOps.sameFile(source, dest)) {
            banner.warn("That is the built simulator itself, which the next build"
                    + " replaces. Choose another name or folder.");
            return;
        }
        if (!OverwritePrompt.allows(this, dest)) {
            return;
        }
        try {
            fileOps.copyFiletoFile(source, dest);
            dest.setExecutable(true);
            codegenPane.append("Saved simulator to " + dest.getAbsolutePath() + "\n");
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            JOptionPane.showMessageDialog(this,
                    "<html>Could not save the simulator:<br>" + escapeHtml(describe(ex))
                    + "</html>", "Save failed", JOptionPane.ERROR_MESSAGE);
        }
    }//GEN-LAST:event_savedynsimActionPerformed
    /**
     * @param args the command line arguments
     */
    public static void main(String args[]) {
        final long started = System.nanoTime();
        final SplashScreen jvmSplash = SplashScreen.getSplashScreen();

        boolean dark = preferences().getBoolean(DARK_THEME_KEY, false);
        installTheme(dark);
        useThemedTitleBar(dark);

        // The licence comes before everything, including the card the JVM has
        // already put on screen. A first run must not show branding, or make a
        // network call, before its user has agreed to the engine's terms.
        if (preferences().getBoolean(FIRST_RUN, true)) {
            if (jvmSplash != null) {
                jvmSplash.close();
            }
            if (!LicenseDialog.accept(dark)) {
                System.exit(1);
                return;
            }
        }

        // Null on a first run, because the card above is closed and Java's
        // splash cannot be reopened. That launch simply has no splash, which
        // is the trade for the licence being genuinely first.
        final Splash splash = Splash.open(dark, getVersionFromResource());

        // Counted down once the window is up, or once it is certain that it is
        // not coming. Waiting on it below is what keeps the JVM alive in the
        // meantime, and it is not optional: AWT shuts itself down when nothing
        // is showing and the queue is empty, so with main already returned and
        // the frame still hidden the reveal never fires and the process exits
        // silently, splash and all. Verified, not assumed - that is exactly
        // what this did before the latch was here. The launcher thread is the
        // right one to hold: it is non-daemon by definition, it has nothing
        // else to do, and it does not decide the timing, the timer does.
        final CountDownLatch shown = new CountDownLatch(1);

        java.awt.EventQueue.invokeLater(new Runnable() {
            @Override
            public void run() {
                boolean scheduled = false;
                try {
                    final StepssUI frame = new StepssUI(splash);
                    // Showing the first window is what dismisses the splash, so
                    // the three second floor is enforced by delaying the window,
                    // never by sleeping: the EDT has extraction to get on with.
                    //
                    // The floor exists to hold a card on screen, so a launch
                    // without one has nothing to hold and reveals as soon as it
                    // is ready. There are three such launches, and waiting on
                    // any of them would buy a blank desktop and nothing else: a
                    // first run, where the card was closed above to make way for
                    // the licence, an IDE or classpath launch, which never had
                    // one, and `java -jar` on a build whose manifest names no
                    // splash image. The first run is the worst of the three,
                    // because it lands the moment a new user clicks Accept.
                    long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
                    int remaining = (splash == null)
                            ? 1 : (int) Math.max(1L, SPLASH_MINIMUM_MS - elapsedMs);
                    javax.swing.Timer reveal = new javax.swing.Timer(remaining, event -> {
                        try {
                            // This line is also what starts the update check:
                            // the frame listens for its own windowOpened. It
                            // is deliberately not called from here, so that a
                            // StepssUI built by anything other than this main
                            // still gets one.
                            frame.setVisible(true);
                            // Always, on every launch: no window geometry is
                            // remembered between sessions.
                            frame.setExtendedState(JFrame.MAXIMIZED_BOTH);
                        } finally {
                            shown.countDown();
                        }
                    });
                    reveal.setRepeats(false);
                    reveal.start();
                    scheduled = true;
                } finally {
                    // Anything thrown while building the frame or arming the
                    // timer means no window is coming. Release the launcher
                    // thread rather than leave it waiting for one behind a
                    // splash that would then never come down.
                    if (!scheduled) {
                        shown.countDown();
                    }
                }
            }
        });

        try {
            shown.await();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** How long the splash stays up even when there is nothing left to wait for. */
    private static final long SPLASH_MINIMUM_MS = 3000L;

    /** Preferences key holding the theme choice, read at startup. */
    static final String DARK_THEME_KEY = "darkTheme";

    /**
     * Whether the examples panel opens at startup. Default true, and the key
     * stays absent until the user unticks the box, so "has never opened the
     * dialog" and "wants it every launch" are the same state - which is the one
     * the feature exists for.
     *
     */
    static final String SHOW_EXAMPLES_KEY = "showExamplesAtStartup";

    /**
     * Where the saved preferences live: the licence flag and the three
     * settings with a tick box behind them - the theme, the startup update
     * check and the examples panel - in one node rather than several that
     * drift.
     *
     * <p>That is the whole list, and it is meant to stay the whole list.
     * Nothing about a session belongs here: not the window, not the working
     * directory, not the files that were loaded. A launch starts with an
     * empty window and no working directory.
     *
     * <p>The name is a literal, not {@code getClass().getName()}, which would
     * tie the node to the class name, so renaming the package would move every
     * user's settings out from under them. A stored-preferences key is a
     * compatibility surface and has no business following a refactor on its
     * own.
     *
     * <p>Nothing is read from the older {@code my.ramses.RamsesUI} node, by
     * design: an installation that only has that node starts as a fresh one,
     * in the default theme, with the licence to accept again. Do not add a
     * migration from it.
     */
    static Preferences preferences() {
        if (cachedNode == null) {
            cachedNode = Preferences.userRoot().node(PREFERENCES_NODE);
        }
        return cachedNode;
    }

    private static Preferences cachedNode;

    /** The node this application uses, matching the package it belongs to. */
    private static final String PREFERENCES_NODE = "my.stepss.StepssUI";

    /** Whether the licence agreement still has to be shown. */
    static final String FIRST_RUN = "stepssFirstTime";


    /**
     * Lets the title bar follow the theme instead of staying whatever the
     * desktop painted it.
     *
     * <p>Without this the window turns dark and its title bar does not, because
     * the title bar is drawn by the window manager and knows nothing about the
     * application's own choice. The fix differs per platform:
     *
     * <ul>
     * <li><b>Linux</b>: FlatLaf can draw the title bar itself, but only if asked
     * before the first window exists, which is what these two calls do. The
     * documented caveat is that this must not be used by an application that
     * switches to a <i>non-FlatLaf</i> look and feel at runtime, since that
     * would leave the window undecorated. This one only ever switches between
     * FlatLaf's own light and dark themes; the single non-FlatLaf path is the
     * fallback in {@link #installTheme}, which happens before any window is
     * created and skips this entirely.
     * <li><b>Windows 10 and 11</b>: FlatLaf decorations are on by default, so
     * the title bar already follows and there is nothing to do.
     * <li><b>macOS</b>: the title bar stays native and takes its appearance from
     * this property, which the OS reads once at startup. A theme switched
     * mid-session therefore leaves the Mac title bar until the next launch,
     * which is the one place this is not live.
     * </ul>
     *
     * <p>The menu bar is deliberately <i>not</i> embedded into the title bar,
     * which FlatLaf would otherwise do by default. File, Tools and Help stay
     * exactly where they have always been.
     */
    private static void useThemedTitleBar(boolean dark) {
        if (!(UIManager.getLookAndFeel() instanceof com.formdev.flatlaf.FlatLaf)) {
            return;  // the fallback look and feel has no decorations to offer
        }
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.contains("mac") || os.contains("darwin")) {
            System.setProperty("apple.awt.application.appearance",
                    dark ? "NSAppearanceNameDarkAqua" : "NSAppearanceNameAqua");
        } else if (os.contains("linux") || os.contains("unix")) {
            JFrame.setDefaultLookAndFeelDecorated(true);
            JDialog.setDefaultLookAndFeelDecorated(true);
        }
    }

    /**
     * Installs FlatLaf and the handful of metrics the stock theme does not get
     * right for this application.
     *
     * <p>Not {@code getSystemLookAndFeelClassName()}, which on Linux resolves
     * to the GTK peer. That peer is unmaintained in OpenJDK, ignores the
     * desktop's dark preference, and renders sibling combo boxes at two
     * different heights on the Observables tab. FlatLaf renders the same
     * way on all three platforms, scales on HiDPI, and has a dark theme.
     *
     * <p>Order matters and is the one trap here: the {@code UIManager.put}
     * calls have to come <em>after</em> {@code setup()}, because setup replaces
     * the defaults table, and before any component is constructed, because
     * components read these values once. Called again by the Tools menu toggle,
     * which is why the puts live here rather than inline in {@code main}.
     *
     * <p>Falls back to the system look and feel if FlatLaf cannot be installed
     * for any reason, so a broken theme can never be what stops the engine from
     * being usable.
     */
    static void installTheme(boolean dark) {
        try {
            if (dark) {
                com.formdev.flatlaf.FlatDarkLaf.setup();
            } else {
                com.formdev.flatlaf.FlatLightLaf.setup();
            }
        } catch (RuntimeException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.WARNING,
                    "FlatLaf could not be installed; falling back to the system look and feel", ex);
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (ClassNotFoundException | InstantiationException | IllegalAccessException
                    | javax.swing.UnsupportedLookAndFeelException fallbackFailure) {
                Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, fallbackFailure);
            }
            return;
        }

        // Softer than FlatLaf's default 0, and short of a pill: these controls
        // sit in dense rows of ten, where a large radius reads as noise.
        UIManager.put("Component.arc", 6);
        UIManager.put("Button.arc", 6);
        UIManager.put("TextComponent.arc", 6);
        // The tabs were 23px of unpadded text crammed against the menu bar and
        // were the hardest thing in the window to hit.
        UIManager.put("TabbedPane.tabHeight", 34);
        UIManager.put("TabbedPane.tabWidthMode", "preferred");
        UIManager.put("TabbedPane.showTabSeparators", true);
        UIManager.put("ScrollBar.showButtons", false);
        UIManager.put("ScrollBar.width", 12);
        // Ten file rows and five observable rows benefit from the extra 2px far
        // more than the console panes lose by it.
        UIManager.put("Table.rowHeight", 22);
        UIManager.put("List.rowHeight", 20);
    }

    private final StatusBar statusBar = new StatusBar();
    private final InlineBanner banner = new InlineBanner();
    private Boolean savedOutputBool = false;
    private Platform platform;
    private Toolchain toolchain;
    private File toolDir = null;
    /** What this session's runs wrote, which the next may replace and Clear may delete. */
    private final SessionFiles sessionFiles = new SessionFiles();
    private File myTempDir = null;
    /**
     * Where this session has been putting extracted examples, so a second one
     * lands beside the first rather than inside it: opening an example moves
     * the working directory into that example, which would otherwise make
     * every subsequent example a child of the last one.
     *
     * <p>A field rather than a preference, like everything else about a
     * session in this build. The next launch asks again.
     */
    private File examplesDir = null;

    /**
     * Where the last successful analysis left its files, and what it was.
     * Held so <i>Save dynamic Jacobian</i> archives the matrix that analysis
     * reduced and the results it produced, rather than whatever happens to be
     * on disk now, and null until an analysis has succeeded, which is what
     * keeps that button disabled.
     *
     * <p>The manifest is built when the run finishes rather than when the
     * button is pressed, for the same reason: by then the user may have
     * adopted a different engine, and an archive recording that would be
     * describing a run that never happened.
     */
    private File lastRunDir = null;
    private my.stepss.ssa.SsaArchive.Manifest lastRunManifest = null;
    private File selWorkDir = null;
    private File ramsesExec = null;
    private File heliosExec = null;
    private File dyngraphExec = null;

    /**
     * The output base of the most recent extraction.
     *
     * <p>Each extraction keeps its own files so several windows can stay open,
     * and saving the gnuplot pair belongs to the window that owns them, so
     * nothing reads this to decide which files to write.
     */
    private File lastExtractionBase;

    /** The number in the last extraction's file names, 0 before the first. */
    private int extractionCount;

    /**
     * Every curve window this session has opened, live and post-analysis, so
     * "Close all curve windows" can close them.
     *
     * <p>A list rather than a single reference because a new run leaves the
     * previous run's window open as a frozen chart, which is what makes two
     * runs comparable.
     */
    private final java.util.List<java.awt.Window> curveWindows =
            new java.util.ArrayList<java.awt.Window>();

    /**
     * Tracks a curve window, and stops tracking it once the user closes it.
     *
     * <p>Without the listener a closed window stays in the list for the rest of
     * the session, keeping its frame and its whole parsed dataset reachable: a
     * long session that extracts several large curve sets retains every one of
     * them. Closing an already-disposed window is a no-op, so the leak was
     * silent rather than visible.
     */
    private void trackCurveWindow(final java.awt.Window window) {
        curveWindows.add(window);
        window.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent event) {
                curveWindows.remove(window);
            }
        });
    }

    /**
     * The window opened for the most recent run, or null if that run configured
     * no observables.
     *
     * <p>Not cleared when a run ends normally, only by a forced stop and by
     * "Close all curve windows": every reader tolerates a pointer to a finished
     * window, because {@code finish()} returns at its own shutdown guard. Read
     * only on the EDT. The run watcher thread deliberately uses its own captured
     * reference instead, so that it finishes the window belonging to its own run
     * rather than whichever one this field happens to hold by then.
     */
    private my.stepss.curves.LiveCurveWindow liveCurves;

    private File codegenExec = null;
    private ModelCompiler modelCompiler = null;
    // EDT-only: set at the top of CompileActionPerformed, cleared in every
    // path out of the background compile thread (prepare-failure,
    // build-start-failure, and both branches of reportCompileOutcome).
    // Keeps Compile and Run Codegen off meanwhile: a second ModelCompiler's
    // prepare() would delete the kit out from under the running make, and a
    // CODEGEN run empties the folder the build copies from.
    private boolean compileInProgress = false;

    // True from the start of a CODEGEN run until its process has ended.
    private boolean codegenInProgress = false;
    private String this_version = "0.0";
    // This repository's releases: the changelog Help->Changelog opens, and the
    // versions the update check compares against, are the same pages.
    private static final String RELEASES_URL = "https://github.com/SPS-L/stepss-java-ui/releases";
    private static final String RELEASES_LATEST_URL = RELEASES_URL + "/latest";
    private boolean ssa = false;
    /**
     * Set by the Stop button, cleared when a run starts; read by the run's
     * watcher thread, hence volatile. See RamsesOutcome.
     */
    private volatile boolean userStoppedRun = false;
    /** The current run's pipe to the engine, and its process; null before the first run. Event thread only. */
    private StopChannel runStop;
    private StopChannel.Terminator runWatchdog;
    /** Whether Stop has been pressed once for the current run, so the next press terminates. Event thread only. */
    private boolean stopRequested = false;
    // The generated settings file the current small-signal run is to be given
    // after its data files, or null when no such run is in progress. A name
    // rather than a flag because createCommandFile writes it verbatim, and
    // null outside the run because that method also serves File->Save command
    // file, where an override the user never asked for has no business.
    private String ssaSettings = null;
    // Whether the engine in use writes participation factors and mode shapes
    // for every mode, rather than for its own dominant ones alone. Set by
    // applyEngineCapabilities() from the engine's own banner on every
    // initRamses(), so an adopted Codegen build re-decides it. False until
    // then, which is the cautious direction: it shows a note that a current
    // engine does not need rather than hiding one an old engine does.
    private boolean resultsCarryEveryMode = false;
    // The engine's own banner version, NaN when it could not be read. Kept
    // beside the flag above because the archive records it: an archive opened
    // against a different engine build is otherwise silent about which one
    // produced the numbers in it.
    private double engineVersion = Double.NaN;
    private DefaultExecutor simulExecutor;
    private DefaultExecuteResultHandler simulExecutorResultHandler;
    /** How many power flows this session has run, for the diagram window titles. */
    private int powerFlowRun;
    private int highlighterIndex;
    private Highlighter highlighter;
    private int highlighterLen;
    private Preferences prefs;
    private ArrayList<JTextField> dataFileList = new ArrayList();
    private TextareaOutputStream outputstream;
    private TextareaOutputStream outputstreamCG;
    private TextareaOutputStream outputstreamPFC;
    private TextareaOutputStream outputstreamErr;
    private TextareaOutputStream outputstreamCGErr;
    private TextareaOutputStream outputstreamPFCErr;
    private TextareaOutputStream outputstreamSSA;
    private TextareaOutputStream outputstreamSSAErr;

    /**
     * The small-signal console, and the three controls around it.
     *
     * <p>Declared and built here rather than in the form, because the form is
     * generated and these are not: the Analysis tab is laid out by
     * {@link #layoutAnalysisTab()} by hand, so a component only that method
     * uses has nothing to gain from being in the generated block and would be
     * one more thing for a regeneration to drop.
     *
     * <p>Why the tab needs a console of its own. The analysis runs the engine,
     * and the engine's output was going to the Dynamic Simulation pane: a
     * refusal therefore appeared on a tab the user was not on, underneath an
     * unrelated run's tail, and the "no results" dialog had to send them to
     * another tab to read the reason. The engine is the same, so the plumbing
     * is the same as the other three consoles; only the destination differs.
     *
     * <p>It carries both tools on this tab, which is why it is headed "Output"
     * and not after either of them. DYNGRAPH said even less than the engine
     * did: its two runs captured stdout and stderr to buffers and showed the
     * stderr only in a dialog, and only when the run failed, so a successful
     * extraction reported nothing anywhere and a failed one left nothing
     * behind once the dialog was dismissed. See {@link #analysisMessage}.
     */
    private final javax.swing.JTextArea ssaPane = new javax.swing.JTextArea();
    private final javax.swing.JScrollPane ssaScrollPane =
            new javax.swing.JScrollPane(ssaPane);
    private final JButton clearSsaOutput = new JButton("Clear output");
    private final JButton saveSsaOutput = new JButton("Save output...");
    private final JLabel ssaOutputHeading = new JLabel("Output");

    /**
     * A worked example of the analysis time, always on screen under the
     * field, because a tooltip is not where anyone looks when a field is
     * unfamiliar. Built from {@link my.stepss.ssa.SsaDisturbance#MIN_TIME} so
     * it names the default the field actually starts at.
     */
    private final JLabel ssaTimeHint = new JLabel(String.format(
            java.util.Locale.ROOT,
            "%s s analyses the initial operating point. 10 s first runs 10 s"
            + " with no disturbances, for a model that needs time to settle.",
            my.stepss.ssa.SsaDisturbance.MIN_TIME));
    private File[] codeGenFiles = null;
    /**
     * The Fortran files of the last Codegen run, filled in once it has
     * succeeded: empty before a run, while one is going and after a failed
     * one. Loading models and starting a run each assign a list of their own,
     * so a run's completion handler can tell by identity whether it is still
     * the current one.
     */
    private List<File> generatedCGFiles = new ArrayList<>();
    private JFileChooser mfileChooser = new JFileChooser();
    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JButton Compile;
    private javax.swing.JDialog aboutBox;
    private javax.swing.ButtonGroup buttonGroup1;
    private javax.swing.JMenuItem checkUpdateButton;
    private javax.swing.JButton clearDataFiles;
    private javax.swing.JButton closeCurveWindowsButton;
    private javax.swing.JButton clearObsFileButton;
    private javax.swing.JButton clearPFCOutput;
    private javax.swing.JButton clearSimulOutput;
    private javax.swing.JTextArea codegenPane;
    private javax.swing.JButton displayCGfiles;
    private javax.swing.JButton execCodegen;
    private javax.swing.JMenuItem exitMenuItem;
    private javax.swing.JFileChooser fileChooser;
    private javax.swing.JTextField fileData1;
    private javax.swing.JTextField fileData10;
    private javax.swing.JTextField fileData2;
    private javax.swing.JTextField fileData3;
    private javax.swing.JTextField fileData4;
    private javax.swing.JTextField fileData5;
    private javax.swing.JTextField fileData6;
    private javax.swing.JTextField fileData7;
    private javax.swing.JTextField fileData8;
    private javax.swing.JTextField fileData9;
    private javax.swing.JTextField fileDist;
    private javax.swing.JMenu fileMenu;
    private javax.swing.JTextField fileObs;
    private javax.swing.JMenu helpMenu;
    private javax.swing.JLabel jLabel1;
    private javax.swing.JLabel jLabel10;
    private javax.swing.JLabel jLabel30;
    private javax.swing.JLabel jLabel4;
    private javax.swing.JLabel jLabel5;
    private javax.swing.JLabel jLabel8;
    private javax.swing.JLabel jLabel9;
    private javax.swing.JPanel jPanel1;
    private javax.swing.JPanel jPanel2;
    private javax.swing.JPanel jPanel3;
    private javax.swing.JPanel jPanel4;
    private javax.swing.JPanel jPanel5;
    private javax.swing.JPanel jPanel6;
    private javax.swing.JPanel jPanel7;
    private javax.swing.JPanel jPanel8;
    private javax.swing.JScrollPane jScrollPane1;
    private javax.swing.JScrollPane jScrollPane2;
    private javax.swing.JScrollPane jScrollPane3;
    private javax.swing.JTabbedPane jTabbedPane1;
    private javax.swing.JMenuItem closeCurveWindowsMenuItem;
    private javax.swing.JButton loadBusOverview;
    private javax.swing.JButton loadCodegenFiles;
    private javax.swing.JMenuItem loadConfigMenuItem;
    private javax.swing.JButton loadContTrace;
    private javax.swing.JButton loadData1;
    private javax.swing.JButton loadData2;
    private javax.swing.JButton loadData3;
    private javax.swing.JButton loadData4;
    private javax.swing.JButton loadData5;
    private javax.swing.JButton loadData6;
    private javax.swing.JButton loadData7;
    private javax.swing.JButton loadData8;
    private javax.swing.JButton loadData9;
    private javax.swing.JButton loadDiscTrace;
    private javax.swing.JButton loadDist;
    private javax.swing.JButton loadInitTraceButton;
    private javax.swing.JButton loadDynJac;
    private javax.swing.JMenuItem loadExtSimButton;
    private javax.swing.JButton loadFlows;
    private javax.swing.JButton loadGens;
    private javax.swing.JButton loadLFRESV2DAT;
    private javax.swing.JButton loadObsButton;
    private javax.swing.JButton loadOutput;
    private javax.swing.JButton loadPow;
    private javax.swing.JButton loadSSADir;
    private javax.swing.JButton loadTrajToFileButton;
    private javax.swing.JButton loadTrfos;
    private javax.swing.JLabel logo;
    private javax.swing.JMenuBar menuBar;
    private javax.swing.JButton nppData10Button;
    private javax.swing.JButton nppData1Button;
    private javax.swing.JButton nppData2Button;
    private javax.swing.JButton nppData3Button;
    private javax.swing.JButton nppData4Button;
    private javax.swing.JButton nppData5Button;
    private javax.swing.JButton nppData6Button;
    private javax.swing.JButton nppData7Button;
    private javax.swing.JButton nppData8Button;
    private javax.swing.JButton nppData9Button;
    private javax.swing.JButton nppDstButton;
    private javax.swing.JButton nppObsButton;
    private javax.swing.JCheckBox observFileWizButton;
    private javax.swing.JMenuItem openExamplesMenuItem;
    private javax.swing.JTextArea pfcPane;
    private javax.swing.JButton runDyngraphButton;
    private javax.swing.JButton runPF;
    private javax.swing.JButton runSimulation;
    private javax.swing.JTextField runtimeObsName;
    private javax.swing.JTextField runtimeObsName1;
    private javax.swing.JTextField runtimeObsName2;
    private javax.swing.JComboBox runtimeObsType;
    private javax.swing.JComboBox runtimeObsType1;
    private javax.swing.JComboBox runtimeObsType2;
    private javax.swing.JButton saveCGFiles;
    private javax.swing.JMenuItem saveConfigMenuItem;
    private javax.swing.JCheckBox saveContTrace;
    private javax.swing.JCheckBox saveDiscTrace;
    private javax.swing.JCheckBox saveInitButton;
    private javax.swing.JCheckBox saveOutputTrajButton;
    private javax.swing.JButton saveDynJac;
    private javax.swing.JButton savePFSolution;
    private javax.swing.JButton saveSimulOutput;
    private javax.swing.JButton saveTrajToFileButton;
    private javax.swing.JButton savedynsim;
    private javax.swing.JTextField searchTextField;
    private javax.swing.JMenuItem showAboutBox;
    private javax.swing.JButton showApacheLicenseButton;
    private javax.swing.JButton showCODEGENLicenseButton;
    private javax.swing.JMenuItem showChangeLogButton;
    private javax.swing.JButton showKLULicenseButton;
    private javax.swing.JButton showPFCLicenseButton;
    private javax.swing.JButton showRAMSESLicenseButton;
    private javax.swing.JMenuItem showUserGuideButton;
    private javax.swing.JTextArea simulationOutput;
    private javax.swing.JTextField ssaBasename;
    private javax.swing.JLabel ssaBasenameLabel;
    private javax.swing.JButton ssaButton1;
    private javax.swing.JTextField ssaDirectory;
    private javax.swing.JLabel ssaEngineNote;
    private javax.swing.JTextField ssaTime;
    private javax.swing.JLabel ssaTimeLabel;
    private javax.swing.JButton stopSimulationButton;
    private javax.swing.JMenu toolsMenu;
    private javax.swing.JLabel versionLabel;
    private javax.swing.JLabel versionLabel1;
    private javax.swing.JLabel versionLabel2;
    private javax.swing.JLabel webpageLabel;
    // End of variables declaration//GEN-END:variables

    // The one-line diagram row. Declared here and not in StepssUI.form because
    // layoutSystemDataTab() builds the whole tab programmatically, so a form
    // control would buy nothing and would have to be kept in step with the
    // designer. See the heading built in layoutSystemDataTab for the same
    // reasoning applied to a label.
    private final javax.swing.JTextField fileDiagram = new javax.swing.JTextField();
    private final javax.swing.JButton loadDiagram = new javax.swing.JButton("Load File");
    private final javax.swing.JButton nppDiagramButton = new javax.swing.JButton();

    /**
     * A file that is the GUI's own, not a result: the command file, the
     * console's text and the like. In the GUI's own directory, because the
     * working directory may be an opened example's or the user's, holding
     * files of the same names.
     */
    private File ownFile(String name) {
        return new File(toolDir, name);
    }

    /** {@link #ownFile} for a file that RAMSES or DYNGRAPH opens. */
    private File engineInput(String name) {
        return engineInput(toolDir, myTempDir, name);
    }

    /**
     * Where a file for RAMSES or DYNGRAPH to open goes: the GUI's own
     * directory, or the working directory under a prefixed name when that
     * path is not ASCII. On Windows the temporary directory carries the
     * user's name, and the engines cannot open every such path; a working
     * directory with a plain path is then the way to run at all.
     */
    static File engineInput(File toolDir, File workDir, String name) {
        File own = new File(toolDir, name);
        return StandardCharsets.US_ASCII.newEncoder().canEncode(own.getAbsolutePath())
                ? own : new File(workDir, "stepss-" + name);
    }

    /** A bare name in the working directory, where the engine runs; else the path. */
    private String nameForEngine(File file) {
        return file.getParentFile().equals(myTempDir) ? file.getName() : file.getAbsolutePath();
    }

    /** The fields naming the files a simulation or a diagram reads. */
    private List<JTextField> loadedFileFields() {
        List<JTextField> loaded = new ArrayList<>(dataFileList);
        loaded.add(fileDist);
        loaded.add(fileObs);
        loaded.add(fileDiagram);
        return loaded;
    }

    private boolean createCustomObsFile() {
        try {
            observables.write(engineInput("customObs.txt"));
            return true;
        } catch (IOException ex) {
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            return false;
        }
    }

    /**
     * The simulator {@link #initRamses} should install: a custom one built by
     * this session's last successful compile if it is still on disk, otherwise
     * the bundled engine.
     *
     * <p>{@code initRamses()} runs again on every working-directory change, and
     * unconditionally resetting {@code ramsesExec} to the bundled engine there
     * would silently un-adopt a compiled simulator while the Codegen pane
     * still reads "Simulations will now run on this custom simulator" and
     * <i>Save executable</i> stays enabled - so the user would simulate on the
     * bundled engine believing it was theirs. The kit lives under the tool directory,
     * not the working directory, and {@code extractAll()} skips the lazy
     * uramses kit, so the built executable genuinely survives the change; the
     * {@code isFile()} test is what keeps this honest if it ever does not.
     *
     * <p>{@link ModelCompiler#builtExecutable()} is null until a build
     * succeeds and is reset to null by every {@code prepare()}, so a failed or
     * superseded compile cannot be re-adopted here.
     */
    private File adoptedSimulator() {
        File custom = (modelCompiler == null) ? null : modelCompiler.builtExecutable();
        if (custom != null && custom.isFile()) {
            return custom;
        }
        return toolchain.ramses();
    }

    /**
     * The engine's startup banner, or an empty string if it could not be run.
     *
     * <p>Uses the {@code -v} switch, which prints the banner and returns
     * without running anything, so this costs milliseconds and cannot start a
     * simulation by accident. That path deliberately exits non-zero, so the
     * exit value is ignored and only the output is read.
     *
     * <p>Lives here rather than beside {@link my.stepss.ssa.EngineVersion}
     * because it needs commons-exec, and {@code tools/ssa-harness.sh} runs
     * that package with only {@code build/classes} on the classpath.
     */
    private String engineBanner() {
        if (ramsesExec == null || !ramsesExec.isFile()) {
            return "";
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            CommandLine command = new CommandLine(ramsesExec.getAbsolutePath());
            command.addArgument("-v");
            DefaultExecutor exec = new DefaultExecutor();
            exec.setExitValues(null);
            exec.setWatchdog(new ExecuteWatchdog(10_000));
            exec.setStreamHandler(new PumpStreamHandler(out, out));
            exec.execute(command);
        } catch (Exception ex) {
            // An engine that cannot be run at all is reported as unknown, and
            // the caller disables the parameters. Whatever stopped it will
            // surface again, with a better message, the moment a run starts.
            return "";
        }
        return out.toString();
    }

    /**
     * Reads the version of the engine in use, names it in the status bar, and
     * warns on the Analysis tab when its small-signal results are a format
     * this build cannot read.
     *
     * <p>Called from {@code initRamses()} after {@code ramsesExec} is
     * resolved, so it re-evaluates whenever the engine changes: on every
     * working-directory change, and after a Codegen build is adopted. That is
     * the whole point of reading the engine rather than the pinned version,
     * since an adopted build can be older than the bundled payload.
     */
    private void applyEngineCapabilities() {
        double version = my.stepss.ssa.EngineVersion.parseBanner(engineBanner());
        engineVersion = version;
        resultsCarryEveryMode =
                my.stepss.ssa.EngineVersion.writesReadableSsa(version);

        // Which engine is actually answering, in the status bar. It is not
        // always the bundled one: a compiled simulator is adopted when this
        // session has built one, and otherwise nothing in the window would say
        // so except a line of Codegen console output that scrolls away.
        boolean custom = ramsesExec != null && !ramsesExec.equals(toolchain.ramses());
        statusBar.setEngine((custom ? "Custom engine" : "RAMSES")
                + (version > 0
                ? " " + String.format(java.util.Locale.ROOT, "%.2f", version) : ""));

        // Nothing on this tab is a threshold. EIG takes a basename and a
        // time, and every threshold a reader turns lives in the results
        // window, where turning one re-filters what is already on screen
        // instead of requiring the case to be run again.
        //
        // An engine that writes v1 results still runs every other kind of
        // study, and the EIG record is accepted unchanged, but this build
        // refuses v1 results rather than guessing at a column that moved. So
        // the note is a warning that the analysis will produce something
        // unreadable, said before the run rather than after it.
        ssaEngineNote.setVisible(!resultsCarryEveryMode);
        if (!resultsCarryEveryMode) {
            // Naming the version read, rather than repeating a fixed sentence,
            // is what distinguishes "the bundled engine is old" from "you
            // adopted an older build from the Codegen tab", which look
            // identical from the Analysis tab otherwise.
            String seen = Double.isNaN(version)
                    ? "its version could not be read"
                    : "it reports version " + String.format(java.util.Locale.ROOT, "%.2f", version);
            ssaEngineNote.setToolTipText("RAMSES "
                    + String.format(java.util.Locale.ROOT, "%.2f",
                            my.stepss.ssa.EngineVersion.READABLE_SSA_SINCE)
                    + " and newer write participation factors and a mode shape"
                    + " for every mode, and leave the filtering to this window."
                    + " The engine in use does not: " + seen
                    + ". This build reads those results only, so an analysis run"
                    + " with this engine will produce files it cannot open."
                    + " Every other kind of study is unaffected.");
        }
    }

    private boolean initRamses() {
        try {
            platform = Platform.current();
        } catch (UnsupportedPlatformException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(),
                    "Unsupported platform", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
            return false;
        }
        try {
            if (toolDir == null) {
                toolDir = File.createTempFile("stepssTools", "");
                if (!toolDir.delete() || !toolDir.mkdir()) {
                    throw new IOException("Could not create tool directory " + toolDir);
                }
            }
            toolchain = new Toolchain(platform, toolDir);
            toolchain.extractAll(id -> {
                if (splash != null) {
                    splash.status(id);
                }
            });

            myTempDir = (selWorkDir != null) ? selWorkDir : toolDir;
            updateWindowTitle();
            statusBar.setWorkingDirectory(selWorkDir);


            ramsesExec = adoptedSimulator();
            heliosExec = toolchain.helios();
            dyngraphExec = toolchain.dyngraph();
            codegenExec = toolchain.codegen();

            applyEngineCapabilities();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this,
                    "Could not prepare the simulation toolchain.\n\n" + ex.getMessage(),
                    "Toolchain error", JOptionPane.ERROR_MESSAGE);
            Logger.getLogger(StepssUI.class.getName()).log(Level.SEVERE, null, ex);
            return false;
        }
        return true;
    }
}
