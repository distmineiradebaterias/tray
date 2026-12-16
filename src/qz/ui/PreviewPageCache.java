package qz.ui;

import java.awt.image.BufferedImage;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Per-preview least-recently-used bitmap cache. All access is on the Swing EDT.
 * Only completed preview images are retained; the print renderer does not use this cache.
 */
final class PreviewPageCache {
    static final int MAX_PAGES = 6;
    static final long MAX_BYTES = 24L * 1024 * 1024;
    record Page(BufferedImage image, String decision) {
        // Preview bitmaps are TYPE_INT_RGB, backed by four bytes per pixel.
        long bytes() { return 4L * image.getWidth() * image.getHeight(); }
    }

    private final int maxPages;
    private final long maxBytes;
    private final LinkedHashMap<Integer,Page> entries = new LinkedHashMap<>(8, .75f, true);
    private long bytes;

    PreviewPageCache() { this(MAX_PAGES, MAX_BYTES); }

    PreviewPageCache(int maxPages, long maxBytes) {
        if (maxPages < 1 || maxBytes < 1) throw new IllegalArgumentException("Invalid cache limits");
        this.maxPages = maxPages;
        this.maxBytes = maxBytes;
    }

    Page get(int index) { return entries.get(index); }
    int size() { return entries.size(); }
    long bytes() { return bytes; }

    /** Ownership of the image transfers only when true. Otherwise the caller must release it. */
    boolean put(int index, Page page) {
        if (page.bytes() > maxBytes) return false;
        Page replaced = entries.remove(index);
        if (replaced != null) {
            bytes -= replaced.bytes();
            if (replaced.image() != page.image()) replaced.image().flush();
        }
        // Evict before inserting. The visible image is always released by the dialog first.
        Iterator<Map.Entry<Integer,Page>> oldest = entries.entrySet().iterator();
        while (entries.size() >= maxPages || bytes > maxBytes - page.bytes()) {
            Page evicted = oldest.next().getValue();
            bytes -= evicted.bytes();
            oldest.remove();
            evicted.image().flush();
        }
        entries.put(index, page);
        bytes += page.bytes();
        return true;
    }

    void clear() {
        for (Page page : entries.values()) page.image().flush();
        entries.clear();
        bytes = 0;
    }
}
