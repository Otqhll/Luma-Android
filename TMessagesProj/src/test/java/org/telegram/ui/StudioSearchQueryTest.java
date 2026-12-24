package org.telegram.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StudioSearchQueryTest {
    @Test
    public void emptySearchListsOnlySections() {
        StudioSearchQuery query = new StudioSearchQuery("  ");
        assertEquals(0, query.rank("Dock", "Panels", true));
        assertEquals(-1, query.rank("Height", "Panels · Dock", false));
    }

    @Test
    public void ignoresCaseAndRussianYo() {
        StudioSearchQuery query = new StudioSearchQuery("   СЧЕТЧИКИ   ");
        assertEquals(0, query.rank("Счётчики", "Список чатов", true));
        assertTrue(query.rank("Стиль счётчика", "Аватары и счётчики", false) < 0);
        assertTrue(new StudioSearchQuery("счёт").rank("Счетчик", "Чаты", false) >= 0);
    }

    @Test
    public void combinesSettingAndSectionInAnyOrder() {
        StudioSearchQuery query = new StudioSearchQuery("radius  dock");
        assertTrue(query.rank("Corner radius", "Panels · Dock", false) >= 0);
        assertEquals(-1, query.rank("Corner radius", "Buttons · Floating button", false));
        assertEquals(-1, query.rank("Opacity", "Panels · Dock", false));
    }

    @Test
    public void prioritizesTitlesAndAvoidsRepeatingEveryRowOfASection() {
        StudioSearchQuery query = new StudioSearchQuery("панели");
        assertEquals(-1, query.rank("Радиус углов", "Панели · Нижняя панель", false));
        int section = query.rank("Нижняя панель", "Панели", true);
        int setting = query.rank("Высота панели", "Панели · Нижняя панель", false);
        assertTrue(section > setting && setting >= 0);
    }

    @Test
    public void recognizesWrongLayoutWithoutHidingLiteralResults() {
        StudioSearchQuery query = new StudioSearchQuery("J,JB");
        int exact = query.rank("Обои", "Оформление", false);
        assertEquals(0, query.rank("J,jb", "Display", false));
        assertTrue(exact > 0);
        assertTrue(exact > query.rank("Other j,jb", "Display", false));
        assertTrue(exact < query.rank("Живые обои", "Оформление", false));
        assertEquals(exact, new StudioSearchQuery("J<JB").rank("Обои", "Оформление", false));
        assertTrue(new StudioSearchQuery("вщсл").rank("Dock", "Panels", true) >= 0);
    }

    @Test
    public void combinesCorrectAndMistypedWordsAndKeepsCategoryRules() {
        StudioSearchQuery query = new StudioSearchQuery("Панель\u00a0 HFLBEC");
        assertTrue(query.rank("Радиус углов", "Нижняя панель", false) >= 0);
        assertEquals(-1, query.rank("Высота", "Нижняя панель", false));
        assertEquals(-1, query.rank("Радиус углов", "Кнопки", false));
        StudioSearchQuery category = new StudioSearchQuery("gfytkm");
        assertEquals(-1, category.rank("Кнопка", "Панель", false));
        assertTrue(category.rank("Панель", "Настройки", true) >= 0);
        assertTrue(category.rank("Кнопка", "Панель", true) >= 0);
    }

    @Test
    public void toleratesCopiedBreadcrumbsHyphensAndUnicodeComposition() {
        StudioSearchQuery part = new StudioSearchQuery("PrÉ-vIeW · Panels");
        assertTrue(part.rank("Pre‑view", "Panels · Tools", false) >= 0);
        assertEquals(0, new StudioSearchQuery("Ｃａｆｅ\u0301 — menu").rank("Café menu", "Test", false));
        assertEquals(0, new StudioSearchQuery("реи\u0306тинг").rank("Рейтинг", "Настройки", false));
        assertEquals(-1, new StudioSearchQuery("реитинг").rank("Рейтинг", "Настройки", false));
    }

    @Test
    public void curatedAliasesFollowLiteralMatchesAndMatchOnlyWordPrefixes() {
        StudioSearchQuery query = new StudioSearchQuery("вибрация");
        StudioSearchQuery.Target target = new StudioSearchQuery.Target("Тактильный отклик", "Стили", false,
                "haptic вибрация вибро");
        int alias = query.rank(target);
        assertTrue(alias >= 0);
        assertTrue(query.rank("Вибрация", "Стили", false) < alias);
        assertTrue(query.rank("Параметры: вибрация", "Стили", false) < alias);
        assertTrue(query.rank("Режим", "Вибрация", true) < alias);
        assertTrue(new StudioSearchQuery("стили · вибр").rank(target) >= 0);
        assertTrue(new StudioSearchQuery("db,hfwbz").rank(target) > alias);
        assertEquals(-1, new StudioSearchQuery("ви").rank(target));
        assertEquals(-1, new StudioSearchQuery("брация").rank(target));
        assertEquals(-1, new StudioSearchQuery("вибрация другое").rank(target));
        assertTrue(new StudioSearchQuery("ID").rank("Номер пользователя", "Чаты", false, "id uid") >= 0);
    }

    @Test
    public void alternateInTitleCanMatchEvenWhenLiteralWordIsInPath() {
        StudioSearchQuery query = new StudioSearchQuery("вщсл");
        assertTrue(query.rank("Dock height", "ВЩСЛ", false) >= 0);
        int literalCategory = query.rank("Dock", "ВЩСЛ", true);
        int guessedTitle = query.rank("Dock", "Panels", true);
        assertTrue(literalCategory < guessedTitle && literalCategory >= 0);
    }

    @Test
    public void overlongPastedTextCannotSelectAnEmptyQueryResult() {
        StudioSearchQuery query = new StudioSearchQuery("a".repeat(257));
        assertEquals(-1, query.rank("Setting", "", true));
        assertTrue(!query.isEmpty());
        assertTrue(new StudioSearchQuery("\u00a0\n ·").isEmpty());
    }

    @Test
    public void leavesShortAndMixedInputsLiteral() {
        assertEquals(-1, new StudioSearchQuery("jh").rank("Фон и орнамент", "Стиль", false));
        assertEquals(-1, new StudioSearchQuery("dщсл").rank("Dock", "Panels", true));
        assertEquals(0, new StudioSearchQuery("\u202f\t ").rank("Dock", "Panels", true));
        assertEquals(0, new StudioSearchQuery("Corner  \n Radius").rank("Corner radius", "Dock", false));
    }

    @Test
    public void pastedQuotesAndSentenceStopsDoNotHideExistingSettings() {
        StudioSearchQuery query = new StudioSearchQuery("«радиус», нижняя");
        assertTrue(query.rank("Радиус углов", "Панели · Нижняя панель вкладок", false) >= 0);
        assertTrue(new StudioSearchQuery("«плеер!»").rank("Музыка", "Ещё · Инструменты", true, "плеер очередь") >= 0);
        assertTrue(new StudioSearchQuery("Вибрация。").rank("Тактильный отклик", "Стили", false, "вибрация") >= 0);
        assertTrue(new StudioSearchQuery("accent colour.").rank("Accent color", "Styles", true, "theme colour") >= 0);
    }

    @Test
    public void punctuationFallbackIsWeakerAndDoesNotBreakWrongLayout() {
        StudioSearchQuery word = new StudioSearchQuery("Вибрация.");
        int alias = word.rank("Тактильный отклик", "Стили", false, "вибрация");
        assertTrue(alias > word.rank("Вибрация.", "Оформление", false));
        assertEquals(0, word.rank("Вибрация.", "Оформление", false));
        StudioSearchQuery layout = new StudioSearchQuery("J<JB.");
        int rank = layout.rank("Обои", "Оформление", false);
        assertTrue(rank >= 0);
        assertTrue(rank > layout.rank("J<JB.", "Styles", false));
        assertTrue(new StudioSearchQuery("J<JB").rank("Обои", "Оформление", false) < rank);
    }

    @Test
    public void punctuationAloneAndIdentifierMarksAreNotErased() {
        StudioSearchQuery punctuationOnly = new StudioSearchQuery("«! …»");
        assertTrue(!punctuationOnly.isEmpty());
        assertEquals(-1, punctuationOnly.rank("Музыка", "Ещё", true, "плеер"));
        assertEquals(-1, new StudioSearchQuery("id_").rank("Номер пользователя", "Чаты", false, "id uid"));
        assertEquals(-1, new StudioSearchQuery("foo/bar").rank("Foo bar", "Tools", false));
    }

    @Test
    public void ignoresInvisibleDirectionalFormattingInLabelsAndPastedQueries() {
        assertEquals(0, new StudioSearchQuery("\u2067Музыка\u2069").rank("\u200eМузыка\u200e", "Ещё", true));
        assertEquals(0, new StudioSearchQuery("\u061cالموسيقى\u200f").rank("الموسيقى", "المزيد", true));
        assertTrue(new StudioSearchQuery("\u200f\u202a«плеер!»\u202c\u200f").rank("Музыка", "Ещё", true, "плеер очередь") >= 0);
        assertTrue(new StudioSearchQuery("\u200e\u202bJ<JB\u202c\u200e").rank("Обои", "Оформление", false) >= 0);
        assertTrue(new StudioSearchQuery("\u2067\u2069\u200f").isEmpty());
    }

    @Test
    public void keepsMeaningfulJoinersInComplexText() {
        assertEquals(0, new StudioSearchQuery("\u2068🧑‍🔬\u2069").rank("🧑‍🔬", "Emoji", false));
        assertEquals(-1, new StudioSearchQuery("🧑🔬").rank("🧑‍🔬", "Emoji", false));
        assertEquals(-1, new StudioSearchQuery("mime_type").rank("Mime type", "Settings", false));
    }

    @Test
    public void latinSpellingsOfRussianLabelsAreLastResortMatches() {
        StudioSearchQuery query = new StudioSearchQuery("Muzyka");
        int transliterated = query.rank("Музыка", "Ещё", true);
        assertTrue(transliterated > query.rank("Muzyka", "Tools", true));
        assertTrue(transliterated > query.rank("Player", "Tools", true, "muzyka"));
        assertTrue(new StudioSearchQuery("«oboi!»").rank("Выбор обоев", "Экран", true, "обои") >= 0);
        assertTrue(new StudioSearchQuery("razmytie").rank("Размыть", "Обои", false, "размытие") >= 0);
        assertTrue(new StudioSearchQuery("vibratsiya").rank("Отклик", "Стили", false, "вибрация") >= 0);
        assertTrue(new StudioSearchQuery("schetchik").rank("Стиль счётчика", "Чаты", false) >= 0);
        assertTrue(new StudioSearchQuery("zhivye").rank("Живые обои", "Экран", false) >= 0);
    }

    @Test
    public void transliterationCombinesWordsWithoutFloodingASection() {
        StudioSearchQuery category = new StudioSearchQuery("oboi");
        assertTrue(category.rank("Эффекты", "Обои", true) >= 0);
        assertEquals(-1, category.rank("Размыть", "Обои", false));
        assertTrue(new StudioSearchQuery("oboi razmyt").rank("Размыть", "Обои", false) >= 0);
        assertTrue(new StudioSearchQuery("обои razmyt").rank("Размыть", "Обои", false) >= 0);
        assertTrue(new StudioSearchQuery("papki 3d").rank("3D-карусель папок", "Чаты", false, "папки") >= 0);
        assertEquals(-1, new StudioSearchQuery("oboi absent").rank("Размыть", "Обои", true));
    }

    @Test
    public void transliterationUsesWholeShortWordsAndLongerPrefixesOnly() {
        assertTrue(new StudioSearchQuery("fon").rank("Фон и прозрачность", "Чаты", false) >= 0);
        for (String fragment : new String[]{"fo", "fon_", "oбоi", "boi", "obo", "uzyk", "oboi/other"}) {
            assertEquals(fragment, -1, new StudioSearchQuery(fragment).rank("Обои Музыка", "Фон", true));
        }
        assertTrue(new StudioSearchQuery("muzy").rank("Музыка", "Звук", false) >= 0);
        assertEquals(-1, new StudioSearchQuery("oboi").rank("xxобои", "Стили", false));
        assertEquals(-1, new StudioSearchQuery("oboi").rank("обои_experimental", "Стили", false));
    }

    @Test
    public void nullInputsBomAndZeroWidthSpaceDoNotThrowOrHideMatches() {
        StudioSearchQuery nullQuery = new StudioSearchQuery(null);
        assertTrue(nullQuery.isEmpty());
        assertEquals(0, nullQuery.rank(null, null, true, null));
        assertEquals(-1, nullQuery.rank("Dock", "Panels", false));
        assertEquals(-1, new StudioSearchQuery("dock").rank(null, null, true, null));

        assertEquals(0, new StudioSearchQuery("\ufeffDock").rank("Dock", "Panels", true));
        assertTrue(new StudioSearchQuery("\ufeff\u200b").isEmpty());
        assertTrue(new StudioSearchQuery("dock\u200bheight").rank("Height", "Panels · Dock", false) >= 0);
        assertEquals(0, new StudioSearchQuery("\ufeff🧑‍🔬").rank("🧑‍🔬", "Emoji", false));
    }
}
