package qz.printer.action.pdf;

import qz.common.CompatibilityPreference;
import qz.common.PdfCompatibility;
import qz.common.PrintProfile;
import qz.ui.PrintPreviewDialog;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.print.*;
import java.util.EnumSet;
import java.util.Properties;
import static qz.common.CompatibilityPreference.*;

/** Independent profile migration and preview geometry regression checks. */
public final class PrintProfilePreviewSelfTest {
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{run();System.out.println("PASS: per-printer migration, preview order, clipping, mixed media and memory limit");}
    public static void run()throws Exception{
        Properties prefs=new Properties();
        prefs.setProperty(MARGINS.getKey(),"true");
        prefs.setProperty(SCALE_CONTENT.getKey(),"true");
        PrintProfile old=PrintProfile.read(prefs,"XP-420B-DMB");
        check(!old.versioned()&&old.enabled(MARGINS)&&old.enabled(SCALE_CONTENT)&&!old.preview(),"legacy settings readable, preview off");
        PdfCompatibility smart=new PdfCompatibility(PdfCompatibility.Mode.SMART,100,true,false,3,1.5,
                PdfCompatibility.Alignment.TOP_LEFT,0,0,false,0,0,105,150,true);
        smart.write(prefs,"XP-420B-DMB");
        PrintProfile legacy=PrintProfile.read(prefs,"XP-420B-DMB");
        check(legacy.pdf().equals(smart)&&legacy.enabled(SCALE_CONTENT)&&legacy.enabled(MARGINS),"old smart profile migrated");
        Properties local=new Properties();local.setProperty("paperMode","Custom");local.setProperty("paperWidth","100");
        new PrintProfile(smart,EnumSet.of(SCALE_CONTENT,SIZE),local,true).write(prefs,"XP-420B-DMB");
        PrintProfile specific=PrintProfile.read(prefs,"XP-420B-DMB");
        check(specific.versioned()&&specific.preview()&&specific.enabled(SIZE)&&!specific.enabled(MARGINS),"independent group flags");
        check(specific.pdf().equals(smart)&&specific.number("paperWidth",1,1,1000)==100,"preserved smart configuration and local dimensions");
        check(!PrintProfile.read(prefs,"Office").preview(),"preview stays off for another printer");
        PrintProfile.DEFAULT.write(prefs,null);
        check(!PrintProfile.read(prefs,"Office").enabled(MARGINS),"global saved flags replace legacy");
        PdfCompatibility.removeProfile(prefs,"XP-420B-DMB");
        check(!PrintProfile.read(prefs,"XP-420B-DMB").preview(),"specific profile removal inherits global");
        check(smart.applicationMode().diagnostics()&&smart.applicationMode().mode()==PdfCompatibility.Mode.APPLICATION,"diagnostics independent");

        BookBundle book=new BookBundle();
        PageFormat label=format(100,150), landscape=format(150,100);
        Printable one=(g,f,i)->{check(i==0,"first local page index");g.setColor(Color.BLACK);g.fillRect(0,0,1000,1000);return Printable.PAGE_EXISTS;};
        Printable two=(g,f,i)->{check(i==0,"second local page index");g.setColor(Color.RED);g.fillRect(0,0,1000,1000);return Printable.PAGE_EXISTS;};
        book.append(one,label);book.append(two,landscape);
        BufferedImage second=PrintPreviewDialog.renderPage(book,landscape,1);
        check(second.getWidth()>second.getHeight(),"landscape physical aspect");
        check(second.getRGB(second.getWidth()/2,second.getHeight()/2)==Color.RED.getRGB(),"page 2 renders independently");
        check(second.getRGB(0,0)==Color.WHITE.getRGB(),"non-imageable margin stays white");
        second.flush();
        BufferedImage first=PrintPreviewDialog.renderPage(book,label,0);
        check(first.getHeight()>first.getWidth(),"portrait physical aspect");
        check(first.getRGB(first.getWidth()/2,first.getHeight()/2)==Color.BLACK.getRGB(),"backward navigation correct");
        first.flush();
        Book cover=book.wrapAndPresent();
        BufferedImage after=new BufferedImage(400,600,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=after.createGraphics();try{check(cover.getPrintable(0).print(g,label,0)==Printable.PAGE_EXISTS,"preview does not advance spool state");}finally{g.dispose();after.flush();}
        PageFormat huge=format(1000,1000);
        BookBundle large=new BookBundle();large.append(one,huge);
        BufferedImage bounded=PrintPreviewDialog.renderPage(large,huge,0);
        check((long)bounded.getWidth()*bounded.getHeight()<=3_000_000,"bounded preview bitmap");bounded.flush();
    }
    private static PageFormat format(double width,double height){
        PageFormat f=new PageFormat();Paper p=new Paper();p.setSize(width*72/25.4,height*72/25.4);
        p.setImageableArea(5,5,p.getWidth()-10,p.getHeight()-10);f.setPaper(p);return f;
    }
}
