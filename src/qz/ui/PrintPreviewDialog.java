package qz.ui;

import qz.printer.action.pdf.BookBundle;
import qz.common.Constants;
import static qz.ui.PrintActivity.Stage.*;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.print.*;
import java.util.Locale;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Compact local PDF confirmation. Rendering is lazy and never submits anything to the spooler. */
public final class PrintPreviewDialog extends JDialog {
    private static final Semaphore PREVIEW_LOCK = new Semaphore(1,true);
    private static final double MAX_PIXELS = 3_000_000;
    private static final int MAX_SIDE = 4096;
    private final BookBundle bundle;
    private final PrintActivity.Job activity;
    private final AtomicBoolean stopPreview = new AtomicBoolean();
    private final String printer;
    private final int copies;
    private final String resolution;
    private final JLabel media = new JLabel(), total = new JLabel(), status = new JLabel(" ");
    private final JTextField page = new JTextField("1",3);
    private final JButton previous = new JButton("‹"), next = new JButton("›"), print = new JButton("Print"), cancel = new JButton("Cancel");
    private final JComboBox<String> zoom = new JComboBox<>(new String[]{"Fit","50%","100%","150%","200%"});
    private final JCheckBox guides = new JCheckBox("Guides",true);
    private final Canvas canvas = new Canvas();
    private final JScrollPane scroll = new JScrollPane(canvas);
    private int index;
    private boolean rendering, closed, closePending, accepted, failed;
    private final PreviewPageCache pageCache = new PreviewPageCache();
    private BufferedImage image;
    private boolean imageCached;
    private PageFormat displayedFormat;

    public static Rectangle usableScreen() {
        GraphicsConfiguration gc = null;
        try {
            PointerInfo pointer = MouseInfo.getPointerInfo();
            if (pointer != null) gc = pointer.getDevice().getDefaultConfiguration();
        } catch (RuntimeException ignored) {}
        if (gc == null) gc = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
        return usableScreen(gc);
    }

    private static Rectangle usableScreen(GraphicsConfiguration gc) {
        Rectangle r = new Rectangle(gc.getBounds());
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        r.x += insets.left; r.y += insets.top;
        r.width -= insets.left + insets.right; r.height -= insets.top + insets.bottom;
        return r;
    }

    /** All callers wait for the decision and any in-flight render to finish before PDF cleanup. */
    public static boolean confirm(BookBundle bundle,String printer,int copies,String resolution) throws PrinterException {
        if (GraphicsEnvironment.isHeadless()) throw new PrinterException("Print preview requires a graphical desktop.");
        boolean edt = SwingUtilities.isEventDispatchThread();
        PrintActivity.Job activity = PrintActivity.current();
        if (activity != null) activity.update(PREVIEW_QUEUED,"Waiting for preview availability",0,0);
        try {
            if (edt) {
                if (!PREVIEW_LOCK.tryAcquire()) throw new PrinterException("Another print preview is open.");
            } else PREVIEW_LOCK.acquire();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt(); throw new PrinterAbortException("Print preview interrupted");
        }
        try {
            if (activity != null) activity.update(PREVIEW_OPENING,"Preparing page preview",0,0);
            if (edt) return new PrintPreviewDialog(bundle,printer,copies,resolution,activity).open();
            AtomicReference<PrintPreviewDialog> dialog = new AtomicReference<>();
            AtomicBoolean interrupted = new AtomicBoolean();
            FutureTask<Boolean> task = new FutureTask<>(()->{
                if(interrupted.get())return false;
                PrintPreviewDialog d=new PrintPreviewDialog(bundle,printer,copies,resolution,activity); dialog.set(d);
                if(interrupted.get()){d.dispose();return false;}
                return d.open();
            });
            SwingUtilities.invokeLater(task);
            try {
                for (;;) {
                    try { return task.get() && !interrupted.get(); }
                    catch (InterruptedException ex) {
                        interrupted.set(true);
                        SwingUtilities.invokeLater(()->{PrintPreviewDialog d=dialog.get();if(d!=null)d.requestClose(false);});
                    }
                }
            } catch (ExecutionException ex) {
                PrinterException failure=new PrinterException("Could not open PDF print preview.");
                failure.initCause(ex.getCause());throw failure;
            } finally { if(interrupted.get())Thread.currentThread().interrupt(); }
        } finally { PREVIEW_LOCK.release(); }
    }

    private PrintPreviewDialog(BookBundle bundle,String printer,int copies,String resolution,PrintActivity.Job activity) {
        super((Frame)null,"Print Preview — "+Constants.DISPLAY_TITLE,true);
        this.activity=activity;
        this.bundle=bundle; this.printer=printer; this.copies=copies; this.resolution=resolution;
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setResizable(true);
        JPanel root=new JPanel(new BorderLayout(0,0));

        // All navigation and scaling controls share a single compact toolbar.
        JPanel toolbar=new JPanel(new BorderLayout(6,0)); toolbar.setBorder(new EmptyBorder(4,8,4,8));
        media.setToolTipText(printer); toolbar.add(media,BorderLayout.CENTER);
        JPanel controls=new JPanel(new FlowLayout(FlowLayout.RIGHT,4,0));
        previous.setToolTipText("Previous page (Left)"); next.setToolTipText("Next page (Right)");
        previous.setMargin(new Insets(1,8,1,8)); next.setMargin(new Insets(1,8,1,8));
        page.setHorizontalAlignment(JTextField.CENTER); page.setToolTipText("Page number");
        total.setText("/ "+bundle.getNumberOfPages());
        zoom.setToolTipText("Preview zoom only — does not change printing");
        controls.add(previous);controls.add(page);controls.add(total);controls.add(next);controls.add(zoom);
        toolbar.add(controls,BorderLayout.EAST);
        root.add(toolbar,BorderLayout.NORTH);

        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(new Color(45,47,49));
        root.add(scroll,BorderLayout.CENTER);

        JPanel footer=new JPanel(new BorderLayout(4,0));footer.setBorder(new EmptyBorder(4,8,4,8));
        footer.add(status,BorderLayout.CENTER);
        JPanel actions=new JPanel(new FlowLayout(FlowLayout.RIGHT,5,0));actions.add(guides);actions.add(cancel);actions.add(print);
        footer.add(actions,BorderLayout.EAST);root.add(footer,BorderLayout.SOUTH);setContentPane(root);
        print.setEnabled(true);
        previous.addActionListener(e->navigate(index-1));next.addActionListener(e->navigate(index+1));
        page.addActionListener(e->{try{navigate(Integer.parseInt(page.getText().trim())-1);}catch(NumberFormatException ex){page.setText(Integer.toString(index+1));}});
        zoom.addActionListener(e->{canvas.revalidate();canvas.repaint();});
        guides.addActionListener(e->canvas.repaint());
        print.addActionListener(e->requestClose(true));cancel.addActionListener(e->requestClose(false));
        addWindowListener(new WindowAdapter(){@Override public void windowClosing(WindowEvent e){requestClose(false);}});
        getRootPane().setDefaultButton(print);
        bind("ESCAPE",()->requestClose(false));bind("LEFT",()->navigate(index-1));bind("RIGHT",()->navigate(index+1));
        bind("HOME",()->navigate(0));bind("END",()->navigate(bundle.getNumberOfPages()-1));
        Rectangle available=usableScreen();
        int width=Math.min(780,Math.max(1,(int)(available.width*.90)));
        int height=Math.min(860,Math.max(1,(int)(available.height*.90)));
        setBounds(available.x+(available.width-width)/2,available.y+(available.height-height)/2,width,height);
        addComponentListener(new ComponentAdapter(){
            @Override public void componentResized(ComponentEvent e){constrainToMonitor();canvas.revalidate();canvas.repaint();}
            @Override public void componentMoved(ComponentEvent e){constrainToMonitor();}
        });
        scroll.getViewport().addComponentListener(new ComponentAdapter(){
            @Override public void componentResized(ComponentEvent e){canvas.revalidate();canvas.repaint();}
        });
    }

    private void constrainToMonitor(){
        GraphicsConfiguration gc=getGraphicsConfiguration();if(gc==null)return;
        Rectangle r=usableScreen(gc);int w=Math.min(getWidth(),r.width),h=Math.min(getHeight(),r.height);
        if(w!=getWidth()||h!=getHeight())setSize(w,h);
    }
    private void bind(String key,Runnable action){
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key),key);
        getRootPane().getActionMap().put(key,new AbstractAction(){@Override public void actionPerformed(ActionEvent e){
            if (!"ESCAPE".equals(key)&&page.isFocusOwner())return;
            action.run();
        }});
    }
    private boolean open(){navigate(0);setVisible(true);return accepted;}
    private void requestClose(boolean confirm){
        if(closed||closePending)return;
        accepted=confirm;
        stopPreview.set(true); // cooperative stop; never cancel the SwingWorker Future prematurely
        if(confirm && activity!=null) activity.update(PREVIEW_FINISHING,"Finishing preview safely",0,0);
        if(rendering){
            closePending=true;print.setEnabled(false);cancel.setEnabled(false);
            status.setText(confirm?"Preparing print…":"Cancelling…");
            // Keep the modal call blocked until doInBackground has truly exited. PDFBox/BookBundle
            // are reused by printing and must not be accessed by both workers simultaneously.
            return;
        }
        finishClose();
    }
    private void finishClose(){
        closed=true;
        releaseDisplayed();
        pageCache.clear();
        dispose();
    }

    private void releaseDisplayed(){
        if(image!=null && !imageCached) image.flush();
        image=null;
        imageCached=false;
    }

    private void showPage(PreviewPageCache.Page rendered, boolean cached){
        image=rendered.image();
        imageCached=cached;
        String decision=rendered.decision();
        status.setText(decision.isBlank()?"Ready":decision);
        status.setToolTipText(status.getText());
    }

    private void finishNavigation(){
        previous.setEnabled(index>0);next.setEnabled(index+1<bundle.getNumberOfPages());page.setEnabled(true);
        if(activity!=null) activity.update(PREVIEW_WAITING,failed?"Preview unavailable; waiting for confirmation":"Confirm or cancel the whole print job",0,0);
        canvas.revalidate();canvas.repaint();
        scroll.getViewport().setViewPosition(new Point(0,0));
    }

    private void navigate(int target){
        if(rendering||closed||closePending)return;
        index=Math.max(0,Math.min(target,bundle.getNumberOfPages()-1));page.setText(Integer.toString(index+1));
        failed=false;
        releaseDisplayed();
        displayedFormat=(PageFormat)bundle.getPageFormat(index).clone();
        updateMedia();
        PreviewPageCache.Page cached=pageCache.get(index);
        if(cached!=null){
            showPage(cached,true);
            finishNavigation();
            return;
        }
        rendering=true;
        previous.setEnabled(false);next.setEnabled(false);page.setEnabled(false);
        if(activity!=null) activity.update(PREVIEW_OPENING,"Rendering page "+(index+1)+" of "+bundle.getNumberOfPages(),0,0);
        status.setText("Rendering page "+(index+1)+"…");status.setToolTipText(status.getText());canvas.revalidate();canvas.repaint();
        final int requested=index;
        final PageFormat format=displayedFormat;
        new SwingWorker<BufferedImage,Void>(){
            private String decision="";
            @Override protected BufferedImage doInBackground() throws Exception {
                if(stopPreview.get()) return null;
                BufferedImage result=renderPage(bundle,format,requested);
                try {
                    if(!stopPreview.get()) decision=bundle.previewDecision(requested);
                    return result;
                } catch(RuntimeException | Error ex) {
                    result.flush();
                    throw ex;
                }
            }
            @Override protected void done(){
                rendering=false;
                try {
                    BufferedImage rendered=get();
                    if(closePending){if(rendered!=null)rendered.flush();finishClose();return;}
                    PreviewPageCache.Page entry=new PreviewPageCache.Page(rendered,decision);
                    showPage(entry,pageCache.put(requested,entry));
                } catch(Exception ex){
                    if(closePending){finishClose();return;}
                    failed=true;status.setText("Preview unavailable — Print or Cancel");
                    status.setToolTipText("This page could not be rendered for preview. Print will still attempt the full job.");
                }
                finishNavigation();
            }
        }.execute();
    }

    private void updateMedia(){
        String label=String.format(Locale.ROOT,"%s · %.1f × %.1f mm%s%s",printer,displayedFormat.getWidth()*25.4/72,displayedFormat.getHeight()*25.4/72,
                resolution.isBlank()?"":" · "+resolution, copies>1?" · "+copies+" copies":"");
        media.setText(label);media.setToolTipText(label);
    }

    /** Bounded preview image using exactly the prepared printable and page format. No spool calls. */
    public static BufferedImage renderPage(BookBundle bundle,PageFormat format,int index) throws PrinterException {
        double w=format.getWidth(),h=format.getHeight();
        if(!Double.isFinite(w)||!Double.isFinite(h)||w<=0||h<=0)throw new PrinterException("Invalid preview page size");
        double factor=Math.min(2.5,Math.min(Math.sqrt(MAX_PIXELS/(w*h)),Math.min(MAX_SIDE/w,MAX_SIDE/h)));
        if(!Double.isFinite(factor)||factor<=0)throw new PrinterException("Invalid preview resolution");
        int width=Math.max(1,(int)Math.floor(w*factor)),height=Math.max(1,(int)Math.floor(h*factor));
        BufferedImage image=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics=image.createGraphics();
        boolean success=false;
        try {
            graphics.setColor(Color.WHITE);graphics.fillRect(0,0,width,height);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.scale(width/w,height/h);
            graphics.clip(new Rectangle2D.Double(format.getImageableX(),format.getImageableY(),format.getImageableWidth(),format.getImageableHeight()));
            if(bundle.paintPreview(graphics,format,index)!=Printable.PAGE_EXISTS)throw new PrinterException("Preview page unavailable");
            success=true;return image;
        } finally {graphics.dispose();if(!success)image.flush();}
    }

    private final class Canvas extends JComponent implements Scrollable {
        Canvas(){setOpaque(true);setBackground(new Color(45,47,49));}
        private boolean fit(){return zoom.getSelectedIndex()==0;}
        private Dimension paperSize(){
            if(displayedFormat==null)return new Dimension(1,1);
            double w=displayedFormat.getWidth(),h=displayedFormat.getHeight();
            Dimension viewport=scroll.getViewport().getExtentSize();
            double factor=fit()?Math.min(Math.max(1,viewport.width-16)/w,Math.max(1,viewport.height-16)/h):
                    switch(zoom.getSelectedIndex()){case 1->.5*96/72;case 3->1.5*96/72;case 4->2.0*96/72;default->96.0/72;};
            return new Dimension(Math.max(1,(int)Math.min(30000,w*factor)),Math.max(1,(int)Math.min(30000,h*factor)));
        }
        @Override public Dimension getPreferredSize(){Dimension p=paperSize();return new Dimension(p.width+16,p.height+16);}
        @Override protected void paintComponent(Graphics graphics){
            super.paintComponent(graphics);
            Graphics2D g=(Graphics2D)graphics.create();
            try{
                g.setColor(getBackground());g.fillRect(0,0,getWidth(),getHeight());
                if(displayedFormat==null)return;
                Dimension p=paperSize();int x=Math.max(8,(getWidth()-p.width)/2),y=Math.max(8,(getHeight()-p.height)/2);
                g.setColor(Color.WHITE);g.fillRect(x,y,p.width,p.height);
                if(image!=null){g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);g.drawImage(image,x,y,p.width,p.height,null);}
                if(guides.isSelected()){
                    double sx=p.width/displayedFormat.getWidth(),sy=p.height/displayedFormat.getHeight();
                    g.setColor(new Color(86,144,194));g.setStroke(new BasicStroke(1,BasicStroke.CAP_BUTT,BasicStroke.JOIN_MITER,10,new float[]{4,3},0));
                    g.draw(new Rectangle2D.Double(x+displayedFormat.getImageableX()*sx,y+displayedFormat.getImageableY()*sy,
                            displayedFormat.getImageableWidth()*sx,displayedFormat.getImageableHeight()*sy));
                }
            }finally{g.dispose();}
        }
        @Override public Dimension getPreferredScrollableViewportSize(){return getPreferredSize();}
        @Override public int getScrollableUnitIncrement(Rectangle visible,int orientation,int direction){return 20;}
        @Override public int getScrollableBlockIncrement(Rectangle visible,int orientation,int direction){return Math.max(20,(orientation==SwingConstants.HORIZONTAL?visible.width:visible.height)-20);}
        @Override public boolean getScrollableTracksViewportWidth(){return fit()||getPreferredSize().width<scroll.getViewport().getExtentSize().width;}
        @Override public boolean getScrollableTracksViewportHeight(){return fit()||getPreferredSize().height<scroll.getViewport().getExtentSize().height;}
    }
}
