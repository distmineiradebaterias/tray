package qz.common;

import java.util.Base64;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/** Local-only immutable PDF profile. Settings are never accepted over the WebSocket. */
public record PdfCompatibility(Mode mode, double percent, boolean preserve, boolean enlarge,
                               double tolerance, double margin, Alignment alignment, double offsetX,
                               double offsetY, boolean crop, double cropX, double cropY,
                               double cropWidth, double cropHeight, boolean diagnostics) {
    public enum Mode {
        APPLICATION("Respect application settings"), FIT("Force fit to paper"), ACTUAL("Actual size (100%)"),
        CUSTOM("Custom percentage"), SMART("Smart Scaling (experimental)");
        private final String label;
        Mode(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }
    public enum Alignment { TOP_LEFT, TOP_CENTER, CENTER }
    public static final String ROOT = "dmb.compatibility.pdf.";
    public static final PdfCompatibility DEFAULT = new PdfCompatibility(Mode.APPLICATION, 100, true,
            false, 3, 1.5, Alignment.TOP_LEFT, 0, 0, false, 0, 0, 105, 150, false);

    /** Diagnostics remain independent of the scaling override. */
    public PdfCompatibility applicationMode() {
        return new PdfCompatibility(Mode.APPLICATION, percent, preserve, enlarge, tolerance, margin, alignment,
                offsetX, offsetY, false, cropX, cropY, cropWidth, cropHeight, diagnostics);
    }

    public static String prefix(String printer) {
        return printer == null ? ROOT : ROOT + "printer." +
                Base64.getUrlEncoder().withoutPadding().encodeToString(printer.getBytes(StandardCharsets.UTF_8)) + ".";
    }
    public static boolean hasProfile(Properties prefs, String printer) {
        return printer != null && prefs != null && prefs.containsKey(prefix(printer) + "mode");
    }
    public static boolean isExplicit(Properties prefs, String printer) {
        return prefs != null && (hasProfile(prefs, printer) || prefs.containsKey(ROOT + "mode"));
    }
    public static PdfCompatibility read(Properties prefs, String printer) {
        if (prefs == null) return DEFAULT;
        synchronized (prefs) {
            String p = hasProfile(prefs, printer) ? prefix(printer) : ROOT;
            if (!prefs.containsKey(p + "mode")) return DEFAULT;
            return new PdfCompatibility(enumValue(Mode.class, prefs.getProperty(p + "mode"), Mode.APPLICATION),
                    number(prefs, p + "percent", 100, 10, 200), bool(prefs, p + "preserve", true),
                    bool(prefs, p + "enlarge", false), number(prefs, p + "tolerance", 3, 0, 10),
                    number(prefs, p + "margin", 1.5, 0, 20), enumValue(Alignment.class, prefs.getProperty(p + "alignment"), Alignment.TOP_LEFT),
                    number(prefs, p + "offsetX", 0, -50, 50), number(prefs, p + "offsetY", 0, -50, 50),
                    bool(prefs, p + "crop", false), number(prefs, p + "cropX", 0, 0, 1000),
                    number(prefs, p + "cropY", 0, 0, 1000), number(prefs, p + "cropWidth", 105, 1, 1000),
                    number(prefs, p + "cropHeight", 150, 1, 1000), bool(prefs, p + "diagnostics", false));
        }
    }
    public void write(Properties prefs, String printer) {
        String p = prefix(printer);
        prefs.setProperty(p + "mode", mode.name());
        prefs.setProperty(p + "percent", Double.toString(percent));
        prefs.setProperty(p + "preserve", Boolean.toString(preserve));
        prefs.setProperty(p + "enlarge", Boolean.toString(enlarge));
        prefs.setProperty(p + "tolerance", Double.toString(tolerance));
        prefs.setProperty(p + "margin", Double.toString(margin));
        prefs.setProperty(p + "alignment", alignment.name());
        prefs.setProperty(p + "offsetX", Double.toString(offsetX));
        prefs.setProperty(p + "offsetY", Double.toString(offsetY));
        prefs.setProperty(p + "crop", Boolean.toString(crop));
        prefs.setProperty(p + "cropX", Double.toString(cropX));
        prefs.setProperty(p + "cropY", Double.toString(cropY));
        prefs.setProperty(p + "cropWidth", Double.toString(cropWidth));
        prefs.setProperty(p + "cropHeight", Double.toString(cropHeight));
        prefs.setProperty(p + "diagnostics", Boolean.toString(diagnostics));
    }
    public static void removeProfile(Properties prefs, String printer) {
        if (printer == null) throw new IllegalArgumentException("Cannot remove global defaults");
        String p = prefix(printer);
        prefs.keySet().removeIf(k -> k instanceof String && ((String)k).startsWith(p));
    }
    private static boolean bool(Properties p, String key, boolean fallback) {
        return Boolean.parseBoolean(p.getProperty(key, Boolean.toString(fallback)));
    }
    private static double number(Properties p, String key, double fallback, double min, double max) {
        try {
            double value = Double.parseDouble(p.getProperty(key, ""));
            if (Double.isFinite(value) && value >= min && value <= max) return value;
        } catch (NumberFormatException ignored) {}
        return fallback;
    }
    private static <T extends Enum<T>> T enumValue(Class<T> type, String value, T fallback) {
        try { return Enum.valueOf(type, value); }
        catch (IllegalArgumentException | NullPointerException ignored) { return fallback; }
    }
}

