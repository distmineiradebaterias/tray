package qz.printer;

import javafx.print.Paper;
import org.codehaus.jettison.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import qz.utils.PrintingUtilities;
import qz.common.CompatibilityPreference;
import java.util.EnumSet;
import java.util.Properties;

import static qz.common.CompatibilityPreference.*;

import javax.print.attribute.HashPrintRequestAttributeSet;
import javax.print.attribute.standard.MediaPrintableArea;
import javax.print.attribute.standard.MediaSizeName;

public class PrintOptionsTests {
    @DataProvider
    public Object[][] sizeUnits() {
        return new Object[][] {
                { "in", 8.5, 11.0 },
                { "cm", 21.59, 27.94 },
                { "mm", 215.9, 279.4 },
        };
    }

    @Test
    public void testDialogDefault() throws Exception {
        PrintOptions printOptions = new PrintOptions(new JSONObject(), new PrintOutput(null), PrintingUtilities.Format.PDF);

        Assert.assertNull(printOptions.getPixelOptions().getShowDialog());
    }

    @Test
    public void testDialogEnabled() throws Exception {
        PrintOptions printOptions = createDialogOptions(true, PrintingUtilities.Format.PDF);

        Assert.assertNotNull(printOptions.getPixelOptions().getShowDialog());
    }

    @Test
    public void testDialogDisabled() throws Exception {
        PrintOptions printOptions = createDialogOptions(false, PrintingUtilities.Format.PDF);

        Assert.assertNull(printOptions.getPixelOptions().getShowDialog());
    }

    @Test
    public void testDmbScaleContentDisabled() throws Exception {
        for (PrintingUtilities.Format format : new PrintingUtilities.Format[] { PrintingUtilities.Format.PDF, PrintingUtilities.Format.HTML, PrintingUtilities.Format.IMAGE }) {
            for (JSONObject options : new JSONObject[] { new JSONObject(), new JSONObject().put("scaleContent", true), new JSONObject().put("scaleContent", false) }) {
                PrintOptions printOptions = new PrintOptions(options, new PrintOutput(null), format, EnumSet.of(SCALE_CONTENT));
                Assert.assertFalse(printOptions.getPixelOptions().isScaleContent());
            }
        }
    }

    @Test
    public void testOfficialScaleContentByDefault() throws Exception {
        for (PrintingUtilities.Format format : new PrintingUtilities.Format[] { PrintingUtilities.Format.PDF, PrintingUtilities.Format.HTML, PrintingUtilities.Format.IMAGE }) {
            for (JSONObject options : new JSONObject[] { new JSONObject(), new JSONObject().put("scaleContent", true), new JSONObject().put("scaleContent", false) }) {
                PrintOptions printOptions = new PrintOptions(options, new PrintOutput(null), format);
                Assert.assertEquals(printOptions.getPixelOptions().isScaleContent(), options.optBoolean("scaleContent", true));
            }
        }
    }

    @Test
    public void testCompatibilityPreferences() {
        Properties prefs = new Properties();
        Assert.assertTrue(CompatibilityPreference.enabledPrintOptions(null).isEmpty());
        Assert.assertTrue(CompatibilityPreference.enabledPrintOptions(prefs).isEmpty());
        Assert.assertTrue(LINUX_NATIVE_TRAY.isEnabled(prefs));
        prefs.setProperty(SCALE_CONTENT.getKey(), "true");
        prefs.setProperty(SIZE.getKey(), "true");
        prefs.setProperty(LINUX_NATIVE_TRAY.getKey(), "false");
        Assert.assertEquals(CompatibilityPreference.enabledPrintOptions(prefs), EnumSet.of(SCALE_CONTENT, SIZE));
        prefs.setProperty(SCALE_CONTENT.getKey(), "false");
        Assert.assertEquals(CompatibilityPreference.enabledPrintOptions(prefs), EnumSet.of(SIZE));
        Assert.assertFalse(LINUX_NATIVE_TRAY.isEnabled(prefs));
    }

    @Test
    public void testIgnorePrintOptionsWithoutMutatingRequest() throws Exception {
        JSONObject options = new JSONObject().put("size", new JSONObject().put("width", 4).put("height", 6))
                .put("density", 203).put("fallbackDensity", 300).put("margins", 2)
                .put("orientation", "landscape").put("rotation", 90)
                .put("bounds", new JSONObject().put("width", 4).put("height", 6))
                .put("rasterize", false).put("duplex", true).put("printerTray", "Tray 1")
                .put("copies", 3).put("scaleContent", true);
        String original = options.toString();
        PrintOptions.Pixel normal = new PrintOptions(options, new PrintOutput(null), PrintingUtilities.Format.PDF,
                EnumSet.noneOf(CompatibilityPreference.class)).getPixelOptions();
        Assert.assertNotNull(normal.getSize());
        Assert.assertEquals(normal.getDensity(), 203.0);
        Assert.assertEquals(normal.getMargins().top(), 2.0);
        Assert.assertNotNull(normal.getOrientation());
        Assert.assertEquals(normal.getRotation(), 90.0);
        Assert.assertNotNull(normal.getBounds());
        Assert.assertFalse(normal.isRasterize());
        Assert.assertNotNull(normal.getDuplex());
        Assert.assertEquals(normal.getPrinterTray(), "Tray 1");
        Assert.assertTrue(normal.isScaleContent());
        PrintOptions.Pixel overridden = new PrintOptions(options, new PrintOutput(null), PrintingUtilities.Format.PDF,
                CompatibilityPreference.printOptions()).getPixelOptions();
        Assert.assertNull(overridden.getSize());
        Assert.assertEquals(overridden.getDensity(), 300.0);
        Assert.assertEquals(overridden.getMargins().top(), 0.0);
        Assert.assertNull(overridden.getOrientation());
        Assert.assertEquals(overridden.getRotation(), 0.0);
        Assert.assertNull(overridden.getBounds());
        Assert.assertTrue(overridden.isRasterize());
        Assert.assertNull(overridden.getDuplex());
        Assert.assertNull(overridden.getPrinterTray());
        Assert.assertFalse(overridden.isScaleContent());
        Assert.assertEquals(overridden.getCopies(), 3);
        Assert.assertEquals(options.toString(), original);
    }

    @Test
    public void testSingleOverrideDoesNotChangeOtherOptions() throws Exception {
        JSONObject options = new JSONObject().put("rotation", 90).put("scaleContent", true).put("margins", 2);
        PrintOptions.Pixel pixel = new PrintOptions(options, new PrintOutput(null), PrintingUtilities.Format.PDF,
                EnumSet.of(ROTATION)).getPixelOptions();
        Assert.assertEquals(pixel.getRotation(), 0.0);
        Assert.assertTrue(pixel.isScaleContent());
        Assert.assertEquals(pixel.getMargins().top(), 2.0);
    }

    @Test
    public void testPdfInherit() throws Exception {
        PrintOptions printOptions = createSizeOptions("inherit", PrintingUtilities.Format.PDF);

        Assert.assertNotNull(printOptions.getPixelOptions().getSize());
        Assert.assertTrue(printOptions.getPixelOptions().getSize().isInherited());
    }

    @Test
    public void testExplicitSize() throws Exception {
        JSONObject size = new JSONObject()
                .put("width", 4)
                .put("height", 6);
        PrintOptions printOptions = createSizeOptions(size, PrintingUtilities.Format.PDF);

        Assert.assertFalse(printOptions.getPixelOptions().getSize().isInherited());
        Assert.assertEquals(printOptions.getPixelOptions().getSize().getWidth(), 4.0);
        Assert.assertEquals(printOptions.getPixelOptions().getSize().getHeight(), 6.0);
    }

    @Test
    public void testNoSize() throws Exception {
        PrintOptions printOptions = new PrintOptions(new JSONObject(), new PrintOutput(null), PrintingUtilities.Format.PDF);

        Assert.assertNull(printOptions.getPixelOptions().getSize());
    }

    @Test
    public void testImageInherit() throws Exception {
        PrintOptions printOptions = createSizeOptions("inherit", PrintingUtilities.Format.IMAGE);

        // size: "inherit" is PDF-only
        Assert.assertNull(printOptions.getPixelOptions().getSize());
    }

    @Test
    public void testCommandInherit() throws Exception {
        PrintOptions printOptions = createSizeOptions("inherit", PrintingUtilities.Format.COMMAND);

        // size: "inherit" is PDF-only
        Assert.assertNull(printOptions.getPixelOptions().getSize());
    }

    @Test
    public void testUpperInherit() throws Exception {
        PrintOptions printOptions = createSizeOptions("INHERIT", PrintingUtilities.Format.PDF);

        // size: "inherit" is case-sensitive
        Assert.assertNull(printOptions.getPixelOptions().getSize());
    }

    @Test
    public void testInvalidSize() throws Exception {
        PrintOptions printOptions = createSizeOptions("letter", PrintingUtilities.Format.PDF);

        Assert.assertNull(printOptions.getPixelOptions().getSize());
    }

    @Test(dataProvider = "sizeUnits")
    public void testAwtSize(String units, double width, double height) throws Exception {
        PrintOptions.Pixel options = createUnitOptions(units);
        HashPrintRequestAttributeSet attributes = new HashPrintRequestAttributeSet();
        attributes.add(MediaSizeName.NA_LETTER);
        attributes.add(new MediaPrintableArea(0.25f, 0.5f, 8f, 10f, MediaPrintableArea.INCH));

        options.sync(attributes);

        Assert.assertEquals(options.getSize().getWidth(), width, 0.01);
        Assert.assertEquals(options.getSize().getHeight(), height, 0.01);
        Assert.assertFalse(options.getSize().isCustom());
    }

    @Test(dataProvider = "sizeUnits")
    public void testJavaFxSize(String units, double width, double height) throws Exception {
        PrintOptions.Pixel options = createUnitOptions(units);

        PrintOptions.Size size = PrintOptions.Size.from(Paper.NA_LETTER, options.getUnits());

        Assert.assertEquals(size.getWidth(), width, 0.01);
        Assert.assertEquals(size.getHeight(), height, 0.01);
        Assert.assertTrue(size.isCustom());
    }

    @Test
    public void testLegacyEncodingStringForm() throws Exception {
        JSONObject options = new JSONObject().put("encoding", "legacy");
        PrintOptions printOptions = new PrintOptions(options, new PrintOutput(null), PrintingUtilities.Format.COMMAND);

        Assert.assertNotNull(printOptions.getRawOptions().getDestEncoding());
    }

    @Test
    public void testLegacyEncodingObjectForm() throws Exception {
        JSONObject encoding = new JSONObject()
                .put("from", "legacy")
                .put("to", "legacy");
        JSONObject options = new JSONObject().put("encoding", encoding);
        PrintOptions printOptions = new PrintOptions(options, new PrintOutput(null), PrintingUtilities.Format.COMMAND);

        Assert.assertNotNull(printOptions.getRawOptions().getSrcEncoding());
        Assert.assertNotNull(printOptions.getRawOptions().getDestEncoding());
    }

    private PrintOptions createSizeOptions(Object size, PrintingUtilities.Format format) throws Exception {
        JSONObject options = new JSONObject().put("size", size);
        return new PrintOptions(options, new PrintOutput(null), format);
    }

    private PrintOptions createDialogOptions(boolean showDialog, PrintingUtilities.Format format) throws Exception {
        JSONObject options = new JSONObject().put("showDialog", showDialog);
        return new PrintOptions(options, new PrintOutput(null), format);
    }

    private PrintOptions.Pixel createUnitOptions(String units) throws Exception {
        JSONObject options = new JSONObject().put("units", units);
        return new PrintOptions(options, new PrintOutput(null), PrintingUtilities.Format.PDF).getPixelOptions();
    }

}
