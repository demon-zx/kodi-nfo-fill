package ru.java.fun.wiki;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Parser of the first media infobox on a wiki page.
 *
 * <p>Recognized infoboxes: {@code {{Мультсериал}}}, {@code {{Телесериал}}} and
 * {@code {{Фильм}}}. The named parameters are returned with lower-case keys; values are
 * kept raw (not cleaned), so nested templates and links remain available to the mapper.
 */
public final class InfoboxParser {

    private static final List<String> INFOBOX_NAMES = List.of("мультсериал", "телесериал", "фильм");

    private InfoboxParser() {
    }

    /**
     * @param wikitext the page content; may be null
     * @return the named parameters of the first infobox, or an empty map if there is none
     */
    public static Map<String, String> parse(String wikitext) {
        if (wikitext == null || wikitext.isBlank()) {
            return Map.of();
        }
        for (String content : WikiText.templates(wikitext)) {
            WikiTemplate template = WikiTemplate.parse(content);
            String name = template.getName();
            if (name != null && INFOBOX_NAMES.contains(name.trim().toLowerCase(Locale.ROOT))) {
                return template.namedParameters();
            }
        }
        return Map.of();
    }
}
