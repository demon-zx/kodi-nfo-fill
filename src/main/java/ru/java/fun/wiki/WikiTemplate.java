package ru.java.fun.wiki;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parsed wiki template: a name, positional parameters (by index) and named parameters.
 *
 * <p>Parsing rules (MediaWiki-ish):
 * <ul>
 *   <li>the content is split on top-level {@code |} only — pipes inside nested
 *   {@code {{...}}}, {@code [[...]]}, {@code <ref>...</ref>} blocks, comments and nowiki
 *   regions do not split;</li>
 *   <li>the first chunk is the template name;</li>
 *   <li>the remaining chunks are split into a key and a value on the first top-level
 *   {@code =}; a chunk without {@code =} is positional;</li>
 *   <li>nested templates are kept raw — they are neither split nor cleaned here.</li>
 * </ul>
 */
public final class WikiTemplate {

    private final String name;
    private final List<String> positional;
    private final Map<String, String> named;

    private WikiTemplate(String name, List<String> positional, Map<String, String> named) {
        this.name = name;
        this.positional = positional;
        this.named = named;
    }

    /**
     * Parses the inner content of a {@code {{...}}} region (without the outer braces).
     *
     * @param content the raw template body; may be empty
     * @return the parsed template
     */
    public static WikiTemplate parse(String content) {
        if (content == null || content.isBlank()) {
            return new WikiTemplate(null, Collections.emptyList(), Collections.emptyMap());
        }
        List<String> chunks = WikiText.splitTopLevel(content);
        String name = chunks.isEmpty() ? null : chunks.get(0).trim();
        if (name != null && name.isEmpty()) {
            name = null;
        }
        List<String> positional = new ArrayList<>();
        Map<String, String> named = new LinkedHashMap<>();
        for (int i = 1; i < chunks.size(); i++) {
            String chunk = chunks.get(i);
            if (chunk.isEmpty()) {
                // explicit empty parameter (e.g. {{a||b}})
                positional.add("");
                continue;
            }
            int eq = WikiText.findTopLevelEquals(chunk);
            if (eq < 0) {
                positional.add(chunk);
            } else {
                String key = chunk.substring(0, eq).trim().toLowerCase();
                String value = chunk.substring(eq + 1).trim();
                if (!key.isEmpty()) {
                    named.put(key, value);
                } else {
                    positional.add(value);
                }
            }
        }
        return new WikiTemplate(name, positional, named);
    }

    /**
     * The template name, trimmed and lower-case in comparisons (raw as written), or null.
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the positional parameter at the given 1-based index, or null if it does
     * not exist. Empty parameters return an empty string.
     */
    public String getPositional(int index) {
        if (index < 1 || index > positional.size()) {
            return null;
        }
        return positional.get(index - 1);
    }

    /**
     * Returns the named parameter value (keys are case-insensitive), or null if absent.
     */
    public String getNamed(String key) {
        if (key == null) {
            return null;
        }
        return named.get(key.toLowerCase());
    }

    public boolean hasNamed(String key) {
        if (key == null) {
            return false;
        }
        return named.containsKey(key.toLowerCase());
    }

    /**
     * Returns all named parameters (keys are lower-case) as an unmodifiable map.
     */
    public Map<String, String> namedParameters() {
        return Collections.unmodifiableMap(named);
    }

    /** Number of positional parameters (0 for all-named templates). */
    public int positionalCount() {
        return positional.size();
    }

    @Override
    public String toString() {
        return "WikiTemplate{" + name + ", positional=" + positional + ", named=" + named + "}";
    }
}
