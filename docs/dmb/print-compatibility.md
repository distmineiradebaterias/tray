# DMB Print Compatibility — categorized profiles and PDF preview

## Access and behavior

Open the tray menu **Print Compatibility...**. Select **Global defaults** or an installed printer (or a stored offline profile). Select **Use printer-specific settings** for a complete independent profile, or clear it to inherit global settings. Edits are staged when switching profiles; Save applies to future jobs, Cancel discards edits. Restore profile defaults clears the selected profile's overrides and preview.

Each override checkbox controls a complete parameter/group. A cleared group respects website options; an enabled group excludes the website option and uses the local selection. "Local default" means the original QZ/driver fallback when the site option is omitted (not necessarily a hardware-specific default).

| Tab | Groups |
|---|---|
| Scaling | Override scaling: Fit, Actual size, Custom percentage (PDF), Smart Scaling (PDF); native-page preservation, tolerance, enlargement, safety margin, alignment and offsets |
| Paper | Override paper size (local default, A4, Letter, 100 x 150 mm, custom dimensions), paper source (local tray name, blank = default), duplex |
| Layout | Override all four margins together (local default, printer default / auto, or custom); override source bounds (full page or manual PDF region) |
| Orientation | Override orientation and rotation independently |
| Rendering | Override density (DPI) and rasterization independently |
| Others | Override print dialog (Native, Common, Disabled), Preview before print (PDF), print activity and diagnostics |

Small monochrome tab icons identify the categories; the marker on each tab indicates at least one active group or local option. Local dimensions are in mm independently of the website units; local DPI is dots per inch. Fit and Actual size also apply to compatible non-PDF pixel jobs; Smart and Custom scaling and manual source regions are PDF-only. Preview does not affect HTML, image or RAW jobs. Local tray names and driver features must be supported by the selected printer. Overrides do not affect security prompts or website permissions.

### Automatic margins (upstream #1592)

The upstream API now accepts `margins: "auto"` or `margins: true` to use the driver-reported imageable area. In Layout, **Override margins → Printer default (auto)** applies the same behavior even when the site requests another margin. Existing profiles using **Local default** or **Custom** retain the previous behavior. If paper size is explicitly changed, DMB carries forward the reported edge insets rather than using the old paper's full imageable rectangle; driver margins for the newly selected media can still differ physically.

### Platform print dialog (upstream `showDialog`)

Without the override, the site may request the platform print dialog with `showDialog: true`, `"native"`, or `"common"`; the default is disabled. In **Others → Override print dialog**, select Native dialog, Common dialog, or Disabled for the selected printer profile. The override is off by default and is inherited alongside other printer settings. macOS uses the Common dialog due to upstream printer selection issue #1593. This setting applies to pixel print jobs (PDF, image, HTML), not RAW or headless printing.

The selected local profile normalizes the site options once. The platform dialog then offers the prepared settings to the operator. Accepted changes take priority without reapplying the local profile, even when switching printers. PDF layout/scaling is prepared using the accepted paper, orientation and margins; the PDF preview opens afterwards (if enabled), showing the selected page range. Cancel in either dialog aborts the job. The activity panel reports when the print dialog is awaiting confirmation.

The platform and printer driver determine which settings the dialog exposes; named media may be approximations for custom dimensions, and driver-reported printable areas may differ from physical output. An unchanged named-media choice preserves the normalized custom size. Test with the actual printer and driver.

### Migration

Existing global legacy flags and PDF profiles remain readable; jobs using an unedited/unversioned profile keep their previous print behavior. When a profile is deliberately changed and saved, the old settings are presented as the categorized groups and stored in the version-2 profile keys. A previously explicit Smart/Custom/Fit/Actual PDF mode becomes an enabled Scaling group, with all existing numeric settings retained. Old manual PDF crop settings appear under Layout. Legacy flags are not deleted, so other unedited profiles retain their prior behavior. Version-2 specific profiles are independent of global overrides. An old explicit APPLICATION PDF profile with a legacy global Scale flag is displayed as respecting site scaling; saving that profile now uses the unified group policy. Smart/Custom override site scaling for PDF and use local fit as the fallback; non-PDF scaling remains site-controlled for those two PDF-only modes.

### Recommended XP-420B-DMB configuration

Select the XP-420B-DMB profile and ensure it is printer-specific. Enable Override scaling and select Smart Scaling (experimental). Keep preserve-native on, enlargement off, 3 mm tolerance, 1.5 mm safety margin, Top left, offsets zero. Leave other groups at their existing state initially, especially paper size if CUPS already provides 100 x 150 mm. Enable Others > Preview before print (PDF) to inspect a job before approving it.

## Preview

The PDF job prepares its original BookBundle, page formats, page ranges and scaling wrappers as usual. Before any spooling or copies are submitted, an enabled local preview opens a native modal dialog. Only **Print** permits the original complete job to proceed; **Cancel**, Escape or the window close button throws PrinterAbortException, so the website receives the existing printing-cancelled response. Closing during a render waits for that render to finish before disposing the underlying PDF resources. Concurrent preview jobs are serialized.

The compact top bar contains the printer, media size, available DPI information, previous/next, editable page number, total, and zoom (Fit / 50 / 100 / 150 / 200%). Left/right and Home/End navigate; Escape cancels. The footer holds per-page scaling/fallback text, optional printable-area guides, Cancel and Print. The initial window uses at most 90% of the active monitor's usable bounds (excluding taskbar/dock) and fits the full page to both viewport dimensions. Zoom uses scrollbars rather than enlarging the window. Preview zoom never changes print geometry. The window is capped when moved to a smaller display.

Rendering takes place off the Swing event thread, on demand, with one retained preview image capped at 3 million pixels and 4096 pixels per side. The actual prepared Printable is drawn into a white image with the actual PageFormat; the stateful print/spool wrapper is not advanced by navigation. Preview is an estimate before driver/firmware adjustments; the driver's actual margins, rasterization, calibration and media can differ. Underlying PDFBox rendering can still allocate temporary raster buffers depending on document size and print DPI. No document content is persisted by the preview. A graphical desktop is required; if an enabled preview cannot open, the job fails rather than silently printing.

## Smart Scaling safeguards

Smart detects visible pixels using bounded low-resolution analysis, retains up to 3 mm of surrounding source space, then applies proportional placement using the original PDF rendering path. Native-page preservation bypasses transformations for matching paper sizes. Custom/Smart retain the previous safeguards for explicitly inherited paper size, site-supplied virtual page size, website source bounds (unless overridden), malformed geometry, blank pages and unsupported raster sizes. Manual source cropping can remove information; keep it disabled unless necessary. Diagnostic output contains geometry and decisions, not document content. Verify barcodes and QR codes on actual printed labels.

## Validation

- Existing independent SmartScaling geometry/profile checks.
- PrintProfilePreviewSelfTest: legacy migration, isolation/inheritance, preview disabled by default, mixed-size media, reverse navigation, printable-area clipping, spool state independence and bounded bitmap size.
- CompatibilityPdfTests: real PDFBox vector/raster/native/mixed-size path plus preview using the same prepared wrapper.
- PrintProfileOptionsTests: site parameters are preserved outside enabled groups; custom paper, all margins, DPI and rasterization use local values, in both inch/mm jobs.

Use the existing CI (JDK 25, existing Ivy dependencies including PDFBox 3.0.9-SNAPSHOT) and test actual labels on the intended printer after a successful build. No release or master update is part of this change. Test specifically with mixed Shopee/Mercado Livre/Melhor Envio PDFs, cancelled jobs, different page ranges, multiple copies, and low-resolution/multi-monitor desktops. A successful software render is not proof of physical barcode readability or printer-driver fidelity.

### QZ Tray Plus desktop interaction

- Preview confirmation applies to the complete PDF job. **Print** is available
  while a page is rendering or if the preview cannot render that page. Once
  confirmed, the preview stops scheduling work and waits for any in-flight
  PDF render to release the document before printing; it does not cancel the
  SwingWorker Future prematurely. Preview is never a print submission itself.
- **Others > Show print activity panel (all printers)** is an independent local
  preference (on by default), saved with the dialog. It is not a printer
  override and does not change when switching/resetting printer profiles.
- A non-activating desktop panel shows authorized jobs, resource waiting,
  processing, preparation, PDF scaling options, preview, and submission.
  PDF file/page preparation counts reflect actual work; Smart Scaling content
  analysis itself remains lazy. Other unmeasured work uses indeterminate
  progress. The panel represents software submission, not physical output,
  and hides if it would cover a modal dialog. No document contents, file paths,
  URLs, or host addresses are displayed; headless mode does not create a panel.
- The visible product title is **QZ Tray Plus**, with custom project attribution
  and clickable website/social/source links in About. The upstream protocol
  identity, certificate identities, app paths, executable and installed package
  names remain QZ Tray-compatible.

- The preview keeps an in-memory least-recently-used cache of up to six completed
  page bitmaps (24 MiB of retained pixel data). Revisiting a cached page restores
  its image and scaling decision without invoking the PDF renderer. Larger pages
  may reduce the number retained; in-flight rendering can require additional
  memory. Zoom and guides redraw the same preview bitmap. The cache is discarded
  at confirmation or cancellation, never shared between jobs, never saved to
  disk, and never used for final print rendering.
