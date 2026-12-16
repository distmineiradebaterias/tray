package qz.printer.action.pdf;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.printing.Scaling;
import org.testng.Assert;
import org.testng.annotations.Test;
import qz.common.PdfCompatibility;
import qz.ui.PrintPreviewDialog;
import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.print.*;

/** Exercises the real PDFBox path, including vector and raster rendering, without a physical printer. */
public class CompatibilityPdfTests {
    @Test public void profileAndPreviewRegression() throws Exception { PrintProfilePreviewSelfTest.run(); }
    @Test public void geometryAndProfiles() { SmartScalingSelfTest.run(); }
    private static PageFormat paper() {
        PageFormat format = new PageFormat(); Paper p = new Paper();
        p.setSize(SmartScaling.pt(100),SmartScaling.pt(150));
        p.setImageableArea(0,0,p.getWidth(),p.getHeight()); format.setPaper(p); return format;
    }
    private static PdfCompatibility smart() {
        return new PdfCompatibility(PdfCompatibility.Mode.SMART, 100, true, false, 2, 1.5,
                PdfCompatibility.Alignment.TOP_LEFT, 0, 0, false, 0, 0, 105, 150, false);
    }
    @Test public void nativeLabelDelegatesWithoutTransformation() throws Exception {
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage(new PDRectangle((float)SmartScaling.pt(100),(float)SmartScaling.pt(150))));
            int[] calls = {0};
            Printable original = (g,f,i) -> { calls[0]++; return Printable.PAGE_EXISTS; };
            CompatibilityPdfPrintable wrapper = new CompatibilityPdfPrintable(doc,smart(),original,false,false,0,null,1);
            BufferedImage image = new BufferedImage(300,450,BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics(); try { Assert.assertEquals(wrapper.print(g,paper(),0),Printable.PAGE_EXISTS); } finally { g.dispose(); }
            Assert.assertEquals(calls[0],1);
        }
    }
    @Test public void mixedSizedContentVectorAndRaster() throws Exception {
        for (float dpi : new float[]{0,203}) {
            for (double width : new double[]{103,203}) {
                try (PDDocument doc = new PDDocument()) {
                    float w = (float)SmartScaling.pt(210), h = (float)SmartScaling.pt(297);
                    PDPage page = new PDPage(new PDRectangle(w,h)); doc.addPage(page);
                    float markW = (float)SmartScaling.pt(width-5), markH = (float)SmartScaling.pt(width==103?130:250);
                    try (PDPageContentStream stream = new PDPageContentStream(doc,page)) {
                        stream.setNonStrokingColor(Color.BLACK); stream.addRect(5,h-markH-5,markW,markH); stream.fill();
                    }
                    RenderingHints hints = new RenderingHints(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                    PDFWrapper original = new PDFWrapper(doc, Scaling.SCALE_TO_FIT,false,false,false,dpi,false,null,hints);
                    CompatibilityPdfPrintable wrapper = new CompatibilityPdfPrintable(doc,smart(),original,false,false,dpi,hints,1);
                    BufferedImage image = new BufferedImage(284,426,BufferedImage.TYPE_INT_RGB);
                    Graphics2D g = image.createGraphics();
                    try { g.setColor(Color.WHITE); g.fillRect(0,0,image.getWidth(),image.getHeight()); Assert.assertEquals(wrapper.print(g,paper(),0),Printable.PAGE_EXISTS); } finally { g.dispose(); }
                    Rectangle2D ink = SmartScaling.contentBounds(image,284,426);
                    Assert.assertNotNull(ink);
                    // A4 fit would make the small label ~half-width; actual size would clip the large one.
                    Assert.assertTrue(ink.getWidth() > SmartScaling.pt(85),"label fills useful width");
                    Assert.assertTrue(ink.getHeight() < 425,"label fits target height");
                    Assert.assertTrue(image.getRGB(0,0)==Color.WHITE.getRGB(),"top margin remains white");
                    BookBundle bundle = new BookBundle();
                    bundle.append(wrapper,paper());
                    BufferedImage preview = PrintPreviewDialog.renderPage(bundle,paper(),0);
                    try {
                        Rectangle2D previewInk=SmartScaling.contentBounds(preview,paper().getWidth(),paper().getHeight());
                        Assert.assertNotNull(previewInk);
                        Assert.assertTrue(previewInk.getWidth()>SmartScaling.pt(85),"preview uses the same scaling plan");
                        Assert.assertTrue(preview.getRGB(0,0)==Color.WHITE.getRGB(),"preview preserves white margin");
                    } finally {preview.flush();}
                }
            }
        }
    }
}

