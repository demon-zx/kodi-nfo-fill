package ru.java.fun.util;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

public class ImageUtilTest {

    @Test
    void isLandscapeComparesWidthWithHeight() {
        Assertions.assertTrue(ImageUtil.isLandscape(image(400, 200)));
        Assertions.assertFalse(ImageUtil.isLandscape(image(200, 400)));
        Assertions.assertFalse(ImageUtil.isLandscape(image(300, 300)));
    }

    @Test
    void padToPortraitCentersLandscapeOnTwoToThreeCanvas() {
        BufferedImage source = image(400, 200);
        source.setRGB(200, 100, 0xFF336699);
        BufferedImage padded = ImageUtil.padToPortrait(source);
        Assertions.assertEquals(400, padded.getWidth());
        Assertions.assertEquals(600, padded.getHeight());
        // источник занимает y ∈ [200, 400): пиксель (200, 100) источника → (200, 300) холста
        Assertions.assertEquals(0xFF336699, padded.getRGB(200, 300));
        Assertions.assertEquals(0xFFFFFFFF, padded.getRGB(0, 200));
        Assertions.assertEquals(0xFFFFFFFF, padded.getRGB(399, 399));
    }

    @Test
    void padToPortraitFillsMissingAreaWithTransparentColor() {
        BufferedImage padded = ImageUtil.padToPortrait(image(400, 200));
        Assertions.assertEquals(0, padded.getRGB(0, 0) >>> 24);
        Assertions.assertEquals(0, padded.getRGB(399, 0) >>> 24);
        Assertions.assertEquals(0, padded.getRGB(0, 599) >>> 24);
        Assertions.assertEquals(0, padded.getRGB(399, 599) >>> 24);
        // полосы над и под источником
        Assertions.assertEquals(0, padded.getRGB(200, 199) >>> 24);
        Assertions.assertEquals(0, padded.getRGB(200, 400) >>> 24);
    }

    @Test
    void padToPortraitKeepsNonLandscapeImagesUnchanged() {
        BufferedImage portrait = image(200, 400);
        Assertions.assertSame(portrait, ImageUtil.padToPortrait(portrait));
        BufferedImage square = image(300, 300);
        Assertions.assertSame(square, ImageUtil.padToPortrait(square));
    }

    private static BufferedImage image(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);
        } finally {
            g.dispose();
        }
        return image;
    }
}
