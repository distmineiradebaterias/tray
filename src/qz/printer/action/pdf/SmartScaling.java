package qz.printer.action.pdf;

import qz.common.PdfCompatibility;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

/** Pure page geometry in PDF points, measured from the visible, rotated top-left corner. */
public final class SmartScaling {
    private SmartScaling() {}
    public static double pt(double mm) { return mm * 72 / 25.4; }
    public static double mm(double pt) { return pt * 25.4 / 72; }
    public static boolean matches(double w, double h, double paperW, double paperH, double tolerance) {
        double t = pt(tolerance) + 1e-5;
        return Math.abs(w - paperW) <= t && Math.abs(h - paperH) <= t;
    }
    public static Rectangle2D contentBounds(BufferedImage image, double pageWidth, double pageHeight) {
        int w = image.getWidth(), h = image.getHeight();
        int left = w, right = -1, top = h, bottom = -1;
        int[] row = new int[w];
        // Include isolated pixels and pale marks rather than risk discarding label data.
        for (int y = 0; y < h; y++) {
            image.getRGB(0, y, w, 1, row, 0, w);
            for (int x = 0; x < w; x++) {
                int c = row[x];
                if (((c >>> 16) & 255) < 250 || ((c >>> 8) & 255) < 250 || (c & 255) < 250) {
                    left = Math.min(left, x); right = Math.max(right, x);
                    top = Math.min(top, y); bottom = Math.max(bottom, y);
                }
            }
        }
        if (right < left || bottom < top) return null;
        // Retain at least 3 mm of surrounding source space where present, including quiet zones.
        double pad = pt(3);
        double x1 = Math.max(0, left * pageWidth / w - pad);
        double y1 = Math.max(0, top * pageHeight / h - pad);
        double x2 = Math.min(pageWidth, (right + 1) * pageWidth / w + pad);
        double y2 = Math.min(pageHeight, (bottom + 1) * pageHeight / h + pad);
        return new Rectangle2D.Double(x1, y1, x2 - x1, y2 - y1);
    }
    public record Plan(double scale, double x, double y, Rectangle2D clip) {}
    public static Plan plan(PdfCompatibility settings, Rectangle2D region, Rectangle2D printable) {
        double margin = pt(settings.margin());
        double w = printable.getWidth() - 2 * margin, h = printable.getHeight() - 2 * margin;
        if (w <= 0 || h <= 0 || region.isEmpty()) return null;
        double scale = settings.mode() == PdfCompatibility.Mode.CUSTOM ? settings.percent()/100 :
                Math.min(w/region.getWidth(), h/region.getHeight());
        if (settings.mode() == PdfCompatibility.Mode.SMART && !settings.enlarge()) scale = Math.min(1, scale);
        if (!Double.isFinite(scale) || scale <= 0) return null;
        double x = printable.getX() + margin, y = printable.getY() + margin;
        if (settings.alignment() != PdfCompatibility.Alignment.TOP_LEFT) x += Math.max(0, w - region.getWidth()*scale)/2;
        if (settings.alignment() == PdfCompatibility.Alignment.CENTER) y += Math.max(0, h - region.getHeight()*scale)/2;
        x += pt(settings.offsetX()); y += pt(settings.offsetY());
        return new Plan(scale, x - region.getX()*scale, y - region.getY()*scale, (Rectangle2D)printable.clone());
    }
}
