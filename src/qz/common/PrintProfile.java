package qz.common;

import java.util.*;

/** Local print profile. Old preferences remain readable until the profile is explicitly saved. */
public final class PrintProfile {
    private final boolean versioned;
    private final EnumSet<CompatibilityPreference> overrides;
    private final Properties values;
    private final PdfCompatibility pdf;
    private final boolean preview;

    public PrintProfile(PdfCompatibility pdf, Set<CompatibilityPreference> overrides, Properties values, boolean preview) {
        this(true, pdf, overrides, values, preview);
    }

    private PrintProfile(boolean versioned, PdfCompatibility pdf, Set<CompatibilityPreference> overrides, Properties values, boolean preview) {
        this.versioned = versioned;
        this.pdf = pdf;
        this.overrides = EnumSet.noneOf(CompatibilityPreference.class);
        this.overrides.addAll(overrides);
        this.overrides.retainAll(CompatibilityPreference.printOptions());
        this.values = new Properties();
        this.values.putAll(values);
        this.preview = preview;
    }

    public boolean versioned() { return versioned; }
    public PdfCompatibility pdf() { return pdf; }
    public boolean preview() { return preview; }
    public boolean enabled(CompatibilityPreference key) { return overrides.contains(key); }
    public EnumSet<CompatibilityPreference> overrides() { return overrides.clone(); }
    public String value(String key, String fallback) { return values.getProperty(key, fallback); }
    public double number(String key, double fallback, double min, double max) {
        try {
            double value = Double.parseDouble(value(key, ""));
            if (Double.isFinite(value) && value >= min && value <= max) return value;
        } catch (NumberFormatException ignored) {}
        return fallback;
    }

    public static final PrintProfile DEFAULT = new PrintProfile(PdfCompatibility.DEFAULT,
            EnumSet.noneOf(CompatibilityPreference.class), new Properties(), false);

    public static PrintProfile read(Properties prefs, String printer) {
        if (prefs == null) return new PrintProfile(false, PdfCompatibility.DEFAULT,
                EnumSet.noneOf(CompatibilityPreference.class), new Properties(), false);
        synchronized (prefs) {
            String selected = PdfCompatibility.hasProfile(prefs, printer) ? printer : null;
            String prefix = PdfCompatibility.prefix(selected);
            PdfCompatibility pdf = PdfCompatibility.read(prefs, selected);
            boolean versioned = "2".equals(prefs.getProperty(prefix + "profileVersion"));
            EnumSet<CompatibilityPreference> flags = EnumSet.noneOf(CompatibilityPreference.class);
            Properties values = new Properties();
            if (versioned) {
                for (CompatibilityPreference key : CompatibilityPreference.printOptions()) {
                    if (Boolean.parseBoolean(prefs.getProperty(prefix + "override." + key.name()))) flags.add(key);
                }
                for (String key : prefs.stringPropertyNames()) {
                    if (key.startsWith(prefix + "local.")) values.setProperty(key.substring((prefix + "local.").length()), prefs.getProperty(key));
                }
                return new PrintProfile(true, pdf, flags, values, Boolean.parseBoolean(prefs.getProperty(prefix + "preview")));
            }
            // This is the migration view. Runtime keeps the old behavior until saved.
            flags.addAll(CompatibilityPreference.enabledPrintOptions(prefs));
            if (PdfCompatibility.isExplicit(prefs, printer)) {
                if (pdf.mode() == PdfCompatibility.Mode.APPLICATION) flags.remove(CompatibilityPreference.SCALE_CONTENT);
                else flags.add(CompatibilityPreference.SCALE_CONTENT);
            }
            if (pdf.crop()) {
                flags.add(CompatibilityPreference.BOUNDS);
                values.setProperty("boundsMode", "Manual region (PDF)");
                values.setProperty("boundsX", Double.toString(pdf.cropX()));
                values.setProperty("boundsY", Double.toString(pdf.cropY()));
                values.setProperty("boundsWidth", Double.toString(pdf.cropWidth()));
                values.setProperty("boundsHeight", Double.toString(pdf.cropHeight()));
            }
            return new PrintProfile(false, pdf, flags, values, false);
        }
    }

    public void write(Properties prefs, String printer) {
        String prefix = PdfCompatibility.prefix(printer);
        pdf.write(prefs, printer);
        prefs.setProperty(prefix + "profileVersion", "2");
        prefs.setProperty(prefix + "preview", Boolean.toString(preview));
        for (CompatibilityPreference key : CompatibilityPreference.printOptions())
            prefs.setProperty(prefix + "override." + key.name(), Boolean.toString(enabled(key)));
        prefs.keySet().removeIf(k -> k instanceof String && ((String)k).startsWith(prefix + "local."));
        for (String key : values.stringPropertyNames()) prefs.setProperty(prefix + "local." + key, values.getProperty(key));
    }
}
