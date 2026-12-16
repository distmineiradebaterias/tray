package qz.printer.action.pdf;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.printing.PDFPrintable;
import org.apache.pdfbox.printing.Scaling;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.rendering.RenderDestination;
import qz.common.PdfCompatibility;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.print.*;
import java.io.IOException;

/** Opt-in wrapper for the existing single-page PDF documents in BookBundle. */
public final class CompatibilityPdfPrintable implements Printable {
    private static final Logger log = LogManager.getLogger(CompatibilityPdfPrintable.class);
    private static final double MAX_ANALYSIS_PIXELS = 2_000_000;
    private static final double MAX_RASTER_PIXELS = 20_000_000;
    private final PDDocument document;
    private final PdfCompatibility settings;
    private final Printable original;
    private final boolean alternateFonts, ignoreTransparency;
    private final RenderingHints hints;
    private final float dpi;
    private final int ordinal;
    private boolean analyzed;
    private Rectangle2D detected;
    private boolean reported;
    private String previewDecision = "";

    public CompatibilityPdfPrintable(PDDocument document, PdfCompatibility settings, Printable original,
                                     boolean alternateFonts, boolean ignoreTransparency, float dpi,
                                     RenderingHints hints, int ordinal) {
        this.document = document; this.settings = settings; this.original = original;
        this.alternateFonts = alternateFonts; this.ignoreTransparency = ignoreTransparency;
        this.hints = hints; this.dpi = dpi; this.ordinal = ordinal;
    }
    @Override public int print(Graphics graphics, PageFormat format, int index) throws PrinterException {
        if (index != 0 || document.getNumberOfPages() != 1) return original.print(graphics, format, index);
        PDPage page = document.getPage(0);
        PDRectangle box = page.getCropBox();
        boolean rotated = Math.floorMod(page.getRotation(), 180) == 90;
        double w = rotated ? box.getHeight() : box.getWidth();
        double h = rotated ? box.getWidth() : box.getHeight();
        if (!(graphics instanceof Graphics2D) || !Double.isFinite(w) || !Double.isFinite(h) || w <= 0 || h <= 0 ||
                page.getUserUnit() != 1 || Math.floorMod(page.getRotation(), 90) != 0) {
            return fallback(graphics, format, index, "unsupported page geometry");
        }
        if (settings.preserve() && SmartScaling.matches(w, h, format.getWidth(), format.getHeight(), settings.tolerance())) {
            return fallback(graphics, format, index, "native page preserved");
        }
        Rectangle2D region = new Rectangle2D.Double(0, 0, w, h);
        if (settings.crop()) {
            Rectangle2D requested = new Rectangle2D.Double(SmartScaling.pt(settings.cropX()), SmartScaling.pt(settings.cropY()),
                    SmartScaling.pt(settings.cropWidth()), SmartScaling.pt(settings.cropHeight()));
            if (!region.contains(requested)) return fallback(graphics, format, index, "manual crop outside page");
            region = requested;
        } else if (settings.mode() == PdfCompatibility.Mode.SMART) {
            if (!analyzed) {
                analyzed = true;
                double factor = Math.min(110.0 / 72, Math.sqrt(MAX_ANALYSIS_PIXELS / (w * h)));
                // Very large or malformed pages are not safe to analyze at insufficient resolution.
                if (factor >= .5 && w * factor <= 4096 && h * factor <= 4096) {
                    BufferedImage image = null;
                    try {
                        // A short-lived renderer avoids retaining an analysis bitmap per page in a large batch.
                        image = renderer().renderImage(0, (float)factor, ImageType.RGB, RenderDestination.PRINT);
                        detected = SmartScaling.contentBounds(image, w, h);
                    } catch (IOException | RuntimeException e) {
                        log.warn("DMB PDF page {}: analysis failed ({})", ordinal, e.getClass().getSimpleName());
                    } finally { if (image != null) image.flush(); }
                }
            }
            if (detected == null) return fallback(graphics, format, index, "no reliable content bounds");
            region = detected;
        }
        Rectangle2D target = new Rectangle2D.Double(0, 0, format.getWidth(), format.getHeight()).createIntersection(
                new Rectangle2D.Double(format.getImageableX(), format.getImageableY(), format.getImageableWidth(), format.getImageableHeight()));
        SmartScaling.Plan plan = SmartScaling.plan(settings, region, target);
        if (plan == null) return fallback(graphics, format, index, "invalid printable area");
        // Keep the PDFBox printing path, including vector/font rendering and optional rasterization.
        // A virtual, unscaled source page prevents PDFPrintable from clipping to the small target before scaling.
        double effectiveDpi = dpi > 0 ? dpi * plan.scale() : dpi;
        if (effectiveDpi > 0 && (w * effectiveDpi / 72) * (h * effectiveDpi / 72) > MAX_RASTER_PIXELS)
            return fallback(graphics, format, index, "raster memory limit");
        if (dpi < 0) return fallback(graphics, format, index, "automatic raster DPI unsupported");
        PageFormat virtual = new PageFormat();
        Paper paper = new Paper();
        paper.setSize(w, h); paper.setImageableArea(0, 0, w, h); virtual.setPaper(paper);
        PDFPrintable printable = new PDFPrintable(document, Scaling.ACTUAL_SIZE, false, (float)effectiveDpi, false, renderer());
        printable.setRenderingHints(hints);
        Graphics2D g = (Graphics2D)graphics.create();
        try {
            g.clip(plan.clip());
            g.translate(plan.x(), plan.y());
            g.scale(plan.scale(), plan.scale());
            if (settings.crop()) g.clip(region);
            previewDecision = (settings.mode() == PdfCompatibility.Mode.SMART ? "Smart Scaling" : "Custom scale") +
                    " · " + Math.round(plan.scale()*1000)/10.0 + "%";
            report("source " + Math.round(SmartScaling.mm(w)) + "x" + Math.round(SmartScaling.mm(h)) +
                    " mm; content " + Math.round(SmartScaling.mm(region.getWidth())) + "x" + Math.round(SmartScaling.mm(region.getHeight())) +
                    " mm; scale " + Math.round(plan.scale()*1000)/10.0 + "%");
            return printable.print(g, virtual, index);
        } finally { g.dispose(); }
    }
    private PDFRenderer renderer() {
        PDFRenderer renderer = new ParamPdfRenderer(document, alternateFonts, ignoreTransparency);
        renderer.setRenderingHints(hints);
        return renderer;
    }
    private int fallback(Graphics graphics, PageFormat format, int index, String reason) throws PrinterException {
        previewDecision = reason + (original instanceof PDFWrapper wrapper ? " · " + wrapper.previewDecision(format) : "");
        report(reason + "; using application behavior");
        return original.print(graphics, format, index);
    }
    public String previewDecision() { return previewDecision; }
    private void report(String message) {
        if (!reported && settings.diagnostics()) log.info("DMB PDF page {}: {}", ordinal, message);
        reported = true;
    }
}

