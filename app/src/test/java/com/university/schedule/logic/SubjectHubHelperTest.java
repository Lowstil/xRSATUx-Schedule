package com.university.schedule.logic;

import com.university.schedule.model.Holiday;
import com.university.schedule.model.LessonNote;
import com.university.schedule.model.ScheduleItem;
import com.university.schedule.model.TransferItem;
import com.university.schedule.util.AttendanceManager;
import com.university.schedule.util.Constants;
import com.university.schedule.util.SubjectLinksManager;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SubjectHubHelperTest {

    private static ScheduleItem lesson(String weekType, int dow, int num, String subject,
                                       String type, String teacher, String weekSpec) {
        ScheduleItem it = new ScheduleItem();
        it.setWeekType(weekType);
        it.setDayOfWeek(dow);
        it.setLessonNumber(num);
        it.setSubjectName(subject);
        it.setLessonType(type);
        it.setTeacherName(teacher);
        it.setWeekSpec(weekSpec);
        it.setSource("group");
        return it;
    }

    @Test
    public void computeCourseProgress_countsOddEvenWeeksHolidaysAndTransfers() {
        // Semester starts Monday 2026-09-07 (18 weeks = 9 odd + 9 even Mondays)
        LocalDate semStart = LocalDate.of(2026, 9, 7);

        // Odd Mondays: 1st lesson (weeks 1-18 -> 9 lessons)
        ScheduleItem oddMon = lesson(Constants.WEEK_TYPE_ODD, 1, 1, "Матанализ", "Л", "Иванов И.И.", "");
        // Even Wednesdays: 2nd lesson (weeks 2-10 -> weeks 2,4,6,8,10 = 5 lessons)
        ScheduleItem evenWed = lesson(Constants.WEEK_TYPE_EVEN, 3, 2, "Матанализ", "П", "Петров П.П.", "2-10");
        // Other subject should be ignored
        ScheduleItem otherSubj = lesson(Constants.WEEK_TYPE_ODD, 2, 1, "Физика", "Л", "Сидоров С.С.", "");

        // Holiday on week 3 Monday (2026-09-21) -> removes 1 odd Monday
        HolidayChecker holidayChecker = new HolidayChecker(
                Collections.singletonList(new Holiday(9, 21, "Праздник", 2026)));

        // Removal transfer on week 5 Monday (2026-10-05), lesson 1
        TransferItem removal = new TransferItem();
        removal.setKind(TransferItem.KIND_REMOVAL);
        removal.setDate("2026-10-05");
        removal.setLessonNumber(1);
        removal.setGroupName("ПИБ-21");
        removal.setSubjectName("Матанализ");

        // Addition transfer on week 5 Friday (2026-10-09), lesson 3
        TransferItem addition = new TransferItem();
        addition.setKind(TransferItem.KIND_ADDITION);
        addition.setDate("2026-10-09");
        addition.setLessonNumber(3);
        addition.setGroupName("ПИБ-21");
        addition.setSubjectName("Матанализ");

        // Total expected: 9 odd - 1 holiday - 1 removal + 5 even + 1 addition = 13 lessons
        // Evaluate on 2026-09-16 (week 2 Wednesday) at 12:00 (after 2nd lesson 10:15-11:50)
        // Passed: week 1 Mon (2026-09-07) + week 2 Wed (2026-09-16) = 2 lessons
        SubjectHubHelper.CourseProgress progress = SubjectHubHelper.computeCourseProgress(
                "Матанализ",
                "ПИБ-21",
                true,
                semStart,
                LocalDate.of(2026, 9, 16),
                LocalTime.of(12, 0),
                Arrays.asList(oddMon, otherSubj),
                Collections.singletonList(evenWed),
                Arrays.asList(removal, addition),
                holidayChecker
        );

        assertEquals(13, progress.totalLessons);
        assertEquals(2, progress.passedLessons);
        assertEquals(11, progress.remainingLessons);
        assertEquals(15, progress.progressPercent);
        assertEquals("Пройдено 2 из 13 пар · осталось 11", progress.formatSummary());
    }

    @Test
    public void computeCourseProgress_todayBeforeLessonEndDoesNotCountAsPassed() {
        LocalDate semStart = LocalDate.of(2026, 9, 7);
        ScheduleItem oddMon = lesson(Constants.WEEK_TYPE_ODD, 1, 1, "Алгоритмы", "Л", "Иванов И.И.", "1");

        SubjectHubHelper.CourseProgress beforeEnd = SubjectHubHelper.computeCourseProgress(
                "Алгоритмы", "ПИБ-21", true, semStart,
                LocalDate.of(2026, 9, 7), LocalTime.of(9, 30),
                Collections.singletonList(oddMon), Collections.emptyList(),
                Collections.emptyList(), new HolidayChecker(Collections.emptyList())
        );
        assertEquals(1, beforeEnd.totalLessons);
        assertEquals(0, beforeEnd.passedLessons);

        SubjectHubHelper.CourseProgress afterEnd = SubjectHubHelper.computeCourseProgress(
                "Алгоритмы", "ПИБ-21", true, semStart,
                LocalDate.of(2026, 9, 7), LocalTime.of(10, 10),
                Collections.singletonList(oddMon), Collections.emptyList(),
                Collections.emptyList(), new HolidayChecker(Collections.emptyList())
        );
        assertEquals(1, afterEnd.totalLessons);
        assertEquals(1, afterEnd.passedLessons);
        assertEquals(100, afterEnd.progressPercent);
        assertEquals("Пройдено 1 из 1 пар · курс завершён", afterEnd.formatSummary());
    }

    @Test
    public void collectTeachersByLessonType_groupsAndOrdersDeterministically() {
        List<ScheduleItem> odd = Arrays.asList(
                lesson(Constants.WEEK_TYPE_ODD, 1, 1, "ООП", "ЛР", "Смирнов А.А.", ""),
                lesson(Constants.WEEK_TYPE_ODD, 2, 2, "ООП", "Л", "Иванов И.И.", ""),
                lesson(Constants.WEEK_TYPE_ODD, 3, 2, "ООП", "оЛ", "Иванов И.И.", ""),
                lesson(Constants.WEEK_TYPE_ODD, 4, 1, "Физика", "Л", "Другой Д.Д.", "")
        );
        List<ScheduleItem> even = Arrays.asList(
                lesson(Constants.WEEK_TYPE_EVEN, 1, 3, "ООП", "П", "Петров П.П.", ""),
                lesson(Constants.WEEK_TYPE_EVEN, 2, 4, "ООП", "ЛР", "Кузнецов К.К.", "")
        );

        List<SubjectHubHelper.TeacherTypeGroup> groups = SubjectHubHelper.collectTeachersByLessonType(
                "ООП", odd, even, Collections.emptyList()
        );

        assertEquals(3, groups.size());
        assertEquals(SubjectHubHelper.TYPE_LECTURE, groups.get(0).lessonTypeLabel);
        assertEquals(Collections.singletonList("Иванов И.И."), groups.get(0).teachers);

        assertEquals(SubjectHubHelper.TYPE_PRACTICE, groups.get(1).lessonTypeLabel);
        assertEquals(Collections.singletonList("Петров П.П."), groups.get(1).teachers);

        assertEquals(SubjectHubHelper.TYPE_LAB, groups.get(2).lessonTypeLabel);
        assertEquals(Arrays.asList("Смирнов А.А.", "Кузнецов К.К."), groups.get(2).teachers);
    }

    @Test
    public void computeAttendanceSummary_evaluatesBudgetHealth() {
        SubjectHubHelper.SubjectAttendanceSummary safe =
                SubjectHubHelper.computeAttendanceSummary(9, 1, 10, 30);
        assertEquals(90, safe.attendancePercent);
        assertEquals(AttendanceManager.BudgetHealth.SAFE, safe.health);
        assertEquals("1 Н-ка", safe.skipsFormatted);

        SubjectHubHelper.SubjectAttendanceSummary exceeded =
                SubjectHubHelper.computeAttendanceSummary(6, 4, 10, 30);
        assertEquals(60, exceeded.attendancePercent);
        assertEquals(AttendanceManager.BudgetHealth.EXCEEDED, exceeded.health);
        assertTrue(exceeded.budgetStatusText.contains("Лимит превышен"));
    }

    @Test
    public void filterNotesAndExtractPhotos_filtersBySubjectAndSemester() {
        LocalDate semStart = LocalDate.of(2026, 9, 7);
        LessonNote n1 = new LessonNote(1, "2026-09-14", 1, "Матанализ", "ДЗ 1", "/tmp/p1.jpg", false, "");
        LessonNote n2 = new LessonNote(2, "2026-09-21", 2, "матанализ", "ДЗ 2", "/tmp/p2.jpg", true, "");
        LessonNote n3 = new LessonNote(3, "2026-09-15", 1, "Физика", "Другое", "/tmp/p3.jpg", false, "");
        LessonNote nOld = new LessonNote(4, "2025-03-10", 1, "Матанализ", "Старое", "/tmp/old.jpg", false, "");

        List<LessonNote> filtered = SubjectHubHelper.filterNotesForSubject(
                Arrays.asList(n1, n2, n3, nOld), "Матанализ", semStart);

        assertEquals(2, filtered.size());
        assertFalse(filtered.get(0).isCompleted()); // active first
        assertTrue(filtered.get(1).isCompleted());

        List<String> photos = SubjectHubHelper.extractPhotoPaths(filtered);
        assertEquals(Arrays.asList("/tmp/p1.jpg", "/tmp/p2.jpg"), photos);
    }

    @Test
    public void normalizeUrl_handlesSchemesAndRejectsUnsafeUrls() {
        assertEquals("https://t.me/rsatu_chat", SubjectHubHelper.normalizeUrl("t.me/rsatu_chat"));
        assertEquals("https://sdo.rsatu.ru/course/12", SubjectHubHelper.normalizeUrl("  https://sdo.rsatu.ru/course/12  "));
        assertEquals("http://example.org", SubjectHubHelper.normalizeUrl("http://example.org"));

        assertNull(SubjectHubHelper.normalizeUrl(""));
        assertNull(SubjectHubHelper.normalizeUrl("javascript:alert(1)"));
        assertNull(SubjectHubHelper.normalizeUrl("file:///etc/passwd"));
        assertNull(SubjectHubHelper.normalizeUrl("not a url"));
        assertNull(SubjectHubHelper.normalizeUrl("localhost"));

        assertEquals("sdo.rsatu.ru", SubjectHubHelper.extractHostLabel("https://www.sdo.rsatu.ru/course/1"));
    }

    @Test
    public void subjectLinksManager_bucketKeyAndJsonRoundTrip() {
        String key = SubjectLinksManager.buildBucketKey("fall", "ПИБ-21", "Матанализ");
        assertEquals("fall|пиб-21|матанализ", key);

        SubjectLinksManager.SubjectLink link = new SubjectLinksManager.SubjectLink(
                "id-1", "СДО", "https://sdo.rsatu.ru");
        Map<String, List<SubjectLinksManager.SubjectLink>> map = Collections.singletonMap(
                key, Collections.singletonList(link));

        String json = SubjectLinksManager.serializeMap(map);
        Map<String, List<SubjectLinksManager.SubjectLink>> restored = SubjectLinksManager.deserializeMap(json);

        assertNotNull(restored.get(key));
        assertEquals(1, restored.get(key).size());
        assertEquals("id-1", restored.get(key).get(0).id);
        assertEquals("СДО", restored.get(key).get(0).title);
        assertEquals("https://sdo.rsatu.ru", restored.get(key).get(0).url);
    }
}
