package ru.java.fun.util;

import org.apache.commons.io.IOUtils;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.CloseableHttpClient;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.WRITE;

/**
 * Shared HTTP file downloading for the data-source clients (plan stage 6).
 *
 * <p>Extracted from {@code ApiClient.saveImage} and {@code WikiClient.download} so both
 * sources reuse the same logic: overwrite the target, send a GET with an optional
 * {@code User-Agent}, stream the body on {@code 200} and fail with a
 * {@code "<status>: GET <uri>"} message otherwise.
 *
 * <p>There are two overloads — one per HTTP client in use: the JDK {@link HttpClient}
 * for the kinopoisk source and Apache {@link CloseableHttpClient} for the wiki source
 * (Apache transparently decompresses gzip responses, the JDK client does not).
 */
public final class HttpFiles {

    private HttpFiles() {
    }

    /**
     * Rewrites an {@code http:} scheme to {@code https:}. Protocol-relative
     * ({@code //…}) URLs and any other scheme are returned unchanged — poster mappers
     * turn protocol-relative URLs into absolute ones before they reach a {@link URI}.
     *
     * @param uri the URI to normalize, may be {@code null}
     * @return the same URI with an {@code https:} scheme, or {@code null}
     */
    public static URI https(URI uri) {
        if (uri == null) {
            return null;
        }
        String value = uri.toString();
        if (value.regionMatches(true, 0, "http:", 0, 5)) {
            return URI.create("https:" + value.substring(5));
        }
        return uri;
    }

    /**
     * Downloads {@code source} into {@code target}, replacing any existing file.
     *
     * @param userAgent {@code User-Agent} header value, or {@code null} to omit it;
     *                  Wikimedia rejects requests without a contact User-Agent
     */
    public static void saveImage(
            HttpClient httpClient,
            Path target,
            URI source,
            Duration readTimeout,
            String userAgent
    ) throws IOException {
        Files.deleteIfExists(target);
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(source)
                .GET()
                .timeout(readTimeout);
        if (userAgent != null) {
            builder.header("User-Agent", userAgent);
        }
        HttpRequest request = builder.build();
        try (OutputStream os = Files.newOutputStream(target, WRITE, CREATE_NEW)) {
            HttpResponse<InputStream> response;
            try {
                response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            }
            try (InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    throw new IOException(String.format(
                            "%s: %s %s",
                            response.statusCode(),
                            request.method(),
                            request.uri()
                    ));
                }
                IOUtils.copy(body, os);
                os.flush();
            }
        }
    }

    /**
     * Same as {@link #saveImage(HttpClient, Path, URI, Duration, String)} but over an
     * Apache {@link CloseableHttpClient}; timeouts are carried by the client's default
     * request config.
     */
    public static void saveImage(
            CloseableHttpClient httpClient,
            Path target,
            URI source,
            String userAgent
    ) throws IOException {
        Files.deleteIfExists(target);
        HttpGet get = new HttpGet(source);
        if (userAgent != null) {
            get.setHeader("User-Agent", userAgent);
        }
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