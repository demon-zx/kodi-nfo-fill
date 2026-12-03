package ru.java.fun.wiki.dev;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.module.paramnames.ParameterNamesModule;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import ru.java.fun.ExecutionException;
import ru.java.fun.service.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringWriter;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static java.nio.file.StandardOpenOption.CREATE_NEW;
import static java.nio.file.StandardOpenOption.WRITE;

/**
 * HTTP client of ru.wikipedia.org MediaWiki Action API.
 *
 * <p>Pages are cached per instance: {@link #page(String)} and {@link #pages(Collection)}
 * called again with the same titles do not go to the network.
 */
public class WikiClient {

    private static final int MAX_TITLES_PER_REQUEST = 20;
    private static final int MAX_RETRIES = 2;
    private static final Duration RETRY_AFTER_CAP = Duration.ofSeconds(10);
    private static final Duration DEFAULT_RETRY_AFTER = Duration.ofSeconds(1);

    private final String uri;
    private final String userAgent;
    private final Logger log;
    private final Duration readTimeout;
    private final ObjectMapper mapper;
    private final HttpClient httpClient;
    private final Map<String, WikiApi.WikiPage> pageCache = new HashMap<>();

    private final TypeReference<WikiApi.SearchResponse> TR_SEARCH = new TypeReference<>() {
    };
    private final TypeReference<WikiApi.PagesResponse> TR_PAGES = new TypeReference<>() {
    };

    public WikiClient(
            String uri,
            String userAgent,
            Logger log,
            Duration connectionTimeout,
            Duration readTimeout
    ) {
        this.uri = uri.endsWith("/") ? uri : uri + "/";
        this.userAgent = StringUtils.defaultIfBlank(userAgent, "kodi-nfo-fill/1.0");
        this.log = log;
        this.readTimeout = readTimeout;
        mapper = new ObjectMapper();
        mapper.disable(JsonParser.Feature.AUTO_CLOSE_SOURCE);
        mapper.disable(JsonGenerator.Feature.AUTO_CLOSE_TARGET);
        mapper.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        mapper.registerModule(new ParameterNamesModule(JsonCreator.Mode.PROPERTIES));
        httpClient = HttpClient.newBuilder()
                .connectTimeout(connectionTimeout)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    public WikiApi.SearchResult search(String query, int page, int limit) throws IOException {
        String resource = "api.php?" + buildQuery(Map.of(
                "action", "query",
                "list", "search",
                "srsearch", query,
                "srnamespace", 0,
                "srlimit", limit,
                "sroffset", (page - 1) * limit,
                "format", "json",
                "formatversion", 2
        ));
        WikiApi.SearchResponse response = request(resource, TR_SEARCH);
        WikiApi.SearchResponse.Query queryResult = response.getQuery();
        List<WikiApi.SearchItem> results = queryResult.getSearch() == null
                ? List.of()
                : queryResult.getSearch();
        int total = queryResult.getSearchinfo() == null
                ? 0
                : queryResult.getSearchinfo().getTotalhits();
        return new WikiApi.SearchResult(total, results);
    }

    public WikiApi.WikiPage page(String title) throws IOException {
        return pages(List.of(title)).get(0);
    }

    public List<WikiApi.WikiPage> pages(Collection<String> titles) throws IOException {
        List<String> missed = new ArrayList<>();
        for (String title : titles) {
            if (title != null && !pageCache.containsKey(title)) {
                missed.add(title);
            }
        }
        for (int from = 0; from < missed.size(); from += MAX_TITLES_PER_REQUEST) {
            List<String> batch = missed.subList(
                    from,
                    Math.min(from + MAX_TITLES_PER_REQUEST, missed.size())
            );
            Map<String, WikiApi.WikiPage> fetched = new HashMap<>();
            for (WikiApi.WikiPage page : fetchPages(batch)) {
                fetched.putIfAbsent(page.getTitle(), page);
            }
            for (String title : batch) {
                WikiApi.WikiPage page = fetched.get(title);
                if (page == null) {
                    for (WikiApi.WikiPage fetchedPage : fetched.values()) {
                        if (fetchedPage.getTitle() != null
                                && fetchedPage.getTitle().equalsIgnoreCase(title)) {
                            page = fetchedPage;
                            break;
                        }
                    }
                }
                if (page == null || page.isMissing()) {
                    throw new ExecutionException("Wiki page not found: " + title);
                }
                pageCache.put(title, page);
            }
        }
        List<WikiApi.WikiPage> result = new ArrayList<>();
        for (String title : titles) {
            WikiApi.WikiPage page = pageCache.get(title);
            if (page == null || page.isMissing()) {
                throw new ExecutionException("Wiki page not found: " + title);
            }
            result.add(page);
        }
        return result;
    }

    public void download(Path target, URI source) throws IOException {
        Files.deleteIfExists(target);
        try (OutputStream os = Files.newOutputStream(target, WRITE, CREATE_NEW)) {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(source)
                    .header("User-Agent", userAgent)
                    .GET()
                    .timeout(readTimeout)
                    .build();
            HttpResponse<InputStream> response = send(request);
            if (response.statusCode() == 200) {
                IOUtils.copy(response.body(), os);
                os.flush();
                return;
            }
            closeQuietly(response);
            throw new IOException(String.format(
                    "%s: %s %s",
                    response.statusCode(),
                    request.method(),
                    request.uri()
            ));
        }
    }

    private List<WikiApi.WikiPage> fetchPages(List<String> titles) throws IOException {
        String resource = "api.php?" + buildQuery(Map.of(
                "action", "query",
                "prop", "revisions|pageimages",
                "rvprop", "content",
                "rvslots", "main",
                "piprop", "thumbnail",
                "pithumbsize", 600,
                "redirects", 1,
                "titles", String.join("|", titles),
                "format", "json",
                "formatversion", 2
        ));
        WikiApi.PagesResponse response = request(resource, TR_PAGES);
        List<WikiApi.PagesResponse.PageItem> items =
                response.getQuery() == null || response.getQuery().getPages() == null
                        ? List.of()
                        : response.getQuery().getPages();
        List<WikiApi.WikiPage> pages = new ArrayList<>();
        for (WikiApi.PagesResponse.PageItem item : items) {
            pages.add(new WikiApi.WikiPage(
                    item.getPageid(),
                    item.getTitle(),
                    item.isMissing() ? null : item.getContent(),
                    item.isMissing() ? null : item.getThumbnail(),
                    item.isMissing()
            ));
        }
        return pages;
    }

    private <T> T request(String resource, TypeReference<T> type) throws IOException {
        log.println(Logger.Level.DEBUG, ">>> GET " + resource);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(uri + resource))
                .header("User-Agent", userAgent)
                .header("Accept-Encoding", "gzip")
                .GET()
                .timeout(readTimeout)
                .build();
        int attempt = 0;
        while (true) {
            HttpResponse<InputStream> response = send(request);
            if (response.statusCode() == 200) {
                return mapper.readValue(body(response), type);
            }
            if (isRetryable(response) && attempt < MAX_RETRIES) {
                attempt++;
                Duration retryAfter = retryAfter(response);
                closeQuietly(response);
                log.println(Logger.Level.DEBUG, String.format(
                        "Server returned %d, retry %d of %d in %s",
                        response.statusCode(), attempt, MAX_RETRIES, retryAfter
                ));
                sleep(retryAfter);
            } else {
                closeQuietly(response);
                throw new IOException(String.format(
                        "%s: %s %s",
                        response.statusCode(),
                        request.method(),
                        request.uri()
                ));
            }
        }
    }

    private static void closeQuietly(HttpResponse<InputStream> response) {
        try {
            response.body().close();
        } catch (IOException ignored) {
        }
    }

    private HttpResponse<InputStream> send(HttpRequest request) throws IOException {
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    private static boolean isRetryable(HttpResponse<InputStream> response) {
        return response.statusCode() == 429 || response.statusCode() == 503;
    }

    private static Duration retryAfter(HttpResponse<InputStream> response) {
        String header = response.headers().firstValue("Retry-After").orElse(null);
        if (header == null) {
            return DEFAULT_RETRY_AFTER;
        }
        try {
            long seconds = Long.parseLong(header.trim());
            if (seconds <= 0) {
                return DEFAULT_RETRY_AFTER;
            }
            Duration duration = Duration.ofSeconds(seconds);
            return duration.compareTo(RETRY_AFTER_CAP) > 0 ? RETRY_AFTER_CAP : duration;
        } catch (NumberFormatException e) {
            return DEFAULT_RETRY_AFTER;
        }
    }

    private static void sleep(Duration duration) throws IOException {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    private static String body(HttpResponse<InputStream> response) throws IOException {
        try (InputStream is = response.body();
             StringWriter sw = new StringWriter()) {
            IOUtils.copy(is, sw, StandardCharsets.UTF_8);
            return sw.toString();
        }
    }

    static String buildQuery(Map<String, ?> queryParameters) {
        List<String> keys = new ArrayList<>(queryParameters.keySet());
        Collections.sort(keys);
        StringBuilder sb = new StringBuilder();
        for (String key : keys) {
            Object value = queryParameters.get(key);
            if (value instanceof String) {
                value = URLEncoder.encode((String) value, StandardCharsets.UTF_8);
            }
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(key)
                    .append('=')
                    .append(value);
        }
        return sb.toString();
    }
}
