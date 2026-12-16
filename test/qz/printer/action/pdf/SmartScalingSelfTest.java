package qz.printer.action.pdf;

import qz.common.PdfCompatibility;
import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.Properties;

/** Dependency-free regression tests. Also invoked from the TestNG suite. */
public final class SmartScalingSelfTest {
    private static void check(boolean result, String message) { if (!result) throw new AssertionError(message); }
    private static Rectangle2D mm(double x, double y, double w, double h) {
        return new Rectangle2D.Double(SmartScaling.pt(x), SmartScaling.pt(y), SmartScaling.pt(w), SmartScaling.pt(h));
    }
    private static PdfCompatibility settings(PdfCompatibility.Mode mode, double percent) {
        return new PdfCompatibility(mode, percent, true, false, 2, 1.5,
                PdfCompatibility.Alignment.TOP_LEFT, 0, 0, false, 0, 0, 105, 150, true);
    }
    public static void run() {
        PdfCompatibility smart = settings(PdfCompatibility.Mode.SMART, 95);
        Rectangle2D paper = mm(0, 0, 100, 150);
        Rectangle2D shopee = mm(0, 0, 103, 140);
        Rectangle2D melhor = mm(0, 0, 203, 250);
        check(SmartScaling.matches(SmartScaling.pt(101.6), SmartScaling.pt(152.4), paper.getWidth(), paper.getHeight(), 3), "near-native paper");
        check(!SmartScaling.matches(SmartScaling.pt(210), SmartScaling.pt(297), paper.getWidth(), paper.getHeight(), 2), "A4 is not native");
        double a = SmartScaling.plan(smart, shopee, paper).scale();
        double b = SmartScaling.plan(smart, melhor, paper).scale();
        check(Math.abs(a - 97.0/103) < .00001, "Shopee scale");
        check(Math.abs(b - 97.0/203) < .00001, "Melhor Envio scale");
        check(SmartScaling.plan(smart, mm(0,0,40,40), paper).scale() == 1, "no enlargement");
        check(SmartScaling.plan(smart, shopee, mm(0,0,1,1)) == null, "invalid margin");
        check(SmartScaling.plan(settings(PdfCompatibility.Mode.CUSTOM, 95), shopee, paper).scale() == .95, "manual scale");
        BufferedImage img = new BufferedImage(210,297,BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics(); g.setColor(Color.WHITE); g.fillRect(0,0,210,297); g.dispose();
        check(SmartScaling.contentBounds(img,210,297) == null, "blank page");
        img.setRGB(20,30,Color.BLACK.getRGB()); img.setRGB(119,169,Color.BLACK.getRGB());
        Rectangle2D content = SmartScaling.contentBounds(img,210,297);
        check(content.contains(20,30) && content.contains(119,169) && content.getWidth()>100 && content.getHeight()>140, "content and quiet-zone padding");
        Properties prefs = new Properties();
        check(!PdfCompatibility.isExplicit(prefs,"XP-420B-DMB"), "legacy state untouched");
        smart.write(prefs,"XP-420B-DMB");
        check(PdfCompatibility.read(prefs,"XP-420B-DMB").equals(smart), "profile persistence");
        check(PdfCompatibility.read(prefs,"Other").equals(PdfCompatibility.DEFAULT), "unrelated printer unchanged");
        settings(PdfCompatibility.Mode.FIT,100).write(prefs,null);
        check(PdfCompatibility.read(prefs,"Other").mode()==PdfCompatibility.Mode.FIT, "global inheritance");
        check(PdfCompatibility.read(prefs,"XP-420B-DMB").equals(smart), "specific wins");
        prefs.setProperty(PdfCompatibility.prefix("XP-420B-DMB")+"percent","NaN");
        check(PdfCompatibility.read(prefs,"XP-420B-DMB").percent()==100, "invalid preference fallback");
        PdfCompatibility.removeProfile(prefs,"XP-420B-DMB");
        check(PdfCompatibility.read(prefs,"XP-420B-DMB").mode()==PdfCompatibility.Mode.FIT, "remove profile restores inheritance");
        System.out.printf("PASS: geometry, bounds, profiles; example scales %.2f%% and %.2f%%%n",a*100,b*100);
    }
    public static void main(String[] args) { run(); }
}
