package ru.java.fun.wiki;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public class InfoboxParserTest {

    @Test
    void parsesFamilyGuyInfobox() throws IOException {
        Map<String, String> params = InfoboxParser.parse(readFixture());

        Assertions.assertEquals("Гриффины", params.get("название"));
        Assertions.assertEquals("{{lang-en|Family Guy}}", params.get("оригинал названия"));
        Assertions.assertEquals(
                "Список эпизодов мультсериала «Гриффины»",
                params.get("список серий")
        );
    }

    @Test
    void returnsEmptyMapWithoutInfobox() {
        Assertions.assertTrue(InfoboxParser.parse("просто текст").isEmpty());
        Assertions.assertTrue(InfoboxParser.parse(null).isEmpty());
        Assertions.assertTrue(InfoboxParser.parse("").isEmpty());
    }

    @Test
    void ignoresUnknownInfobox() {
        Assertions.assertTrue(InfoboxParser.parse("{{Другой шаблон|a=b}}").isEmpty());
    }

    @Test
    void parsesTeleSerialInfobox() {
        Map<String, String> params = InfoboxParser.parse("{{Телесериал|название=Сериал|страна=США}}");

        Assertions.assertEquals("Сериал", params.get("название"));
        Assertions.assertEquals("США", params.get("страна"));
    }

    private static String readFixture() throws IOException {
        try (InputStream is = InfoboxParserTest.class.getResourceAsStream("/wiki/family-guy.wikitext")) {
            Assertions.assertNotNull(is, "fixture not found");
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
