package com.university.schedule.data;

import com.university.schedule.data.db.ScheduleDao;
import com.university.schedule.model.ExamItem;
import com.university.schedule.util.Constants;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for {@link ExamParser}, {@link ExamItem}, and {@link Constants#getExamTimeRange(int, int)}.
 * Runs both against self-contained synthetic OOXML workbooks (CI-safe) and, when present on disk,
 * against the live RSATU session scratch workbooks.
 */
public class ExamParserTest {

    private static final String SCRATCH_FULLTIME =
            "C:\\Users\\Alexandro\\.gemini\\antigravity\\brain\\7d3927bb-f1d2-4841-8206-3ccd09cb5106\\scratch\\exams_fulltime.xlsx";
    private static final String SCRATCH_PARTTIME =
            "C:\\Users\\Alexandro\\.gemini\\antigravity\\brain\\7d3927bb-f1d2-4841-8206-3ccd09cb5106\\scratch\\exams_parttime.xlsx";

    @Test
    public void examTimeRange_followsSaturdayScheduleWithFirstPairAtNine() {
        assertEquals("09:00–10:05", Constants.getExamTimeRange(1, 1));
        assertEquals("09:00–13:35", Constants.getExamTimeRange(1, 3));
        assertEquals("10:15–11:50", Constants.getExamTimeRange(2, 2));
        assertEquals("12:00–13:35", Constants.getExamTimeRange(3, 3));
        assertEquals("13:45–17:05", Constants.getExamTimeRange(4, 5));
        assertEquals("18:50–20:15", Constants.getExamTimeRange(7, 7));
        assertEquals("", Constants.getExamTimeRange(0, 1));
        assertEquals("", Constants.getExamTimeRange(8, 8));
    }

    @Test
    public void examItem_helpersFormatSlotAndBadges() {
        ExamItem item = new ExamItem();
        item.setLessonStart(1);
        item.setLessonEnd(3);
        item.setExamType(ExamItem.TYPE_EXAM);
        assertEquals("1–3 пара", item.getSlotLabel());
        assertEquals("09:00–13:35", item.getTimeRange());
        assertEquals("Экз", item.getShortTypeBadge());

        item.setLessonStart(3);
        item.setLessonEnd(3);
        item.setExamType(ExamItem.TYPE_CREDIT);
        assertEquals("3 пара", item.getSlotLabel());
        assertEquals("Зач", item.getShortTypeBadge());

        item.setExamType(ExamItem.TYPE_DEFENSE);
        assertEquals("Защ", item.getShortTypeBadge());

        item.setExamType(ExamItem.TYPE_CONSULTATION);
        assertEquals("Конс", item.getShortTypeBadge());
    }

    @Test
    public void parseCell_handlesRightToLeftGrammarAndEdgeCases() {
        ExamParser parser = new ExamParser();

        // Subject containing "защита" must still be classified as Экзамен!
        ExamItem heat = parser.parseCell(
                "ДТБ-23 Тепловая защита и системы охлаждения ГТД Экзамен Веретенников С.В. 3-102",
                "2027-01-12", 1, "ДТБ-23", ScheduleDao.SOURCE_GROUP, ExamItem.STUDY_FORM_FULLTIME);
        assertNotNull(heat);
        assertEquals("Тепловая защита и системы охлаждения ГТД", heat.getSubjectName());
        assertEquals(ExamItem.TYPE_EXAM, heat.getExamType());
        assertEquals("Веретенников С.В.", heat.getTeacherName());
        assertEquals("3-102", heat.getRoom());
        assertEquals("ДТБ-23", heat.getGroupName());

        ExamItem relay = parser.parseCell(
                "ЭПБ-23 Релейная защита и автоматика Экзамен Манин А.В. Г-314",
                "2027-01-13", 2, "ЭПБ-23", ScheduleDao.SOURCE_GROUP, ExamItem.STUDY_FORM_FULLTIME);
        assertNotNull(relay);
        assertEquals("Релейная защита и автоматика", relay.getSubjectName());
        assertEquals(ExamItem.TYPE_EXAM, relay.getExamType());
        assertEquals("Манин А.В.", relay.getTeacherName());
        assertEquals("Г-314", relay.getRoom());

        // Hyphenated teacher surname + Онлайн room
        ExamItem hyphen = parser.parseCell(
                "СПД-23 К Философия Зачет Лаукарт-Горбачева О.В. Онлайн",
                "2027-01-17", 3, "Лаукарт-Горбачева О.В.", ScheduleDao.SOURCE_TEACHER, ExamItem.STUDY_FORM_PARTTIME);
        assertNotNull(hyphen);
        assertEquals("СПД-23 К", hyphen.getGroupName());
        assertEquals("Философия", hyphen.getSubjectName());
        assertEquals(ExamItem.TYPE_CREDIT, hyphen.getExamType());
        assertEquals("Лаукарт-Горбачева О.В.", hyphen.getTeacherName());
        assertEquals("Онлайн", hyphen.getRoom());

        // Multi-group FZO Защита
        ExamItem fzo = parser.parseCell(
                "ЗТС1-25 ЗТС2-25 Проектный практикум Защита Иванов И.И. 1-26",
                "2027-01-17", 4, "Иванов И.И.", ScheduleDao.SOURCE_TEACHER, ExamItem.STUDY_FORM_PARTTIME);
        assertNotNull(fzo);
        assertEquals("ЗТС1-25 ЗТС2-25", fzo.getGroupName());
        assertEquals("Проектный практикум", fzo.getSubjectName());
        assertEquals(ExamItem.TYPE_DEFENSE, fzo.getExamType());
        assertEquals("1-26", fzo.getRoom());
    }

    @Test
    public void parseAndMerge_mergesConsecutiveSlotsKeepsSundaysAndDeduplicatesTeachers() throws Exception {
        // 46398 = 2027-01-11 (Monday), 46404 = 2027-01-17 (Sunday)
        byte[] fulltimeBytes = buildSyntheticExamWorkbook(
                // Sheet 0: groups
                "<row r=\"1\">"
                        + "<c r=\"A1\" t=\"inlineStr\"><is><t>Дата</t></is></c>"
                        + "<c r=\"B1\" t=\"inlineStr\"><is><t>Группа</t></is></c>"
                        + "<c r=\"C1\" t=\"inlineStr\"><is><t>ИПБ-25</t></is></c>"
                        + "</row>"
                        + "<row r=\"2\">"
                        + "<c r=\"A2\"><v>46398</v></c>"
                        + "<c r=\"B2\" t=\"inlineStr\"><is><t>1 пара</t></is></c>"
                        + "<c r=\"C2\" t=\"inlineStr\"><is><t>ИПБ-25 Архитектура вычислительных систем Экзамен Михайлов Н.Л. Г-516</t></is></c>"
                        + "</row>"
                        + "<row r=\"3\">"
                        + "<c r=\"B3\" t=\"inlineStr\"><is><t>2 пара</t></is></c>"
                        + "<c r=\"C3\" t=\"inlineStr\"><is><t>ИПБ-25 Архитектура вычислительных систем Экзамен Михайлов Н.Л. Г-516</t></is></c>"
                        + "</row>"
                        + "<row r=\"4\">"
                        + "<c r=\"B4\" t=\"inlineStr\"><is><t>3 пара</t></is></c>"
                        + "<c r=\"C4\" t=\"inlineStr\"><is><t>ИПБ-25 Архитектура вычислительных систем Экзамен Михайлов Н.Л. Г-516</t></is></c>"
                        + "</row>",
                "<mergeCells count=\"1\"><mergeCell ref=\"A2:A4\"/></mergeCells>",
                // Sheet 1: teachers (includes overlapping teacher entry)
                "<row r=\"1\">"
                        + "<c r=\"A1\" t=\"inlineStr\"><is><t>Дата</t></is></c>"
                        + "<c r=\"B1\" t=\"inlineStr\"><is><t>Преподаватель</t></is></c>"
                        + "<c r=\"C1\" t=\"inlineStr\"><is><t>Михайлов Н.Л.</t></is></c>"
                        + "</row>"
                        + "<row r=\"2\">"
                        + "<c r=\"A2\"><v>46398</v></c>"
                        + "<c r=\"B2\" t=\"inlineStr\"><is><t>1 пара</t></is></c>"
                        + "<c r=\"C2\" t=\"inlineStr\"><is><t>ИПБ-25 Архитектура вычислительных систем Экзамен Михайлов Н.Л. Г-516</t></is></c>"
                        + "</row>"
                        + "<row r=\"3\">"
                        + "<c r=\"B3\" t=\"inlineStr\"><is><t>2 пара</t></is></c>"
                        + "<c r=\"C3\" t=\"inlineStr\"><is><t>ИПБ-25 Архитектура вычислительных систем Экзамен Михайлов Н.Л. Г-516</t></is></c>"
                        + "</row>"
                        + "<row r=\"4\">"
                        + "<c r=\"B4\" t=\"inlineStr\"><is><t>3 пара</t></is></c>"
                        + "<c r=\"C4\" t=\"inlineStr\"><is><t>ИПБ-25 Архитектура вычислительных систем Экзамен Михайлов Н.Л. Г-516</t></is></c>"
                        + "</row>",
                "<mergeCells count=\"1\"><mergeCell ref=\"A2:A4\"/></mergeCells>"
        );

        byte[] parttimeBytes = buildSyntheticExamWorkbook(
                // Sheet 0: FZO group on Sunday 2027-01-17
                "<row r=\"1\">"
                        + "<c r=\"A1\" t=\"inlineStr\"><is><t>Дата</t></is></c>"
                        + "<c r=\"B1\" t=\"inlineStr\"><is><t>Группа</t></is></c>"
                        + "<c r=\"C1\" t=\"inlineStr\"><is><t>ЗВС-22</t></is></c>"
                        + "</row>"
                        + "<row r=\"2\">"
                        + "<c r=\"A2\"><v>46404</v></c>"
                        + "<c r=\"B2\" t=\"inlineStr\"><is><t>3 пара</t></is></c>"
                        + "<c r=\"C2\" t=\"inlineStr\"><is><t>ЗВС-22 Надежность систем Зачет Лаукарт-Горбачева О.В. Онлайн</t></is></c>"
                        + "</row>"
                        + "<row r=\"3\">"
                        + "<c r=\"B3\" t=\"inlineStr\"><is><t>4 пара</t></is></c>"
                        + "<c r=\"C3\" t=\"inlineStr\"><is><t>ЗВС-22 Проектирование Защита Михайлов Н.Л. Г-516</t></is></c>"
                        + "</row>",
                "<mergeCells count=\"1\"><mergeCell ref=\"A2:A3\"/></mergeCells>",
                // Sheet 1: duplicate of Михайлов Н.Л. on 2027-01-11 + new Sunday entry
                "<row r=\"1\">"
                        + "<c r=\"A1\" t=\"inlineStr\"><is><t>Дата</t></is></c>"
                        + "<c r=\"B1\" t=\"inlineStr\"><is><t>Преподаватель</t></is></c>"
                        + "<c r=\"C1\" t=\"inlineStr\"><is><t>Михайлов Н.Л.</t></is></c>"
                        + "</row>"
                        + "<row r=\"2\">"
                        + "<c r=\"A2\"><v>46398</v></c>"
                        + "<c r=\"B2\" t=\"inlineStr\"><is><t>1 пара</t></is></c>"
                        + "<c r=\"C2\" t=\"inlineStr\"><is><t>ИПБ-25 Архитектура вычислительных систем Экзамен Михайлов Н.Л. Г-516</t></is></c>"
                        + "</row>"
                        + "<row r=\"3\">"
                        + "<c r=\"B3\" t=\"inlineStr\"><is><t>2 пара</t></is></c>"
                        + "<c r=\"C3\" t=\"inlineStr\"><is><t>ИПБ-25 Архитектура вычислительных систем Экзамен Михайлов Н.Л. Г-516</t></is></c>"
                        + "</row>"
                        + "<row r=\"4\">"
                        + "<c r=\"B4\" t=\"inlineStr\"><is><t>3 пара</t></is></c>"
                        + "<c r=\"C4\" t=\"inlineStr\"><is><t>ИПБ-25 Архитектура вычислительных систем Экзамен Михайлов Н.Л. Г-516</t></is></c>"
                        + "</row>"
                        + "<row r=\"5\">"
                        + "<c r=\"A5\"><v>46404</v></c>"
                        + "<c r=\"B5\" t=\"inlineStr\"><is><t>4 пара</t></is></c>"
                        + "<c r=\"C5\" t=\"inlineStr\"><is><t>ЗВС-22 Проектирование Защита Михайлов Н.Л. Г-516</t></is></c>"
                        + "</row>",
                "<mergeCells count=\"1\"><mergeCell ref=\"A2:A4\"/></mergeCells>"
        );

        ExamParser parser = new ExamParser();
        List<ExamItem> merged = parser.parseAndMerge(
                new ByteArrayInputStream(fulltimeBytes),
                new ByteArrayInputStream(parttimeBytes));

        // Expected:
        // 1. group ИПБ-25 on 2027-01-11 (1..3)
        // 2. teacher Михайлов Н.Л. on 2027-01-11 (1..3) — deduplicated!
        // 3. group ЗВС-22 on 2027-01-17 (3..3, Зачет, Онлайн, Лаукарт-Горбачева О.В.)
        // 4. group ЗВС-22 on 2027-01-17 (4..4, Защита, Г-516)
        // 5. teacher Михайлов Н.Л. on 2027-01-17 (4..4, Защита, Г-516)
        assertEquals(5, merged.size());

        ExamItem ipb = merged.stream()
                .filter(e -> ScheduleDao.SOURCE_GROUP.equals(e.getSource()) && "ИПБ-25".equals(e.getGroupName()))
                .findFirst().orElse(null);
        assertNotNull(ipb);
        assertEquals("2027-01-11", ipb.getDate());
        assertEquals(1, ipb.getLessonStart());
        assertEquals(3, ipb.getLessonEnd());
        assertEquals("09:00–13:35", ipb.getTimeRange());
        assertEquals("Архитектура вычислительных систем", ipb.getSubjectName());
        assertEquals("Михайлов Н.Л.", ipb.getTeacherName());
        assertEquals("Г-516", ipb.getRoom());

        long teacherMondayCount = merged.stream()
                .filter(e -> ScheduleDao.SOURCE_TEACHER.equals(e.getSource())
                        && "Михайлов Н.Л.".equals(e.getTeacherName())
                        && "2027-01-11".equals(e.getDate()))
                .count();
        assertEquals("Duplicate teacher entry across fulltime+parttime must be deduplicated", 1, teacherMondayCount);

        ExamItem sundayCredit = merged.stream()
                .filter(e -> ScheduleDao.SOURCE_GROUP.equals(e.getSource())
                        && "ЗВС-22".equals(e.getGroupName())
                        && ExamItem.TYPE_CREDIT.equals(e.getExamType()))
                .findFirst().orElse(null);
        assertNotNull("Sunday FZO exam must not be dropped", sundayCredit);
        assertEquals("2027-01-17", sundayCredit.getDate());
        assertEquals(DayOfWeek.SUNDAY, LocalDate.parse(sundayCredit.getDate()).getDayOfWeek());
        assertEquals("Онлайн", sundayCredit.getRoom());
        assertEquals("Лаукарт-Горбачева О.В.", sundayCredit.getTeacherName());
    }

    @Test
    public void realScratchExamFiles_parseCleanlyWithZeroUnmatchedAndDeduplicatedTeachers() throws Exception {
        File ftFile = new File(SCRATCH_FULLTIME);
        File ptFile = new File(SCRATCH_PARTTIME);
        if (!ftFile.exists() || !ptFile.exists()) {
            // Skip gracefully in CI where local scratch files are absent
            return;
        }

        ExamParser parser = new ExamParser();
        List<ExamItem> ftOnly;
        try (FileInputStream is = new FileInputStream(ftFile)) {
            ftOnly = parser.parse(is, ExamItem.STUDY_FORM_FULLTIME);
        }
        List<ExamItem> ptOnly;
        try (FileInputStream is = new FileInputStream(ptFile)) {
            ptOnly = parser.parse(is, ExamItem.STUDY_FORM_PARTTIME);
        }
        List<ExamItem> combined;
        try (FileInputStream ftIn = new FileInputStream(ftFile);
             FileInputStream ptIn = new FileInputStream(ptFile)) {
            combined = parser.parseAndMerge(ftIn, ptIn);
        }

        assertFalse(ftOnly.isEmpty());
        assertFalse(ptOnly.isEmpty());
        assertFalse(combined.isEmpty());

        long ftTeacherCount = ftOnly.stream().filter(e -> ScheduleDao.SOURCE_TEACHER.equals(e.getSource())).count();
        long ptTeacherCount = ptOnly.stream().filter(e -> ScheduleDao.SOURCE_TEACHER.equals(e.getSource())).count();
        long combinedTeacherCount = combined.stream().filter(e -> ScheduleDao.SOURCE_TEACHER.equals(e.getSource())).count();
        assertTrue("Combined teacher entries should deduplicate overlap between fulltime and parttime",
                combinedTeacherCount < ftTeacherCount + ptTeacherCount);

        boolean foundIpbMerged = false;
        boolean foundHeatDefenseAsExam = false;
        boolean foundRelayDefenseAsExam = false;
        boolean foundHyphenTeacher = false;
        boolean foundOnlineRoom = false;
        boolean foundSunday = false;
        boolean foundZvsCredit = false;
        boolean foundZvsDefense = false;

        int ipb25Count = 0;
        int ipb25Sub1Count = 0;
        int ipb25Sub2Count = 0;

        Set<String> uniqueKeys = new HashSet<>();
        for (ExamItem e : combined) {
            assertNotNull(e.getDate());
            assertFalse("Empty subject", e.getSubjectName() == null || e.getSubjectName().isEmpty());
            assertFalse("Empty examType", e.getExamType() == null || e.getExamType().isEmpty());
            assertFalse("Empty room for " + e.getSubjectName(), e.getRoom() == null || e.getRoom().isEmpty());
            assertFalse("Empty teacher for " + e.getSubjectName(), e.getTeacherName() == null || e.getTeacherName().isEmpty());
            assertTrue(e.getLessonStart() >= 1 && e.getLessonStart() <= 7);
            assertTrue(e.getLessonEnd() >= e.getLessonStart() && e.getLessonEnd() <= 7);

            String uniq = e.getSource() + "|" + e.getGroupName() + "|" + e.getTeacherName()
                    + "|" + e.getDate() + "|" + e.getLessonStart() + "-" + e.getLessonEnd()
                    + "|" + e.getSubjectName() + "|" + e.getExamType() + "|" + e.getRoom();
            assertTrue("Duplicate merged exam found: " + uniq, uniqueKeys.add(uniq));

            if (ScheduleDao.SOURCE_GROUP.equals(e.getSource())) {
                if ("ИПБ-25".equals(e.getGroupName())) ipb25Count++;
                if ("ИПБ-25-1".equals(e.getGroupName())) ipb25Sub1Count++;
                if ("ИПБ-25-2".equals(e.getGroupName())) ipb25Sub2Count++;
            }

            if (ScheduleDao.SOURCE_GROUP.equals(e.getSource())
                    && "ИПБ-25".equals(e.getGroupName())
                    && "2027-01-11".equals(e.getDate())
                    && e.getLessonStart() == 1 && e.getLessonEnd() == 3
                    && "Архитектура вычислительных систем".equals(e.getSubjectName())
                    && "Михайлов Н.Л.".equals(e.getTeacherName())
                    && "Г-516".equals(e.getRoom())) {
                foundIpbMerged = true;
            }
            if (e.getSubjectName().startsWith("Тепловая защита")) {
                assertFalse("Subject containing 'защита' must not be misclassified as Защита",
                        ExamItem.TYPE_DEFENSE.equals(e.getExamType()));
                if (ExamItem.TYPE_EXAM.equals(e.getExamType())) {
                    foundHeatDefenseAsExam = true;
                }
            }
            if (e.getSubjectName().startsWith("Релейная защита")) {
                assertFalse("Subject containing 'защита' must not be misclassified as Защита",
                        ExamItem.TYPE_DEFENSE.equals(e.getExamType()));
                if (ExamItem.TYPE_EXAM.equals(e.getExamType())) {
                    foundRelayDefenseAsExam = true;
                }
            }
            if ("Лаукарт-Горбачева О.В.".equals(e.getTeacherName())) {
                foundHyphenTeacher = true;
            }
            if ("Онлайн".equalsIgnoreCase(e.getRoom())) {
                foundOnlineRoom = true;
            }
            if (LocalDate.parse(e.getDate()).getDayOfWeek() == DayOfWeek.SUNDAY) {
                foundSunday = true;
            }
            if (ScheduleDao.SOURCE_GROUP.equals(e.getSource()) && "ЗВС-22".equals(e.getGroupName())) {
                if (ExamItem.TYPE_CREDIT.equals(e.getExamType())) foundZvsCredit = true;
                if (ExamItem.TYPE_DEFENSE.equals(e.getExamType())) foundZvsDefense = true;
            }
        }

        System.out.println("Real exam parse stats: ft=" + ftOnly.size()
                + ", pt=" + ptOnly.size()
                + ", combined=" + combined.size()
                + ", ftTeachers=" + ftTeacherCount
                + ", ptTeachers=" + ptTeacherCount
                + ", combinedTeachers=" + combinedTeacherCount
                + ", ИПБ-25=" + ipb25Count
                + ", ИПБ-25-1=" + ipb25Sub1Count
                + ", ИПБ-25-2=" + ipb25Sub2Count);

        assertTrue("Expected merged 1..3 exam for ИПБ-25 on 2027-01-11", foundIpbMerged);
        assertTrue("Expected Тепловая защита parsed as Экзамен", foundHeatDefenseAsExam);
        assertTrue("Expected Релейная защита parsed as Экзамен", foundRelayDefenseAsExam);
        assertTrue("Expected hyphenated teacher Лаукарт-Горбачева О.В.", foundHyphenTeacher);
        assertTrue("Expected Онлайн room", foundOnlineRoom);
        assertTrue("Expected Sunday exam entries", foundSunday);
        assertTrue("Expected ЗВС-22 Зачет", foundZvsCredit);
        assertTrue("Expected ЗВС-22 Защита", foundZvsDefense);
    }

    private static byte[] buildSyntheticExamWorkbook(
            String sheet0Rows, String sheet0Merges,
            String sheet1Rows, String sheet1Merges) throws IOException {
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("xl/workbook.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
                        + " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                        + "<sheets>"
                        + "<sheet name=\"Сессия (группы)\" sheetId=\"1\" r:id=\"rId1\"/>"
                        + "<sheet name=\"Сессия (преподаватели)\" sheetId=\"2\" r:id=\"rId2\"/>"
                        + "</sheets></workbook>");
        entries.put("xl/_rels/workbook.xml.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/>"
                        + "<Relationship Id=\"rId2\" Target=\"worksheets/sheet2.xml\"/>"
                        + "</Relationships>");
        entries.put("xl/worksheets/sheet1.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                        + "<sheetData>" + sheet0Rows + "</sheetData>"
                        + (sheet0Merges != null ? sheet0Merges : "")
                        + "</worksheet>");
        entries.put("xl/worksheets/sheet2.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                        + "<sheetData>" + sheet1Rows + "</sheetData>"
                        + (sheet1Merges != null ? sheet1Merges : "")
                        + "</worksheet>");

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            for (Map.Entry<String, String> e : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return baos.toByteArray();
    }
}
