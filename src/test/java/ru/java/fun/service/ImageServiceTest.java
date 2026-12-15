package ru.java.fun.service;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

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

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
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
