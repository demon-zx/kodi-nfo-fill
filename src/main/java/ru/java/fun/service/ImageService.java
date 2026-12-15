package ru.java.fun.service;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.CloseableHttpClient;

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
 * with a {@code User-Agent}, stream the body on {@code 200} and fail with a
 * {@code "<status>: GET <uri>"} message otherwise. Timeouts are carried by the client's
 * default request config.
 */
public class ImageService {

    private final CloseableHttpClient httpClient;
    private final String userAgent;

    public ImageService(CloseableHttpClient httpClient, String userAgent) {
        this.httpClient = httpClient;
        this.userAgent = StringUtils.defaultIfBlank(userAgent, "kodi-nfo-fill/1.0");
    }

    /**
     * Downloads {@code source} into {@code target}, replacing any existing file.
     *
     * @param target file to write the image to
     * @param source image URL to download
     */
    public void saveImage(Path target, URI source) throws IOException {
        Files.deleteIfExists(target);
        HttpGet get = new HttpGet(source);
        get.setHeader("User-Agent", userAgent);
        try (OutputStream os = Files.newOutputStream(target, WRITE, CREATE_NEW);
             CloseableHttpResponse response = httpClient.execute(get)) {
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
                IOUtils.copy(body, os);
                os.flush();
            }
        }
    }
}
