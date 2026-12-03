package ru.java.fun.wiki;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import ru.java.fun.service.Logger;
import ru.java.fun.service.model.Episode;
import ru.java.fun.service.model.Season;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class EpisodeListParserTest {

    private static final Logger SILENT = new Logger() {
        @Override
        public void println(Level level, Object line) {
        }

        @Override
        public void println(Level level, String line) {
        }

        @Override
        public void printf(Level level, String format, Object... args) {
        }
    };

    @Test
    void parsesPilotAsSeasonZero() throws IOException {
        List<Season> seasons = parseFixture();

        Season pilot = seasons.get(0);
        Assertions.assertEquals(0, pilot.getNumber());
        Assertions.assertEquals(1, pilot.getEpisodes().size());

        Episode episode = pilot.getEpisodes().get(0);
        Assertions.assertEquals("Пилот", episode.getTitle());
        Assertions.assertEquals("Pilot", episode.getOriginalTitle());
        // «1998» — только год производства, а не дата эфира
        Assertions.assertNull(episode.getPremiere());
    }

    @Test
    void parsesSeasonsByHeadings() throws IOException {
        List<Season> seasons = parseFixture();

        Assertions.assertEquals(List.of(0, 1, 2), numbers(seasons));

        Season season1 = seasons.get(1);
        Assertions.assertEquals(3, season1.getEpisodes().size());
        Episode first = season1.getEpisodes().get(0);
        Assertions.assertEquals(1, first.getNumber());
        Assertions.assertEquals("Смерть имеет тень", first.getTitle());
        Assertions.assertEquals("Death Has a Shadow", first.getOriginalTitle());
        Assertions.assertEquals(LocalDate.of(1999, 1, 31), first.getPremiere().toLocalDate());

        Season season2 = seasons.get(2);
        Assertions.assertEquals(1, season2.getEpisodes().size());
        Assertions.assertEquals(1, season2.getEpisodes().get(0).getNumber());
    }

    @Test
    void cleansNestedRefsAndLinks() throws IOException {
        List<Season> seasons = parseFixture();

        Episode pilot = seasons.get(0).getEpisodes().get(0);
        Assertions.assertNotNull(pilot.getDescription());
        Assertions.assertFalse(pilot.getDescription().contains("<ref"));
        Assertions.assertFalse(pilot.getDescription().contains("cite web"));

        Episode first = seasons.get(1).getEpisodes().get(0);
        Assertions.assertTrue(first.getDescription().contains("Питер"));
        Assertions.assertFalse(first.getDescription().contains("[["));
    }

    @Test
    void sortsSeasonsAndEpisodes() {
        String wikitext = "=== Сезон 2 ===\n"
                + "{{Список серий/sublist|X|Title=Second|EpisodeNumber2=2|OriginalAirDate=2 января 2000}}\n"
                + "{{Список серий/sublist|X|Title=First|EpisodeNumber2=1|OriginalAirDate=1 января 2000}}\n"
                + "=== Сезон 1 ===\n"
                + "{{Список серий/sublist|X|Title=One|EpisodeNumber2=1}}";

        List<Season> seasons = EpisodeListParser.parse(wikitext, SILENT);

        Assertions.assertEquals(List.of(1, 2), numbers(seasons));
        Assertions.assertEquals("First", seasons.get(1).getEpisodes().get(0).getTitle());
    }

    @Test
    void fallsBackToSequentialNumber() {
        String wikitext = "=== Сезон 1 ===\n"
                + "{{Список серий/sublist|X|Title=A}}\n"
                + "{{Список серий/sublist|X|Title=B}}";

        List<Season> seasons = EpisodeListParser.parse(wikitext, SILENT);

        Assertions.assertEquals(1, seasons.get(0).getEpisodes().get(0).getNumber());
        Assertions.assertEquals(2, seasons.get(0).getEpisodes().get(1).getNumber());
    }

    @Test
    void ignoresHeaderFooterAndRowsWithoutTitle() {
        String wikitext = "=== Сезон 1 ===\n"
                + "{{Таблица эпизодов/шапка}}\n"
                + "{{Список серий/sublist|X|EpisodeNumber2=1}}\n"
                + "{{Список серий/sublist|X|Title=Good|EpisodeNumber2=2}}\n"
                + "{{Таблица эпизодов/конец}}";

        List<Season> seasons = EpisodeListParser.parse(wikitext, SILENT);

        Assertions.assertEquals(1, seasons.size());
        Assertions.assertEquals(1, seasons.get(0).getEpisodes().size());
        Assertions.assertEquals("Good", seasons.get(0).getEpisodes().get(0).getTitle());
    }

    @Test
    void parsesEpisodesNestedInWrapperTemplate() {
        // структура страницы сезона «Гриффины (10-й сезон)»: эпизоды вложены в
        // {{Episode table|…|episodes=…}} и используют шаблон {{Episode list/sublist}}
        String wikitext = "=== Сезон 10 (2011—2012) ===\n"
                + "<onlyinclude>{{Episode table |background=#9CD298 |overall=5 |episodes=\n"
                + "{{Episode list/sublist|Список эпизодов мультсериала «Гриффины»\n"
                + " |EpisodeNumber   = 166\n"
                + " |EpisodeNumber2  = 1\n"
                + " |Title           = В напряжённый воздух\n"
                + " |OriginalAirDate = 30 сентября 2012\n"
                + "}}\n"
                + "{{Episode list/sublist|Список эпизодов мультсериала «Гриффины»\n"
                + " |EpisodeNumber   = 167\n"
                + " |EpisodeNumber2  = 2\n"
                + " |Title           = Рейтинговый парень\n"
                + "}}\n"
                + "}}</onlyinclude>";

        List<Season> seasons = EpisodeListParser.parse(wikitext, SILENT);

        Assertions.assertEquals(1, seasons.size());
        Assertions.assertEquals(10, seasons.get(0).getNumber());
        List<Episode> episodes = seasons.get(0).getEpisodes();
        Assertions.assertEquals(2, episodes.size());
        Assertions.assertEquals(1, episodes.get(0).getNumber());
        Assertions.assertEquals("В напряжённый воздух", episodes.get(0).getTitle());
        Assertions.assertEquals(LocalDate.of(2012, 9, 30), episodes.get(0).getPremiere().toLocalDate());
        Assertions.assertEquals(2, episodes.get(1).getNumber());
        Assertions.assertEquals("Рейтинговый парень", episodes.get(1).getTitle());
    }

    @Test
    void swapsTitleAndOriginalTitleOnSeasonPages() {
        // на страницах сезонов ruwiki Title — оригинал, AltTitle — русское название
        String wikitext = "=== Сезон 10 ===\n"
                + "{{Episode list/sublist|X|Title=[[Lottery Fever]]|AltTitle=Лотерейная лихорадка"
                + "|EpisodeNumber2=1}}\n"
                + "{{Episode list/sublist|X|Title=В напряжённый воздух|AltTitle=[[Into Fat Air]]"
                + "|EpisodeNumber2=2}}";

        List<Season> seasons = EpisodeListParser.parse(wikitext, SILENT);

        List<Episode> episodes = seasons.get(0).getEpisodes();
        Assertions.assertEquals("Лотерейная лихорадка", episodes.get(0).getTitle());
        Assertions.assertEquals("Lottery Fever", episodes.get(0).getOriginalTitle());
        // прямая страница списка (Title — русское) не меняется
        Assertions.assertEquals("В напряжённый воздух", episodes.get(1).getTitle());
        Assertions.assertEquals("Into Fat Air", episodes.get(1).getOriginalTitle());
    }

    @Test
    void parsesEpisodeListTemplate() {
        String wikitext = "=== Пилот (1998) ===\n"
                + "{{Episode list\n"
                + "|Title           = Пилот\n"
                + "|AltTitle        = [[Death Has a Shadow|Pilot]]\n"
                + "|OriginalAirDate = 1998\n"
                + "}}";

        List<Season> seasons = EpisodeListParser.parse(wikitext, SILENT);

        Assertions.assertEquals(1, seasons.size());
        Assertions.assertEquals(0, seasons.get(0).getNumber());
        Episode episode = seasons.get(0).getEpisodes().get(0);
        Assertions.assertEquals("Пилот", episode.getTitle());
        Assertions.assertEquals("Pilot", episode.getOriginalTitle());
        Assertions.assertNull(episode.getPremiere());
    }

    @Test
    void parsesTemplateDates() {
        String wikitext = "=== Сезон 1 ===\n"
                + "{{Список серий/sublist|X|Title=A|EpisodeNumber2=1"
                + "|OriginalAirDate={{Start date|1999|1|31}}}}\n"
                + "{{Список серий/sublist|X|Title=B|EpisodeNumber2=2"
                + "|OriginalAirDate={{Date|1|2|1999|4}}}}";

        List<Season> seasons = EpisodeListParser.parse(wikitext, SILENT);

        List<Episode> episodes = seasons.get(0).getEpisodes();
        Assertions.assertEquals(LocalDate.of(1999, 1, 31), episodes.get(0).getPremiere().toLocalDate());
        Assertions.assertEquals(LocalDate.of(1999, 2, 1), episodes.get(1).getPremiere().toLocalDate());
    }

    @Test
    void noHeadingsDefaultsToSeasonOneAndWarns() {
        List<String> info = new ArrayList<>();
        Logger capturing = new Logger() {
            @Override
            public void println(Level level, Object line) {
                if (level == Level.INFO) {
                    info.add(String.valueOf(line));
                }
            }

            @Override
            public void println(Level level, String line) {
                if (level == Level.INFO) {
                    info.add(line);
                }
            }

            @Override
            public void printf(Level level, String format, Object... args) {
            }
        };

        List<Season> seasons = EpisodeListParser.parse(
                "{{Episode list|Title=Pilot|OriginalAirDate=1998}}",
                capturing
        );

        Assertions.assertEquals(1, seasons.size());
        Assertions.assertEquals(1, seasons.get(0).getNumber());
        Assertions.assertFalse(info.isEmpty());
    }

    @Test
    void emptyInputReturnsEmptyList() {
        Assertions.assertTrue(EpisodeListParser.parse(null, SILENT).isEmpty());
        Assertions.assertTrue(EpisodeListParser.parse("", SILENT).isEmpty());
        Assertions.assertTrue(EpisodeListParser.parse("   ", SILENT).isEmpty());
    }

    private static List<Season> parseFixture() throws IOException {
        return EpisodeListParser.parse(readFixture(), SILENT);
    }

    private static String readFixture() throws IOException {
        try (InputStream is = EpisodeListParserTest.class
                .getResourceAsStream("/wiki/family-guy-episodes.wikitext")) {
            Assertions.assertNotNull(is, "fixture not found");
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static List<Integer> numbers(List<Season> seasons) {
        return seasons.stream()
                .map(Season::getNumber)
                .collect(Collectors.toList());
    }
}
