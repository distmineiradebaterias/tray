package qz.printer;

import org.codehaus.jettison.json.JSONObject;
import org.testng.Assert;
import org.testng.annotations.Test;
import qz.common.PdfCompatibility;
import qz.common.PrintProfile;
import qz.utils.PrintingUtilities;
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
}
