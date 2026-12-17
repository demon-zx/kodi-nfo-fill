package ru.java.fun.wiki;

import java.util.ArrayList;
import java.util.List;

/**
 * Scanner and cleaner for MediaWiki wikitext.
 *
 * <p>Pure functions, no network access: given a string of wikitext, finds
 * balanced {@code {{...}}} regions and turns values into readable text.
 *
 * <p>Scanning is depth-aware: nested {@code {{...}}}, {@code [[...]]} links,
 * {@code <ref>...</ref>} blocks, {@code <!-- ... -->} comments and {@code <nowiki>...</nowiki>}
 * regions are treated as opaque, so their contents never break the counter.
 */
public final class WikiText {

    private WikiText() {
    }

    /**
     * Returns the inner content of every balanced top-level {@code {{...}}} region,
     * in order of appearance. Nested templates keep their raw content.
     *
     * <p>Regions inside {@code <nowiki>...</nowiki>} or {@code <!-- ... -->} comments
     * are ignored. An unbalanced trailing {@code {{...}}} is ignored as well.
     */
    public static List<String> templates(String text) {
        List<String> result = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return result;
        }
        int i = 0;
        int n = text.length();
        while (i < n) {
            if (isCommentAt(text, i)) {
                i = skipComment(text, i);
                continue;
            }
            if (isNowikiAt(text, i)) {
                i = skipNowiki(text, i);
                continue;
            }
            if (startsWith(text, i, "{{")) {
                int end = findTemplateEnd(text, i);
                if (end < 0) {
                    break;
                }
                result.add(text.substring(i + 2, end));
                i = end + 2;
                continue;
            }
            i++;
        }
        return result;
    }

    /**
     * Returns the index of the first top-level {@code {{...}}}, or -1 if there is none.
     *
     * <p>Regions inside {@code <nowiki>...</nowiki>} or {@code <!-- ... -->} comments
     * are skipped, as in {@link #templates(String)}. Unlike {@link #findTemplateEnd(String, int)},
     * which returns the position of the closing braces, this returns the position where
     * the first template starts — useful for taking the text <em>before</em> the first template.
     */
    public static int firstTemplateStart(String text) {
        if (text == null || text.isEmpty()) {
            return -1;
        }
        int i = 0;
        int n = text.length();
        while (i < n) {
            if (isCommentAt(text, i)) {
                i = skipComment(text, i);
                continue;
            }
            if (isNowikiAt(text, i)) {
                i = skipNowiki(text, i);
                continue;
            }
            if (startsWith(text, i, "{{")) {
                return i;
            }
            i++;
        }
        return -1;
    }

    /**
     * Returns the titles of all page-content transclusions {@code {{:PageName}}} in the
     * text, in order of first appearance, without duplicates.
     *
     * <p>A leading colon in a template name means MediaWiki transcludes the whole page
     * content rather than a template (e.g. a season article transcluded into an episode
     * list). Regions inside {@code <nowiki>...</nowiki>} or {@code <!-- ... -->}
     * comments are ignored, as in {@link #templates(String)}.
     */
    public static List<String> pageTransclusions(String text) {
        List<String> result = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return result;
        }
        for (String content : templates(text)) {
            WikiTemplate template = WikiTemplate.parse(content);
            String name = template.getName();
            if (name == null || !name.startsWith(":")) {
                continue;
            }
            String title = name.substring(1).trim();
            if (!title.isEmpty() && !result.contains(title)) {
                result.add(title);
            }
        }
        return result;
    }

    /**
     * Returns the inner content of every balanced top-level {@code [[...]]} link,
     * in order of appearance.
     *
     * <p>Links inside {@code <nowiki>...</nowiki>}, {@code <!-- ... -->} comments and
     * {@code <ref>...</ref>} blocks are ignored. An unbalanced trailing link is ignored.
     */
    public static List<String> links(String text) {
        List<String> result = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return result;
        }
        int i = 0;
        int n = text.length();
        while (i < n) {
            if (isCommentAt(text, i)) {
                i = skipComment(text, i);
                continue;
            }
            if (isNowikiAt(text, i)) {
                i = skipNowiki(text, i);
                continue;
            }
            if (isRefAt(text, i)) {
                i = skipRef(text, i);
                continue;
            }
            if (startsWith(text, i, "[[")) {
                int close = text.indexOf("]]", i + 2);
                if (close < 0) {
                    break;
                }
                result.add(text.substring(i + 2, close));
                i = close + 2;
                continue;
            }
            i++;
        }
        return result;
    }

    /**
     * Cleans a wikitext value into readable text:
     * <ul>
     *   <li>{@code <ref ...>...</ref>}, {@code <ref .../>} and {@code <!-- ... -->} are removed;</li>
     *   <li>{@code {{lang-xx|...}}}, {@code {{lang|xx|...}}}, {@code {{nowrap|...}}} and
     *   {@code {{nowiki|...}}} render as their inner content;</li>
     *   <li>{@code {{нп3|Рус|...}}} renders as its first parameter;</li>
     *   <li>{@code {{N/A}}} and {@code {{n/a}}} render as nothing (the whole value becomes {@code null}
     *   if nothing else remains);</li>
     *   <li>{@code {{efn|...}}} and {@code {{ref+|...}}} render as nothing;</li>
     *   <li>{@code {{н.в.}}} renders as «настоящее время»;</li>
     *   <li>{@code {{!}}} renders as a literal pipe;</li>
     *   <li>unknown templates are kept as-is;</li>
     *   <li>{@code [[A|B]]} renders as {@code B}, {@code [[B]]} renders as {@code B};
     *   {@code [[Файл:...]]}, {@code [[File:...]]} and {@code [[Категория:...]]} are removed;</li>
     *   <li>{@code '''}/{@code ''}, <code>&lt;br&gt;</code>, <code>&lt;small&gt;</code> and
     *   <code>&lt;center&gt;</code> are removed (inner content is kept); external links
     *   <code>[http://... text]</code> render as the text (or nothing, if there is none);</li>
     *   <li>HTML entities are unescaped (e.g. {@code &nbsp;}, {@code &#124;});</li>
     *   <li>{@code <nowiki>...</nowiki>} regions are not scanned for templates/links —
     *   their inner content is emitted</li>
     * </ul>
     *
     * @return the cleaned text, or {@code null} if nothing usable remains
     */
    public static String clean(String value) {
        if (value == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        int i = 0;
        int n = value.length();
        while (i < n) {
            if (isCommentAt(value, i)) {
                i = skipComment(value, i);
                continue;
            }
            if (isNowikiAt(value, i)) {
                int gt = value.indexOf('>', i);
                int contentStart = gt < 0 ? i : gt + 1;
                int closeIdx = value.toLowerCase().indexOf("</nowiki>", contentStart);
                if (closeIdx < 0) {
                    // unterminated <nowiki> — keep the rest as-is
                    sb.append(value, contentStart, value.length());
                    i = value.length();
                } else {
                    sb.append(value, contentStart, closeIdx);
                    i = closeIdx + "</nowiki>".length();
                }
                continue;
            }
            if (isRefAt(value, i)) {
                i = skipRef(value, i);
                continue;
            }
            if (startsWith(value, i, "{{")) {
                int end = findTemplateEnd(value, i);
                if (end < 0) {
                    // unbalanced — keep the rest as-is
                    sb.append(value, i, n);
                    i = n;
                    break;
                }
                String replacement = expandTemplate(value.substring(i + 2, end));
                if (replacement != null) {
                    sb.append(replacement);
                }
                i = end + 2;
                continue;
            }
            if (startsWith(value, i, "[[")) {
                int end = skipLink(value, i);
                String link = value.substring(i + 2, end - 2);
                String replacement = expandWikiLink(link);
                if (replacement != null) {
                    sb.append(replacement);
                }
                i = end;
                continue;
            }
            if (value.charAt(i) == '[') {
                int end = findExternalLinkEnd(value, i);
                if (end >= 0) {
                    String replacement = expandExternalLink(value.substring(i + 1, end - 1));
                    if (replacement != null) {
                        sb.append(replacement);
                    }
                    i = end;
                    continue;
                }
            }
            sb.append(value.charAt(i));
            i++;
        }
        String result = sb.toString();
        result = removeInlineMarkup(result);
        result = result.replace("&nbsp;", " ");
        result = unescapeHtml4(result);
        result = result.replace('\u00A0', ' ');
        result = collapseWhitespace(result).trim();
        return result.isEmpty() ? null : result;
    }

    static String expandTemplate(String content) {
        WikiTemplate template = WikiTemplate.parse(content);
        String name = template.getName();
        if (name == null || name.isEmpty()) {
            return null;
        }
        String lower = name.toLowerCase();
        if ("!".equals(lower)) {
            return "|";
        }
        if ("n/a".equals(lower)) {
            return null;
        }
        if ("efn".equals(lower) || "ref+".equals(lower)) {
            return null;
        }
        if ("н.в.".equals(lower)) {
            return "настоящее время";
        }
        if (isLang(lower)) {
            return cleanParam(template, lower.equals("lang") ? 2 : 1);
        }
        if ("nowrap".equals(lower) || "nowiki".equals(lower)) {
            return cleanParam(template, 1);
        }
        if ("нп3".equals(lower)) {
            return cleanParam(template, 1);
        }
        return "{{" + content + "}}";
    }

    private static boolean isLang(String lowerName) {
        return "lang".equals(lowerName) || lowerName.startsWith("lang-");
    }

    private static String cleanParam(WikiTemplate template, int index) {
        String value = template.getPositional(index);
        if (value == null && index == 2) {
            // defensive: {{lang|en|...}} with a missing inner parameter
            value = template.getPositional(1);
        }
        if (value == null || value.isEmpty()) {
            return null;
        }
        return clean(value);
    }

    // --- link expansion ---

    private static String expandWikiLink(String link) {
        int pipe = findTopLevelPipe(link);
        String text = pipe < 0 ? link : link.substring(pipe + 1);
        String target = pipe < 0 ? link : link.substring(0, pipe);
        String lower = target.trim().toLowerCase();
        if (lower.startsWith("файл:") || lower.startsWith("file:") || lower.startsWith("категория:")) {
            return null;
        }
        return clean(text);
    }

    private static String expandExternalLink(String link) {
        int space = findExternalLinkTextStart(link);
        if (space < 0) {
            return null;   // bare URL — drop
        }
        return clean(link.substring(space));
    }

    // --- plain-text post-processing ---

    private static String removeInlineMarkup(String text) {
        text = text.replaceAll("<br\\s*/?>", " ");
        text = text.replaceAll("</?(?:small|center)\\s*>", "");
        text = text.replaceAll("'''", "").replaceAll("''", "");
        return text;
    }

    private static String unescapeHtml4(String text) {
        return org.apache.commons.text.StringEscapeUtils.unescapeHtml4(text);
    }

    private static String collapseWhitespace(String text) {
        return text.replaceAll("\\s+", " ");
    }

    private static int findTopLevelPipe(String text) {
        // find a top-level '|' inside a link's raw content
        int i = 0;
        int n = text.length();
        while (i < n) {
            if (isCommentAt(text, i)) {
                i = skipComment(text, i);
                continue;
            }
            if (isNowikiAt(text, i)) {
                i = skipNowiki(text, i);
                continue;
            }
            if (isRefAt(text, i)) {
                i = skipRef(text, i);
                continue;
            }
            if (startsWith(text, i, "{{")) {
                int end = findTemplateEnd(text, i);
                if (end < 0) {
                    return -1;
                }
                i = end + 2;
                continue;
            }
            if (startsWith(text, i, "[[")) {
                i = skipLink(text, i);
                continue;
            }
            if (text.charAt(i) == '|') {
                return i;
            }
            i++;
        }
        return -1;
    }

    private static int findExternalLinkTextStart(String link) {
        // external link: [url text] — the text starts after the first whitespace following the URL token
        int i = 0;
        int n = link.length();
        while (i < n && !Character.isWhitespace(link.charAt(i))) {
            if (link.charAt(i) == ']') {
                return -1;
            }
            i++;
        }
        return i >= n ? -1 : i;
    }

    // --- scanning primitives (shared with WikiTemplate) ---

    static boolean isCommentAt(String text, int i) {
        return startsWith(text, i, "<!--");
    }

    static boolean isNowikiAt(String text, int i) {
        if (!startsWith(text, i, "<nowiki")) {
            return false;
        }
        int next = i + "<nowiki".length();
        return next >= text.length() || isTagBoundary(text.charAt(next));
    }

    static boolean isRefAt(String text, int i) {
        if (!startsWith(text, i, "<ref")) {
            return false;
        }
        int next = i + "<ref".length();
        return next >= text.length() || isTagBoundary(text.charAt(next));
    }

    private static boolean isTagBoundary(char c) {
        return c == '>' || c == '/' || Character.isWhitespace(c);
    }

    static boolean startsWith(String text, int i, String needle) {
        return i + needle.length() <= text.length()
                && text.regionMatches(true, i, needle, 0, needle.length());
    }

    static int skipComment(String text, int start) {
        int close = text.toLowerCase().indexOf("-->", start + 4);
        return close < 0 ? text.length() : close + 3;
    }

    static int skipNowiki(String text, int start) {
        int gt = text.indexOf('>', start);
        if (gt < 0) {
            return text.length();
        }
        int close = text.toLowerCase().indexOf("</nowiki>", gt + 1);
        return close < 0 ? text.length() : close + "</nowiki>".length();
    }

    static int skipRef(String text, int start) {
        int end = text.indexOf('>', start);
        if (end < 0) {
            return text.length();
        }
        // self-closing tag: <ref ... />
        if (text.charAt(end - 1) == '/') {
            return end + 1;
        }
        int close = text.toLowerCase().indexOf("</ref>", end + 1);
        return close < 0 ? text.length() : close + "</ref>".length();
    }

    static int skipLink(String text, int start) {
        int close = text.indexOf("]]", start + 2);
        return close < 0 ? text.length() : close + 2;
    }

    public static int findTemplateEnd(String text, int start) {
        int depth = 0;
        int i = start;
        int n = text.length();
        while (i < n) {
            if (isCommentAt(text, i)) {
                i = skipComment(text, i);
                continue;
            }
            if (isNowikiAt(text, i)) {
                i = skipNowiki(text, i);
                continue;
            }
            if (isRefAt(text, i)) {
                i = skipRef(text, i);
                continue;
            }
            if (startsWith(text, i, "[[")) {
                i = skipLink(text, i);
                continue;
            }
            if (startsWith(text, i, "{{")) {
                depth++;
                i += 2;
                continue;
            }
            if (text.startsWith("}}", i)) {
                depth--;
                if (depth == 0) {
                    return i;
                }
                i += 2;
                continue;
            }
            i++;
        }
        return -1;
    }

    static int findExternalLinkEnd(String text, int start) {
        // scan for the closing ']' that belongs to this external link
        int i = start + 1;
        int n = text.length();
        while (i < n) {
            if (text.charAt(i) == '[' && i + 1 < n && text.charAt(i + 1) == '[') {
                // nested [[...]] inside an external link — skip it
                i = skipLink(text, i);
                continue;
            }
            if (text.charAt(i) == ']') {
                return i + 1;
            }
            i++;
        }
        return -1;
    }

    /**
     * Splits {@code content} on top-level {@code |} characters, ignoring pipes inside
     * nested {@code {{...}}}, {@code [[...]]}, {@code <ref>...</ref>} blocks, comments
     * and {@code <nowiki>...</nowiki>} regions.
     *
     * @return the raw chunks, trimmed, in order of appearance (empty chunks preserved)
     */
    static List<String> splitTopLevel(String content) {
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int i = 0;
        int n = content.length();
        while (i < n) {
            if (isCommentAt(content, i)) {
                int end = skipComment(content, i);
                current.append(content, i, end);
                i = end;
                continue;
            }
            if (isNowikiAt(content, i)) {
                int end = skipNowiki(content, i);
                current.append(content, i, end);
                i = end;
                continue;
            }
            if (isRefAt(content, i)) {
                int end = skipRef(content, i);
                current.append(content, i, end);
                i = end;
                continue;
            }
            if (startsWith(content, i, "{{")) {
                int end = findTemplateEnd(content, i);
                if (end < 0) {
                    current.append(content, i, n);
                    i = n;
                    continue;
                }
                current.append(content, i, end + 2);
                i = end + 2;
                continue;
            }
            if (startsWith(content, i, "[[")) {
                int end = skipLink(content, i);
                current.append(content, i, end);
                i = end;
                continue;
            }
            char c = content.charAt(i);
            if (c == '|') {
                chunks.add(current.toString().trim());
                current.setLength(0);
                i++;
                continue;
            }
            current.append(c);
            i++;
        }
        chunks.add(current.toString().trim());
        return chunks;
    }

    /**
     * Finds the first {@code =} at the top level of {@code text} (outside nested
     * templates, links, refs, comments and nowiki regions), or -1 if there is none.
     */
    static int findTopLevelEquals(String text) {
        int i = 0;
        int n = text.length();
        while (i < n) {
            if (isCommentAt(text, i)) {
                i = skipComment(text, i);
                continue;
            }
            if (isNowikiAt(text, i)) {
                i = skipNowiki(text, i);
                continue;
            }
            if (isRefAt(text, i)) {
                i = skipRef(text, i);
                continue;
            }
            if (startsWith(text, i, "{{")) {
                int end = findTemplateEnd(text, i);
                if (end < 0) {
                    return -1;
                }
                i = end + 2;
                continue;
            }
            if (startsWith(text, i, "[[")) {
                i = skipLink(text, i);
                continue;
            }
            if (text.charAt(i) == '=') {
                return i;
            }
            i++;
        }
        return -1;
    }
}
