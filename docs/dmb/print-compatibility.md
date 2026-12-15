# DMB Print Compatibility — experimental source build

## Scope

This change replaces the old Advanced > Print Compatibility checkbox submenu with a top-level `Print Compatibility...` Swing dialog. It preserves the existing global legacy overrides, including the Linux native tray preference in its existing menu. PDF profiles are local settings and cannot be set through the web API. A job snapshots its settings at creation.

- Global defaults and profiles named by the exact Java print-service name. New profiles are opt-in; deselect the printer-specific checkbox to inherit the global profile.
- Five PDF scaling modes: Respect application settings, Force fit to paper, Actual size, Custom percentage and experimental Smart Scaling. Save applies to subsequent jobs, Cancel discards staged edits.
- Without an explicit PDF profile, existing `dmb.compatibility.print.scaleContent` continues to operate exactly as before. An explicit PDF profile supersedes that legacy flag for PDF only; the legacy flag still applies to non-PDF jobs. Other legacy flags remain global and unchanged until edited. Reset restores the selected PDF profile, not the legacy checkboxes.
- Custom and Smart use per-page geometry, proportional scaling, safety margin, alignment, offsets, optional manual source region and diagnostics. The preserve-native option bypasses these transformations for pages matching the target paper size. Default tolerance is 3 mm to treat 4 x 6 inches (101.6 x 152.4 mm) and 100 x 150 mm as equivalent. Change it if the desired matching rule differs.
- Smart detects visible pixels using a bounded low-resolution render, includes isolated marks, retains up to 3 mm of surrounding source space, and fits the padded region into the target imageable area. Enlargement is disabled by default. No marketplace-specific content detection, OCR, label text or network services. The final rendering uses the original PDF and existing PDFBox renderer, with rasterization if requested by the application. It does not save a modified PDF. Detection images are temporary and the cached geometry contains no label data.
- Upstream BookBundle, spooling, copies and page range processing are retained. New PDF logic does not apply to RAW, ZPL, ESC/POS, HTML or image jobs. Manual cropping can remove information; leave it off for mixed batches. Negative offsets and fixed scaling may clip content.

## Suggested first physical test

1. Retain a known-good installed build and current preferences. Do not deploy this source build before CI passes.
2. Restore any experimental CUPS `scaling`, `print-scaling`, and `fit-to-page` settings to their previous values. Confirm physical paper size (100 x 150 mm) and driver settings.
3. In `Print Compatibility...`, select `XP-420B-DMB`, enable `Use printer-specific PDF settings`, choose `Smart Scaling (experimental)`. Keep preserve-native enabled, allow enlargement disabled, 3 mm tolerance, 1.5 mm safety margin, Top left, offsets 0, crop off. Enable diagnostics.
4. Leave legacy overrides in their previous state initially; in particular an explicit PDF profile takes precedence over legacy Ignore Scaling. Test a known-good native Mercado Livre label and DANFE before the problematic pages. Print one Shopee and one Melhor Envio label, then a mixed batch; check page count and order, content and scan all barcodes and QR codes. Repeat with the same PDF if available and compare actual printed sizes.
5. Review `Advanced > Diagnostic > View logs (live feed)` for `DMB PDF page`. If Smart does not apply, the reason should appear (for example, application-defined bounds, inherited paper size, explicit virtual page size, unsupported geometry, blank page, or raster limit). Logs from the new logic contain dimensions and decisions, not label contents.
6. To test manual percentage, choose Custom percentage (e.g., 95%). This is a fixed percentage of the PDF's original content, not a percentage of the automatic fit; it is NOT the solution for mixed Shopee/Melhor Envio batches. To disable the new logic, choose Respect application settings (for the explicit PDF profile) or remove the printer profile to inherit the global settings. To restore the historical behavior exactly, remove new profile keys and retain the legacy preferences, or reinstall the known-good build.

## Build and tests

The supplied source snapshot requires JDK 25 and the existing Ivy dependencies, including PDFBox 3.0.9-SNAPSHOT. Use the repository's existing Actions workflow or `ant unit-tests` / `ant testng` and the appropriate installer target. No dependencies or build workflows have been changed by this feature commit.

Independent test (JDK 21 or newer; does not require PDFBox):

```sh
mkdir -p /tmp/qz-dmb-check
javac -d /tmp/qz-dmb-check src/qz/common/PdfCompatibility.java src/qz/printer/action/pdf/SmartScaling.java test/qz/printer/action/pdf/SmartScalingSelfTest.java
java -Djava.awt.headless=true -cp /tmp/qz-dmb-check qz.printer.action.pdf.SmartScalingSelfTest
```

`CompatibilityPdfTests` adds TestNG regression cases using PDFBox and synthetic documents (native page delegation and two A4 pages with very different content sizes in vector/raster paths). Run these in CI; they are not a substitute for testing the actual Bling PDF and physical printer.

## Limits and status

The source-level implementation and independent geometry/profile tests are complete. The full QZ build and PDFBox integration tests have NOT run in the editing environment (JDK 21 only, PDFBox SNAPSHOT absent, external dependency downloads blocked). Swing editor compiled against minimal API stubs, not the full QZ dependencies; actual visual behavior and platform tray behavior are not verified. The original Bling PDFs were not supplied; synthetic geometry is illustrative, not measured. Smart Scaling is opt-in and experimental. PDFBox documents known Graphics2D clipping limitations; manual source cropping and vector/raster rendering must be verified against the real build. Keep manual crop off for production batches. PDFBox rendering of large or complex PDFs may be expensive despite bounded analysis resolution; validate representative large batches. Content detection cannot guarantee retention of every faint mark or barcode quiet zone. The code falls back to application behavior for unsupported inputs, explicit application sizing/crop, missing reliable detected bounds, or raster size limits. The Print Lab preview, per-printer rendering/DPI overrides beyond the existing global legacy settings, and import/export are future work.

## Integration

The feature sources are based on the supplied tray-master snapshot. This commit integrates them into the experimental branch, preserving its existing CI fixes. Do not merge into master or publish a production release before CI and physical print validation.
