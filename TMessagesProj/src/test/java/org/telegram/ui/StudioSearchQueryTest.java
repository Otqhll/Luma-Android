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
}
