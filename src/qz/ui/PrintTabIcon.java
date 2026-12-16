package qz.ui;

import javax.swing.Icon;
import javax.swing.UIManager;
import java.awt.*;
import java.awt.geom.Path2D;

/** Lightweight native vector tab icons, drawn using the current Swing foreground. */
enum PrintTabIcon implements Icon {
    SCALING, PAPER, LAYOUT, ORIENTATION, RENDERING, OTHERS;

    private static final int SIZE = 14;

    @Override public int getIconWidth() { return SIZE; }
    @Override public int getIconHeight() { return SIZE; }

    @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
        if (!(graphics instanceof Graphics2D)) return;
        Graphics2D g = (Graphics2D)graphics.create();
        try {
            g.translate(x,y);
            g.scale(SIZE/16.0,SIZE/16.0);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            Color color = component == null ? null : component.getForeground();
            if (color == null) color = UIManager.getColor("TabbedPane.foreground");
            g.setColor(color == null ? Color.DARK_GRAY : color);
            g.setStroke(new BasicStroke(1.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            switch (this) {
                case SCALING -> {
                    g.drawLine(3,13,13,3);
                    path(g,3,8,3,13,8,13);
                    path(g,8,3,13,3,13,8);
                }
                case PAPER -> {
                    path(g,3,1,10,1,13,4,13,15,3,15,3,1);
                    path(g,10,1,10,4,13,4);
                    g.drawLine(6,8,10,8); g.drawLine(6,11,10,11);
                }
                case LAYOUT -> {
                    g.drawRoundRect(2,2,12,12,2,2);
                    g.drawLine(2,6,14,6);
                    g.drawLine(6,6,6,14);
                }
                case ORIENTATION -> {
                    // Circular arrow around a small tilted-page symbol.
                    g.drawArc(2,2,12,12,35,285);
                    path(g,9,3,13,4,13,1);
                    g.drawRoundRect(6,5,4,6,1,1);
                }
                case RENDERING -> {
                    // Nine pixels distinguish resolution/rasterization from page layout.
                    for (int row=0;row<3;row++) for (int col=0;col<3;col++) {
                        int px=2+col*5, py=2+row*5;
                        if ((row+col)%2==0) g.fillRect(px,py,2,2);
                        else g.drawRect(px,py,2,2);
                    }
                }
                case OTHERS -> {
                    g.drawLine(2,4,5,4); g.drawLine(8,4,14,4); g.drawOval(5,2,3,4);
                    g.drawLine(2,8,10,8); g.drawLine(13,8,14,8); g.drawOval(10,6,3,4);
                    g.drawLine(2,12,3,12); g.drawLine(6,12,14,12); g.drawOval(3,10,3,4);
                }
            }
        } finally { g.dispose(); }
    }

    private static void path(Graphics2D g,int... coords) {
        Path2D p=new Path2D.Double();
        p.moveTo(coords[0],coords[1]);
        for(int i=2;i<coords.length;i+=2)p.lineTo(coords[i],coords[i+1]);
        g.draw(p);
    }
}
