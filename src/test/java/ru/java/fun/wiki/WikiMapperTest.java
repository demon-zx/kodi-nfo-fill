package ru.java.fun.wiki;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import ru.java.fun.service.Logger;
import ru.java.fun.service.PrintStreamLogger;
import ru.java.fun.service.model.Movie;
import ru.java.fun.service.model.Person;
import ru.java.fun.service.model.Profession;
import ru.java.fun.wiki.dev.WikiApi;

import java.io.ByteArrayOutputStream;
import java.io.PrintWriter;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Regression tests for {@link WikiMapper} against the real «Гриффины» page shape:
 * ruwiki puts hatnote templates and the infobox <em>before</em> the lead paragraph,
 * and infobox list values carry {@code [[Фамилия, Имя|Имя Фамилия]]} links whose
 * target contains a comma.
 */
public class WikiMapperTest {

    private static final Logger LOG = new PrintStreamLogger(
            new PrintWriter(new ByteArrayOutputStream()),
            Logger.Level.INFO
    );

    @Test
    void outlineIsLeadSentenceNotHatnoteTemplate() {
        // реальная структура страницы: сначала шаблон-хатноут {{однофамильцы|…}} и
        // инфобокс, и только потом лид-абзац. outline — первое предложение лида,
        // а не «{{однофамильцы|Гриффин»
        String content = "{{однофамильцы|Гриффин}}\n"
                + "{{Мультсериал\n"
                + "| название = Гриффины\n"
                + "| роли = [[Макфарлейн, Сет|Сет Макфарлейн]]\n"
                + "}}\n"
                + "'''Гриффины''' — американский [[анимационный ситком]], созданный Сетом Макфарлейном.\n"
                + "В центре сюжета семья Гриффинов.\n"
                + "== История и создание ==\n"
                + "Сериал создан в 1999 году.\n";
        Movie movie = WikiMapper.movie(page("Гриффины", content), LOG);

        String outline = movie.getOutline();
        Assertions.assertNotNull(outline);
        Assertions.assertFalse(outline.contains("{{"), "outline не должен содержать шаблон: " + outline);
        Assertions.assertFalse(outline.contains("]]"), "outline не должен содержать разметку ссылок: " + outline);
        Assertions.assertEquals(
                "Гриффины — американский анимационный ситком, созданный Сетом Макфарлейном.",
                outline
        );
        // plot — остальная часть лида, а не весь текст статьи после лида
        Assertions.assertEquals("В центре сюжета семья Гриффинов.", movie.getPlot());
    }

    @Test
    void actorsKeepCommasInsideWikiLinks() {
        // [[Макфарлейн, Сет|Сет Макфарлейн]] — запятая внутри цели ссылки не является
        // разделителем: раньше значение резалось на «Макфарле» и «Сет|Сет Макфарлейн]]»
        String content = "{{Мультсериал|название=Гриффины"
                + "|роли=[[Макфарлейн, Сет|Сет Макфарлейн]]<br>[[Борштейн, Алекс|Алекс Борштейн]]"
                + "|студия=[[Fuzzy Door Productions]]<br>[[20th Television Animation]]"
                + "}}\n"
                + "'''Гриффины''' — американский мультсериал.\n";
        Movie movie = WikiMapper.movie(page("Гриффины", content), LOG);

        List<String> actors = movie.getStaff().stream()
                .filter(p -> p.getProfession() == Profession.ACTOR)
                .map(Person::getName)
                .collect(Collectors.toList());
        Assertions.assertEquals(List.of("Сет Макфарлейн", "Алекс Борштейн"), actors);

        List<String> studios = movie.getProductions();
        Assertions.assertEquals(List.of("Fuzzy Door Productions", "20th Television Animation"), studios);
    }

    @Test
    void realFamilyGuyPageProducesCleanOutlineAndActors() {
        // выжимка реальной страницы ruwiki «Гриффины»: хатноут + инфобокс с настоящим
        // составом (запятые внутри [[Фамилия, Имя|…]]) и лид с IPA и <ref>
        String content = "{{однофамильцы|Гриффин}}\n"
                + "{{Мультсериал\n"
                + "| название       = Гриффины\n"
                + "| оригинал названия = {{lang-en|Family Guy}}\n"
                + "| жанр           = [[взрослая анимация]]<ref>{{Cite web |title=Adult Animation}}</ref><br>[[чёрный юмор]]\n"
                + "| роли           = [[Макфарлейн, Сет|Сет Макфарлейн]]<br>[[Борштейн, Алекс|Алекс Борштейн]]<br>[[Грин, Сет|Сет Грин]]\n"
                + "| дата начала    = 31 января 1999 года\n"
                + "| дата окончания = настоящее время\n"
                + "}}\n"
                + "'''«Гри́ффины»''' ({{lang-en|Family Guy}}, <small>МФА:</small> {{IPA|[ˈfæm.(ə)l.i gaɪ]}}, ''«Семьяни́н»'') — "
                + "[[Соединённые Штаты Америки|американский]] [[анимационный ситком]] [[Взрослая анимация|для взрослых]], "
                + "созданный [[Макфарлейн, Сет|Сетом Макфарлейном]] для телекомпании [[Fox Broadcasting Company]]. "
                + "В центре сюжета типичная американская<ref>{{cite web|title=Family Guy}}</ref> семья Гриффинов.\n"
                + "== История и создание ==\n"
                + "Идея пришла Макфарлейну в колледже.\n";
        Movie movie = WikiMapper.movie(page("Гриффины", content), LOG);

        String outline = movie.getOutline();
        Assertions.assertNotNull(outline);
        // никакой wiki-разметки: ни шаблонов, ни ссылок, ни тегов
        Assertions.assertFalse(outline.contains("{{"), outline);
        Assertions.assertFalse(outline.contains("]]"), outline);
        Assertions.assertFalse(outline.contains("<"), outline);
        Assertions.assertFalse(outline.contains("однофамильцы"), outline);
        Assertions.assertTrue(outline.contains("анимационный ситком"), outline);
        Assertions.assertTrue(outline.startsWith("Гриффины") || outline.startsWith("«Гри"), outline);

        List<String> actors = movie.getStaff().stream()
                .filter(p -> p.getProfession() == Profession.ACTOR)
                .map(Person::getName)
                .collect(Collectors.toList());
        Assertions.assertEquals(List.of("Сет Макфарлейн", "Алекс Борштейн", "Сет Грин"), actors);

        // жанры: <ref> внутри значения не ломает разбор, запятая/ссылки не резвятся
        Assertions.assertEquals(List.of("взрослая анимация", "чёрный юмор"), movie.getGenres());
    }

    @Test
    void splitKeepsCommaSeparatedTopLevelItems() {
        // запятые верхнего уровня по-прежнему разделяют элементы (страны и т.п.)
        String content = "{{Мультсериал|название=Сериал|страна=США, Россия}}\n"
                + "'''Сериал''' — телесериал.\n";
        Movie movie = WikiMapper.movie(page("Сериал", content), LOG);
        Assertions.assertEquals(List.of("США", "Россия"), movie.getCountries());
    }

    private static WikiApi.WikiPage page(String title, String content) {
        return new WikiApi.WikiPage(1, title, content, null, false);
    }
}