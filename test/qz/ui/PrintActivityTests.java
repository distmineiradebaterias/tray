package qz.ui;

import org.testng.Assert;
import org.testng.annotations.Test;

import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Properties;
import static qz.ui.PrintActivity.Stage.*;

public class PrintActivityTests {
    @Test public void preferenceDefaultsToOn() {
        Properties prefs=new Properties();
        Assert.assertTrue(PrintActivity.enabled(prefs));
        prefs.setProperty(PrintActivity.PREFERENCE,"false");
        Assert.assertFalse(PrintActivity.enabled(prefs));
        prefs.setProperty(PrintActivity.PREFERENCE,"true");
        Assert.assertTrue(PrintActivity.enabled(prefs));
    }

    @Test public void independentJobsAndTerminalStates() {
        PrintActivity.Job first=new PrintActivity.Job(1,null);
        PrintActivity.Job second=new PrintActivity.Job(2,null);
        first.pages(5);
        first.update(SCALING,"Preparing page 3 of 5",2,5);
        Assert.assertEquals(first.state().done(),2);
        Assert.assertEquals(first.state().pages(),5);
        Assert.assertEquals(second.state().stage(),RECEIVING);
        second.cancel();
        second.update(SUBMITTING,"Late update",0,0);
        Assert.assertEquals(second.state().stage(),CANCELLED);
        first.submitting();
        first.complete();
        Assert.assertEquals(first.state().stage(),SUBMITTED);
        first.close();
        second.close();
        Assert.assertEquals(first.state().stage(),SUBMITTED);
        PrintActivity.Job failed=new PrintActivity.Job(3,null);
        failed.close();
        Assert.assertEquals(failed.state().stage(),FAILED);
        PrintActivity.Job empty=new PrintActivity.Job(4,null);
        empty.complete();
        Assert.assertEquals(empty.state().stage(),COMPLETED);
    }

    @Test public void aboutIconsPaintInBothThemes() {
        JPanel component=new JPanel();
        for(Color color:new Color[]{Color.BLACK,Color.WHITE}) {
            component.setForeground(color);
            for(AboutLinkIcon icon:AboutLinkIcon.values()) {
                BufferedImage image=new BufferedImage(14,14,BufferedImage.TYPE_INT_ARGB);
                Graphics2D g=image.createGraphics();
                try { icon.paintIcon(component,g,0,0); } finally { g.dispose(); }
                int painted=0;
                for(int y=0;y<14;y++) for(int x=0;x<14;x++) if((image.getRGB(x,y)>>>24)>32) painted++;
                Assert.assertTrue(painted>10,"Visible icon: "+icon);
                Assert.assertEquals(icon.getIconWidth(),14);
                Assert.assertEquals(icon.getIconHeight(),14);
                image.flush();
            }
        }
    }
}
