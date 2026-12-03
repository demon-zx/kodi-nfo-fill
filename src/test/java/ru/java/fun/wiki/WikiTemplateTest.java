package ru.java.fun.wiki;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class WikiTemplateTest {

    @Test
    void parsesNameAndPositionalParams() {
        WikiTemplate t = WikiTemplate.parse("нп3|Рус|case|en|Original");
        Assertions.assertEquals("нп3", t.getName());
        Assertions.assertEquals("Рус", t.getPositional(1));
        Assertions.assertEquals("case", t.getPositional(2));
        Assertions.assertEquals("en", t.getPositional(3));
        Assertions.assertEquals("Original", t.getPositional(4));
        Assertions.assertNull(t.getPositional(5));
        Assertions.assertNull(t.getPositional(0));
    }

    @Test
    void preservesEmptyPositionalParams() {
        WikiTemplate t = WikiTemplate.parse("нп3|Шоу Шапелла||en|Chappelle's Show");
        Assertions.assertEquals("Шоу Шапелла", t.getPositional(1));
        Assertions.assertEquals("", t.getPositional(2));
        Assertions.assertEquals("en", t.getPositional(3));
        Assertions.assertEquals("Chappelle's Show", t.getPositional(4));
    }

    @Test
    void splitsOnTopLevelPipeOnly() {
        // pipes inside nested templates and [[]] must not split
        WikiTemplate t = WikiTemplate.parse("a|x|{{b|1|2}}|текст|[[A|B|C]]");
        Assertions.assertEquals("a", t.getName());
        Assertions.assertEquals("x", t.getPositional(1));
        Assertions.assertEquals("{{b|1|2}}", t.getPositional(2));
        Assertions.assertEquals("текст", t.getPositional(3));
        Assertions.assertEquals("[[A|B|C]]", t.getPositional(4));
    }

    @Test
    void splitsOnTopLevelPipeOnlyForRefBlocks() {
        WikiTemplate t = WikiTemplate.parse("a|x|<ref>{{cite web|url=x|title=y}}</ref>|z");
        Assertions.assertEquals("a", t.getName());
        Assertions.assertEquals("x", t.getPositional(1));
        Assertions.assertEquals("<ref>{{cite web|url=x|title=y}}</ref>", t.getPositional(2));
        Assertions.assertEquals("z", t.getPositional(3));
    }

    @Test
    void parsesNamedParamsOnFirstEquals() {
        WikiTemplate t = WikiTemplate.parse("Episode list|title=Привет|AltTitle = [[Death Has a Shadow]]");
        Assertions.assertEquals("Episode list", t.getName());
        Assertions.assertEquals("Привет", t.getNamed("title"));
        Assertions.assertEquals("[[Death Has a Shadow]]", t.getNamed("AltTitle"));
        // ключи регистронезависимы
        Assertions.assertEquals("[[Death Has a Shadow]]", t.getNamed("alttitle"));
        Assertions.assertEquals("[[Death Has a Shadow]]", t.getNamed("ALTTitle"));
        Assertions.assertNull(t.getNamed("title2"));
    }

    @Test
    void namedValueKeepsEverythingAfterFirstEquals() {
        WikiTemplate t = WikiTemplate.parse("a|text=a=b");
        Assertions.assertEquals("a=b", t.getNamed("text"));
    }

    @Test
    void keepsNestedTemplatesRaw() {
        WikiTemplate t = WikiTemplate.parse("a|b|{{nested|x|y={{z|w}}}}|c");
        Assertions.assertEquals("{{nested|x|y={{z|w}}}}", t.getPositional(2));
    }

    @Test
    void emptyNameIsNullAndParamsEmpty() {
        WikiTemplate t = WikiTemplate.parse("");
        Assertions.assertNull(t.getName());
        Assertions.assertEquals(0, t.positionalCount());
        Assertions.assertNull(t.getNamed("x"));
    }

    @Test
    void exposesAllNamedParameters() {
        WikiTemplate t = WikiTemplate.parse("a|Title = Привет|AltTitle = [[X]]");
        Assertions.assertEquals("Привет", t.namedParameters().get("title"));
        Assertions.assertEquals("[[X]]", t.namedParameters().get("alttitle"));
    }

    @Test
    void commentAndNowikiDoNotBreakSplit() {
        WikiTemplate t = WikiTemplate.parse("a|<!-- | -->|<nowiki>|</nowiki>|x");
        Assertions.assertEquals("a", t.getName());
        Assertions.assertEquals("<!-- | -->", t.getPositional(1));
        Assertions.assertEquals("<nowiki>|</nowiki>", t.getPositional(2));
        Assertions.assertEquals("x", t.getPositional(3));
    }
}
