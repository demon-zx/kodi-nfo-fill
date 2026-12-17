package ru.java.fun.service;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import ru.java.fun.util.FileUtil;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class ImageServiceTest {

    @Test
    void saveImageWritesBytesAndSendsUserAgent() throws Exception {
        try (Server server = new Server();
             CloseableHttpClient httpClient = HttpClients.createDefault()) {
            server.handler = (req, resp) -> send(resp, 200, "image-bytes");
            ImageService service = new ImageService(httpClient, "kodi-nfo-fill/1.0 (test)");
            Path target = Files.createTempFile("image-download", ".png");
            try {
                service.saveImage(target, URI.create(server.uri() + "/image.png"));
                Assertions.assertEquals("image-bytes", Files.readString(target, StandardCharsets.UTF_8));
                Assertions.assertEquals("kodi-nfo-fill/1.0 (test)", server.userAgents.get(0));
            } finally {
                Files.deleteIfExists(target);
            }
        }
    }

    @Test
    void saveImageFailsOnNon200() throws Exception {
        try (Server server = new Server();
             CloseableHttpClient httpClient = HttpClients.createDefault()) {
            server.handler = (req, resp) -> send(resp, 404, "not found");
            ImageService service = new ImageService(httpClient, "kodi-nfo-fill/1.0 (test)");
            Path target = Files.createTempFile("image-download", ".png");
            try {
                var exception = Assertions.assertThrows(
                        IOException.class,
                        () -> service.saveImage(target, URI.create(server.uri() + "/image.png"))
                );
                Assertions.assertTrue(exception.getMessage().startsWith("404: GET "));
            } finally {
                Files.deleteIfExists(target);
            }
        }
    }

    @Test
    void saveImagePadsLandscapeImageToTransparentPng() throws Exception {
        try (Server server = new Server();
             CloseableHttpClient httpClient = HttpClients.createDefault()) {
            byte[] png = png(400, 200, 0xFF336699);
            server.handler = (req, resp) -> send(resp, 200, png);
            ImageService service = new ImageService(httpClient, "kodi-nfo-fill/1.0 (test)", true);
            Path target = Files.createTempFile("poster", ".jpg");
            Path pngTarget = FileUtil.replaceExtension(target, ".png");
            try {
                service.saveImage(target, URI.create(server.uri() + "/poster.png"));
                Assertions.assertTrue(Files.notExists(target));
                Assertions.assertTrue(Files.exists(pngTarget));
                BufferedImage padded = ImageIO.read(Files.newInputStream(pngTarget));
                Assertions.assertEquals(400, padded.getWidth());
                Assertions.assertEquals(600, padded.getHeight());
                Assertions.assertEquals(0, padded.getRGB(0, 0) >>> 24);
                Assertions.assertEquals(0, padded.getRGB(399, 599) >>> 24);
                Assertions.assertEquals(0xFF336699, padded.getRGB(200, 300));
            } finally {
                Files.deleteIfExists(target);
                Files.deleteIfExists(pngTarget);
            }
        }
    }

    @Test
    void saveImageKeepsPortraitImageAsIs() throws Exception {
        try (Server server = new Server();
             CloseableHttpClient httpClient = HttpClients.createDefault()) {
            byte[] png = png(200, 400, 0xFF336699);
            server.handler = (req, resp) -> send(resp, 200, png);
            ImageService service = new ImageService(httpClient, "kodi-nfo-fill/1.0 (test)", true);
            Path target = Files.createTempFile("poster", ".jpg");
            Path pngTarget = FileUtil.replaceExtension(target, ".png");
            try {
                service.saveImage(target, URI.create(server.uri() + "/poster.png"));
                Assertions.assertArrayEquals(png, Files.readAllBytes(target));
                Assertions.assertTrue(Files.notExists(pngTarget));
            } finally {
                Files.deleteIfExists(target);
                Files.deleteIfExists(pngTarget);
            }
        }
    }

    @Test
    void saveImageDoesNotPadWhenDisabled() throws Exception {
        try (Server server = new Server();
             CloseableHttpClient httpClient = HttpClients.createDefault()) {
            byte[] png = png(400, 200, 0xFF336699);
            server.handler = (req, resp) -> send(resp, 200, png);
            ImageService service = new ImageService(httpClient, "kodi-nfo-fill/1.0 (test)");
            Path target = Files.createTempFile("poster", ".jpg");
            Path pngTarget = FileUtil.replaceExtension(target, ".png");
            try {
                service.saveImage(target, URI.create(server.uri() + "/poster.png"));
                Assertions.assertArrayEquals(png, Files.readAllBytes(target));
                Assertions.assertTrue(Files.notExists(pngTarget));
            } finally {
                Files.deleteIfExists(target);
                Files.deleteIfExists(pngTarget);
            }
        }
    }

    private static byte[] png(int width, int height, int rgb) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setColor(new Color(rgb));
            g.fillRect(0, 0, width, height);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        send(exchange, status, body.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange exchange, int status, byte[] body) throws IOException {
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(body);
        }
    }

    private static final class Server implements AutoCloseable {
        interface Handler {
            void handle(HttpExchange req, HttpExchange resp) throws IOException;
        }

        private final HttpServer server;
        final List<String> userAgents = new CopyOnWriteArrayList<>();
        volatile Handler handler;

        Server() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                userAgents.add(exchange.getRequestHeaders().getFirst("User-Agent"));
                handler.handle(exchange, exchange);
            });
            server.start();
        }

        String uri() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
