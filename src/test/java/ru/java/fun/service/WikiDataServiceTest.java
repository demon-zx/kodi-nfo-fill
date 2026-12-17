package ru.java.fun.service;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import ru.java.fun.ExecutionException;
import ru.java.fun.service.model.Movie;
import ru.java.fun.service.model.Season;
import ru.java.fun.wiki.dev.WikiClient;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class WikiDataServiceTest {

    private static final Logger LOG = new PrintStreamLogger(
            new PrintWriter(new ByteArrayOutputStream()),
            Logger.Level.INFO
    );

    @Test
    void resolvesEpisodeListFromSerialCard() throws Exception {
        String serial = serialFixture();
        String episodes = episodesFixture();
        try (Server server = new Server()) {
            server.handler = (req, resp) -> {
                List<String> titles = titles(req.getRequestURI());
                if (titles.contains("Гриффины")) {
                    send(resp, 200, pagesJson("Гриффины", 40286, serial));
                } else {
                    send(resp, 200, pagesJson("Список эпизодов мультсериала «Гриффины»", 111, episodes));
                }
            };
            WikiDataService service = service(server);

            List<Season> seasons = service.findSeasonsById("Гриффины");

            Assertions.assertEquals(List.of(0, 1, 2), numbers(seasons));
            Assertions.assertEquals(3, seasons.get(1).getEpisodes().size());
            Assertions.assertEquals(2, server.uris.size());
        }
    }

    @Test
    void acceptsEpisodeListPageDirectly() throws Exception {
        String episodes = episodesFixture();
        try (Server server = new Server()) {
            server.handler = (req, resp) -> send(resp, 200, pagesJson(
                    "Список эпизодов мультсериала «Гриффины»", 111, episodes
            ));
            WikiDataService service = service(server);

            List<Season> seasons = service.findSeasonsById("Список эпизодов мультсериала «Гриффины»");

            Assertions.assertEquals(List.of(0, 1, 2), numbers(seasons));
            Assertions.assertEquals(1, server.uris.size());
        }
    }

    @Test
    void findMovieByIdReadsNamesFromInfoboxOfSerialCardWithInlineEpisodeList() throws Exception {
        String widowsBay = fixture("/wiki/widows-bay.wikitext");
        try (Server server = new Server()) {
            server.handler = (req, resp) -> send(resp, 200, pagesJson("Бухта вдов", 11501264, widowsBay));
            WikiDataService service = service(server);

            Movie movie = service.findMovieById("Бухта вдов");

            // the page is a serial card that also carries an inline episode list: the name
            // and the original name must come from the infobox, not from the episode-list
            // heuristics (which would pick the first [[link]] inside the infobox)
            Assertions.assertEquals("Бухта вдов", movie.getName());
            Assertions.assertEquals("Widow\u2019s Bay", movie.getOriginalName());
            Assertions.assertTrue(movie.isSerial());
        }
    }

    @Test
    void parsesInlineEpisodeListOfSerialCard() throws Exception {
        String widowsBay = fixture("/wiki/widows-bay.wikitext");
        try (Server server = new Server()) {
            server.handler = (req, resp) -> send(resp, 200, pagesJson("Бухта вдов", 11501264, widowsBay));
            WikiDataService service = service(server);

            List<Season> seasons = service.findSeasonsById("Бухта вдов");

            Assertions.assertEquals(1, seasons.size());
            Assertions.assertEquals(1, seasons.get(0).getEpisodes().size());
            Assertions.assertEquals(
                    "Добро пожаловать в Бухту вдов",
                    seasons.get(0).getEpisodes().get(0).getTitle()
            );
        }
    }

    @Test
    void cachesParsedSeasons() throws Exception {
        String serial = serialFixture();
        String episodes = episodesFixture();
        try (Server server = new Server()) {
            server.handler = (req, resp) -> {
                List<String> titles = titles(req.getRequestURI());
                if (titles.contains("Гриффины")) {
                    send(resp, 200, pagesJson("Гриффины", 40286, serial));
                } else {
                    send(resp, 200, pagesJson("Список эпизодов мультсериала «Гриффины»", 111, episodes));
                }
            };
            WikiDataService service = service(server);

            service.findSeasonsById("Гриффины");
            List<Season> seasons = service.findSeasonsById("Гриффины");

            Assertions.assertEquals(List.of(0, 1, 2), numbers(seasons));
            Assertions.assertEquals(2, server.uris.size());
        }
    }

    @Test
    void resolvesEpisodeListFromMainTemplate() throws Exception {
        String serial = "{{Телесериал|название=Сериал}}\n"
                + "{{Основная статья|Список эпизодов сериала «Сериал»}}";
        String episodes = "=== Сезон 1 ===\n"
                + "{{Список серий/sublist|X|Title=One|EpisodeNumber2=1}}";
        try (Server server = new Server()) {
            server.handler = (req, resp) -> {
                List<String> titles = titles(req.getRequestURI());
                if (titles.contains("Сериал")) {
                    send(resp, 200, pagesJson("Сериал", 1, serial));
                } else {
                    send(resp, 200, pagesJson("Список эпизодов сериала «Сериал»", 2, episodes));
                }
            };
            WikiDataService service = service(server);

            List<Season> seasons = service.findSeasonsById("Сериал");

            Assertions.assertEquals(1, seasons.size());
            Assertions.assertEquals("One", seasons.get(0).getEpisodes().get(0).getTitle());
        }
    }

    @Test
    void resolvesEpisodeListFromWikiLink() throws Exception {
        String serial = "{{Телесериал|название=Сериал}}\n"
                + "См. [[Список эпизодов сериала «Сериал»]].";
        String episodes = "=== Сезон 1 ===\n"
                + "{{Список серий/sublist|X|Title=One|EpisodeNumber2=1}}";
        try (Server server = new Server()) {
            server.handler = (req, resp) -> {
                List<String> titles = titles(req.getRequestURI());
                if (titles.contains("Сериал")) {
                    send(resp, 200, pagesJson("Сериал", 1, serial));
                } else {
                    send(resp, 200, pagesJson("Список эпизодов сериала «Сериал»", 2, episodes));
                }
            };
            WikiDataService service = service(server);

            List<Season> seasons = service.findSeasonsById("Сериал");

            Assertions.assertEquals(1, seasons.size());
        }
    }

    @Test
    void resolvesEpisodeListBySearch() throws Exception {
        String serial = "{{Телесериал|название=Сериал}}";
        String episodes = "=== Сезон 1 ===\n"
                + "{{Список серий/sublist|X|Title=One|EpisodeNumber2=1}}";
        try (Server server = new Server()) {
            server.handler = (req, resp) -> {
                String query = req.getRequestURI().getRawQuery();
                if (query.contains("list=search")) {
                    send(resp, 200, "{\"query\":{\"searchinfo\":{\"totalhits\":1},\"search\":["
                            + "{\"pageid\":2,\"title\":" + quote("Список эпизодов сериала «Сериал»")
                            + ",\"wordcount\":1,\"snippet\":\"\"}]}}");
                    return;
                }
                List<String> titles = titles(req.getRequestURI());
                if (titles.contains("Сериал")) {
                    send(resp, 200, pagesJson("Сериал", 1, serial));
                } else {
                    send(resp, 200, pagesJson("Список эпизодов сериала «Сериал»", 2, episodes));
                }
            };
            WikiDataService service = service(server);

            List<Season> seasons = service.findSeasonsById("Сериал");

            Assertions.assertEquals(1, seasons.size());
            Assertions.assertEquals(3, server.uris.size());
        }
    }

    @Test
    void failsWhenEpisodeListIsNotFound() throws Exception {
        try (Server server = new Server()) {
            server.handler = (req, resp) -> {
                String query = req.getRequestURI().getRawQuery();
                if (query.contains("list=search")) {
                    send(resp, 200, "{\"query\":{\"searchinfo\":{\"totalhits\":0},\"search\":[]}}");
                } else {
                    send(resp, 200, pagesJson("Фильм", 1, "{{Фильм|название=Фильм}}"));
                }
            };
            WikiDataService service = service(server);

            var exception = Assertions.assertThrows(
                    ExecutionException.class,
                    () -> service.findSeasonsById("Фильм")
            );

            Assertions.assertTrue(exception.getMessage().startsWith("Wiki episode list not found"));
        }
    }

    @Test
    void expandsPageTransclusionForSeason() throws Exception {
        String episodes = "=== Сезон 9 ===\n"
                + "{{Список серий/sublist|X|Title=One|EpisodeNumber2=1}}\n"
                + "=== Сезон 10 (2011—2012) ===\n"
                + "{{main|Гриффины (10-й сезон)}}\n"
                + "{{:Гриффины (10-й сезон)}}\n"
                + "=== Сезон 11 ===\n"
                + "{{Список серий/sublist|X|Title=Two|EpisodeNumber2=1}}";
        // страница сезона отдаёт эпизоды внутри {{Episode table|…|episodes=…}}
        String seasonPage = "{{Инфокомплект|название=Сезон}}\n"
                + "<onlyinclude>{{Episode table |background=#9CD298 |episodes=\n"
                + "{{Episode list/sublist|Список эпизодов мультсериала «Гриффины»\n"
                + " |EpisodeNumber   = 166\n"
                + " |EpisodeNumber2  = 1\n"
                + " |Title           = В напряжённый воздух\n"
                + " |OriginalAirDate = 30 сентября 2012\n"
                + "}}\n"
                + "}}</onlyinclude>";
        try (Server server = new Server()) {
            server.handler = (req, resp) -> {
                List<String> titles = titles(req.getRequestURI());
                if (titles.contains("Гриффины (10-й сезон)")) {
                    send(resp, 200, pagesJson("Гриффины (10-й сезон)", 3, seasonPage));
                } else {
                    send(resp, 200, pagesJson("Список эпизодов мультсериала «Гриффины»", 111, episodes));
                }
            };
            WikiDataService service = service(server);

            List<Season> seasons = service.findSeasonsById("Список эпизодов мультсериала «Гриффины»");

            Assertions.assertEquals(List.of(9, 10, 11), numbers(seasons));
            Assertions.assertEquals(1, seasons.get(0).getEpisodes().size());
            Season season10 = seasons.get(1);
            Assertions.assertEquals(1, season10.getEpisodes().size());
            Assertions.assertEquals("В напряжённый воздух", season10.getEpisodes().get(0).getTitle());
            Assertions.assertEquals(1, season10.getEpisodes().get(0).getNumber());
            Assertions.assertEquals(1, seasons.get(2).getEpisodes().size());
        }
    }

    private static WikiDataService service(Server server) {
        WikiClient client = new WikiClient(
                server.uri(),
                "kodi-nfo-fill/1.0 (test)",
                LOG,
                Duration.ofSeconds(5),
                Duration.ofSeconds(5)
        );
        return new WikiDataService(LOG, client);
    }

    private static List<Integer> numbers(List<Season> seasons) {
        List<Integer> numbers = new ArrayList<>();
        for (Season season : seasons) {
            numbers.add(season.getNumber());
        }
        return numbers;
    }

    private static String serialFixture() throws IOException {
        return fixture("/wiki/family-guy.wikitext");
    }

    private static String episodesFixture() throws IOException {
        return fixture("/wiki/family-guy-episodes.wikitext");
    }

    private static String fixture(String name) throws IOException {
        try (InputStream is = WikiDataServiceTest.class.getResourceAsStream(name)) {
            Assertions.assertNotNull(is, "fixture not found: " + name);
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static List<String> titles(URI uri) {
        String query = uri.getRawQuery();
        for (String param : query.split("&")) {
            if (param.startsWith("titles=")) {
                String decoded = URLDecoder.decode(
                        param.substring("titles=".length()),
                        StandardCharsets.UTF_8
                );
                return List.of(decoded.split("\\|"));
            }
        }
        return List.of();
    }

    private static String pagesJson(String title, long pageid, String content) {
        return "{\"query\":{\"pages\":[{\"pageid\":" + pageid
                + ",\"title\":" + quote(title)
                + ",\"revisions\":[{\"slots\":{\"main\":{\"content\":" + quote(content) + "}}}]}]}}";
    }

    private static String quote(String value) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '\\':
                    sb.append("\\\\");
                    break;
                case '"':
                    sb.append("\\\"");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    sb.append(c);
            }
        }
        return sb.append('"').toString();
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

    private static final class Server implements AutoCloseable {
        interface Handler {
            void handle(HttpExchange req, HttpExchange resp) throws IOException;
        }

        private final HttpServer server;
        final List<String> uris = new CopyOnWriteArrayList<>();
        volatile Handler handler;

        Server() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                uris.add(exchange.getRequestURI().toString());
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
