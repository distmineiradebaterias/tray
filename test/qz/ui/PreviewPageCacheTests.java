package qz.ui;

import org.testng.Assert;
import org.testng.annotations.Test;

import java.awt.image.BufferedImage;

public class PreviewPageCacheTests {
    private static final class Image extends BufferedImage {
        int releases;
        Image(int width,int height) { super(width,height,TYPE_INT_RGB); }
        @Override public void flush() { releases++; super.flush(); }
    }

    private static PreviewPageCache.Page page(Image image, String decision) {
        return new PreviewPageCache.Page(image,decision);
    }

    @Test public void recentlyViewedPagesAreRetained() {
        PreviewPageCache cache=new PreviewPageCache(2,800);
        Image one=new Image(10,10),two=new Image(10,10),three=new Image(10,10);
        Assert.assertTrue(cache.put(0,page(one,"Smart Scaling · 82%")));
        Assert.assertTrue(cache.put(1,page(two,"Actual size (100%)")));
        Assert.assertSame(cache.get(0).image(),one);
        Assert.assertEquals(cache.get(0).decision(),"Smart Scaling · 82%");
        Assert.assertTrue(cache.put(2,page(three,"Ready")));
        Assert.assertNull(cache.get(1),"Least recently viewed page should be evicted");
        Assert.assertEquals(two.releases,1);
        Assert.assertSame(cache.get(0).image(),one);
        Assert.assertSame(cache.get(2).image(),three);
        Assert.assertEquals(cache.size(),2);
        Assert.assertEquals(cache.bytes(),800L);
        cache.clear();
        Assert.assertEquals(cache.size(),0);
        Assert.assertEquals(cache.bytes(),0L);
        Assert.assertEquals(one.releases,1);
        Assert.assertEquals(three.releases,1);
        cache.clear(); // idempotent cleanup
        Assert.assertEquals(one.releases,1);
    }

    @Test public void byteBudgetEvictsLargeBitmapsAndOversizeIsNotOwned() {
        PreviewPageCache cache=new PreviewPageCache(6,1000);
        Image small=new Image(10,10),large=new Image(15,15),oversize=new Image(20,20);
        Assert.assertTrue(cache.put(0,page(small,"Ready")));
        Assert.assertTrue(cache.put(1,page(large,"Ready")));
        Assert.assertNull(cache.get(0));
        Assert.assertEquals(small.releases,1);
        Assert.assertEquals(cache.bytes(),900L);
        Assert.assertFalse(cache.put(2,page(oversize,"Ready")));
        Assert.assertEquals(oversize.releases,0,"Caller still owns an oversized bitmap");
        Assert.assertSame(cache.get(1).image(),large);
        cache.clear();
        Assert.assertEquals(large.releases,1);
        oversize.flush();
    }

    @Test public void cacheIsIsolatedByPreviewAndReplacementsAreReleased() {
        PreviewPageCache first=new PreviewPageCache();
        PreviewPageCache second=new PreviewPageCache();
        Image one=new Image(4,4),replacement=new Image(5,5);
        first.put(0,page(one,"Old"));
        Assert.assertNull(second.get(0));
        first.put(0,page(replacement,"New"));
        Assert.assertEquals(one.releases,1);
        Assert.assertEquals(first.get(0).decision(),"New");
        Assert.assertEquals(first.bytes(),100L);
        first.clear();
        Assert.assertEquals(replacement.releases,1);
    }
}
