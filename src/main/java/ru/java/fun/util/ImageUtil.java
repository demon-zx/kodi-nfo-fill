package ru.java.fun.util;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/**
 * Image helpers built on {@link BufferedImage} / {@link javax.imageio.ImageIO}.
 */
public final class ImageUtil {

    private ImageUtil() {
    }

    /**
     * Whether the image is landscape: wider than it is tall.
     *
     * @param image image to check, must not be null
     * @return true if width is greater than height
     */
    public static boolean isLandscape(BufferedImage image) {
        return image.getWidth() > image.getHeight();
    }

    /**
     * Fits a landscape image into a portrait 2:3 canvas: the image keeps its original
     * size (never upscaled), is centered horizontally and vertically, and the missing
     * area is filled with a fully transparent color (transparent black). Portrait and
     * square images are returned unchanged.
     *
     * <p>The result is always {@link BufferedImage#TYPE_INT_ARGB}, so it can be written
     * as PNG with the transparency preserved.
     *
     * @param image landscape image to fit, must not be null
     * @return a new padded image, or the input itself if it is not landscape
     */
    public static BufferedImage padToPortrait(BufferedImage image) {
        if (!isLandscape(image)) {
            return image;
        }
        int width = image.getWidth();
        int height = (width * 3 + 1) / 2;
        BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = canvas.createGraphics();
        try {
            // недостающее пространство заливаем полностью прозрачным цветом;
            // clearRect не подходит — он заполняет непрозрачным чёрным, поэтому
            // берём Src-композит, который заменяет цвет пикселя целиком
            g.setComposite(AlphaComposite.Src);
            g.setColor(new Color(0, 0, 0, 0));
            g.fillRect(0, 0, width, height);
            g.setComposite(AlphaComposite.SrcOver);
            g.drawImage(image, 0, (height - image.getHeight()) / 2, null);
        } finally {
            g.dispose();
        }
        return canvas;
    }
}
