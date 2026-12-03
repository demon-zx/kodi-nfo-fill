package ru.java.fun.wiki.dev;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import ru.java.fun.ExecutionException;
import ru.java.fun.service.Logger;
import ru.java.fun.service.PrintStreamLogger;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPOutputStream;

public class WikiClientTest {

    private static final Logger LOG = new PrintStreamLogger(
            new PrintWriter(new ByteArrayOutputStream()),
            Logger.Level.INFO
    );

    private static final String SEARCH_JSON =
            "{" +
            "  \"batchcomplete\": \"\"," +
            "  \"query\": {" +
            "    \"searchinfo\": {\"totalhits\": 3}," +
            "    \"search\": [" +
            "      {\"ns\": 0, \"title\": \"Гриффины\", \"pageid\": 40286, \"size\": 180000, \"wordcount\": 5000, " +
            "       \"snippet\": \"<span class=\\\"searchmatch\\\">Гриффины</span> — мультсериал\", " +
            "       \"timestamp\": \"2024-01-01T00:00:00Z\"}," +
            "      {\"ns\": 0, \"title\": \"Список эпизодов мультсериала «Гриффины»\", \"pageid\": 111, \"wordcount\": 2, " +
            "       \"snippet\": \"\", \"timestamp\": \"2024-01-01T00:00:00Z\"}" +
            "    ]" +
            "  }" +
            "}";

    private static final String PAGE_JSON =
            "{" +
            "  \"batchcomplete\": \"\"," +
            "  \"query\": {" +
            "    \"normalized\": []," +
            "    \"redirects\": []," +
            "    \"pages\": [" +
            "      {\"pageid\": 40286, \"ns\": 0, \"title\": \"Гриффины\", " +
            "       \"thumbnail\": {\"source\": \"https://upload.wikimedia.org/wikipedia/en/thumb/x/600-Family_Guy.png\", " +
            "                     \"width\": 600, \"height\": 338}, " +
            "       \"revisions\": [{\"revid\": 123, \"timestamp\": \"2024-01-01T00:00:00Z\", " +
            "                        \"slots\": {\"main\": {\"content\": \"'''Гриффины''' — мультсериал\", " +
            "                                        \"contentmodel\": \"wikitext\"}}}]}" +
            "    ]" +
            "  }" +
            "}";

    private static final String MISSING_JSON =
            "{\"query\": {\"pages\": [{\"ns\": 0, \"title\": \"Нет такой страницы\", \"missing\": \"\", \"pageid\": -123}]}}";

    @Test
    void searchReturnsTotalAndResults() throws Exception {
        try (Server server = new Server()) {
            server.handler = (req, resp) -> {
                String query = req.getRequestURI().getRawQuery();
                Assertions.assertTrue(query.startsWith("action=query&format=json&formatversion=2&"), query);
                Assertions.assertTrue(query.contains("list=search"), query);
                Assertions.assertTrue(
                        query.contains("srsearch=" + URLEncoder.encode("Гриффины", StandardCharsets.UTF_8)),
                        query
                );
                Assertions.assertTrue(query.contains("srnamespace=0"), query);
                Assertions.assertTrue(query.contains("srlimit=10"), query);
                Assertions.assertTrue(query.contains("sroffset=10"), query);
                send(resp, 200, SEARCH_JSON);
            };
            WikiClient client = client(server);
            var result = client.search("Гриффины", 2, 10);
            Assertions.assertEquals(3, result.getTotal());
            Assertions.assertEquals(2, result.getResults().size());
            Assertions.assertEquals(40286, result.getResults().get(0).getPageid());
            Assertions.assertEquals("Гриффины", result.getResults().get(0).getTitle());
            Assertions.assertTrue(result.getResults().get(0).getSnippet().contains("мультсериал"));
            Assertions.assertEquals("kodi-nfo-fill/1.0 (test)", server.userAgents.get(0));
        }
    }

    @Test
    void pageReturnsContentAndThumbnail() throws Exception {
        try (Server server = new Server()) {
            server.handler = (req, resp) -> send(resp, 200, PAGE_JSON);
            WikiClient client = client(server);
            var page = client.page("Гриффины");
            Assertions.assertEquals(40286, page.getPageid());
            Assertions.assertEquals("Гриффины", page.getTitle());
            Assertions.assertEquals("'''Гриффины''' — мультсериал", page.getContent());
            Assertions.assertEquals(
                    "https://upload.wikimedia.org/wikipedia/en/thumb/x/600-Family_Guy.png",
                    page.getThumbnail()
            );
            Assertions.assertFalse(page.isMissing());
        }
    }

    @Test
    void pageIsCached() throws Exception {
        try (Server server = new Server()) {
            server.handler = (req, resp) -> send(resp, 200, PAGE_JSON);
            WikiClient client = client(server);
            client.page("Гриффины");
            client.page("Гриффины");
            Assertions.assertEquals(1, server.uris.size());
        }
    }

    @Test
    void missingPageThrowsExecutionException() throws Exception {
        try (Server server = new Server()) {
            server.handler = (req, resp) -> send(resp, 200, MISSING_JSON);
            WikiClient client = client(server);
            var exception = Assertions.assertThrows(
                    ExecutionException.class,
                    () -> client.page("Нет такой страницы")
            );
            Assertions.assertEquals("Wiki page not found: Нет такой страницы", exception.getMessage());
        }
    }

    @Test
    void pagesBatchesByTwentyAndKeepsOrder() throws Exception {
        try (Server server = new Server()) {
            server.handler = (req, resp) -> send(resp, 200, pagesJson(titles(req)));
            WikiClient client = client(server);
            List<String> titles = new java.util.ArrayList<>();
            for (int i = 1; i <= 25; i++) {
                titles.add("Страница " + i);
            }
            var pages = client.pages(titles);
            Assertions.assertEquals(25, pages.size());
            for (int i = 0; i < 25; i++) {
                Assertions.assertEquals("Страница " + (i + 1), pages.get(i).getTitle());
                Assertions.assertEquals("content of " + (i + 1), pages.get(i).getContent());
            }
            Assertions.assertEquals(2, server.uris.size());
            Assertions.assertEquals(20, titles(URI.create(server.uris.get(0))).size());
            Assertions.assertEquals(5, titles(URI.create(server.uris.get(1))).size());
        }
    }

    @Test
    void retriesOn429WithRetryAfter() throws Exception {
        try (Server server = new Server()) {
            AtomicInteger counter = new AtomicInteger();
            server.handler = (req, resp) -> {
                if (counter.incrementAndGet() == 1) {
                    send(resp, 429, "", "Retry-After", "0");
                } else {
                    send(resp, 200, PAGE_JSON);
                }
            };
            WikiClient client = client(server);
            var page = client.page("Гриффины");
            Assertions.assertEquals("Гриффины", page.getTitle());
            Assertions.assertEquals(2, server.uris.size());
        }
    }

    @Test
    void failsAfterRetriesExhausted() throws Exception {
        try (Server server = new Server()) {
            server.handler = (req, resp) -> send(resp, 503, "", "Retry-After", "0");
            WikiClient client = client(server);
            var exception = Assertions.assertThrows(
                    IOException.class,
                    () -> client.page("Гриффины")
            );
            Assertions.assertTrue(
                    exception.getMessage()
                            .startsWith("503: GET " + server.uri() + "/api.php?action=query&format=json&formatversion=2&piprop=thumbnail&pithumbsize=600&prop=revisions%7Cpageimages&"),
                    exception.getMessage()
            );
            Assertions.assertEquals(3, server.uris.size());
        }
    }

    @Test
    void downloadWritesBytesAndSendsUserAgent() throws Exception {
        try (Server server = new Server()) {
            server.handler = (req, resp) -> send(resp, 200, "image-bytes");
            WikiClient client = client(server);
            Path target = Files.createTempFile("wiki-download", ".png");
            try {
                client.download(target, URI.create(server.uri() + "/image.png"));
                Assertions.assertEquals("image-bytes", Files.readString(target, StandardCharsets.UTF_8));
                Assertions.assertEquals("kodi-nfo-fill/1.0 (test)", server.userAgents.get(0));
            } finally {
                Files.deleteIfExists(target);
            }
        }
    }

    @Test
    void downloadFailsOnNon200() throws Exception {
        try (Server server = new Server()) {
            server.handler = (req, resp) -> send(resp, 404, "not found");
            WikiClient client = client(server);
            Path target = Files.createTempFile("wiki-download", ".png");
            try {
                var exception = Assertions.assertThrows(
                        IOException.class,
                        () -> client.download(target, URI.create(server.uri() + "/image.png"))
                );
                Assertions.assertTrue(exception.getMessage().startsWith("404: GET "));
            } finally {
                Files.deleteIfExists(target);
            }
        }
    }

    @Test
    void decompressesGzipResponse() throws Exception {
        try (Server server = new Server()) {
            final String[] acceptEncoding = new String[1];
            server.handler = (req, resp) -> {
                acceptEncoding[0] = req.getRequestHeaders().getFirst("Accept-Encoding");
                sendGzip(resp, 200, PAGE_JSON);
            };
            WikiClient client = client(server);
            var page = client.page("Гриффины");
            Assertions.assertEquals("Гриффины", page.getTitle());
            Assertions.assertEquals("'''Гриффины''' — мультсериал", page.getContent());
            Assertions.assertNotNull(acceptEncoding[0]);
            Assertions.assertTrue(acceptEncoding[0].contains("gzip"), acceptEncoding[0]);
        }
    }

    @Test
    void buildQueryEncodesStringValuesOnly() {
        String query = WikiClient.buildQuery(java.util.Map.of(
                "action", "query",
                "titles", "Гриффины|Сезон 1",
                "pithumbsize", 600,
                "formatversion", 2
        ));
        Assertions.assertEquals(
                "action=query&formatversion=2&pithumbsize=600&titles=" + URLEncoder.encode("Гриффины|Сезон 1", StandardCharsets.UTF_8),
                query
        );
    }

    private static WikiClient client(Server server) {
        return new WikiClient(
                server.uri(),
                "kodi-nfo-fill/1.0 (test)",
                LOG,
                Duration.ofSeconds(5),
                Duration.ofSeconds(5)
        );
    }

    private static List<String> titles(HttpExchange req) {
        return titles(req.getRequestURI());
    }

    private static List<String> titles(URI uri) {
        String query = uri.getRawQuery();
        for (String param : query.split("&")) {
            if (param.startsWith("titles=")) {
                String decoded = URLDecoder.decode(param.substring("titles=".length()), StandardCharsets.UTF_8);
                return List.of(decoded.split("\\|"));
            }
        }
        Assertions.fail("no titles in query: " + query);
        return List.of();
    }

    private static String pagesJson(List<String> titles) {
        StringBuilder pages = new StringBuilder();
        for (int i = 0; i < titles.size(); i++) {
            if (i > 0) {
                pages.append(',');
            }
            String number = titles.get(i).substring(titles.get(i).lastIndexOf(' ') + 1);
            pages.append("{\"pageid\": ").append(number).append(",")
                    .append("\"title\": ")
                    .append(escapeJson(titles.get(i))).append(",")
                    .append("\"revisions\": [{\"slots\": {\"main\": {\"content\": \"content of ").append(number).append("\"}}}]}");
        }
        return "{\"query\": {\"pages\": [" + pages + "]}}";
    }

    private static String escapeJson(String value) {
        return '"' + value.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    private static void send(HttpExchange exchange, int status, String body, String... headers) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i + 1 < headers.length; i += 2) {
            exchange.getResponseHeaders().set(headers[i], headers[i + 1]);
        }
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void sendGzip(HttpExchange exchange, int status, String body) throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(raw)) {
            gzip.write(body.getBytes(StandardCharsets.UTF_8));
        }
        byte[] bytes = raw.toByteArray();
        exchange.getResponseHeaders().set("Content-Encoding", "gzip");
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
        final List<String> uris = new CopyOnWriteArrayList<>();
        final List<String> userAgents = new CopyOnWriteArrayList<>();
        volatile Handler handler;

        Server() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                uris.add(exchange.getRequestURI().toString());
                userAgents.add(exchange.getRequestHeaders().getFirst("User-Agent"));
                handler.handle(exchange, exchange);
            });
            server.start();
        }

        String uri() {
            return "http://127.0.0.1:" + server.getAddress().getPort() + "/w";
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
