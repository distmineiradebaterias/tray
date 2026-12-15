package qz.ui;

import qz.common.CompatibilityPreference;
import qz.common.PdfCompatibility;
import qz.common.PropertyHelper;

import javax.print.PrintService;
import javax.print.PrintServiceLookup;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.*;

/** Native modal editor; edits are staged until Save, and Cancel never changes preferences. */
public final class PrintCompatibilityDialog extends JDialog {
    private final PropertyHelper prefs;
    private final Properties draft = new Properties();
    private final JComboBox<Profile> profiles = new JComboBox<>();
    private final JCheckBox specific = new JCheckBox("Use printer-specific PDF settings");
    private final JComboBox<PdfCompatibility.Mode> mode = new JComboBox<>(PdfCompatibility.Mode.values());
    private final JCheckBox preserve = new JCheckBox("Preserve pages matching the paper size");
    private final JCheckBox enlarge = new JCheckBox("Allow content enlargement");
    private final JCheckBox crop = new JCheckBox("Use manual source region (may discard content)");
    private final JCheckBox diagnostics = new JCheckBox("Log per-page geometry and decisions (no document content)");
    private final JSpinner percent = spinner(100, 10, 200, 1), tolerance = spinner(3, 0, 10, .5), margin = spinner(1.5, 0, 20, .5);
    private final JSpinner offsetX = spinner(0, -50, 50, .5), offsetY = spinner(0, -50, 50, .5);
    private final JSpinner cropX = spinner(0, 0, 1000, .5), cropY = spinner(0, 0, 1000, .5);
    private final JSpinner cropW = spinner(105, 1, 1000, .5), cropH = spinner(150, 1, 1000, .5);
    private final JComboBox<PdfCompatibility.Alignment> alignment = new JComboBox<>(PdfCompatibility.Alignment.values());
    private final EnumMap<CompatibilityPreference,JCheckBox> legacy = new EnumMap<>(CompatibilityPreference.class);
    private final JLabel status = new JLabel(" ");
    private Profile current;
    private PdfCompatibility initial;
    private boolean initialSpecific, loading, forceWrite;

    private record Profile(String printer) {
        @Override public String toString() { return printer == null ? "Global defaults" : printer; }
    }
    public PrintCompatibilityDialog(PropertyHelper prefs) {
        super((Frame)null, "Print Compatibility Settings", true);
        this.prefs = prefs;
        synchronized (prefs) { draft.putAll(prefs); }
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(new EmptyBorder(14, 14, 14, 14));
        JPanel header = column();
        JLabel title = new JLabel("Print Compatibility — DMB");
        title.setFont(title.getFont().deriveFont(Font.BOLD, title.getFont().getSize2D()+4));
        header.add(title);
        header.add(new JLabel("PDF profiles apply to each page independently; legacy overrides are global."));
        JPanel selector = new JPanel(new BorderLayout(8, 0));
        selector.add(new JLabel("Printer profile:"), BorderLayout.WEST);
        selector.add(profiles, BorderLayout.CENTER);
        header.add(selector); header.add(specific); header.add(status);
        root.add(header, BorderLayout.NORTH);
        JTabbedPane tabs = new JTabbedPane();
        JPanel scaling = column();
        scaling.add(field("PDF scaling mode", mode));
        scaling.add(field("Custom scale (%)", percent));
        scaling.add(preserve); scaling.add(field("Paper size tolerance (mm)", tolerance));
        scaling.add(enlarge);
        scaling.add(new JLabel("Smart Scaling detects visible content; blank or unsupported pages use original behavior."));
        scaling.add(new JLabel("For thermal labels, start with Smart Scaling and preserve matching pages."));
        tabs.addTab("Scaling", scroll(scaling));
        JPanel layout = column();
        layout.add(field("Safety margin (mm)", margin)); layout.add(field("Alignment", alignment));
        layout.add(field("Horizontal offset (mm)", offsetX)); layout.add(field("Vertical offset (mm)", offsetY));
        layout.add(crop); layout.add(field("Source X from left (mm)", cropX)); layout.add(field("Source Y from top (mm)", cropY));
        layout.add(field("Source width (mm)", cropW)); layout.add(field("Source height (mm)", cropH));
        tabs.addTab("Layout", scroll(layout));
        JPanel old = column();
        old.add(new JLabel("Existing compatibility overrides (all printers, as before):"));
        for (CompatibilityPreference option : CompatibilityPreference.printOptions()) {
            JCheckBox check = new JCheckBox(option.getLabel(), option.isEnabled(draft));
            legacy.put(option, check); old.add(check);
        }
        old.add(new JLabel("Explicit PDF profiles supersede only the legacy Ignore Scaling option for PDF."));
        tabs.addTab("Legacy overrides", scroll(old));
        JPanel diag = column(); diag.add(diagnostics);
        diag.add(new JLabel("View results in Advanced > Diagnostic > View logs (live feed)."));
        diag.add(new JLabel("Smart Scaling is experimental. Verify all barcodes and QR codes before production use."));
        tabs.addTab("Diagnostics", scroll(diag));
        root.add(tabs, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new BorderLayout());
        JButton reset = new JButton("Restore profile defaults"), cancel = new JButton("Cancel"), save = new JButton("Save");
        buttons.add(reset, BorderLayout.WEST);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 0)); right.add(cancel); right.add(save); buttons.add(right, BorderLayout.EAST);
        root.add(buttons, BorderLayout.SOUTH);
        setContentPane(root);
        profiles.addItem(new Profile(null));
        // Include installed printers and existing profiles for printers that may currently be offline.
        TreeSet<String> names = new TreeSet<>();
        for (PrintService service : PrintServiceLookup.lookupPrintServices(null, null)) names.add(service.getName());
        for (String key : draft.stringPropertyNames()) {
            String prefix = PdfCompatibility.ROOT + "printer.";
            if (key.startsWith(prefix) && key.endsWith(".mode")) try {
                names.add(new String(Base64.getUrlDecoder().decode(key.substring(prefix.length(), key.length()-5)), java.nio.charset.StandardCharsets.UTF_8));
            } catch (IllegalArgumentException ignored) {}
        }
        names.forEach(name -> profiles.addItem(new Profile(name)));
        current = profiles.getItemAt(0); load();
        profiles.addActionListener(e -> {
            if (loading) return;
            Profile next = (Profile)profiles.getSelectedItem();
            try { stage(); current = next; load(); }
            catch (IllegalArgumentException ex) {
                loading = true; profiles.setSelectedItem(current); loading = false; error(ex.getMessage());
            }
        });
        specific.addActionListener(e -> { if (!loading) { if (specific.isSelected()) forceWrite = true; else fill(PdfCompatibility.read(draft, null)); refresh(); } });
        mode.addActionListener(e -> refresh()); crop.addActionListener(e -> refresh());
        reset.addActionListener(e -> { if (current.printer() != null) specific.setSelected(true); fill(PdfCompatibility.DEFAULT); forceWrite = true; refresh(); });
        cancel.addActionListener(e -> dispose());
        save.addActionListener(e -> save());
        getRootPane().setDefaultButton(save);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"), JComponent.WHEN_IN_FOCUSED_WINDOW);
        setMinimumSize(new Dimension(620, 480)); setSize(730, 560); setLocationRelativeTo(null);
    }
    private static JPanel column() {
        JPanel p = new JPanel(); p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS)); p.setBorder(new EmptyBorder(8, 8, 8, 8)); return p;
    }
    private static JScrollPane scroll(JPanel panel) { JScrollPane s = new JScrollPane(panel); s.setBorder(null); return s; }
    private static JPanel field(String label, JComponent control) {
        JPanel p = new JPanel(new BorderLayout(10, 0)); p.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel l = new JLabel(label); l.setLabelFor(control); p.add(l, BorderLayout.WEST); p.add(control, BorderLayout.EAST);
        p.setBorder(new EmptyBorder(4, 0, 4, 0)); p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40)); return p;
    }
    private static JSpinner spinner(double v, double min, double max, double step) { return new JSpinner(new SpinnerNumberModel(v, min, max, step)); }
    private static double value(JSpinner field) {
        try { field.commitEdit(); } catch (java.text.ParseException e) { throw new IllegalArgumentException("Enter valid numeric values."); }
        return ((Number)field.getValue()).doubleValue();
    }
    private void load() {
        loading = true;
        initialSpecific = PdfCompatibility.hasProfile(draft, current.printer());
        specific.setSelected(initialSpecific);
        initial = PdfCompatibility.read(draft, current.printer());
        fill(initial); forceWrite = false; loading = false; refresh();
    }
    private void fill(PdfCompatibility p) {
        mode.setSelectedItem(p.mode()); percent.setValue(p.percent()); preserve.setSelected(p.preserve()); enlarge.setSelected(p.enlarge());
        tolerance.setValue(p.tolerance()); margin.setValue(p.margin()); alignment.setSelectedItem(p.alignment());
        offsetX.setValue(p.offsetX()); offsetY.setValue(p.offsetY()); crop.setSelected(p.crop());
        cropX.setValue(p.cropX()); cropY.setValue(p.cropY()); cropW.setValue(p.cropWidth()); cropH.setValue(p.cropHeight()); diagnostics.setSelected(p.diagnostics());
    }
    private PdfCompatibility readControls() {
        return new PdfCompatibility((PdfCompatibility.Mode)mode.getSelectedItem(), value(percent), preserve.isSelected(), enlarge.isSelected(),
                value(tolerance), value(margin), (PdfCompatibility.Alignment)alignment.getSelectedItem(), value(offsetX), value(offsetY),
                crop.isSelected(), value(cropX), value(cropY), value(cropW), value(cropH), diagnostics.isSelected());
    }
    private void refresh() {
        if (current == null) return;
        boolean global = current.printer() == null, editable = global || specific.isSelected();
        specific.setVisible(!global); mode.setEnabled(editable);
        PdfCompatibility.Mode m = (PdfCompatibility.Mode)mode.getSelectedItem();
        boolean custom = editable && (m == PdfCompatibility.Mode.SMART || m == PdfCompatibility.Mode.CUSTOM);
        percent.setEnabled(custom && m == PdfCompatibility.Mode.CUSTOM); preserve.setEnabled(custom);
        tolerance.setEnabled(custom); enlarge.setEnabled(custom && m == PdfCompatibility.Mode.SMART);
        margin.setEnabled(custom); alignment.setEnabled(custom); offsetX.setEnabled(custom); offsetY.setEnabled(custom); crop.setEnabled(custom);
        for (JSpinner f : new JSpinner[]{cropX,cropY,cropW,cropH}) f.setEnabled(custom && crop.isSelected());
        diagnostics.setEnabled(editable);
        status.setText(!editable ? "Inherits global PDF settings." : !PdfCompatibility.isExplicit(draft, current.printer()) &&
                CompatibilityPreference.SCALE_CONTENT.isEnabled(draft) ? "Legacy Ignore Scaling remains active until an explicit PDF profile is saved." : "Settings apply to new jobs after Save.");
    }
    private void stage() {
        String printer = current.printer();
        if (printer != null && !specific.isSelected()) {
            PdfCompatibility.removeProfile(draft, printer); return;
        }
        PdfCompatibility now = readControls();
        if (forceWrite || !now.equals(initial) || (printer != null && !initialSpecific)) now.write(draft, printer);
    }
    private void save() {
        try { stage(); } catch (IllegalArgumentException ex) { error(ex.getMessage()); return; }
        legacy.forEach((option, check) -> draft.setProperty(option.getKey(), Boolean.toString(check.isSelected())));
        synchronized (prefs) {
            Properties previous = new Properties(); previous.putAll(prefs);
            // Update only the keys owned by this dialog; preserve concurrent changes to unrelated settings.
            prefs.keySet().removeIf(k -> k instanceof String && ((String)k).startsWith(PdfCompatibility.ROOT));
            for (String key : draft.stringPropertyNames()) if (key.startsWith(PdfCompatibility.ROOT)) prefs.setProperty(key, draft.getProperty(key));
            legacy.forEach((option, check) -> prefs.setProperty(option.getKey(), Boolean.toString(check.isSelected())));
            if (!prefs.save()) { prefs.clear(); prefs.putAll(previous); error("Could not save settings. Previous in-memory preferences were restored."); return; }
        }
        dispose();
    }
    private void error(String message) { JOptionPane.showMessageDialog(this, message, "Print Compatibility", JOptionPane.ERROR_MESSAGE); }
}
