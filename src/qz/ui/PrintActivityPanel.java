package qz.ui;

import qz.common.Constants;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.concurrent.TimeUnit;
import java.util.Comparator;

/** One compact, non-activating panel. Swing state is confined to the EDT. */
final class PrintActivityPanel {
    private static final System.Logger LOG = System.getLogger(PrintActivityPanel.class.getName());
    private static PrintActivityPanel instance;
    private final JWindow window = new JWindow();
    private final JPanel root = new JPanel(new BorderLayout(0,5));
    private final JLabel title = new JLabel(Constants.DISPLAY_TITLE);
    private final JLabel stage = new JLabel(), detail = new JLabel(), target = new JLabel(), count = new JLabel();
    private final JProgressBar progress = new JProgressBar();
    private final Timer timer = new Timer(200,e->refreshSafely());
    private PrintActivity.Job displayed;
    private String theme;

    static void wake() {
        try {
            if (instance==null) instance=new PrintActivityPanel();
            if (!instance.timer.isRunning()) instance.timer.start();
            instance.refreshSafely();
        } catch (RuntimeException ex) {
            LOG.log(System.Logger.Level.DEBUG,"Could not show print activity",ex);
            for (PrintActivity.Job job:PrintActivity.jobs()) PrintActivity.expire(job);
        }
    }

    private PrintActivityPanel() {
        window.setType(Window.Type.UTILITY);
        window.setFocusableWindowState(false);
        window.setAutoRequestFocus(false);
        window.setModalExclusionType(Dialog.ModalExclusionType.APPLICATION_EXCLUDE);
        window.setAlwaysOnTop(true);

        JPanel header=new JPanel(new BorderLayout(4,0));
        title.setIcon(AboutLinkIcon.PRINTER);
        title.setFont(title.getFont().deriveFont(Font.BOLD));
        header.add(title,BorderLayout.CENTER);
        JButton dismiss=new JButton("×");
        dismiss.setFocusable(false);
        dismiss.setMargin(new Insets(0,5,0,5));
        dismiss.setToolTipText("Dismiss print activity");
        dismiss.addActionListener(e->{ if(displayed!=null) displayed.dismissed=true; refreshSafely(); });
        header.add(dismiss,BorderLayout.EAST);
        root.add(header,BorderLayout.NORTH);

        JPanel body=new JPanel();
        body.setLayout(new BoxLayout(body,BoxLayout.Y_AXIS));
        stage.setFont(stage.getFont().deriveFont(Font.BOLD));
        stage.setAlignmentX(Component.LEFT_ALIGNMENT);
        detail.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(stage);
        body.add(detail);
        body.add(Box.createVerticalStrut(5));
        progress.setPreferredSize(new Dimension(260,5));
        progress.setMaximumSize(new Dimension(Integer.MAX_VALUE,5));
        progress.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(progress);
        root.add(body,BorderLayout.CENTER);
        // Keep printer names plain, even if supplied names resemble Swing HTML.
        for (JLabel label:new JLabel[]{stage,detail,target,count}) label.putClientProperty("html.disable",Boolean.TRUE);
        JPanel footer=new JPanel(new BorderLayout(5,0));
        footer.add(target,BorderLayout.CENTER);
        footer.add(count,BorderLayout.EAST);
        root.add(footer,BorderLayout.SOUTH);
        window.setContentPane(root);
        applyTheme();
    }

    private void applyTheme() {
        String key=UIManager.getLookAndFeel().getClass().getName()+":"
                +UIManager.getColor("Panel.background")+":"+UIManager.getColor("Label.foreground");
        if (!key.equals(theme)) {
            theme=key;
            SwingUtilities.updateComponentTreeUI(window);
            Color border=UIManager.getColor("Separator.foreground");
            root.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(border==null?Color.GRAY:border),new EmptyBorder(9,11,9,11)));
            title.setFont(title.getFont().deriveFont(Font.BOLD));
            stage.setFont(stage.getFont().deriveFont(Font.BOLD));
        }
    }

    private void refreshSafely() {
        try { refresh(); }
        catch (RuntimeException ex) {
            window.setVisible(false);
            timer.stop();
            for (PrintActivity.Job job:PrintActivity.jobs()) PrintActivity.expire(job);
            LOG.log(System.Logger.Level.DEBUG,"Print activity panel closed",ex);
        }
    }

    private void refresh() {
        long now=System.nanoTime();
        for (PrintActivity.Job job:PrintActivity.jobs()) {
            PrintActivity.State s=job.state();
            if (s.stage().terminal() && (job.dismissed || now-s.changedAt()>=TimeUnit.SECONDS.toNanos(
                    s.stage()==PrintActivity.Stage.FAILED?10:4))) PrintActivity.expire(job);
        }
        if (PrintActivity.jobs().isEmpty()) {
            window.setVisible(false);
            progress.setIndeterminate(false);
            timer.stop();
            return;
        }
        if (!PrintActivity.available()) { window.setVisible(false); progress.setIndeterminate(false); return; }
        // Active jobs take precedence; display the latest changed one and count other active jobs.
        displayed=PrintActivity.jobs().stream().filter(j->!j.dismissed)
                .max(Comparator.<PrintActivity.Job,Boolean>comparing(j->!j.state().stage().terminal())
                        .thenComparingLong(j->j.state().changedAt())).orElse(null);
        if (displayed==null) { window.setVisible(false); progress.setIndeterminate(false); return; }
        PrintActivity.State s=displayed.state();
        long active=PrintActivity.jobs().stream().filter(j->!j.state().stage().terminal()).count();
        applyTheme();
        stage.setText(s.stage().title);
        detail.setText(s.detail());
        String extra=s.pages()>0?s.pages()+" page"+(s.pages()==1?"":"s"):"";
        count.setText(active>1?active+" jobs":extra);
        target.setText(s.target().isBlank()?"Print job":s.target());
        // The printer label is clipped by BorderLayout, but provide the complete plain-text name
        // to assistive technologies. Do not create a tooltip from user-controlled HTML.
        target.getAccessibleContext().setAccessibleDescription(s.target());
        boolean showProgress=!s.stage().terminal() && s.stage()!=PrintActivity.Stage.PREVIEW_WAITING;
        progress.setVisible(showProgress || s.stage()==PrintActivity.Stage.SUBMITTED);
        progress.setIndeterminate(showProgress && s.total()==0);
        if (s.total()>0) { progress.setMaximum(s.total());progress.setValue(s.done()); }
        else { progress.setMaximum(100);progress.setValue(s.stage()==PrintActivity.Stage.SUBMITTED?100:0); }
        Rectangle screen=PrintPreviewDialog.usableScreen();
        int width=Math.max(1,Math.min(310,screen.width-16));
        int height=Math.min(screen.height,root.getPreferredSize().height);
        window.setBounds(screen.x+screen.width-width-8,screen.y+screen.height-height-8,width,height);
        // Do not cover the controls of a modal dialog, particularly preview on low-res monitors.
        for (Window other:Window.getWindows()) {
            if (other instanceof Dialog d && d.isModal() && d.isVisible() && d.getBounds().intersects(window.getBounds())) {
                window.setVisible(false); progress.setIndeterminate(false); return;
            }
        }
        if (!window.isVisible()) window.setVisible(true);
    }
}
