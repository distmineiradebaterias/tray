# DMB print compatibility

Open **Advanced → Print Compatibility**. All print overrides are OFF by default; the application honors client settings as upstream does. Check Disable content scaling (scaleContent) to restore the old fork behavior. Changes apply to subsequent jobs and are stored immediately in the user's prefs.properties. Reset to standard QZ Tray settings disables all print overrides. Settings are global for this local user, not restricted to Bling. They do not change authentication, raw data, destinations or copy count.

- `dmb.compatibility.print.scaleContent`: Disable content scaling (default false).
- `dmb.compatibility.print.size`: Ignore paper size (default false).
- `dmb.compatibility.print.density`: Ignore print density (DPI) (default false).
- `dmb.compatibility.print.margins`: Ignore margins (default false).
- `dmb.compatibility.print.orientation`: Ignore orientation (default false).
- `dmb.compatibility.print.rotation`: Ignore rotation (default false).
- `dmb.compatibility.print.bounds`: Ignore content bounds (default false).
- `dmb.compatibility.print.rasterize`: Ignore rasterization setting (default false).
- `dmb.compatibility.print.duplex`: Ignore duplex setting (default false).
- `dmb.compatibility.print.printerTray`: Ignore printer tray (default false).

Ignored values follow upstream defaults; disabling scale specifically forces false. Linux native system tray is separately configurable under Advanced (default true; restart required). Headless users can edit prefs.properties before starting QZ Tray.
