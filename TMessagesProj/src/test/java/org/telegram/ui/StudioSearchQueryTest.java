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
    public void leavesShortAndMixedInputsLiteral() {
        assertEquals(-1, new StudioSearchQuery("jh").rank("Фон и орнамент", "Стиль", false));
        assertEquals(-1, new StudioSearchQuery("dщсл").rank("Dock", "Panels", true));
        assertEquals(0, new StudioSearchQuery("\u202f\t ").rank("Dock", "Panels", true));
        assertEquals(0, new StudioSearchQuery("Corner  \n Radius").rank("Corner radius", "Dock", false));
    }
}
