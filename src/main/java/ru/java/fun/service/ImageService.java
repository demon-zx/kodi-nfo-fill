package ru.java.fun.service;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.CloseableHttpClient;
import ru.java.fun.util.FileUtil;
import ru.java.fun.util.ImageUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.WRITE;

/**
 * Downloads images (posters and previews) over an Apache {@link CloseableHttpClient}.
 *
 * <p>Extracted from the former image-download logic of the data-source clients so image
 * downloading does not depend on {@link DataService}: overwrite the target, send a GET
 * with a {@code User-Agent}, write the body on {@code 200} and fail with a
 * {@code "<status>: GET <uri>"} message otherwise. Timeouts are carried by the client's
 * default request config.
 *
 * <p>When {@code padLandscape} is enabled (the wiki source), a landscape image is fitted
 * into a portrait 2:3 canvas — centered, with the missing area filled with a fully
 * transparent color — and written as PNG, because JPEG cannot store transparency; such a
 * file gets a {@code .png} extension instead of the requested one, and the old
 * {@code .jpg} target is removed. Images that cannot be decoded are written as-is.
 */
public class ImageService {

    private final CloseableHttpClient httpClient;
    private final String userAgent;
    private final boolean padLandscape;

    public ImageService(CloseableHttpClient httpClient, String userAgent) {
        this(httpClient, userAgent, false);
    }

    public ImageService(CloseableHttpClient httpClient, String userAgent, boolean padLandscape) {
        this.httpClient = httpClient;
        this.userAgent = StringUtils.defaultIfBlank(userAgent, "kodi-nfo-fill/1.0");
        this.padLandscape = padLandscape;
    }

    /**
     * Downloads {@code source} into {@code target}, replacing any existing file.
     *
     * <p>If {@code padLandscape} is enabled and the downloaded image is landscape, the
     * padded portrait PNG is written to {@code target} with a {@code .png} extension
     * (see the class javadoc); otherwise the bytes are written to {@code target} as-is.
     *
     * @param target file to write the image to
     * @param source image URL to download
     */
    public void saveImage(Path target, URI source) throws IOException {
        byte[] body = download(source);
        if (padLandscape) {
            BufferedImage image = readImage(body);
            if (image != null && ImageUtil.isLandscape(image)) {
                savePaddedPortrait(image, target);
                return;
            }
        }
        Files.deleteIfExists(target);
        try (OutputStream os = Files.newOutputStream(target, WRITE, CREATE_NEW)) {
            os.write(body);
            os.flush();
        }
    }

    private byte[] download(URI source) throws IOException {
        HttpGet get = new HttpGet(source);
        get.setHeader("User-Agent", userAgent);
        try (CloseableHttpResponse response = httpClient.execute(get)) {
            int status = response.getStatusLine().getStatusCode();
            if (status != 200) {
                throw new IOException(String.format(
                        "%s: %s %s",
                        status,
                        get.getMethod(),
                        source
                ));
            }
            try (InputStream body = response.getEntity().getContent()) {
                return IOUtils.toByteArray(body);
            }
        }
    }

    private static BufferedImage readImage(byte[] body) {
        try {
            return ImageIO.read(new ByteArrayInputStream(body));
        } catch (IOException e) {
            // не изображение или повреждённые данные — вернём null, байты уйдут как есть
            return null;
        }
    }

    private static void savePaddedPortrait(BufferedImage image, Path target) throws IOException {
        Path png = FileUtil.replaceExtension(target, ".png");
        Files.deleteIfExists(target);
        Files.deleteIfExists(png);
        if (!ImageIO.write(ImageUtil.padToPortrait(image), "png", png.toFile())) {
            throw new IOException("PNG image writer not available");
        }
    }
}
