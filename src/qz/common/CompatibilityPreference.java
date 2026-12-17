package qz.common;

import qz.App;
import java.util.EnumSet;
import java.util.Properties;

/** Local opt-in print compatibility preferences. */
public enum CompatibilityPreference {
    SCALE_CONTENT("print.scaleContent", "Ignore content scaling (scaleContent)", false),
    SIZE("print.size", "Ignore paper size (size)", false),
    DENSITY("print.density", "Ignore print density (DPI) (density)", false),
    MARGINS("print.margins", "Ignore margins (margins)", false),
    ORIENTATION("print.orientation", "Ignore orientation (orientation)", false),
    ROTATION("print.rotation", "Ignore rotation (rotation)", false),
    BOUNDS("print.bounds", "Ignore content bounds (bounds)", false),
    RASTERIZE("print.rasterize", "Ignore rasterization setting (rasterize)", false),
    DUPLEX("print.duplex", "Ignore duplex setting (duplex)", false),
    PRINTER_TRAY("print.printerTray", "Ignore printer tray (printerTray)", false),
    SHOW_DIALOG("print.showDialog", "Override print dialog (showDialog)", false),
    LINUX_NATIVE_TRAY("linux.nativeTray", "Use native Linux system tray (restart required)", true);

    private final String key, label;
    private final boolean defaultEnabled;

    CompatibilityPreference(String key, String label, boolean defaultEnabled) {
        this.key = "dmb.compatibility." + key;
        this.label = label;
        this.defaultEnabled = defaultEnabled;
    }

    public String getKey() { return key; }
    public String getLabel() { return label; }
    public boolean isEnabled(Properties prefs) {
        return prefs == null ? defaultEnabled : Boolean.parseBoolean(prefs.getProperty(key, Boolean.toString(defaultEnabled)));
    }
    public boolean isEnabled() { return isEnabled(App.getUserPrefs()); }

    public static EnumSet<CompatibilityPreference> printOptions() {
        return EnumSet.complementOf(EnumSet.of(LINUX_NATIVE_TRAY));
    }

    public static EnumSet<CompatibilityPreference> enabledPrintOptions(Properties prefs) {
        EnumSet<CompatibilityPreference> enabled = EnumSet.noneOf(CompatibilityPreference.class);
        if (prefs != null) {
            synchronized (prefs) {
                for (CompatibilityPreference option : printOptions()) {
                    if (option.isEnabled(prefs)) enabled.add(option);
                }
            }
        }
        return enabled;
    }
}
