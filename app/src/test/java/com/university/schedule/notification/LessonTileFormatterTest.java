package com.university.schedule.notification;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LessonTileFormatterTest {

    @Test
    public void formatLive_setsActiveStateAndFormatsLabels() {
        LessonTileFormatter.TileDisplayState state =
                LessonTileFormatter.formatLive("Математический анализ", "Г-214", 24);

        assertTrue(state.active);
        assertEquals("Математический анализ", state.labelApi29Plus);
        assertEquals("214 Гл. · 24 мин", state.subtitleApi29Plus);
        assertTrue(state.labelApi26To28.contains("214 Гл."));
        assertTrue(state.labelApi26To28.contains("24м"));
        assertTrue(state.contentDescription.contains("24 мин"));
    }

    @Test
    public void formatLive_handlesEmptyRoomAndNegativeMinutes() {
        LessonTileFormatter.TileDisplayState state =
                LessonTileFormatter.formatLive("Физика", "", -5);

        assertTrue(state.active);
        assertEquals("Физика", state.labelApi29Plus);
        assertEquals("ост. 0 мин", state.subtitleApi29Plus);
        assertEquals("Физика (0м)", state.labelApi26To28);
    }

    @Test
    public void formatNextToday_setsInactiveStateAndTimeSubtitle() {
        LessonTileFormatter.TileDisplayState state =
                LessonTileFormatter.formatNextToday("Программирование", "1-305", "10:15");

        assertFalse(state.active);
        assertEquals("Программирование", state.labelApi29Plus);
        assertEquals("в 10:15 · 305 К1", state.subtitleApi29Plus);
        assertTrue(state.labelApi26To28.startsWith("10:15 "));
        assertTrue(state.labelApi26To28.contains("305 К1"));
    }

    @Test
    public void formatNextFuture_includesDayLabelAndTime() {
        LessonTileFormatter.TileDisplayState state =
                LessonTileFormatter.formatNextFuture("Информатика", "2-104", "Завтра", "08:30");

        assertFalse(state.active);
        assertEquals("Информатика", state.labelApi29Plus);
        assertEquals("Завтра 08:30 · 104 К2", state.subtitleApi29Plus);
        assertTrue(state.labelApi26To28.startsWith("Завтра 08:30 "));
    }

    @Test
    public void formatNoLessonsAndNoSelection_returnInactiveFallback() {
        LessonTileFormatter.TileDisplayState noLessons = LessonTileFormatter.formatNoLessons();
        assertFalse(noLessons.active);
        assertEquals("Нет пар", noLessons.labelApi29Plus);
        assertEquals("Нет пар", noLessons.labelApi26To28);

        LessonTileFormatter.TileDisplayState noSel = LessonTileFormatter.formatNoSelection();
        assertFalse(noSel.active);
        assertEquals("Выберите группу", noSel.subtitleApi29Plus);
    }

    @Test
    public void formatShortRoom_mapsAllKnownBuildings() {
        assertEquals("214 Гл.", LessonTileFormatter.formatShortRoom("Г-214"));
        assertEquals("305 К1", LessonTileFormatter.formatShortRoom("1-305"));
        assertEquals("104 К2", LessonTileFormatter.formatShortRoom("2-104"));
        assertEquals("201 К3", LessonTileFormatter.formatShortRoom("3-201"));
        assertEquals("Онлайн", LessonTileFormatter.formatShortRoom("Онлайн"));
        assertEquals("Спортзал", LessonTileFormatter.formatShortRoom("Большой спортзал"));
        assertEquals("Точка", LessonTileFormatter.formatShortRoom("Точка кипения"));
        assertEquals("", LessonTileFormatter.formatShortRoom("   "));
        assertEquals("", LessonTileFormatter.formatShortRoom(null));
    }

    @Test
    public void shortenSubject_truncatesLongNamesCleanly() {
        assertEquals("Физика", LessonTileFormatter.shortenSubject("  Физика  ", 20));
        String shortened = LessonTileFormatter.shortenSubject(
                "Объектно-ориентированное программирование", 18);
        assertTrue(shortened.endsWith("…"));
        assertTrue(shortened.length() <= 18);
    }
}
