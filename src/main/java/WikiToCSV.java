import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import ru.java.fun.wiki.WikiTemplate;
import ru.java.fun.wiki.WikiText;

public class WikiToCSV {

    public static void main(String[] args) throws IOException {
        String wiki = Files.readString(Path.of("wiki.txt"));
        try(PrintWriter writer = new PrintWriter(System.out)) {
            toCSV(writer, wiki, "\t");
        }
    }

    private static final List<Map.Entry<String, String>> columns = List.of(
            Map.entry("Episode id", "EpisodeNumber2"),
            Map.entry("Episode name", "Title"),
            Map.entry("Original episode name", "AltTitle"),
            Map.entry("Premiere dd MMMMM yyyy", "OriginalAirDate"),
            Map.entry("Description", "ShortSummary")
    );

    public static void toCSV(PrintWriter writer, String wiki, String delimiter) {
        var header = columns.stream()
                .map(Map.Entry::getKey)
                .collect(Collectors.joining(delimiter));
        writer.println(header);
        for (String content : WikiText.templates(wiki)) {
            WikiTemplate template = WikiTemplate.parse(content);
            String name = template.getName();
            if (name == null || !name.startsWith("Episode list")) {
                // only English-style "Episode list" templates (same rule as before)
                continue;
            }
            var csv = columns.stream()
                    .map(c -> cleanOrEmpty(template.getNamed(c.getValue())))
                    .collect(Collectors.joining(delimiter));
            writer.println(csv);
        }
    }

    public static String clear(String line) {
        return cleanOrEmpty(line);
    }

    private static String cleanOrEmpty(String value) {
        String cleaned = WikiText.clean(value);
        return cleaned == null ? "" : cleaned;
    }
}
