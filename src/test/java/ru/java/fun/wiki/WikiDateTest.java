package ru.java.fun.wiki;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

public class WikiDateTest {

    @Test
    void parsesRussianLongMonth() {
        Assertions.assertEquals(LocalDate.of(1999, 1, 31), WikiDate.parse("31 января 1999", null));
    }

    @Test
    void parsesRussianShortMonth() {
        Assertions.assertEquals(LocalDate.of(1999, 1, 31), WikiDate.parse("31 янв. 1999", null));
    }

    @Test
    void parsesDotNumericFormat() {
        Assertions.assertEquals(LocalDate.of(1999, 1, 31), WikiDate.parse("31.01.1999", null));
    }

    @Test
    void parsesIsoFormat() {
        Assertions.assertEquals(LocalDate.of(1999, 1, 31), WikiDate.parse("1999-01-31", null));
    }

    @Test
    void parsesStartDateTemplate() {
        Assertions.assertEquals(LocalDate.of(1999, 1, 31), WikiDate.parse("{{Start date|1999|1|31}}", null));
    }

    @Test
    void parsesDateTemplateWithExtraParam() {
        Assertions.assertEquals(LocalDate.of(1999, 1, 31), WikiDate.parse("{{Date|31|1|1999|4}}", null));
    }

    @Test
    void bareYearReturnsNull() {
        Assertions.assertNull(WikiDate.parse("1998", null));
    }

    @Test
    void garbageReturnsNull() {
        Assertions.assertNull(WikiDate.parse("непонятно", null));
        Assertions.assertNull(WikiDate.parse("", null));
        Assertions.assertNull(WikiDate.parse(null, null));
    }

    @Test
    void templateWithBadParamsReturnsNull() {
        Assertions.assertNull(WikiDate.parse("{{Date|31|1|xx}}", null));
        Assertions.assertNull(WikiDate.parse("{{Start date|1999|13|31}}", null));
    }

    @Test
    void whitespaceAroundDateIsIgnored() {
        Assertions.assertEquals(LocalDate.of(1999, 1, 31), WikiDate.parse("  31 января 1999  ", null));
    }
}
