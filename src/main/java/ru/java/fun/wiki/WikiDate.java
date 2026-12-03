package ru.java.fun.wiki;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

import ru.java.fun.service.Logger;

/**
 * Parser of Russian wiki dates into {@link LocalDate}.
 *
 * <p>Accepted formats:
 * <ul>
 *   <li>{@code {{Start date|1999|1|31}}} — year, month, day;</li>
 *   <li>{@code {{Date|31|1|1999|4}}} — day, month, year (extra parameters ignored);</li>
 *   <li>{@code d MMMM yyyy} (Russian long month), {@code d MMM yyyy} (Russian short month);</li>
 *   <li>{@code dd.MM.yyyy};</li>
 *   <li>ISO {@code yyyy-MM-dd};</li>
 * </ul>
 *
 * <p>A bare year ({@code 1998}) is intentionally NOT parsed — it is a production date,
 * not an airdate, so {@link #parse} returns {@code null} and logs at DEBUG.
 *
 * <p>Pure function: no network access, never throws.
 */
public final class WikiDate {

    private static final Locale RU = new Locale("ru");

    private WikiDate() {
    }

    /**
     * @param text the raw date text (already cleaned/trimmed is not required)
     * @param log logger for DEBUG messages, may be null
     * @return parsed date, or null if the text is not a parseable date (bare year, unknown format)
     */
    public static LocalDate parse(String text, Logger log) {
        if (text == null) {
            return null;
        }
        String cleaned = text.trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        LocalDate fromTemplate = parseTemplate(cleaned);
        if (fromTemplate != null) {
            return fromTemplate;
        }
        for (DateTimeFormatter formatter : formatters()) {
            try {
                return LocalDate.parse(cleaned, formatter);
            } catch (DateTimeParseException ignored) {
                // try next format
            }
        }
        if (isYearOnly(cleaned)) {
            logDebug(log, "WikiDate: только год '" + cleaned + "' — пропускаем (дата производства, а не эфира)");
            return null;
        }
        logDebug(log, "WikiDate: не удалось распознать дату '" + cleaned + "'");
        return null;
    }

    private static List<DateTimeFormatter> formatters() {
        return List.of(
                DateTimeFormatter.ISO_LOCAL_DATE,
                DateTimeFormatter.ofPattern("dd.MM.yyyy"),
                DateTimeFormatter.ofPattern("d MMMM yyyy", RU),
                DateTimeFormatter.ofPattern("d MMM yyyy", RU)
        );
    }

    private static boolean isYearOnly(String text) {
        return text.length() == 4 && text.chars().allMatch(Character::isDigit);
    }

    private static LocalDate parseTemplate(String text) {
        List<String> templates = WikiText.templates(text);
        if (templates.isEmpty()) {
            return null;
        }
        WikiTemplate template = WikiTemplate.parse(templates.get(0));
        String name = template.getName();
        if (name == null) {
            return null;
        }
        String lower = name.toLowerCase();
        if ("start date".equals(lower)) {
            // {{Start date|year|month|day}}
            Integer year = toInt(template.getPositional(1));
            Integer month = toInt(template.getPositional(2));
            Integer day = toInt(template.getPositional(3));
            return makeDate(year, month, day);
        }
        if ("date".equals(lower)) {
            // {{Date|day|month|year|...}}
            Integer day = toInt(template.getPositional(1));
            Integer month = toInt(template.getPositional(2));
            Integer year = toInt(template.getPositional(3));
            return makeDate(year, month, day);
        }
        return null;
    }

    private static Integer toInt(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static LocalDate makeDate(Integer year, Integer month, Integer day) {
        if (year == null || month == null || day == null) {
            return null;
        }
        try {
            return LocalDate.of(year, month, day);
        } catch (java.time.DateTimeException ignored) {
            return null;
        }
    }

    private static void logDebug(Logger log, String message) {
        if (log == null) {
            return;
        }
        log.println(Logger.Level.DEBUG, message);
    }
}
