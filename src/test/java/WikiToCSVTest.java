import java.io.StringWriter;
import java.io.PrintWriter;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class WikiToCSVTest {

    @Test
    void writesOnlyEpisodeListRows() {
        String wiki = "{{Episode list\n" +
                "|Title = Пилот\n" +
                "|AltTitle = [[Death Has a Shadow]]\n" +
                "|OriginalAirDate = 31 января 1999\n" +
                "|ShortSummary = текст <ref>{{cite web|url=x}}</ref>\n" +
                "|EpisodeNumber2 = 1\n" +
                "}}\n" +
                "{{Список серий/sublist\n" +
                "|Title = Смерть имеет тень\n" +
                "}}\n";

        StringWriter sw = new StringWriter();
        try (PrintWriter writer = new PrintWriter(sw)) {
            WikiToCSV.toCSV(writer, wiki, "\t");
        }

        String[] lines = sw.toString().trim().split("\r?\n");
        Assertions.assertEquals(2, lines.length);
        Assertions.assertEquals("Episode id\tEpisode name\tOriginal episode name\tPremiere dd MMMMM yyyy\tDescription", lines[0]);
        Assertions.assertEquals("1\tПилот\tDeath Has a Shadow\t31 января 1999\tтекст", lines[1]);
    }

    @Test
    void clearIsThinWrapperOverWikitextClean() {
        Assertions.assertEquals("текст", WikiToCSV.clear("'''текст'''"));
        Assertions.assertEquals("", WikiToCSV.clear(null));
    }
}
