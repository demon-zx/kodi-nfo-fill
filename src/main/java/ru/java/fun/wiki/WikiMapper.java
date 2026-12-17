package ru.java.fun.wiki;

import ru.java.fun.service.Logger;
import ru.java.fun.service.model.Movie;
import ru.java.fun.service.model.Person;
import ru.java.fun.service.model.Profession;
import ru.java.fun.service.model.Status;
import ru.java.fun.wiki.dev.WikiApi;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Manual mapper of a wiki infobox to the {@link Movie} domain model.
 *
 * <p>No MapStruct: the source is wikitext, not a DTO. The mapping follows the
 * plan's stage-4 table (ru keys and en keys), with all collections returned
 * non-null ({@code List.of()}) because {@code NfoMapper.movie} streams
 * {@code getCountries()} without a null check.
 *
 * <p>Pure function: no network access, never throws on malformed input.
 */
public final class WikiMapper {

    private static final List<String> NAME_KEYS = List.of("название", "name");
    private static final List<String> ORIGINAL_KEYS = List.of("оригинал названия", "original");
    private static final List<String> IMAGE_KEYS = List.of("изображение", "image");
    private static final List<String> GENRE_KEYS = List.of("жанр", "genre");
    private static final List<String> COUNTRY_KEYS = List.of("страна", "country");
    private static final List<String> STUDIO_KEYS = List.of("студия", "company");
    private static final List<String> DIRECTOR_KEYS = List.of("режиссёр", "director");
    private static final List<String> WRITER_KEYS = List.of("сценарист", "writer");
    private static final List<String> ACTOR_KEYS = List.of("роли", "в ролях", "starring");
    private static final List<String> FIRST_AIR_KEYS = List.of("дата начала", "first_aired");
    private static final List<String> LAST_AIR_KEYS = List.of("дата окончания", "last_aired");

    private WikiMapper() {
    }

    /**
     * Maps a wiki page (serial or movie card) to a {@link Movie}.
     *
     * @param page the fetched wiki page; may carry null content
     * @param log logger for messages, may be null
     * @return the mapped movie, id = page title, all collections non-null
     */
    public static Movie movie(WikiApi.WikiPage page, Logger log) {
        Map<String, String> infobox = InfoboxParser.parse(page.getContent());
        String content = page.getContent();
        String title = page.getTitle();
        String poster = poster(page, infobox);
        OffsetDateTime premiere = premiere(infobox, content, log);
        int year = year(premiere, title);
        Status status = status(infobox);
        List<Person> staff = staff(infobox);
        String outline = outline(content);
        String plot = plot(content);
        boolean serial = serial(page, infobox);
        return new Movie(
                title,
                name(infobox, title),
                year,
                original(infobox),
                status,
                outline,
                plot,
                null,
                poster,
                null,
                premiere,
                list(infobox, COUNTRY_KEYS),
                list(infobox, GENRE_KEYS),
                list(infobox, STUDIO_KEYS),
                staff,
                List.of(),
                serial
        );
    }

    private static String name(Map<String, String> infobox, String title) {
        String value = first(infobox, NAME_KEYS);
        return value != null ? value : title;
    }

    private static String original(Map<String, String> infobox) {
        return first(infobox, ORIGINAL_KEYS);
    }

    private static String poster(WikiApi.WikiPage page, Map<String, String> infobox) {
        String image = first(infobox, IMAGE_KEYS);
        if (image != null && image.contains("://")) {
            return normalize(image);
        }
        String thumbnail = page.getThumbnail();
        return thumbnail != null ? normalize(thumbnail) : null;
    }

    private static String normalize(String url) {
        if (url == null || url.isEmpty()) {
            return null;
        }
        String trimmed = url.trim();
        if (trimmed.startsWith("//")) {
            return "https:" + trimmed;
        }
        return trimmed;
    }

    private static OffsetDateTime premiere(Map<String, String> infobox, String content, Logger log) {
        String date = first(infobox, FIRST_AIR_KEYS);
        LocalDate local = WikiDate.parse(date != null ? date : preambleDate(content), log);
        return local == null ? null : local.atStartOfDay().atOffset(ZoneOffset.UTC);
    }

    private static String preambleDate(String content) {
        if (content == null || content.isEmpty()) {
            return null;
        }
        // the line before the first infobox template often carries the premiere date;
        // firstTemplateStart gives the position where the first template begins, so
        // substring(0, start) is the text before it (findTemplateEnd would return the
        // closing braces and leak the template itself into the result)
        int start = WikiText.firstTemplateStart(content);
        return start >= 0 ? content.substring(0, start) : content;
    }

    private static int year(OffsetDateTime premiere, String title) {
        if (premiere != null) {
            return premiere.toLocalDate().getYear();
        }
        String cleaned = title;
        Optional<Integer> year = yearFrom(cleaned);
        return year.orElse(0);
    }

    private static Optional<Integer> yearFrom(String text) {
        if (text == null || text.isEmpty()) {
            return Optional.empty();
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("(?iu)\\b(\\d{4})\\b")
                .matcher(text);
        if (matcher.find()) {
            return Optional.of(Integer.valueOf(matcher.group(1)));
        }
        return Optional.empty();
    }

    private static Status status(Map<String, String> infobox) {
        String value = first(infobox, LAST_AIR_KEYS);
        if (value == null) {
            return Status.CONTINUING;
        }
        String cleaned = WikiText.clean(value);
        if (cleaned == null || cleaned.isEmpty()) {
            return Status.CONTINUING;
        }
        // {{н.в.}} cleans to «настоящее время» → continuing; a date → ended
        if ("настоящее время".equals(cleaned)) {
            return Status.CONTINUING;
        }
        LocalDate local = WikiDate.parse(cleaned, null);
        return local != null ? Status.ENDED : Status.CONTINUING;
    }

    private static List<Person> staff(Map<String, String> infobox) {
        List<Person> staff = new ArrayList<>();
        add(staff, infobox, DIRECTOR_KEYS, Profession.DIRECTOR);
        add(staff, infobox, WRITER_KEYS, Profession.WRITER);
        add(staff, infobox, ACTOR_KEYS, Profession.ACTOR);
        return staff;
    }

    private static void add(List<Person> staff, Map<String, String> infobox, List<String> keys, Profession profession) {
        String value = rawFirst(infobox, keys);
        if (value == null || value.isEmpty()) {
            return;
        }
        for (String item : split(value)) {
            if (item == null || item.isEmpty()) {
                continue;
            }
            staff.add(new Person(item, null, profession, staff.size(), null));
        }
    }

    private static List<String> list(Map<String, String> infobox, List<String> keys) {
        String value = rawFirst(infobox, keys);
        if (value == null || value.isEmpty()) {
            return List.of();
        }
        List<String> items = new ArrayList<>();
        for (String item : split(value)) {
            if (item != null && !item.isEmpty()) {
                items.add(item);
            }
        }
        return items.isEmpty() ? List.of() : items;
    }

    private static String first(Map<String, String> infobox, List<String> keys) {
        for (String key : keys) {
            String value = infobox.get(key);
            if (value != null && !value.isEmpty()) {
                String cleaned = WikiText.clean(value);
                if (cleaned != null && !cleaned.isEmpty()) {
                    return cleaned;
                }
            }
        }
        return null;
    }

    /**
     * Returns the raw value of the first non-empty key (no cleaning), so that
     * {@code split} can divide a multi-value field on {@code <br>} and comma before
     * each item is cleaned. {@code first} already turns {@code <br>} into whitespace,
     * which would swallow the split points.
     */
    private static String rawFirst(Map<String, String> infobox, List<String> keys) {
        for (String key : keys) {
            String value = infobox.get(key);
            if (value != null && !value.isEmpty()) {
                return value;
            }
        }
        return null;
    }

    /**
     * Splits a raw value into separate items on top-level {@code <br>} and comma,
     * cleaning each. Delimiters inside {@code [[…]]} links, {@code {{…}}} templates,
     * {@code <ref>} blocks, comments and {@code <nowiki>} regions do not split the
     * value — e.g. the comma in {@code [[Макфарлейн, Сет|Сет Макфарлейн]]} belongs to
     * the link target, not to a separator.
     */
    private static List<String> split(String value) {
        if (value == null || value.isEmpty()) {
            return List.of();
        }
        List<String> items = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int i = 0;
        int n = value.length();
        while (i < n) {
            if (WikiText.isCommentAt(value, i)) {
                int end = WikiText.skipComment(value, i);
                current.append(value, i, end);
                i = end;
                continue;
            }
            if (WikiText.isNowikiAt(value, i)) {
                int end = WikiText.skipNowiki(value, i);
                current.append(value, i, end);
                i = end;
                continue;
            }
            if (WikiText.isRefAt(value, i)) {
                int end = WikiText.skipRef(value, i);
                current.append(value, i, end);
                i = end;
                continue;
            }
            if (WikiText.startsWith(value, i, "{{")) {
                int end = WikiText.findTemplateEnd(value, i);
                if (end < 0) {
                    current.append(value, i, n);
                    i = n;
                    continue;
                }
                current.append(value, i, end + 2);
                i = end + 2;
                continue;
            }
            if (WikiText.startsWith(value, i, "[[")) {
                int end = WikiText.skipLink(value, i);
                current.append(value, i, end);
                i = end;
                continue;
            }
            char c = value.charAt(i);
            if (c == ',') {
                addCleaned(items, current);
                current.setLength(0);
                i++;
                continue;
            }
            int br = brLength(value, i);
            if (br > 0) {
                addCleaned(items, current);
                current.setLength(0);
                i += br;
                continue;
            }
            current.append(c);
            i++;
        }
        addCleaned(items, current);
        return items;
    }

    private static void addCleaned(List<String> items, StringBuilder chunk) {
        String cleaned = WikiText.clean(chunk.toString());
        if (cleaned != null && !cleaned.isEmpty()) {
            items.add(cleaned);
        }
    }

    /**
     * Length of the {@code <br>} tag at position {@code i} (case-insensitive, with
     * optional whitespace and slash: {@code <br>}, {@code <br/>}, {@code <br />}),
     * or 0 if there is no tag there.
     */
    private static int brLength(String text, int i) {
        if (!WikiText.startsWith(text, i, "<br")) {
            return 0;
        }
        int j = i + 3;
        int n = text.length();
        while (j < n && Character.isWhitespace(text.charAt(j))) {
            j++;
        }
        if (j >= n) {
            return 0;
        }
        char c = text.charAt(j);
        if (c == '>') {
            return j + 1 - i;
        }
        if (c == '/') {
            int k = j + 1;
            while (k < n && Character.isWhitespace(text.charAt(k))) {
                k++;
            }
            if (k < n && text.charAt(k) == '>') {
                return k + 1 - i;
            }
        }
        return 0;
    }

    private static String outline(String content) {
        String lead = leadProse(content);
        if (lead == null || lead.isEmpty()) {
            return null;
        }
        return firstSentence(lead);
    }

    private static String plot(String content) {
        String lead = leadProse(content);
        if (lead == null || lead.isEmpty()) {
            return null;
        }
        String rest = afterFirstSentence(lead);
        return rest != null && !rest.isEmpty() ? rest : null;
    }

    /**
     * The lead section of the article: the text before the first section heading
     * ({@code == … ==}), cleaned and without unexpanded templates (infobox, hatnotes,
     * pronunciation guides and other {@code {{…}}} that {@link WikiText#clean} keeps
     * verbatim), so that {@code outline}/{@code plot} contain plain prose.
     *
     * <p>The infobox is not necessarily the first thing on the page: ruwiki articles
     * often start with hatnote templates ({@code {{однофамильцы|…}}}, {@code {{Про|…}}})
     * and put the infobox before the lead, so the lead is located by the first heading,
     * not by the first template.
     */
    private static String leadProse(String content) {
        if (content == null || content.isEmpty()) {
            return null;
        }
        int heading = firstHeading(content);
        String lead = heading >= 0 ? content.substring(0, heading) : content;
        String cleaned = WikiText.clean(lead);
        if (cleaned == null) {
            return null;
        }
        return removeUnexpandedTemplates(cleaned);
    }

    /**
     * Index of the first section heading ({@code == … ==} / {@code === … ===}) at the
     * start of a line, outside templates, links, refs, comments and nowiki regions,
     * or -1 if there is none.
     */
    private static int firstHeading(String content) {
        int i = 0;
        int n = content.length();
        while (i < n) {
            if (WikiText.isCommentAt(content, i)) {
                i = WikiText.skipComment(content, i);
                continue;
            }
            if (WikiText.isNowikiAt(content, i)) {
                i = WikiText.skipNowiki(content, i);
                continue;
            }
            if (WikiText.isRefAt(content, i)) {
                i = WikiText.skipRef(content, i);
                continue;
            }
            if (WikiText.startsWith(content, i, "{{")) {
                int end = WikiText.findTemplateEnd(content, i);
                if (end < 0) {
                    break;
                }
                i = end + 2;
                continue;
            }
            if (WikiText.startsWith(content, i, "[[")) {
                i = WikiText.skipLink(content, i);
                continue;
            }
            if (content.charAt(i) == '=' && isLineStart(content, i)
                    && i + 1 < n && content.charAt(i + 1) == '=') {
                return i;
            }
            i++;
        }
        return -1;
    }

    private static boolean isLineStart(String text, int i) {
        return i == 0 || text.charAt(i - 1) == '\n';
    }

    /**
     * Removes every {@code {{…}}} region from already-cleaned text. {@link WikiText#clean}
     * expands known inline templates and keeps unknown ones verbatim; in the lead prose
     * the unknown ones (infobox, hatnotes, {{IPA|…}}, …) are noise and are dropped here.
     */
    private static String removeUnexpandedTemplates(String text) {
        if (text == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        int i = 0;
        int n = text.length();
        while (i < n) {
            if (WikiText.startsWith(text, i, "{{")) {
                int end = WikiText.findTemplateEnd(text, i);
                if (end < 0) {
                    sb.append(text, i, n);
                    i = n;
                    break;
                }
                i = end + 2;
                continue;
            }
            sb.append(text.charAt(i));
            i++;
        }
        String result = sb.toString().replaceAll("\\s+", " ").trim();
        return result.isEmpty() ? null : result;
    }

    private static String firstSentence(String text) {
        int dot = text.indexOf('.');
        if (dot >= 0 && dot < text.length() - 1) {
            return text.substring(0, dot + 1);
        }
        return text;
    }

    private static String afterFirstSentence(String text) {
        int dot = text.indexOf('.');
        if (dot >= 0 && dot < text.length() - 1) {
            String rest = text.substring(dot + 1);
            return rest.trim().isEmpty() ? null : rest.trim();
        }
        return null;
    }

    private static boolean serial(WikiApi.WikiPage page, Map<String, String> infobox) {
        if (infobox.containsKey("список серий") || infobox.containsKey("список эпизодов")) {
            return true;
        }
        String title = page.getTitle();
        if (title != null) {
            String lower = title.toLowerCase(Locale.ROOT);
            return lower.startsWith("список эпизодов") || lower.startsWith("список серий");
        }
        String content = page.getContent();
        if (content != null) {
            String lower = content.toLowerCase(Locale.ROOT);
            return lower.contains("{{мультсериал") || lower.contains("{{телесериал");
        }
        return false;
    }
}