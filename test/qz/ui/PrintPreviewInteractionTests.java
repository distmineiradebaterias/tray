package qz.ui;

import org.testng.Assert;
import org.testng.SkipException;
import org.testng.annotations.Test;
import qz.printer.action.pdf.BookBundle;

import javax.swing.*;
import java.awt.*;
import java.awt.print.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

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

    @Test(timeOut=20000)
    public void revisitingPageUsesCachedRender() throws Exception {
        if(GraphicsEnvironment.isHeadless()) throw new SkipException("Desktop required for modal preview test");
        BookBundle bundle=new BookBundle();
        AtomicInteger first=new AtomicInteger(),second=new AtomicInteger();
        PageFormat format=new PageFormat();
        bundle.append((g,f,i)->{first.incrementAndGet();return Printable.PAGE_EXISTS;},format);
        bundle.append((g,f,i)->{second.incrementAndGet();return Printable.PAGE_EXISTS;},format);
        ExecutorService executor=Executors.newSingleThreadExecutor();
        Future<Boolean> confirm=executor.submit(()->PrintPreviewDialog.confirm(bundle,"Test printer",1,"203 DPI"));
        try {
            awaitEnabled("›");
            SwingUtilities.invokeAndWait(()->findButton(findPreview(),"›").doClick(0));
            awaitEnabled("‹");
            SwingUtilities.invokeAndWait(()->{
                PrintPreviewDialog dialog=findPreview();
                findButton(dialog,"‹").doClick(0);
                Assert.assertTrue(findButton(dialog,"›").isEnabled(),"Cache hit must restore navigation immediately");
                Assert.assertEquals(first.get(),1,"Page 1 must not render again");
                Assert.assertEquals(second.get(),1);
                findButton(dialog,"Print").doClick(0);
            });
            Assert.assertTrue(confirm.get(6,TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    private static void awaitEnabled(String text) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(6);
        AtomicBoolean enabled=new AtomicBoolean();
        while(System.nanoTime()<deadline){
            SwingUtilities.invokeAndWait(()->{
                PrintPreviewDialog dialog=findPreview();
                JButton button=dialog==null?null:findButton(dialog,text);
                enabled.set(button!=null && button.isEnabled());
            });
            if(enabled.get())return;
            Thread.sleep(25);
        }
        Assert.fail("Preview navigation did not become enabled: "+text);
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
