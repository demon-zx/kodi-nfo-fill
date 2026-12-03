package ru.java.fun.wiki;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

public class WikiTextTest {

    // --- templates() ---

    @Test
    void templatesFindsBalancedTemplates() {
        String text = "до {{a|1}} и {{b|2|вложен {{c|3}}}} после";
        List<String> templates = WikiText.templates(text);
        Assertions.assertEquals(List.of("a|1", "b|2|вложен {{c|3}}"), templates);
    }

    @Test
    void templatesIgnoresNestedTemplateWithoutPipes() {
        // не ломать счётчик на {{!}} (literal pipe inside)
        String text = "{{a|x|{{!}}|y}}";
        List<String> templates = WikiText.templates(text);
        Assertions.assertEquals(List.of("a|x|{{!}}|y"), templates);
    }

    @Test
    void templatesIgnoresNowikiAndComments() {
        String text = "<nowiki>{{x}}</nowiki> <!-- {{y}} --> {{z}}";
        List<String> templates = WikiText.templates(text);
        Assertions.assertEquals(List.of("z"), templates);
    }

    @Test
    void templatesIgnoresUnbalancedTrailing() {
        String text = "{{a|1}} {{b|2";
        List<String> templates = WikiText.templates(text);
        Assertions.assertEquals(List.of("a|1"), templates);
    }

    @Test
    void templatesSkipsRefBlocks() {
        String text = "{{a|{{cite web|url=x}}}}";
        List<String> templates = WikiText.templates(text);
        Assertions.assertEquals(List.of("a|{{cite web|url=x}}"), templates);
    }

    @Test
    void templatesReturnsEmptyForEmptyOrNull() {
        Assertions.assertTrue(WikiText.templates(null).isEmpty());
        Assertions.assertTrue(WikiText.templates("").isEmpty());
    }

    // --- links() ---

    @Test
    void linksFindsBalancedLinks() {
        Assertions.assertEquals(List.of("A|B", "C"), WikiText.links("[[A|B]] и [[C]]"));
    }

    @Test
    void linksIgnoresCommentsRefsAndNowiki() {
        String text = "<!-- [[a]] --><ref>[[b]]</ref><nowiki>[[c]]</nowiki>[[d]]";
        Assertions.assertEquals(List.of("d"), WikiText.links(text));
    }

    @Test
    void linksIgnoresUnbalancedTrailing() {
        Assertions.assertEquals(List.of("a"), WikiText.links("[[a]] [[b"));
        Assertions.assertTrue(WikiText.links(null).isEmpty());
        Assertions.assertTrue(WikiText.links("").isEmpty());
    }

    // --- clean() ---

    @Test
    void cleanRemovesRefsAndComments() {
        String value = "текст<ref>{{cite web|url=x}}</ref> ещё<!-- комментарий -->";
        Assertions.assertEquals("текст ещё", WikiText.clean(value));
    }

    @Test
    void cleanRemovesSelfClosingRef() {
        String value = "текст<ref name=\"Hulu1\"/>";
        Assertions.assertEquals("текст", WikiText.clean(value));
    }

    @Test
    void cleanLangTemplates() {
        Assertions.assertEquals("Family Guy", WikiText.clean("{{lang-en|Family Guy}}"));
        Assertions.assertEquals("Family Guy", WikiText.clean("{{lang|en|Family Guy}}"));
        Assertions.assertEquals("Family Guy", WikiText.clean("{{nowrap|Family Guy}}"));
        Assertions.assertEquals("Family Guy", WikiText.clean("{{nowiki|Family Guy}}"));
    }

    @Test
    void cleanNp3Template() {
        Assertions.assertEquals("Шоу Шапелла", WikiText.clean("{{нп3|Шоу Шапелла||en|Chappelle's Show}}"));
        Assertions.assertEquals("What-a-Cartoon", WikiText.clean("{{нп3|What-a-Cartoon}}"));
    }

    @Test
    void cleanNATemplateBecomesNull() {
        Assertions.assertNull(WikiText.clean("{{N/A}}"));
        Assertions.assertNull(WikiText.clean("{{n/a}}"));
        Assertions.assertEquals("текст", WikiText.clean("текст {{N/A}}"));
    }

    @Test
    void cleanEfnAndRefPlusRemoved() {
        Assertions.assertNull(WikiText.clean("{{efn|name=\"Hulu1\"|текст}}"));
        Assertions.assertNull(WikiText.clean("{{ref+|имя}}"));
        Assertions.assertEquals("текст", WikiText.clean("текст {{ref+|имя}}"));
    }

    @Test
    void cleanNowIsNow() {
        Assertions.assertEquals("настоящее время", WikiText.clean("{{н.в.}}"));
        Assertions.assertEquals("от 2009 до настоящее время", WikiText.clean("от 2009 до {{н.в.}}"));
    }

    @Test
    void cleanLiteralPipe() {
        Assertions.assertEquals("a | b", WikiText.clean("a {{!}} b"));
    }

    @Test
    void cleanWikiLinks() {
        Assertions.assertEquals("B", WikiText.clean("[[A|B]]"));
        Assertions.assertEquals("B", WikiText.clean("[[B]]"));
        Assertions.assertNull(WikiText.clean("[[Файл:X|текст]]"));
        // Файл:/Категория: ссылки целиком удаляются (с pipe-текстом тоже)
        Assertions.assertNull(WikiText.clean("[[Файл:X]]"));
        Assertions.assertNull(WikiText.clean("[[Категория:Гриффины]]"));
        Assertions.assertEquals("абзац текст", WikiText.clean("абзац [[Категория:Гриффины|]] текст"));
    }

    @Test
    void cleanRemovesInlineMarkup() {
        Assertions.assertEquals("жирный текст", WikiText.clean("'''жирный''' текст"));
        Assertions.assertEquals("текст раз", WikiText.clean("<small>текст</small><br>раз"));
        Assertions.assertEquals("текст", WikiText.clean("<center>текст</center>"));
    }

    @Test
    void cleanExternalLinks() {
        Assertions.assertEquals("текст", WikiText.clean("[http://example.com текст]"));
        Assertions.assertNull(WikiText.clean("[http://example.com]"));
    }

    @Test
    void cleanUnescapesEntities() {
        Assertions.assertEquals("текст текст", WikiText.clean("текст&nbsp;текст"));
        Assertions.assertEquals("a|b", WikiText.clean("a&#124;b"));
    }

    @Test
    void cleanUnwrapsNowiki() {
        Assertions.assertEquals("<b>текст</b>", WikiText.clean("<nowiki><b>текст</b></nowiki>"));
        Assertions.assertEquals("x}}»", WikiText.clean("<nowiki>x}}»</nowiki>"));
    }

    @Test
    void cleanReturnsNullForEmptyInput() {
        Assertions.assertNull(WikiText.clean(null));
        Assertions.assertNull(WikiText.clean(""));
        Assertions.assertNull(WikiText.clean("   "));
        Assertions.assertNull(WikiText.clean("<!-- комментарий -->"));
    }

    // --- pageTransclusions() ---

    @Test
    void pageTransclusionsFindsPageIncludesOnly() {
        String text = "{{main|Гриффины}}\n"
                + "=== Сезон 10 (2011—2012) ===\n"
                + "{{:Гриффины (10-й сезон)}}\n"
                + "<!-- {{:Комментарий}} -->\n"
                + "{{:Гриффины (10-й сезон)}}\n"
                + "{{Список серий/sublist|X|Title=A}}";

        // дубликаты исключены, шаблоны без «:» и закомментированные игнорируются
        Assertions.assertEquals(List.of("Гриффины (10-й сезон)"), WikiText.pageTransclusions(text));
    }

    @Test
    void pageTransclusionsReturnsEmptyForPlainPage() {
        Assertions.assertEquals(List.of(), WikiText.pageTransclusions("{{main|X}} текст"));
        Assertions.assertEquals(List.of(), WikiText.pageTransclusions(null));
    }
}
