package ru.java.fun.wiki;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

public class WikitextTest {

    // --- templates() ---

    @Test
    void templatesFindsBalancedTemplates() {
        String text = "до {{a|1}} и {{b|2|вложен {{c|3}}}} после";
        List<String> templates = Wikitext.templates(text);
        Assertions.assertEquals(List.of("a|1", "b|2|вложен {{c|3}}"), templates);
    }

    @Test
    void templatesIgnoresNestedTemplateWithoutPipes() {
        // не ломать счётчик на {{!}} (literal pipe inside)
        String text = "{{a|x|{{!}}|y}}";
        List<String> templates = Wikitext.templates(text);
        Assertions.assertEquals(List.of("a|x|{{!}}|y"), templates);
    }

    @Test
    void templatesIgnoresNowikiAndComments() {
        String text = "<nowiki>{{x}}</nowiki> <!-- {{y}} --> {{z}}";
        List<String> templates = Wikitext.templates(text);
        Assertions.assertEquals(List.of("z"), templates);
    }

    @Test
    void templatesIgnoresUnbalancedTrailing() {
        String text = "{{a|1}} {{b|2";
        List<String> templates = Wikitext.templates(text);
        Assertions.assertEquals(List.of("a|1"), templates);
    }

    @Test
    void templatesSkipsRefBlocks() {
        String text = "{{a|{{cite web|url=x}}}}";
        List<String> templates = Wikitext.templates(text);
        Assertions.assertEquals(List.of("a|{{cite web|url=x}}"), templates);
    }

    @Test
    void templatesReturnsEmptyForEmptyOrNull() {
        Assertions.assertTrue(Wikitext.templates(null).isEmpty());
        Assertions.assertTrue(Wikitext.templates("").isEmpty());
    }

    // --- clean() ---

    @Test
    void cleanRemovesRefsAndComments() {
        String value = "текст<ref>{{cite web|url=x}}</ref> ещё<!-- комментарий -->";
        Assertions.assertEquals("текст ещё", Wikitext.clean(value));
    }

    @Test
    void cleanRemovesSelfClosingRef() {
        String value = "текст<ref name=\"Hulu1\"/>";
        Assertions.assertEquals("текст", Wikitext.clean(value));
    }

    @Test
    void cleanLangTemplates() {
        Assertions.assertEquals("Family Guy", Wikitext.clean("{{lang-en|Family Guy}}"));
        Assertions.assertEquals("Family Guy", Wikitext.clean("{{lang|en|Family Guy}}"));
        Assertions.assertEquals("Family Guy", Wikitext.clean("{{nowrap|Family Guy}}"));
        Assertions.assertEquals("Family Guy", Wikitext.clean("{{nowiki|Family Guy}}"));
    }

    @Test
    void cleanNp3Template() {
        Assertions.assertEquals("Шоу Шапелла", Wikitext.clean("{{нп3|Шоу Шапелла||en|Chappelle's Show}}"));
        Assertions.assertEquals("What-a-Cartoon", Wikitext.clean("{{нп3|What-a-Cartoon}}"));
    }

    @Test
    void cleanNATemplateBecomesNull() {
        Assertions.assertNull(Wikitext.clean("{{N/A}}"));
        Assertions.assertNull(Wikitext.clean("{{n/a}}"));
        Assertions.assertEquals("текст", Wikitext.clean("текст {{N/A}}"));
    }

    @Test
    void cleanEfnAndRefPlusRemoved() {
        Assertions.assertNull(Wikitext.clean("{{efn|name=\"Hulu1\"|текст}}"));
        Assertions.assertNull(Wikitext.clean("{{ref+|имя}}"));
        Assertions.assertEquals("текст", Wikitext.clean("текст {{ref+|имя}}"));
    }

    @Test
    void cleanNowIsNow() {
        Assertions.assertEquals("настоящее время", Wikitext.clean("{{н.в.}}"));
        Assertions.assertEquals("от 2009 до настоящее время", Wikitext.clean("от 2009 до {{н.в.}}"));
    }

    @Test
    void cleanLiteralPipe() {
        Assertions.assertEquals("a | b", Wikitext.clean("a {{!}} b"));
    }

    @Test
    void cleanWikiLinks() {
        Assertions.assertEquals("B", Wikitext.clean("[[A|B]]"));
        Assertions.assertEquals("B", Wikitext.clean("[[B]]"));
        Assertions.assertNull(Wikitext.clean("[[Файл:X|текст]]"));
        // Файл:/Категория: ссылки целиком удаляются (с pipe-текстом тоже)
        Assertions.assertNull(Wikitext.clean("[[Файл:X]]"));
        Assertions.assertNull(Wikitext.clean("[[Категория:Гриффины]]"));
        Assertions.assertEquals("абзац текст", Wikitext.clean("абзац [[Категория:Гриффины|]] текст"));
    }

    @Test
    void cleanRemovesInlineMarkup() {
        Assertions.assertEquals("жирный текст", Wikitext.clean("'''жирный''' текст"));
        Assertions.assertEquals("текст раз", Wikitext.clean("<small>текст</small><br>раз"));
        Assertions.assertEquals("текст", Wikitext.clean("<center>текст</center>"));
    }

    @Test
    void cleanExternalLinks() {
        Assertions.assertEquals("текст", Wikitext.clean("[http://example.com текст]"));
        Assertions.assertNull(Wikitext.clean("[http://example.com]"));
    }

    @Test
    void cleanUnescapesEntities() {
        Assertions.assertEquals("текст текст", Wikitext.clean("текст&nbsp;текст"));
        Assertions.assertEquals("a|b", Wikitext.clean("a&#124;b"));
    }

    @Test
    void cleanUnwrapsNowiki() {
        Assertions.assertEquals("<b>текст</b>", Wikitext.clean("<nowiki><b>текст</b></nowiki>"));
        Assertions.assertEquals("x}}»", Wikitext.clean("<nowiki>x}}»</nowiki>"));
    }

    @Test
    void cleanReturnsNullForEmptyInput() {
        Assertions.assertNull(Wikitext.clean(null));
        Assertions.assertNull(Wikitext.clean(""));
        Assertions.assertNull(Wikitext.clean("   "));
        Assertions.assertNull(Wikitext.clean("<!-- комментарий -->"));
    }
}
