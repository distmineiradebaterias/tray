package qz.printer;

import org.codehaus.jettison.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.Test;
import qz.common.PdfCompatibility;
import qz.common.PrintProfile;
import qz.utils.PrintingUtilities;
import qz.printer.action.PrintPixel;
import javax.print.attribute.standard.Media;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.image.BufferedImage;
import java.util.EnumSet;
import java.util.Properties;
import static qz.common.CompatibilityPreference.*;

public class PrintProfileOptionsTests {
    @Test public void overridesOnlyEnabledGroupsAndConvertsUnits() throws Exception {
        Properties local = new Properties();
        local.setProperty("paperMode","Custom");local.setProperty("paperWidth","100");local.setProperty("paperHeight","150");
        local.setProperty("densityMode","Custom");local.setProperty("dpi","203");
        local.setProperty("marginsMode","Custom");local.setProperty("marginLeft","2.5");local.setProperty("marginRight","1");
        local.setProperty("rasterize","Do not rasterize");
        PrintProfile profile = new PrintProfile(PdfCompatibility.DEFAULT, EnumSet.of(SIZE,DENSITY,MARGINS,RASTERIZE),local,false);
        JSONObject site=new JSONObject();
        site.put("units","in");site.put("size",new JSONObject().put("width",8.5).put("height",11));
        site.put("density",600);site.put("margins",1);site.put("rotation",90);site.put("rasterize",true);site.put("scaleContent",false);
        site.put("fallbackDensity",600);
        PrintOutput output=new PrintOutput(null);
        PrintOptions.Pixel pixel=new PrintOptions(site,output,PrintingUtilities.Format.PDF,profile.overrides(),profile).getPixelOptions();
        Assert.assertEquals(pixel.getSize().getWidth(),100/25.4,.001);
        Assert.assertEquals(pixel.getSize().getHeight(),150/25.4,.001);
        Assert.assertEquals(pixel.getMargins().left(),2.5/25.4,.001);
        Assert.assertEquals(pixel.getLocalDpi(),203);
        Assert.assertEquals(pixel.getRotation(),90.0,.001);
        Assert.assertFalse(pixel.isRasterize());
        Assert.assertFalse(pixel.isScaleContent());
        site.put("units","mm");
        pixel=new PrintOptions(site,output,PrintingUtilities.Format.PDF,profile.overrides(),profile).getPixelOptions();
        Assert.assertEquals(pixel.getLocalDpi(),203);
        Assert.assertEquals(pixel.getDensity()*pixel.getUnits().as1Inch(),203.0,.001);
        Assert.assertEquals(pixel.getSize().getWidth(),100.0,.001);
    }

    @Test public void dialogOverrideIsOptInAndPersistsPerPrinter() throws Exception {
        PrintOutput output = new PrintOutput(null);
        Properties local = new Properties();
        local.setProperty("dialogMode", "Common dialog");
        PrintProfile profile = new PrintProfile(PdfCompatibility.DEFAULT, EnumSet.of(SHOW_DIALOG), local, true);
        Properties prefs = new Properties();
        profile.write(prefs, "XP-420B-DMB");
        PrintProfile loaded = PrintProfile.read(prefs, "XP-420B-DMB");
        Assert.assertTrue(loaded.preview());
        Assert.assertTrue(loaded.enabled(SHOW_DIALOG));
        Assert.assertFalse(PrintProfile.read(prefs, "Other printer").enabled(SHOW_DIALOG));

        JSONObject site = new JSONObject().put("showDialog", false);
        PrintOptions.Pixel pixel = new PrintOptions(site, output, PrintingUtilities.Format.PDF, loaded.overrides(), loaded).getPixelOptions();
        Assert.assertEquals(pixel.getShowDialog(), javax.print.attribute.standard.DialogTypeSelection.COMMON);
        local.setProperty("dialogMode", "Disabled");
        PrintProfile disabled = new PrintProfile(PdfCompatibility.DEFAULT, EnumSet.of(SHOW_DIALOG), local, false);
        site.put("showDialog", "native");
        pixel = new PrintOptions(site, output, PrintingUtilities.Format.PDF, disabled.overrides(), disabled).getPixelOptions();
        Assert.assertNull(pixel.getShowDialog());
        pixel = new PrintOptions(site, output, PrintingUtilities.Format.PDF, EnumSet.noneOf(qz.common.CompatibilityPreference.class)).getPixelOptions();
        Assert.assertEquals(pixel.getShowDialog(), javax.print.attribute.standard.DialogTypeSelection.NATIVE);
        pixel = new PrintOptions(site, output, PrintingUtilities.Format.COMMAND, loaded.overrides(), loaded).getPixelOptions();
        Assert.assertNull(pixel.getShowDialog());
    }

    @Test public void dialogChangesWinWithoutReplacingUnchangedCustomPaperAndDpi() throws Exception {
        Properties local = new Properties();
        local.setProperty("paperMode", "100 x 150 mm");
        local.setProperty("densityMode", "Custom");
        local.setProperty("dpi", "203");
        local.setProperty("marginsMode", "Custom");
        local.setProperty("marginLeft", "2");
        PrintProfile profile = new PrintProfile(PdfCompatibility.DEFAULT, EnumSet.of(SIZE,DENSITY,MARGINS), local, false);
        JSONObject site = new JSONObject().put("units", "mm").put("copies", 2);
        PrintOptions.Pixel pixel = new PrintOptions(site, new PrintOutput(null), PrintingUtilities.Format.PDF, profile.overrides(), profile).getPixelOptions();

        javax.print.attribute.HashPrintRequestAttributeSet before = new javax.print.attribute.HashPrintRequestAttributeSet();
        before.add(javax.print.attribute.standard.MediaSizeName.ISO_A6);
        before.add(new javax.print.attribute.standard.Copies(2));
        before.add(new javax.print.attribute.standard.PrinterResolution(203, 203, javax.print.attribute.standard.PrinterResolution.DPI));
        javax.print.attribute.HashPrintRequestAttributeSet after = new javax.print.attribute.HashPrintRequestAttributeSet(before);
        after.add(new javax.print.attribute.standard.Copies(3));
        pixel.syncDialog(before, after, false);
        Assert.assertEquals(pixel.getCopies(), 3);
        Assert.assertEquals(pixel.getSize().getHeight(), 150.0, .001);
        Assert.assertEquals(pixel.getMargins().left(), 2.0, .001);
        Assert.assertEquals(pixel.getLocalDpi(), 203);

        after.add(javax.print.attribute.standard.MediaSizeName.ISO_A4);
        after.add(new javax.print.attribute.standard.PrinterResolution(300, 300, javax.print.attribute.standard.PrinterResolution.DPI));
        after.add(new javax.print.attribute.standard.MediaPrintableArea(5, 6, 200, 280, javax.print.attribute.standard.MediaPrintableArea.MM));
        pixel.syncDialog(before, after, false);
        Assert.assertEquals(pixel.getSize().getWidth(), 210.0, .01);
        Assert.assertEquals(pixel.getLocalDpi(), 300);
        Assert.assertEquals(pixel.getDensity() * pixel.getUnits().as1Inch(), 300.0, .001);
        Assert.assertEquals(pixel.getMargins().left(), 5.0, .01);
        Assert.assertEquals(pixel.getMargins().right(), 5.0, .01);
    }

    @Test public void automaticMarginsRespectSiteAndLocalGroupPrecedence() throws Exception {
        PrintOutput output = new PrintOutput(null);
        JSONObject site=new JSONObject().put("units","mm").put("fallbackDensity",600);
        for (Object auto : new Object[]{"auto",true}) {
            site.put("margins",auto);
            Assert.assertTrue(new PrintOptions(site,output,PrintingUtilities.Format.PDF,
                    EnumSet.noneOf(qz.common.CompatibilityPreference.class)).getPixelOptions().getMargins().isAuto());
        }
        site.put("margins",false);
        Assert.assertFalse(new PrintOptions(site,output,PrintingUtilities.Format.PDF,
                EnumSet.noneOf(qz.common.CompatibilityPreference.class)).getPixelOptions().getMargins().isAuto());
        site.put("margins","auto");
        Properties local=new Properties();local.setProperty("marginsMode","Custom");local.setProperty("marginLeft","2.5");
        PrintProfile custom=new PrintProfile(PdfCompatibility.DEFAULT,EnumSet.of(MARGINS),local,false);
        PrintOptions.Pixel pixel=new PrintOptions(site,output,PrintingUtilities.Format.PDF,custom.overrides(),custom).getPixelOptions();
        Assert.assertFalse(pixel.getMargins().isAuto());
        Assert.assertEquals(pixel.getMargins().left(),2.5,.001);
        local.setProperty("marginsMode","Local default");
        PrintProfile defaults=new PrintProfile(PdfCompatibility.DEFAULT,EnumSet.of(MARGINS),local,false);
        Assert.assertFalse(new PrintOptions(site,output,PrintingUtilities.Format.PDF,defaults.overrides(),defaults).getPixelOptions().getMargins().isAuto());
        local.setProperty("marginsMode","Printer default (auto)");
        PrintProfile automatic=new PrintProfile(PdfCompatibility.DEFAULT,EnumSet.of(MARGINS),local,false);
        site.put("margins",5);
        Assert.assertTrue(new PrintOptions(site,output,PrintingUtilities.Format.PDF,automatic.overrides(),automatic).getPixelOptions().getMargins().isAuto());
    }

    @Test public void automaticMarginsStayInsideCustomMedia() throws Exception {
        PrintOutput output=new PrintOutput(null);
        JSONObject site=new JSONObject().put("units","in").put("fallbackDensity",600).put("margins","auto");
        PrintOptions.Pixel pixel=new PrintOptions(site,output,PrintingUtilities.Format.PDF,
                EnumSet.noneOf(qz.common.CompatibilityPreference.class)).getPixelOptions();
        PageFormat page=paper();
        new PixelProbe().prepare(pixel,page);
        Assert.assertEquals(page.getPaper().getImageableX(),18.0,.01);
        Assert.assertEquals(page.getPaper().getImageableWidth(),582.0,.01);
        site.put("size",new JSONObject().put("width",100/25.4).put("height",150/25.4));
        pixel=new PrintOptions(site,output,PrintingUtilities.Format.PDF,
                EnumSet.noneOf(qz.common.CompatibilityPreference.class)).getPixelOptions();
        page=paper();new PixelProbe().prepare(pixel,page);
        Paper p=page.getPaper();
        Assert.assertEquals(p.getWidth(),100*72/25.4,.01);
        Assert.assertEquals(p.getHeight(),150*72/25.4,.01);
        Assert.assertEquals(p.getImageableX(),18.0,.01);
        Assert.assertEquals(p.getImageableY(),24.0,.01);
        Assert.assertEquals(p.getWidth()-p.getImageableX()-p.getImageableWidth(),12.0,.01);
        Assert.assertEquals(p.getHeight()-p.getImageableY()-p.getImageableHeight(),36.0,.01);
    }

    private static PageFormat paper() {
        PageFormat format=new PageFormat();Paper p=new Paper();
        p.setSize(612,792);p.setImageableArea(18,24,582,732);format.setPaper(p);return format;
    }

    private static class PixelProbe extends PrintPixel {
        void prepare(PrintOptions.Pixel pixel,PageFormat page) { applyDefaultSettings(pixel,page,new Media[0]); }
        @Override public BufferedImage createBufferedImage(String data,JSONObject opt,PrintingUtilities.Flavor flavor,
                PrintOptions.Raw rawOpts,PrintOptions.Pixel pxlOpts) { throw new UnsupportedOperationException(); }
    }
}
