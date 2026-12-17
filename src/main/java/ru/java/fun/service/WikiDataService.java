package ru.java.fun.service;

import ru.java.fun.ExecutionException;
import ru.java.fun.service.model.Movie;
import ru.java.fun.service.model.MovieBase;
import ru.java.fun.service.model.Page;
import ru.java.fun.service.model.Season;
import ru.java.fun.service.model.Status;
import ru.java.fun.wiki.EpisodeListParser;
import ru.java.fun.wiki.InfoboxParser;
import ru.java.fun.wiki.WikiMapper;
import ru.java.fun.wiki.WikiTemplate;
import ru.java.fun.wiki.WikiText;
import ru.java.fun.wiki.dev.WikiApi;
import ru.java.fun.wiki.dev.WikiClient;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@link DataService} backed by ru.wikipedia.org.
 *
 * <p>The {@code id} is a canonical wiki page title: either an episode list page
 * ({@code Список эпизодов …}) or a serial card page ({@code Гриффины}). For a serial card
 * the list page is resolved from the infobox ({@code список серий}), from a
 * {@code {{main}}}/{@code {{Основная статья}}} template, from a {@code [[Список эпизодов …]]}
 * link, or with a search request as the last resort.
 */
public class WikiDataService implements DataService {

    private static final List<String> EPISODE_LIST_PREFIXES = List.of("Список эпизодов", "Список серий");
    private static final List<String> INFOBOX_LIST_KEYS = List.of("список серий", "список эпизодов");
    private static final List<String> MAIN_TEMPLATE_NAMES = List.of("main", "основная статья");
    private static final Pattern SEASON_TITLE = Pattern.compile(
            "\\((?:сезон|season)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private final Logger log;
    private final WikiClient client;
    private final Map<Long, List<Season>> seasonsCache = new HashMap<>();

    public WikiDataService(Logger log, WikiClient client) {
        this.log = log;
        this.client = client;
    }

    @Override
    public List<Season> findSeasonsById(String id) throws IOException {
        WikiApi.WikiPage page = client.page(id);
        if (isEpisodeListPage(page)) {
            return parseSeasons(page);
        }
        String listTitle = findEpisodeListTitle(page);
        if (listTitle == null) {
            listTitle = searchEpisodeListTitle(id);
        }
        if (listTitle == null) {
            throw new ExecutionException("Wiki episode list not found for: " + id);
        }
        return parseSeasons(client.page(listTitle));
    }

    private List<Season> parseSeasons(WikiApi.WikiPage page) throws IOException {
        List<Season> cached = seasonsCache.get(page.getPageid());
        if (cached != null) {
            return cached;
        }
        String content = expandTransclusions(page.getContent(), page.getTitle());
        List<Season> seasons = EpisodeListParser.parse(content, log);
        if (page.getPageid() > 0) {
            seasonsCache.put(page.getPageid(), seasons);
        }
        return seasons;
    }

    /**
     * Expands page-content transclusions {@code {{:PageName}}}: a season can live on a
     * separate page that is transcluded into the episode list (e.g. «Гриффины
     * (10-й сезон)»). The referenced page is fetched, expanded recursively (a visited
     * set guards against cycles, seeded with the page's own title) and spliced in place
     * of the transclusion; a missing page is left as-is with a warning.
     *
     * @param selfTitle title of the page being expanded, may be null
     */
    private String expandTransclusions(String content, String selfTitle) throws IOException {
        if (content == null) {
            return null;
        }
        Set<String> visited = new HashSet<>();
        if (selfTitle != null && !selfTitle.isBlank()) {
            visited.add(selfTitle);
        }
        return expandTransclusions(content, visited);
    }

    private String expandTransclusions(String content, Set<String> visited) throws IOException {
        for (String title : WikiText.pageTransclusions(content)) {
            if (!visited.add(title)) {
                continue;
            }
            String expanded;
            try {
                expanded = expandTransclusions(client.page(title).getContent(), visited);
            } catch (ExecutionException e) {
                log.printf(
                        Logger.Level.INFO,
                        "WikiDataService: страница для транклюзии «%s» не найдена, оставлена как есть%n",
                        title
                );
                continue;
            }
            if (expanded != null) {
                content = content.replace("{{:" + title + "}}", expanded);
            }
        }
        return content;
    }

    private static boolean isEpisodeListPage(WikiApi.WikiPage page) {
        String title = page.getTitle();
        if (title != null) {
            for (String prefix : EPISODE_LIST_PREFIXES) {
                if (title.regionMatches(true, 0, prefix, 0, prefix.length())) {
                    return true;
                }
            }
        }
        String content = page.getContent();
        if (content == null) {
            return false;
        }
        String lower = content.toLowerCase(Locale.ROOT);
        return lower.contains("{{список серий/sublist")
                || lower.contains("{{список эпизодов")
                || lower.contains("{{episode list");
    }

    private String findEpisodeListTitle(WikiApi.WikiPage page) {
        Map<String, String> infobox = InfoboxParser.parse(page.getContent());
        for (String key : INFOBOX_LIST_KEYS) {
            String title = normalizeTitle(infobox.get(key));
            if (title != null) {
                return title;
            }
        }
        for (String content : WikiText.templates(page.getContent())) {
            WikiTemplate template = WikiTemplate.parse(content);
            String name = template.getName();
            if (name == null) {
                continue;
            }
            String normalized = name.trim().toLowerCase(Locale.ROOT);
            if (MAIN_TEMPLATE_NAMES.contains(normalized)) {
                String title = normalizeTitle(template.getPositional(1));
                if (isEpisodeListTitle(title)) {
                    return title;
                }
            }
        }
        for (String link : WikiText.links(page.getContent())) {
            String title = linkTarget(link);
            if (isEpisodeListTitle(title)) {
                return title;
            }
        }
        return null;
    }

    private String searchEpisodeListTitle(String id) throws IOException {
        WikiApi.SearchResult result = client.search("intitle:Список эпизодов " + id, 1, 1);
        if (result.getResults().isEmpty()) {
            return null;
        }
        String title = result.getResults().get(0).getTitle();
        log.printf(Logger.Level.DEBUG, "WikiDataService: список серий найден поиском: %s%n", title);
        return title;
    }

    private static boolean isEpisodeListTitle(String title) {
        if (title == null) {
            return false;
        }
        String trimmed = title.trim();
        for (String prefix : EPISODE_LIST_PREFIXES) {
            if (trimmed.regionMatches(true, 0, prefix, 0, prefix.length())) {
                return true;
            }
        }
        return false;
    }

    private static String linkTarget(String link) {
        if (link == null) {
            return null;
        }
        int pipe = link.indexOf('|');
        String target = pipe < 0 ? link : link.substring(0, pipe);
        return target.trim();
    }

    private static String normalizeTitle(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.startsWith("[[")) {
            int close = trimmed.indexOf("]]");
            if (close > 2) {
                String target = linkTarget(trimmed.substring(2, close));
                return target.isEmpty() ? null : target;
            }
        }
        String cleaned = WikiText.clean(trimmed);
        if (cleaned == null || cleaned.isBlank()) {
            return null;
        }
        return cleaned.trim();
    }

    @Override
    public Page<MovieBase> findByQuery(String query, int page, int limit) throws IOException {
        WikiApi.SearchResult search = client.search(query, page, limit);
        int total = search.getTotal();
        int pages = limit > 0 ? (total + limit - 1) / limit : 0;
        List<String> titles = new ArrayList<>();
        for (WikiApi.SearchItem item : search.getResults()) {
            titles.add(item.getTitle());
        }
        List<MovieBase> data = new ArrayList<>();
        if (!titles.isEmpty()) {
            for (WikiApi.WikiPage fetched : client.pages(titles)) {
                data.add(toMovieBase(fetched));
            }
        }
        return new Page<>(total, limit, page, pages, data);
    }

    /**
     * Builds a {@link MovieBase} search result from a fetched wiki page.
     *
     * <p>name/year reuse {@link WikiMapper#movie}; episode-list pages carry the serial
     * name instead of the full «Список эпизодов …» title, and the serial flag follows the
     * plan (serial infobox / episode-list title, season articles excluded).
     */
    private MovieBase toMovieBase(WikiApi.WikiPage page) {
        Movie movie = WikiMapper.movie(page, log);
        String name = movie.getName();
        if (!hasMediaInfobox(page) && isEpisodeListPage(page)) {
            // only episode-list pages (no infobox) carry the serial name in the preamble
            String serialName = serialNameFromEpisodeListPage(page, log);
            if (serialName != null && !serialName.isBlank()) {
                name = serialName;
            }
        }
        return new MovieBase(page.getTitle(), name, movie.getYear(), isSerialPage(page));
    }

    /**
     * A page is a serial when it carries a serial infobox ({@code {{Мультсериал}}}/
     * {@code {{Телесериал}}}) or is an episode-list page; season articles such as
     * {@code Гриффины (сезон 1)} are not, so {@code NfoService.findSerial} skips them.
     */
    private static boolean isSerialPage(WikiApi.WikiPage page) {
        String title = page.getTitle();
        if (title != null && SEASON_TITLE.matcher(title).find()) {
            return false;
        }
        String content = page.getContent();
        if (content != null) {
            String lower = content.toLowerCase(Locale.ROOT);
            if (lower.contains("{{мультсериал") || lower.contains("{{телесериал")) {
                return true;
            }
        }
        return isEpisodeListTitle(title);
    }

    @Override
    public Movie findMovieById(String id) throws IOException {
        WikiApi.WikiPage page = client.page(id);
        if (hasMediaInfobox(page)) {
            // serial card page (with or without an inline episode list): the infobox
            // carries the name and original name, so map it directly
            return WikiMapper.movie(page, log);
        }
        if (isEpisodeListPage(page)) {
            // episode-list page carries no infobox: take the serial title from the
            // preamble link / {{main}} template, with the page title as a last resort
            String serialName = serialNameFromEpisodeListPage(page, log);
            log.printf(Logger.Level.DEBUG, "WikiDataService: карточка из страницы-списка %s → %s%n", id, serialName);
            return new Movie(
                    page.getTitle(),
                    serialName,
                    0,
                    null,
                    Status.CONTINUING,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    true
            );
        }
        return WikiMapper.movie(page, log);
    }

    /**
     * Whether the page carries a recognized media infobox ({@code {{Мультсериал}}},
     * {@code {{Телесериал}}} or {@code {{Фильм}}}). Such a page is a serial/movie card
     * even when it also contains an inline episode list, so its name and original name
     * must be read from the infobox rather than from the episode-list heuristics.
     */
    private static boolean hasMediaInfobox(WikiApi.WikiPage page) {
        return !InfoboxParser.parse(page.getContent()).isEmpty();
    }

    /**
     * Extracts the serial title from an episode-list page, in order of priority:
     * <ol>
     *   <li>the first {@code [[…]]} link target in the preamble (before the first
     *   template, e.g. {@code … мультсериала «[[Гриффины]]» …});</li>
     *   <li>a {@code {{main}}}/{@code {{Основная статья}}} template positional parameter;</li>
     *   <li>the page title inside «…» quotes (e.g. {@code Список эпизодов мультсериала
     *   «Гриффины»} → {@code Гриффины});</li>
     *   <li>the page title itself as a last resort.</li>
     * </ol>
     */
    private String serialNameFromEpisodeListPage(WikiApi.WikiPage page, Logger log) {
        String content = page.getContent();
        String title = page.getTitle();
        String preamble = preambleBeforeTemplate(content);
        String fromLink = firstLinkTarget(preamble);
        if (fromLink != null) {
            return fromLink;
        }
        String fromMain = mainTemplateTitle(content);
        if (fromMain != null) {
            return fromMain;
        }
        String fromTitle = titleSerialName(title);
        if (fromTitle != null) {
            return fromTitle;
        }
        return title;
    }

    private static String preambleBeforeTemplate(String content) {
        if (content == null || content.isEmpty()) {
            return null;
        }
        // текст до первого шаблона: findTemplateEnd возвращает конец шаблона, а не его
        // начало, поэтому substring(0, end) захватывал бы сам шаблон (и ссылки внутри него)
        int start = WikiText.firstTemplateStart(content);
        return start >= 0 ? content.substring(0, start) : content;
    }

    private static String firstLinkTarget(String preamble) {
        if (preamble == null || preamble.isEmpty()) {
            return null;
        }
        for (String link : WikiText.links(preamble)) {
            String target = linkTarget(link);
            if (target != null && !target.isEmpty()) {
                return target;
            }
        }
        return null;
    }

    private static String mainTemplateTitle(String content) {
        if (content == null || content.isEmpty()) {
            return null;
        }
        for (String templateContent : WikiText.templates(content)) {
            WikiTemplate template = WikiTemplate.parse(templateContent);
            String name = template.getName();
            if (name == null) {
                continue;
            }
            String normalized = name.trim().toLowerCase(Locale.ROOT);
            if (MAIN_TEMPLATE_NAMES.contains(normalized)) {
                String value = template.getPositional(1);
                String cleaned = normalizeTitle(value);
                if (cleaned != null) {
                    return cleaned;
                }
            }
        }
        return null;
    }

    private static String titleSerialName(String title) {
        if (title == null || title.isEmpty()) {
            return null;
        }
        // «…» quotes around the serial name: «Гриффины»
        Matcher matcher = Pattern.compile("«([^»]+)»").matcher(title);
        if (matcher.find()) {
            String group = matcher.group(1).trim();
            return group.isEmpty() ? null : group;
        }
        return null;
    }
}
