package qz.ui;

import javax.swing.Icon;
import javax.swing.UIManager;
import java.awt.*;
import java.awt.geom.Path2D;

/** Compact vector symbols, with no bundled fonts or external image requests. */
enum AboutLinkIcon implements Icon {
    WEBSITE, INSTAGRAM, FACEBOOK, SOURCE, PRINTER;

    private static final int SIZE=14;
    @Override public int getIconWidth() { return SIZE; }
    @Override public int getIconHeight() { return SIZE; }

    @Override public void paintIcon(Component c, Graphics graphics, int x, int y) {
        if (!(graphics instanceof Graphics2D)) return;
        Graphics2D g=(Graphics2D)graphics.create();
        try {
            g.translate(x,y);
            g.scale(SIZE/16.0,SIZE/16.0);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            Color color=c==null?UIManager.getColor("Label.foreground"):c.getForeground();
            g.setColor(color==null?Color.DARK_GRAY:color);
            g.setStroke(new BasicStroke(1.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            switch(this) {
                case WEBSITE -> {
                    g.drawOval(1,1,14,14);
                    g.drawOval(5,1,6,14);
                    g.drawLine(2,8,14,8);
                }
                case INSTAGRAM -> {
                    g.drawRoundRect(1,1,14,14,4,4);
                    g.drawOval(5,5,6,6);
                    g.fillOval(11,3,2,2);
                }
                case FACEBOOK -> {
                    g.drawRoundRect(1,1,14,14,3,3);
                    Path2D p=new Path2D.Double();
                    p.moveTo(9,15);p.lineTo(9,5);p.quadTo(9,3,12,4);
                    g.draw(p);g.drawLine(6,8,12,8);
                }
                case SOURCE -> {
                    g.drawOval(2,1,4,4);g.drawOval(2,11,4,4);g.drawOval(10,1,4,4);
                    g.drawLine(4,5,4,11);g.drawLine(12,5,12,8);
                    g.drawLine(12,8,4,11);
                }
                case PRINTER -> {
                    g.drawRoundRect(1,5,14,7,2,2);
                    g.drawRect(4,1,8,4);g.drawRect(4,9,8,6);
                    g.drawLine(4,7,5,7);
                }
            }
        } finally { g.dispose(); }
    }
}
