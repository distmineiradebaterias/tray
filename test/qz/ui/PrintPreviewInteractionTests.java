package qz.ui;

import org.testng.Assert;
import org.testng.SkipException;
import org.testng.annotations.Test;
import qz.printer.action.pdf.BookBundle;

import javax.swing.*;
import java.awt.*;
import java.awt.print.*;
import java.util.concurrent.*;

/** No physical printer required. A deliberately blocked preview verifies safe print handoff. */
public class PrintPreviewInteractionTests {
    @Test(timeOut=20000)
    public void printCanBeConfirmedDuringRender() throws Exception {
        if(GraphicsEnvironment.isHeadless()) throw new SkipException("Desktop required for modal preview test");
        BookBundle bundle=new BookBundle();
        CountDownLatch entered=new CountDownLatch(1), release=new CountDownLatch(1);
        PageFormat format=new PageFormat();
        bundle.append((g,f,i)->{
            entered.countDown();
            try { if(!release.await(10,TimeUnit.SECONDS)) throw new PrinterException("Test timed out"); }
            catch(InterruptedException e){ Thread.currentThread().interrupt();throw new PrinterException("Interrupted"); }
            return Printable.PAGE_EXISTS;
        },format);
        ExecutorService executor=Executors.newSingleThreadExecutor();
        Future<Boolean> confirm=executor.submit(()->PrintPreviewDialog.confirm(bundle,"Test printer",1,"203 DPI"));
        try {
            Assert.assertTrue(entered.await(8,TimeUnit.SECONDS),"Preview render started");
            SwingUtilities.invokeAndWait(()->{
                PrintPreviewDialog dialog=findPreview();
                Assert.assertNotNull(dialog);
                JButton print=findButton(dialog,"Print");
                Assert.assertNotNull(print);
                Assert.assertTrue(print.isEnabled(),"Global Print remains enabled during page rendering");
                print.doClick(0);
                Assert.assertFalse(print.isEnabled(),"Duplicate confirmation prevented");
            });
            Assert.assertFalse(confirm.isDone(),"Handoff must wait for the actual render thread");
            release.countDown();
            Assert.assertTrue(confirm.get(8,TimeUnit.SECONDS),"Print accepted without waiting for another preview");
        } finally {
            release.countDown();
            SwingUtilities.invokeLater(()->{
                PrintPreviewDialog dialog=findPreview();
                if(dialog!=null) {
                    JButton cancel=findButton(dialog,"Cancel");
                    if(cancel!=null && cancel.isEnabled()) cancel.doClick(0);
                }
            });
            executor.shutdownNow();
        }
    }

    private static PrintPreviewDialog findPreview() {
        for(Window w:Window.getWindows()) if(w instanceof PrintPreviewDialog d && d.isVisible()) return d;
        return null;
    }

    private static JButton findButton(Container parent,String name) {
        for(Component component:parent.getComponents()) {
            if(component instanceof JButton button && name.equals(button.getText())) return button;
            if(component instanceof Container child) {
                JButton button=findButton(child,name);
                if(button!=null)return button;
            }
        }
        return null;
    }
}
