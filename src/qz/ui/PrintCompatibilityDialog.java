package qz.ui;

import qz.common.CompatibilityPreference;
import qz.common.PdfCompatibility;
import qz.common.PrintProfile;
import qz.common.PropertyHelper;

import javax.print.PrintService;
import javax.print.PrintServiceLookup;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.*;
import static qz.common.CompatibilityPreference.*;

/** Native, staged per-printer settings. The website is respected unless a group is enabled. */
public final class PrintCompatibilityDialog extends JDialog {
    private final PropertyHelper prefs;
    private final Properties draft = new Properties();
    private final JComboBox<Profile> profiles = new JComboBox<>();
    private final JCheckBox specific = new JCheckBox("Use printer-specific settings");
    private final JLabel status = new JLabel(" ");
    private final JTabbedPane tabs = new JTabbedPane();
    private final EnumMap<CompatibilityPreference,JCheckBox> overrides = new EnumMap<>(CompatibilityPreference.class);
    private final EnumMap<CompatibilityPreference,JPanel> groupBodies = new EnumMap<>(CompatibilityPreference.class);
    private final JComboBox<PdfCompatibility.Mode> mode = new JComboBox<>(new PdfCompatibility.Mode[]{
            PdfCompatibility.Mode.FIT, PdfCompatibility.Mode.ACTUAL, PdfCompatibility.Mode.CUSTOM, PdfCompatibility.Mode.SMART});
    private final JCheckBox preserve = new JCheckBox("Preserve pages matching the paper size");
    private final JCheckBox enlarge = new JCheckBox("Allow content enlargement");
    private final JCheckBox diagnostics = new JCheckBox("Log per-page geometry and decisions (no document content)");
    private final JCheckBox activity = new JCheckBox("Show print activity panel (all printers)");
    private final JComboBox<String> dialogMode = combo("Native dialog", "Common dialog", "Disabled");
    private final JCheckBox preview = new JCheckBox("Preview before print (PDF)");
    private final JSpinner percent = spinner(100, 10, 200, 1), tolerance = spinner(3, 0, 10, .5), safety = spinner(1.5, 0, 20, .5);
    private final JSpinner offsetX = spinner(0, -50, 50, .5), offsetY = spinner(0, -50, 50, .5);
    private final JComboBox<PdfCompatibility.Alignment> alignment = new JComboBox<>(PdfCompatibility.Alignment.values());
    private final JComboBox<String> paperMode = combo("Local default", "A4", "Letter", "100 x 150 mm", "Custom");
    private final JSpinner paperWidth = spinner(100, 1, 1000, .5), paperHeight = spinner(150, 1, 1000, .5);
    private final JTextField tray = new JTextField(15);
    private final JComboBox<String> duplex = combo("Local default", "Single sided", "Long edge", "Short edge");
    private final JComboBox<String> marginsMode = combo("Local default", "Printer default (auto)", "Custom");
    private final JSpinner top = spinner(0,0,100,.5), bottom = spinner(0,0,100,.5), left = spinner(0,0,100,.5), right = spinner(0,0,100,.5);
    private final JComboBox<String> boundsMode = combo("Full page", "Manual region (PDF)");
    private final JSpinner cropX = spinner(0,0,1000,.5), cropY = spinner(0,0,1000,.5), cropW = spinner(105,1,1000,.5), cropH = spinner(150,1,1000,.5);
    private final JComboBox<String> orientation = combo("Local default", "PORTRAIT", "LANDSCAPE", "REVERSE_PORTRAIT", "REVERSE_LANDSCAPE");
    private final JComboBox<String> rotation = combo("0", "90", "180", "270");
    private final JComboBox<String> densityMode = combo("Local default", "Custom");
    private final JSpinner dpi = spinner(203,1,2400,1);
    private final JComboBox<String> rasterize = combo("Local default", "Rasterize", "Do not rasterize");
    private final JPanel advancedScaling = column(), customScaling = column(), smartScaling = column(), customPaper = column(),
            customMargins = column(), manualBounds = column(), customDensity = column();
    private Profile current;
    private Properties initialControls;
    private boolean initialSpecific, loading, resetRequested;

    private record Profile(String printer) {
        @Override public String toString() { return printer == null ? "Global defaults" : printer; }
    }

    public PrintCompatibilityDialog(PropertyHelper prefs) {
        super((Frame)null, "Print Compatibility Settings", true);
        this.prefs = prefs;
        synchronized (prefs) { draft.putAll(prefs); }
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        tabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        JPanel root = new JPanel(new BorderLayout(6, 6)); root.setBorder(new EmptyBorder(10,12,10,12));
        JPanel header = column();
        JLabel title = new JLabel("Print Compatibility — " + qz.common.Constants.DISPLAY_TITLE);
        title.setFont(title.getFont().deriveFont(Font.BOLD,title.getFont().getSize2D()+3));
        header.add(title);
        // Keep the profile checkbox in the selector row, including Global defaults.
        // A disabled checkbox reserves exactly the same space as an enabled one.
        JPanel profileRow = new JPanel(new BorderLayout(8, 0));
        profileRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        profileRow.add(field("Printer profile:", profiles), BorderLayout.CENTER);
        profileRow.add(specific, BorderLayout.EAST);
        profileRow.setMaximumSize(new Dimension(Integer.MAX_VALUE,
                Math.max(30, profileRow.getPreferredSize().height)));
        header.add(profileRow);
        header.add(status);
        root.add(header, BorderLayout.NORTH);

        JPanel scaling = column();
        JPanel scale = group(scaling,SCALE_CONTENT,"Override scaling");
        scale.add(new JLabel("Ignore scaling requested by the website."));
        scale.add(field("Scaling mode", mode));
        customScaling.add(field("Custom scale (%)",percent)); scale.add(customScaling);
        advancedScaling.add(preserve); advancedScaling.add(field("Paper size tolerance (mm)",tolerance));
        smartScaling.add(enlarge); advancedScaling.add(smartScaling);
        advancedScaling.add(field("Safety margin (mm)",safety));
        advancedScaling.add(field("Alignment",alignment));
        advancedScaling.add(pair("Horizontal offset (mm)",offsetX,"Vertical offset (mm)",offsetY));
        scale.add(advancedScaling);
        addTab("Scaling",PrintTabIcon.SCALING,scaling);

        JPanel paper = column();
        JPanel size = group(paper,SIZE,"Override paper size");
        size.add(field("Paper size",paperMode));
        customPaper.add(pair("Width (mm)",paperWidth,"Height (mm)",paperHeight)); size.add(customPaper);
        JPanel source = group(paper,PRINTER_TRAY,"Override paper source");
        source.add(field("Paper tray (empty = local default)",tray));
        group(paper,DUPLEX,"Override duplex").add(field("Print sides",duplex));
        addTab("Paper",PrintTabIcon.PAPER,paper);

        JPanel layout = column();
        JPanel margins = group(layout,MARGINS,"Override margins");
        margins.add(field("Margins",marginsMode));
        customMargins.add(pair("Top (mm)",top,"Bottom (mm)",bottom));
        customMargins.add(pair("Left (mm)",left,"Right (mm)",right)); margins.add(customMargins);
        JPanel bounds = group(layout,BOUNDS,"Override content bounds");
        bounds.add(field("Source region",boundsMode));
        manualBounds.add(pair("X (mm)",cropX,"Y (mm)",cropY));
        manualBounds.add(pair("Width (mm)",cropW,"Height (mm)",cropH));
        manualBounds.add(new JLabel("Manual cropping may discard content.")); bounds.add(manualBounds);
        addTab("Layout",PrintTabIcon.LAYOUT,layout);

        JPanel orient = column();
        group(orient,ORIENTATION,"Override orientation").add(field("Orientation",orientation));
        group(orient,ROTATION,"Override rotation").add(field("Rotation (degrees)",rotation));
        addTab("Orientation",PrintTabIcon.ORIENTATION,orient);

        JPanel rendering = column();
        JPanel density = group(rendering,DENSITY,"Override print density (DPI)");
        density.add(field("Resolution",densityMode)); customDensity.add(field("DPI",dpi)); density.add(customDensity);
        group(rendering,RASTERIZE,"Override rasterization").add(field("Rendering mode",rasterize));
        addTab("Rendering",PrintTabIcon.RENDERING,rendering);

        JPanel others = column();
        JPanel printDialog = group(others,SHOW_DIALOG,"Override print dialog");
        printDialog.add(field("Dialog mode",dialogMode));
        printDialog.add(new JLabel("When enabled, the dialog opens before the PDF preview."));
        others.add(preview);
        others.add(new JLabel("Confirm the PDF job before it is sent to the printer."));
        others.add(Box.createVerticalStrut(12)); others.add(activity);
        activity.setSelected(PrintActivity.enabled(draft));
        activity.setToolTipText("Show local job progress on the desktop; applies to every printer.");
        others.add(new JLabel("Display print progress in the bottom-right corner."));
        others.add(Box.createVerticalStrut(12)); others.add(diagnostics);
        others.add(new JLabel("Advanced > Diagnostic > View logs (live feed)."));
        addTab("Others",PrintTabIcon.OTHERS,others);
        root.add(tabs, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new BorderLayout());
        JButton reset = new JButton("Restore profile defaults"), cancel = new JButton("Cancel"), save = new JButton("Save");
        buttons.add(reset, BorderLayout.WEST);
        JPanel rightButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT,5,0));
        rightButtons.add(cancel); rightButtons.add(save); buttons.add(rightButtons,BorderLayout.EAST);
        root.add(buttons,BorderLayout.SOUTH); setContentPane(root);

        profiles.addItem(new Profile(null));
        TreeSet<String> names = new TreeSet<>();
        for (PrintService service : PrintServiceLookup.lookupPrintServices(null,null)) names.add(service.getName());
        String prefix = PdfCompatibility.ROOT+"printer.";
        for (String key : draft.stringPropertyNames()) if (key.startsWith(prefix)&&key.endsWith(".mode")) {
            try { names.add(new String(Base64.getUrlDecoder().decode(key.substring(prefix.length(),key.length()-5)),java.nio.charset.StandardCharsets.UTF_8)); }
            catch (IllegalArgumentException ignored) {}
        }
        names.forEach(n->profiles.addItem(new Profile(n)));
        current = profiles.getItemAt(0); load();
        profiles.addActionListener(e->{
            if (loading) return;
            Profile next = (Profile)profiles.getSelectedItem();
            try { stage(); current=next; load(); }
            catch (IllegalArgumentException ex) { loading=true; profiles.setSelectedItem(current); loading=false; error(ex.getMessage()); }
        });
        specific.addActionListener(e->{ if (!loading) {
            if (!specific.isSelected()) fill(PrintProfile.read(draft,null));
            refresh();
        }});
        overrides.values().forEach(box->box.addActionListener(e->refresh()));
        for (JComboBox<?> combo : new JComboBox<?>[]{mode,paperMode,marginsMode,boundsMode,densityMode}) combo.addActionListener(e->refresh());
        preserve.addActionListener(e->refresh()); preview.addActionListener(e->refresh()); diagnostics.addActionListener(e->refresh());
        reset.addActionListener(e->{ if (current.printer()!=null) specific.setSelected(true); fill(PrintProfile.DEFAULT); resetRequested=true; refresh(); });
        cancel.addActionListener(e->dispose()); save.addActionListener(e->save());
        getRootPane().setDefaultButton(save);
        getRootPane().registerKeyboardAction(e->dispose(),KeyStroke.getKeyStroke("ESCAPE"),JComponent.WHEN_IN_FOCUSED_WINDOW);
        Rectangle screen = PrintPreviewDialog.usableScreen();
        setSize(Math.min(730,screen.width),Math.min(550,screen.height));
        setLocation(screen.x+(screen.width-getWidth())/2,screen.y+(screen.height-getHeight())/2);
    }

    private static JComboBox<String> combo(String... choices) { return new JComboBox<>(choices); }
    private static JSpinner spinner(double v,double min,double max,double step) {
        JSpinner s=new JSpinner(new SpinnerNumberModel(v,min,max,step)); s.setPreferredSize(new Dimension(80,s.getPreferredSize().height)); return s;
    }
    private static JPanel column() {
        JPanel p=new JPanel(); p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS)); p.setAlignmentX(Component.LEFT_ALIGNMENT); return p;
    }
    private static JPanel field(String name,JComponent control) {
        JPanel p=new JPanel(new BorderLayout(8,0)); p.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel l=new JLabel(name); l.setLabelFor(control); p.add(l,BorderLayout.WEST); p.add(control,BorderLayout.CENTER);
        p.setBorder(new EmptyBorder(3,0,3,0)); p.setMaximumSize(new Dimension(Integer.MAX_VALUE,Math.max(30,control.getPreferredSize().height+6))); return p;
    }
    private static JPanel pair(String a,JComponent x,String b,JComponent y) {
        JPanel p=new JPanel(new GridLayout(1,2,12,0)); p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(field(a,x)); p.add(field(b,y)); p.setMaximumSize(new Dimension(Integer.MAX_VALUE,32)); return p;
    }
    private JPanel group(JPanel parent,CompatibilityPreference key,String label) {
        JPanel panel=column(); panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UIManager.getColor("Separator.foreground")!=null?UIManager.getColor("Separator.foreground"):Color.GRAY),new EmptyBorder(6,8,6,8)));
        JCheckBox check=new JCheckBox(label); check.setFont(check.getFont().deriveFont(Font.BOLD));
        overrides.put(key,check); panel.add(check);
        JPanel body=column(); body.setBorder(new EmptyBorder(3,4,0,0)); groupBodies.put(key,body); panel.add(body);
        parent.add(panel); parent.add(Box.createVerticalStrut(7)); return body;
    }
    private void addTab(String label,Icon icon,JPanel contents) {
        contents.setBorder(new EmptyBorder(9,4,4,4));
        JScrollPane scroll=new JScrollPane(contents); scroll.setBorder(null); scroll.getVerticalScrollBar().setUnitIncrement(16); tabs.addTab(label,icon,scroll);
    }
    private static double value(JSpinner field) {
        if (field.isEnabled()) try { field.commitEdit(); } catch (java.text.ParseException e) { throw new IllegalArgumentException("Enter valid numeric values."); }
        return ((Number)field.getValue()).doubleValue();
    }
    private static void choose(JComboBox<String> combo,String val) {
        for(int i=0;i<combo.getItemCount();i++) if(combo.getItemAt(i).equals(val)){combo.setSelectedIndex(i);return;}
        combo.setSelectedIndex(0);
    }
    private static String selected(JComboBox<String> combo) { return (String)combo.getSelectedItem(); }
    private static void setEnabledTree(Component component,boolean enabled) {
        component.setEnabled(enabled);
        if(component instanceof Container container) for(Component child:container.getComponents()) setEnabledTree(child,enabled);
    }
    private boolean active(CompatibilityPreference key) {
        return (current.printer()==null||specific.isSelected())&&overrides.get(key).isSelected();
    }
    private void refresh() {
        if(loading||current==null)return;
        boolean global=current.printer()==null, editable=global||specific.isSelected();
        specific.setEnabled(!global);
        status.setText(editable?"Enabled groups replace website settings. Applied after Save.":"Inherits global settings.");
        for(CompatibilityPreference key:overrides.keySet()){
            overrides.get(key).setEnabled(editable); setEnabledTree(groupBodies.get(key),active(key));
        }
        PdfCompatibility.Mode m=(PdfCompatibility.Mode)mode.getSelectedItem();
        boolean smart=m==PdfCompatibility.Mode.SMART, custom=m==PdfCompatibility.Mode.CUSTOM;
        customScaling.setVisible(custom); advancedScaling.setVisible(smart||custom); smartScaling.setVisible(smart);
        setEnabledTree(customScaling,active(SCALE_CONTENT)&&custom);
        setEnabledTree(advancedScaling,active(SCALE_CONTENT)&&(smart||custom));
        setEnabledTree(smartScaling,active(SCALE_CONTENT)&&smart);
        tolerance.setEnabled(active(SCALE_CONTENT)&&(smart||custom)&&preserve.isSelected());
        customPaper.setVisible("Custom".equals(selected(paperMode)));
        customMargins.setVisible("Custom".equals(selected(marginsMode)));
        manualBounds.setVisible("Manual region (PDF)".equals(selected(boundsMode)));
        customDensity.setVisible("Custom".equals(selected(densityMode)));
        setEnabledTree(customPaper,active(SIZE)&&customPaper.isVisible());
        setEnabledTree(customMargins,active(MARGINS)&&customMargins.isVisible());
        setEnabledTree(manualBounds,active(BOUNDS)&&manualBounds.isVisible());
        setEnabledTree(customDensity,active(DENSITY)&&customDensity.isVisible());
        preview.setEnabled(editable); diagnostics.setEnabled(editable);
        String[] names={"Scaling","Paper","Layout","Orientation","Rendering","Others"};
        CompatibilityPreference[][] groups={{SCALE_CONTENT},{SIZE,PRINTER_TRAY,DUPLEX},{MARGINS,BOUNDS},{ORIENTATION,ROTATION},{DENSITY,RASTERIZE},{SHOW_DIALOG}};
        for(int i=0;i<names.length;i++){
            boolean enabled=i==5?(preview.isSelected()||diagnostics.isSelected()):false;
            for(CompatibilityPreference key:groups[i]) enabled|=overrides.get(key).isSelected();
            tabs.setTitleAt(i,names[i]+(enabled?" •":""));
        }
        revalidate(); repaint();
    }
    private void load() {
        loading=true; initialSpecific=PdfCompatibility.hasProfile(draft,current.printer());
        specific.setSelected(initialSpecific); fill(PrintProfile.read(draft,current.printer())); loading=false;
        refresh(); initialControls=serialize(readControls()); resetRequested=false;
    }
    private void fill(PrintProfile profile) {
        boolean before=loading; loading=true;
        PdfCompatibility p=profile.pdf();
        overrides.forEach((k,c)->c.setSelected(profile.enabled(k)));
        mode.setSelectedItem(p.mode()==PdfCompatibility.Mode.APPLICATION?PdfCompatibility.Mode.ACTUAL:p.mode());
        preserve.setSelected(p.preserve()); enlarge.setSelected(p.enlarge()); tolerance.setValue(p.tolerance()); percent.setValue(p.percent());
        safety.setValue(p.margin()); offsetX.setValue(p.offsetX()); offsetY.setValue(p.offsetY()); alignment.setSelectedItem(p.alignment());
        choose(paperMode,profile.value("paperMode","Local default")); paperWidth.setValue(profile.number("paperWidth",100,1,1000)); paperHeight.setValue(profile.number("paperHeight",150,1,1000));
        tray.setText(profile.value("tray","")); choose(duplex,profile.value("duplex","Local default"));
        choose(marginsMode,profile.value("marginsMode","Local default")); top.setValue(profile.number("marginTop",0,0,100)); bottom.setValue(profile.number("marginBottom",0,0,100)); left.setValue(profile.number("marginLeft",0,0,100)); right.setValue(profile.number("marginRight",0,0,100));
        choose(boundsMode,profile.value("boundsMode","Full page")); cropX.setValue(profile.number("boundsX",p.cropX(),0,1000)); cropY.setValue(profile.number("boundsY",p.cropY(),0,1000)); cropW.setValue(profile.number("boundsWidth",p.cropWidth(),1,1000)); cropH.setValue(profile.number("boundsHeight",p.cropHeight(),1,1000));
        choose(orientation,profile.value("orientation","Local default")); choose(rotation,profile.value("rotation","0"));
        choose(densityMode,profile.value("densityMode","Local default")); dpi.setValue(profile.number("dpi",203,1,2400)); choose(rasterize,profile.value("rasterize","Local default"));
        choose(dialogMode,profile.value("dialogMode","Native dialog"));
        preview.setSelected(profile.preview()); diagnostics.setSelected(p.diagnostics()); loading=before;
    }
    private PrintProfile readControls() {
        EnumSet<CompatibilityPreference> flags=EnumSet.noneOf(CompatibilityPreference.class);
        overrides.forEach((k,c)->{if(c.isSelected())flags.add(k);});
        Properties values=new Properties();
        values.setProperty("paperMode",selected(paperMode)); values.setProperty("paperWidth",Double.toString(value(paperWidth))); values.setProperty("paperHeight",Double.toString(value(paperHeight)));
        values.setProperty("tray",tray.getText().trim()); values.setProperty("duplex",selected(duplex));
        values.setProperty("marginsMode",selected(marginsMode)); values.setProperty("marginTop",Double.toString(value(top))); values.setProperty("marginBottom",Double.toString(value(bottom))); values.setProperty("marginLeft",Double.toString(value(left))); values.setProperty("marginRight",Double.toString(value(right)));
        values.setProperty("boundsMode",selected(boundsMode)); values.setProperty("boundsX",Double.toString(value(cropX))); values.setProperty("boundsY",Double.toString(value(cropY))); values.setProperty("boundsWidth",Double.toString(value(cropW))); values.setProperty("boundsHeight",Double.toString(value(cropH)));
        values.setProperty("orientation",selected(orientation)); values.setProperty("rotation",selected(rotation)); values.setProperty("densityMode",selected(densityMode)); values.setProperty("dpi",Double.toString(value(dpi))); values.setProperty("rasterize",selected(rasterize));
        values.setProperty("dialogMode",selected(dialogMode));
        boolean crop=flags.contains(BOUNDS)&&"Manual region (PDF)".equals(selected(boundsMode));
        PdfCompatibility pdf=new PdfCompatibility((PdfCompatibility.Mode)mode.getSelectedItem(),value(percent),preserve.isSelected(),enlarge.isSelected(),
                value(tolerance),value(safety),(PdfCompatibility.Alignment)alignment.getSelectedItem(),value(offsetX),value(offsetY),crop,value(cropX),value(cropY),value(cropW),value(cropH),diagnostics.isSelected());
        return new PrintProfile(pdf,flags,values,preview.isSelected());
    }
    private static Properties serialize(PrintProfile profile) { Properties p=new Properties(); profile.write(p,null); return p; }
    private void stage() {
        String printer=current.printer();
        if(printer!=null&&!specific.isSelected()){PdfCompatibility.removeProfile(draft,printer);return;}
        PrintProfile profile=readControls();
        if(resetRequested||!serialize(profile).equals(initialControls)||(printer!=null&&!initialSpecific))profile.write(draft,printer);
    }
    private void save() {
        try { stage(); } catch(IllegalArgumentException e){error(e.getMessage());return;}
        synchronized(prefs){
            Properties previous=new Properties(); previous.putAll(prefs);
            prefs.keySet().removeIf(k->k instanceof String&&((String)k).startsWith(PdfCompatibility.ROOT));
            for(String key:draft.stringPropertyNames())if(key.startsWith(PdfCompatibility.ROOT))prefs.setProperty(key,draft.getProperty(key));
            prefs.setProperty(PrintActivity.PREFERENCE,Boolean.toString(activity.isSelected()));
            if(!prefs.save()){prefs.clear();prefs.putAll(previous);error("Could not save settings. Previous preferences were restored.");return;}
        }
        dispose();
    }
    private void error(String message){JOptionPane.showMessageDialog(this,message,"Print Compatibility",JOptionPane.ERROR_MESSAGE);}
}
