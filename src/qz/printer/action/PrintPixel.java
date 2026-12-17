package qz.printer.action;

import javafx.print.PaperSource;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.codehaus.jettison.json.JSONObject;
import qz.App;
import qz.printer.PrintOptions;
import qz.ui.PrintActivity;
import qz.printer.PrintOutput;
import qz.utils.PrintingUtilities;
import qz.utils.SystemUtilities;

import javax.print.attribute.HashPrintRequestAttributeSet;
import javax.print.attribute.PrintRequestAttributeSet;
import javax.print.attribute.Size2DSyntax;
import javax.print.attribute.standard.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.IndexColorModel;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.PrinterAbortException;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.io.IOException;
import java.util.List;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public abstract class PrintPixel {

    private static final Logger log = LogManager.getLogger(PrintPixel.class);

    private static final List<Integer> MAC_BAD_IMAGE_TYPES = Arrays.asList(BufferedImage.TYPE_BYTE_BINARY, BufferedImage.TYPE_CUSTOM);

    /**
     * PrintRaw requires all <code>Format</code>s to support conversion to a buffered image
     */
    public abstract BufferedImage createBufferedImage(String data, JSONObject opt, PrintingUtilities.Flavor flavor, PrintOptions.Raw rawOpts, PrintOptions.Pixel pxlOpts) throws IOException;

    protected PrintRequestAttributeSet applyDefaultSettings(PrintOptions.Pixel pxlOpts, PageFormat page, Media[] supported) {
        PrintRequestAttributeSet attributes = new HashPrintRequestAttributeSet();

        //apply general attributes
        // If colortype is default, leave printColor blank. The system's printer settings will be used instead.
        if (pxlOpts.getColorType() != PrintOptions.ColorType.DEFAULT) {
            attributes.add(pxlOpts.getColorType().getAsChromaticity());
        }
        if(pxlOpts.getDuplex() != null) {
            attributes.add(pxlOpts.getDuplex());
        }
        if (pxlOpts.getOrientation() != null) {
            attributes.add(pxlOpts.getOrientation().getAsOrientRequested());
        }
        if (pxlOpts.getPrinterTray() != null && !pxlOpts.getPrinterTray().isEmpty()) {
            Media tray = findMediaTray(supported, pxlOpts.getPrinterTray());
            if (tray != null) {
                attributes.add(tray);
            }
        }

        //TODO - set paper thickness


        // Java prints using inches at 72dpi
        final float CONVERT = pxlOpts.getUnits().toInches() * 72f;

        log.trace("DPI: [{}x{}]\tCNV: {}", pxlOpts.getDensity(), pxlOpts.getCrossDensity(), CONVERT);
        if (pxlOpts.getLocalDpi() > 0) {
            attributes.add(new PrinterResolution(pxlOpts.getLocalDpi(), pxlOpts.getLocalDpi(), PrinterResolution.DPI));
        } else if (pxlOpts.getDensity() > 0) {
            double cross = pxlOpts.getCrossDensity();
            if (cross == 0) { cross = pxlOpts.getDensity(); }

            attributes.add(new PrinterResolution((int)cross, (int)pxlOpts.getDensity(), pxlOpts.getUnits().getDPIUnits()));
        }

        //apply sizing and margins
        Paper paper = page.getPaper();
        double originalPaperWidth = paper.getWidth(), originalPaperHeight = paper.getHeight();

        float pageX = 0f;
        float pageY = 0f;
        float pageW = (float)page.getWidth() / CONVERT;
        float pageH = (float)page.getHeight() / CONVERT;

        //page size
        if (pxlOpts.getSize() != null && pxlOpts.getSize().getWidth() > 0 && pxlOpts.getSize().getHeight() > 0) {
            pageW = (float)pxlOpts.getSize().getWidth();
            pageH = (float)pxlOpts.getSize().getHeight();

            paper.setSize(pageW * CONVERT, pageH * CONVERT);
        }

        // margins
        if (pxlOpts.getMargins() != null) {
            if (pxlOpts.getMargins().isAuto()) {
                // Upstream auto margins trust the driver-reported imageable area.
                // If size was changed, carry forward the four edge insets; otherwise a
                // default A4 imageable area could extend outside a custom 100 x 150 label.
                double x = Math.max(0, paper.getImageableX());
                double y = Math.max(0, paper.getImageableY());
                double right = Math.max(0, originalPaperWidth - paper.getImageableX() - paper.getImageableWidth());
                double bottom = Math.max(0, originalPaperHeight - paper.getImageableY() - paper.getImageableHeight());
                pageX = (float)(x / CONVERT);
                pageY = (float)(y / CONVERT);
                pageW = (float)((paper.getWidth() - x - right) / CONVERT);
                pageH = (float)((paper.getHeight() - y - bottom) / CONVERT);
            } else {
                pageX = (float)(pageX + pxlOpts.getMargins().left());
                pageY = (float)(pageY + pxlOpts.getMargins().top());
                pageW = (float)(pageW - (pxlOpts.getMargins().right() + pxlOpts.getMargins().left()));
                pageH = (float)(pageH - (pxlOpts.getMargins().bottom() + pxlOpts.getMargins().top()));
            }
        }

        log.trace("Drawable area: {},{}:{},{}", pageX, pageY, pageW, pageH);
        if (pageW > 0 && pageH > 0) {
            attributes.add(new MediaPrintableArea(pageX, pageY, pageW, pageH, pxlOpts.getUnits().getMediaSizeUnits()));
            paper.setImageableArea(pageX * CONVERT, pageY * CONVERT, pageW * CONVERT, pageH * CONVERT);
            page.setPaper(paper);
        } else {
            log.warn("Could not apply custom size, using printer default");
            attributes.add(new MediaPrintableArea(0, 0, (float)page.getWidth() / 72f, (float)page.getHeight() / 72f, PrintOptions.Unit.INCH.getMediaSizeUnits()));
        }

        log.trace("{}", Arrays.toString(attributes.toArray()));

        return attributes;
    }


    protected void printCopies(PrintOutput output, PrintOptions.Pixel pxlOpts, PrinterJob job, PrintRequestAttributeSet attributes) throws PrinterException {
        log.info("Starting printing ({} copies)", pxlOpts.getCopies());

        PrinterResolution rUsing = (PrinterResolution)attributes.get(PrinterResolution.class);
        if (rUsing != null) {
            List<PrinterResolution> rSupport = output.getNativePrinter().getResolutions();
            if (!rSupport.isEmpty()) {
                if (!rSupport.contains(rUsing)) {
                    log.warn("Not using a supported DPI for printing");
                    log.debug("Available DPI: {}", ArrayUtils.toString(rSupport));
                }
            } else {
                log.warn("Supported printer densities not found");
            }
        }

        CopiesSupported cSupport = (CopiesSupported)output.getPrintService()
                .getSupportedAttributeValues(Copies.class, output.getPrintService().getSupportedDocFlavors()[0], attributes);

        qz.ui.PrintActivity.submitting();
        if (cSupport != null && cSupport.contains(pxlOpts.getCopies())) {
            attributes.add(new Copies(pxlOpts.getCopies()));
            job.print(attributes);
        } else {
            // The dialog may already have set Copies(n); do not multiply copies in the manual loop.
            attributes.remove(Copies.class);
            job.setCopies(1);
            for(int i = 0; i < pxlOpts.getCopies(); i++) {
                job.print(attributes);
            }
        }
    }

    /**
     * Conditionally raises the OS print dialog
     */
    protected boolean showPrintDialog(PrintOptions.Pixel pxlOpts, Object printerJob, PrintOutput output, PrintRequestAttributeSet attributes) throws PrinterException {
        if (pxlOpts.getShowDialog() == null) return false;
        if (App.isHeadless() || GraphicsEnvironment.isHeadless()) {
            log.warn("Print dialog cannot be shown in headless environment, ignoring");
            return false;
        }

        DialogTypeSelection dialogType = pxlOpts.getShowDialog();
        if (SystemUtilities.isMac()) {
            // Upstream #1593: native dialog may select the wrong printer on macOS.
            dialogType = DialogTypeSelection.COMMON;
        }

        PrintActivity.update(PrintActivity.Stage.DRIVER_DIALOG, "Confirm printer settings");
        boolean result = switch (printerJob) {
            case PrinterJob awt -> {
                awt.setPrintService(output.getJavaxPrintService());
                String originalPrinter = awt.getPrintService().getName();
                PrintRequestAttributeSet offered = new HashPrintRequestAttributeSet(attributes);
                offered.add(new Copies(pxlOpts.getCopies()));
                offered.add(dialogType);

                // The dialog needs a named media even where the normalized job has
                // exact custom dimensions. Prefer supported media; do not commit a
                // synthetic approximation unless the operator changes the selection.
                if (offered.get(Media.class) == null) {
                    PrintOptions.Size size = pxlOpts.getSize();
                    double width, height;
                    if (size != null && !size.isInherited() && size.getWidth() > 0 && size.getHeight() > 0) {
                        width = size.getWidth() * pxlOpts.getUnits().toInches();
                        height = size.getHeight() * pxlOpts.getUnits().toInches();
                    } else {
                        PageFormat pf = awt.defaultPage();
                        width = pf.getPaper().getWidth() / 72.0;
                        height = pf.getPaper().getHeight() / 72.0;
                    }
                    MediaSizeName matched = closestMedia(output.getSupportedMedia(), width, height);
                    if (matched != null) offered.add(matched);
                }
                // Do not pass an impossible area for an approximate media.
                if (offered.get(Media.class) instanceof MediaSizeName name &&
                        offered.get(MediaPrintableArea.class) instanceof MediaPrintableArea area) {
                    MediaSize media = MediaSize.getMediaSizeForName(name);
                    if (media != null && (area.getX(Size2DSyntax.INCH) + area.getWidth(Size2DSyntax.INCH) > media.getX(Size2DSyntax.INCH) + 0.01 ||
                            area.getY(Size2DSyntax.INCH) + area.getHeight(Size2DSyntax.INCH) > media.getY(Size2DSyntax.INCH) + 0.01)) {
                        offered.remove(MediaPrintableArea.class);
                    }
                }
                PrintRequestAttributeSet before = new HashPrintRequestAttributeSet(offered);
                if (!awt.printDialog(offered)) yield false;
                if (awt.getPrintService() == null) throw new PrinterException("No printer selected");
                boolean printerChanged = !originalPrinter.equals(awt.getPrintService().getName());
                if (!output.setPrintService(awt.getPrintService())) {
                    throw new PrinterException("Selected printer is no longer available");
                }
                pxlOpts.syncDialog(before, offered, printerChanged);

                // Keep accepted non-layout settings. Restore the original normalized
                // media and printable area when the displayed choices did not change.
                if (!printerChanged && Objects.equals(before.get(Media.class), offered.get(Media.class))) {
                    preserveAttribute(attributes, offered, Media.class);
                    if (Objects.equals(before.get(MediaPrintableArea.class), offered.get(MediaPrintableArea.class))) {
                        preserveAttribute(attributes, offered, MediaPrintableArea.class);
                    }
                }
                offered.remove(DialogTypeSelection.class);
                attributes.clear();
                attributes.addAll(offered);
                yield true;
            }
            case javafx.print.PrinterJob jfx -> {
                // PrintHTML has already configured the normalized layout. Do not
                // reset it to the driver's default before displaying the dialog.
                PrintHTML.getAttributes(jfx).add(dialogType);
                if (!jfx.showPrintDialog(null)) yield false;
                if (!output.setPrintService(jfx.getPrinter())) {
                    throw new PrinterException("Selected printer is no longer available");
                }
                pxlOpts.sync(jfx.getJobSettings());
                yield true;
            }
            default -> throw new PrinterException("Unsupported print dialog");
        };
        if (!result) throw new PrinterAbortException("Printing cancelled in print dialog");
        PrintActivity.Job activity = PrintActivity.current();
        if (activity != null) activity.target(output);
        PrintActivity.update(PrintActivity.Stage.PREPARING, "Preparing accepted printer settings");
        return true;
    }

    private static void preserveAttribute(PrintRequestAttributeSet original, PrintRequestAttributeSet accepted, Class<?> type) {
        accepted.remove(type);
        if (original.get(type) instanceof javax.print.attribute.PrintRequestAttribute attribute) accepted.add(attribute);
    }

    static MediaSizeName closestMedia(Media[] supported, double width, double height) {
        MediaSizeName best = null;
        double score = Double.POSITIVE_INFINITY;
        if (supported != null) for (Media media : supported) {
            if (media instanceof MediaSizeName name) {
                MediaSize size = MediaSize.getMediaSizeForName(name);
                if (size == null) continue;
                double x = size.getX(Size2DSyntax.INCH), y = size.getY(Size2DSyntax.INCH);
                double distance = Math.min(Math.hypot(x - width, y - height), Math.hypot(y - width, x - height));
                if (distance < score) { score = distance; best = name; }
            }
        }
        return best;
    }

    /** Recompute layout using the accepted options, without resolving the local profile again. */
    protected PageFormat acceptedPage(PrintOptions.Pixel options, PrinterJob job, PrintOutput output, PrintRequestAttributeSet attributes) {
        PageFormat page = job.getPageFormat(attributes);
        int orientation = options.getOrientation() == null ? page.getOrientation() : options.getOrientation().getAsOrientFormat();
        page.setOrientation(PageFormat.PORTRAIT);
        PrintRequestAttributeSet geometry = applyDefaultSettings(options, page, output.getSupportedMedia());
        page.setOrientation(orientation);
        if (geometry.get(MediaPrintableArea.class) instanceof MediaPrintableArea area) attributes.add(area);
        return page;
    }

    /**
     * FIXME:  Temporary fix for OS X 10.10 hard crash.
     * See https://github.com/qzind/qz-print/issues/75
     */
    protected BufferedImage fixColorModel(BufferedImage imgToPrint) {
        if (SystemUtilities.isMac()) {
            if (MAC_BAD_IMAGE_TYPES.contains(imgToPrint.getType())) {
                BufferedImage sanitizedImage;
                ColorModel cm = imgToPrint.getColorModel();

                if (cm instanceof IndexColorModel) {
                    log.info("Image converted to 256 colors for OSX 10.10 Workaround");
                    sanitizedImage = new BufferedImage(imgToPrint.getWidth(), imgToPrint.getHeight(), BufferedImage.TYPE_BYTE_INDEXED, (IndexColorModel)cm);
                } else {
                    log.info("Image converted to ARGB for OSX 10.10 Workaround");
                    sanitizedImage = new BufferedImage(imgToPrint.getWidth(), imgToPrint.getHeight(), BufferedImage.TYPE_INT_ARGB);
                }

                sanitizedImage.createGraphics().drawImage(imgToPrint, 0, 0, null);
                imgToPrint = sanitizedImage;
            }
        }

        return imgToPrint;
    }

    protected static Map<RenderingHints.Key,Object> buildRenderingHints(Object dithering, Object interpolation) {
        Map<RenderingHints.Key,Object> rhMap = new HashMap<>();
        rhMap.put(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
        rhMap.put(RenderingHints.KEY_DITHERING, dithering);
        rhMap.put(RenderingHints.KEY_INTERPOLATION, interpolation);
        rhMap.put(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_QUALITY);
        rhMap.put(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        rhMap.put(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        if (RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR.equals(interpolation)) {
            rhMap.put(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
            rhMap.put(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        } else {
            rhMap.put(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            rhMap.put(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        }


        return rhMap;
    }

    protected Media findMediaTray(Media[] supportedMedia, String traySelection) {
        if (supportedMedia == null) return null;
        HashMap<String,Media> mediaTrays = new HashMap<>();
        for(Media m : supportedMedia) {
            if (m instanceof MediaTray) {
                mediaTrays.put(m.toString(), m);
            }
        }

        String tray = findTray(mediaTrays.keySet(), traySelection);
        return mediaTrays.get(tray);
    }

    protected PaperSource findFXTray(Set<PaperSource> paperSources, String traySelection) {
        Map<String,PaperSource> fxTrays = paperSources.stream().collect(Collectors.toMap(PaperSource::getName, Function.identity()));

        String tray = findTray(fxTrays.keySet(), traySelection);
        return fxTrays.get(tray);
    }

    private String findTray(Set<String> trayOptions, String traySelection) {
        Pattern exactPattern = Pattern.compile("\\b" + Pattern.quote(traySelection) + "\\b", Pattern.CASE_INSENSITIVE);
        Pattern fuzzyPattern = Pattern.compile("\\b.*?[" + Pattern.quote(traySelection) + "]+.*?\\b", Pattern.CASE_INSENSITIVE);
        String bestFit = null;
        Integer fuzzyFitDelta = null;

        for(String option : trayOptions) {
            Matcher exactly = exactPattern.matcher(option.trim());
            Matcher fuzzily = fuzzyPattern.matcher(option.trim());

            if (exactly.find()) {
                bestFit = option;
                break;
            }

            while(fuzzily.find()) {
                //look for as close to exact match as possible
                int delta = Math.abs(fuzzily.group().length() - traySelection.length());
                if (fuzzyFitDelta == null || delta < fuzzyFitDelta) {
                    fuzzyFitDelta = delta;
                    bestFit = option;
                }
            }
        }

        return bestFit;
    }

}

