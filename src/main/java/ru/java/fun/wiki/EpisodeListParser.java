package ru.java.fun.wiki;

import ru.java.fun.service.Logger;
import ru.java.fun.service.model.Episode;
import ru.java.fun.service.model.Season;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser of a wiki episode list page into seasons and episodes.
 *
 * <p>Seasons are detected by headings: {@code === Сезон 1 (1999) ===} maps to season 1,
 * {@code === Пилот (1998) ===} maps to season 0. Episode rows are the templates
 * {@code {{Список серий/sublist}}} and {@code {{Episode list}}}.
 *
 * <p>Pure function: no network access, never throws on malformed input.
 */
public final class EpisodeListParser {

    private static final Pattern SEASON_HEADING = Pattern.compile("(?iu)сезон\\s*(\\d+)");
    private static final Pattern PILOT_HEADING = Pattern.compile("(?iu)пилот");

    private EpisodeListParser() {
    }

    /**
     * @param wikitext the page content; may be null
     * @param log logger for messages, may be null
     * @return seasons sorted by number, episodes inside each season sorted by number
     */
    public static List<Season> parse(String wikitext, Logger log) {
        if (wikitext == null || wikitext.isBlank()) {
            return List.of();
        }
        Map<Integer, List<Episode>> seasons = new TreeMap<>();
        int currentSeason = 1;
        boolean sawSeasonHeading = false;
        int i = 0;
        int n = wikitext.length();
        while (i < n) {
            if (WikiText.isCommentAt(wikitext, i)) {
                i = WikiText.skipComment(wikitext, i);
                continue;
            }
            if (WikiText.isNowikiAt(wikitext, i)) {
                i = WikiText.skipNowiki(wikitext, i);
                continue;
            }
            if (WikiText.isRefAt(wikitext, i)) {
                i = WikiText.skipRef(wikitext, i);
                continue;
            }
            if (WikiText.startsWith(wikitext, i, "{{")) {
                int end = WikiText.findTemplateEnd(wikitext, i);
                if (end < 0) {
                    break;
                }
                WikiTemplate template = WikiTemplate.parse(wikitext.substring(i + 2, end));
                if (isEpisodeTemplate(template)) {
                    List<Episode> episodes = seasons.get(currentSeason);
                    int fallbackNumber = episodes == null ? 1 : episodes.size() + 1;
                    Episode episode = toEpisode(template, fallbackNumber, log);
                    if (episode != null) {
                        seasons.computeIfAbsent(currentSeason, k -> new ArrayList<>()).add(episode);
                    }
                    i = end + 2;
                } else {
                    // обёртки ({{Episode table|…|episodes=…}}, {{Таблица эпизодов/шапка}}, …)
                    // могут содержать шаблоны эпизодов — сканируем содержимое, а не
                    // пропускаем шаблон целиком
                    i = i + 2;
                }
                continue;
            }
            if (wikitext.charAt(i) == '=' && isLineStart(wikitext, i)) {
                int eol = wikitext.indexOf('\n', i);
                if (eol < 0) {
                    eol = n;
                }
                Integer season = parseSeasonHeading(wikitext.substring(i, eol));
                if (season != null) {
                    currentSeason = season;
                    sawSeasonHeading = true;
                }
                i = eol;
                continue;
            }
            i++;
        }
        List<Season> result = new ArrayList<>(seasons.size());
        for (Map.Entry<Integer, List<Episode>> entry : seasons.entrySet()) {
            List<Episode> episodes = entry.getValue();
            episodes.sort(Comparator.comparingInt(Episode::getNumber));
            result.add(new Season(entry.getKey(), episodes));
        }
        if (!sawSeasonHeading && !result.isEmpty()) {
            logInfo(log, "EpisodeListParser: не найдены заголовки сезонов, все эпизоды отнесены к сезону 1");
        }
        return result;
    }

    private static boolean isEpisodeTemplate(WikiTemplate template) {
        String name = template.getName();
        if (name == null) {
            return false;
        }
        String normalized = name.trim().toLowerCase(Locale.ROOT);
        return normalized.equals("episode list")
                || normalized.equals("episode list/sublist")
                || normalized.equals("список серий/sublist");
    }

    private static Episode toEpisode(WikiTemplate template, int fallbackNumber, Logger log) {
        String title = WikiText.clean(template.getNamed("Title"));
        if (title == null || title.isBlank()) {
            return null;
        }
        String originalTitle = WikiText.clean(template.getNamed("AltTitle"));
        // на страницах сезонов ruwiki параметры Title/AltTitle заполнены в обратном
        // порядке (Title — оригинал, AltTitle — русское название, например «Гриффины
        // (10-й сезон)»): меняем местами, чтобы Episode.title всегда было русским,
        // а originalTitle — оригиналом
        if (!containsCyrillic(title) && containsCyrillic(originalTitle)) {
            String swap = title;
            title = originalTitle;
            originalTitle = swap;
        }
        String description = WikiText.clean(template.getNamed("ShortSummary"));
        LocalDate date = WikiDate.parse(WikiText.clean(template.getNamed("OriginalAirDate")), log);
        OffsetDateTime premiere = date == null ? null : date.atStartOfDay().atOffset(ZoneOffset.UTC);
        int number = parseNumber(template.getNamed("EpisodeNumber2"));
        if (number <= 0) {
            number = fallbackNumber;
        }
        return new Episode(number, title, originalTitle, description, premiere);
    }

    private static boolean containsCyrillic(String value) {
        if (value == null) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= '\u0400' && c <= '\u052F') {
                return true;
            }
        }
        return false;
    }

    private static int parseNumber(String value) {
        if (value == null) {
            return -1;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static Integer parseSeasonHeading(String line) {
        String heading = line.trim();
        int start = 0;
        while (start < heading.length() && heading.charAt(start) == '=') {
            start++;
        }
        int end = heading.length();
        while (end > start && heading.charAt(end - 1) == '=') {
            end--;
        }
        if (start == 0 || end == start) {
            return null;
        }
        String title = heading.substring(start, end).trim();
        Matcher season = SEASON_HEADING.matcher(title);
        if (season.find()) {
            return Integer.valueOf(season.group(1));
        }
        if (PILOT_HEADING.matcher(title).find()) {
            return 0;
        }
        return null;
    }

    private static boolean isLineStart(String text, int i) {
        return i == 0 || text.charAt(i - 1) == '\n';
    }

    private static void logInfo(Logger log, String message) {
        if (log != null) {
            log.println(Logger.Level.INFO, message);
        }
    }
}
