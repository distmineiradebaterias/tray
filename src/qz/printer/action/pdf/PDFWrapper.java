package qz.printer.action.pdf;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.printing.PDFPrintable;
import org.apache.pdfbox.printing.Scaling;
import org.apache.pdfbox.rendering.PDFRenderer;
import qz.printer.PrintOptions;
import qz.utils.SystemUtilities;

import javax.print.attribute.standard.OrientationRequested;
import java.awt.*;
import java.awt.print.PageFormat;
import java.awt.print.Printable;
import java.awt.print.PrinterException;

public class PDFWrapper implements Printable {

    private static final Logger log = LogManager.getLogger(PDFWrapper.class);

    private PDDocument document;
    private Scaling scaling;
    private OrientationRequested orientation = OrientationRequested.PORTRAIT;

    private PDFPrintable printable;

    public PDFWrapper(PDDocument document, Scaling scaling, boolean showPageBorder, boolean ignoreTransparency, boolean useAlternateFontRendering, float dpi, boolean center, PrintOptions.Orientation orientation, RenderingHints hints) {
        this.document = document;
        this.scaling = scaling;
        if (orientation != null) {
            this.orientation = orientation.getAsOrientRequested();
        }

        PDFRenderer renderer = new ParamPdfRenderer(document, useAlternateFontRendering, ignoreTransparency);
        printable = new PDFPrintable(document, scaling, showPageBorder, dpi, center, renderer);
        printable.setRenderingHints(hints);
    }


    @Override
    public int print(Graphics graphics, PageFormat pageFormat, int pageIndex) throws PrinterException {
        log.debug("Paper area: {},{}:{},{}", (int)pageFormat.getImageableX(), (int)pageFormat.getImageableY(),
                  (int)pageFormat.getImageableWidth(), (int)pageFormat.getImageableHeight());

        graphics.drawString(" ", 0, 0);

        //reverse fix for OSX
        if (SystemUtilities.isMac() && orientation == OrientationRequested.REVERSE_LANDSCAPE) {
            adjustPrintForOrientation(graphics, pageFormat, pageIndex);
        }

        return printable.print(graphics, pageFormat, pageIndex);
    }

    public String previewDecision(PageFormat format) {
        if (scaling == Scaling.ACTUAL_SIZE) return "Actual size (100%)";
        if (document.getNumberOfPages() != 1 || document.getPage(0).getUserUnit() != 1) return scaling.toString();
        PDRectangle box = document.getPage(0).getCropBox();
        boolean rotated = Math.floorMod(document.getPage(0).getRotation(), 180) == 90;
        double w = rotated ? box.getHeight() : box.getWidth(), h = rotated ? box.getWidth() : box.getHeight();
        if (!(w > 0 && h > 0)) return scaling.toString();
        double factor = Math.min(format.getImageableWidth() / w, format.getImageableHeight() / h);
        if (!Double.isFinite(factor) || factor <= 0) return scaling.toString();
        if (scaling == Scaling.SCALE_TO_FIT) return String.format(java.util.Locale.ROOT, "Fit to paper (%.1f%%)", factor * 100);
        return scaling.toString();
    }

    private void adjustPrintForOrientation(Graphics g, PageFormat format, int page) {
        PDRectangle bounds = document.getPage(page).getBBox();
        double docWidth = bounds.getWidth();
        double docHeight = bounds.getHeight();

        //reports dimensions flipped if rotated
        if (document.getPage(page).getRotation() % 180 == 90) {
            docWidth = bounds.getHeight();
            docHeight = bounds.getWidth();
        }

        //adjust across page to account for wrong origin corner
        double leftAdjust, topAdjust;

        if (scaling != Scaling.ACTUAL_SIZE) {
            if ((docWidth / docHeight) >= (format.getImageableWidth() / format.getImageableHeight())) {
                leftAdjust = 0;
                topAdjust = format.getImageableHeight() - (docHeight / (docWidth / format.getImageableWidth()));
            } else {
                leftAdjust = format.getImageableWidth() - (docWidth / (docHeight / format.getImageableHeight()));
                topAdjust = 0;
            }
        } else {
            leftAdjust = format.getImageableWidth() - docWidth;
            topAdjust = format.getImageableHeight() - docHeight;
        }

        log.info("Adjusting image by {},{} for selected orientation", leftAdjust, topAdjust);

        //reverse landscape will have only rotated doc, this adjusts page so [0,0] appears to come from correct corner
        g.translate((int)leftAdjust, (int)topAdjust);
    }

}

