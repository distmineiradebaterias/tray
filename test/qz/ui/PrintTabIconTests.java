package qz.ui;

import org.testng.Assert;
import org.testng.annotations.Test;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

public class PrintTabIconTests {
    @Test public void iconsPaintAtCompactSizeInBothThemes() {
        JPanel component = new JPanel();
        for (Color color : new Color[]{Color.BLACK, Color.WHITE}) {
            component.setForeground(color);
            for (PrintTabIcon icon : PrintTabIcon.values()) {
                Assert.assertEquals(icon.getIconWidth(),14);
                Assert.assertEquals(icon.getIconHeight(),14);
                BufferedImage image = new BufferedImage(14,14,BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = image.createGraphics();
                try { icon.paintIcon(component,g,0,0); } finally { g.dispose(); }
                int painted=0;
                for(int y=0;y<14;y++) for(int x=0;x<14;x++) if((image.getRGB(x,y)>>>24)>32) painted++;
                Assert.assertTrue(painted>10,"Icon is visible: "+icon);
                image.flush();
            }
        }
    }
}
