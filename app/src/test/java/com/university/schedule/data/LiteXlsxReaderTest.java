package com.university.schedule.data;

import com.university.schedule.model.ScheduleItem;
import com.university.schedule.model.TransferItem;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Unit tests for {@link LiteXlsxReader}, {@link ExcelParser}, and {@link TransferParser}
 * including golden-baseline regression verification against the real bundled
 * {@code app/src/main/assets/schedule.xlsx}.
 */
public class LiteXlsxReaderTest {

    // Golden baseline captured from Apache POI 5.2.5 on app/src/main/assets/schedule.xlsx
    private static final int EXPECTED_GROUPS_ITEMS = 4411;
    private static final int EXPECTED_DISTINCT_GROUPS = 142;
    private static final String EXPECTED_GROUPS_SHA256 =
            "f578425981d2edbd59a6154ae6bf2d47f24361e5afefee316424f5260ba5676c";

    private static final int EXPECTED_TEACHERS_ITEMS = 1976;
    private static final int EXPECTED_DISTINCT_TEACHERS = 164;
    private static final String EXPECTED_TEACHERS_SHA256 =
            "cc6fcf704ef882109a3216fdbc18f0e256be0abda27e683db0fecb9d7dc0b0d3";

    private static File resolveScheduleAsset() {
        File f = new File("src/main/assets/schedule.xlsx");
        if (f.exists()) return f;
        f = new File("app/src/main/assets/schedule.xlsx");
        assertTrue("schedule.xlsx asset must exist for tests", f.exists());
        return f;
    }

    private static String fingerprint(List<ScheduleItem> items) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        for (ScheduleItem it : items) {
            String line = it.getSource() + "|" + it.getWeekType() + "|" + it.getDayOfWeek() + "|"
                    + it.getLessonNumber() + "|" + it.getGroupName() + "|" + it.getTeacherName() + "|"
                    + it.getSubjectName() + "|" + it.getLessonType() + "|" + it.getRoom() + "|"
                    + it.getWeekSpec() + "\n";
            md.update(line.getBytes(StandardCharsets.UTF_8));
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : md.digest()) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }

    private static byte[] buildZip(Map<String, String> entries) throws IOException {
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

    @Test
    public void realScheduleXlsx_matchesApachePoiGoldenBaselineExactly() throws Exception {
        File xlsx = resolveScheduleAsset();

        try (FileInputStream fis = new FileInputStream(xlsx)) {
            LiteXlsxReader.WorkbookData wb = LiteXlsxReader.open(fis);
            assertEquals(3, wb.getNumberOfSheets());
            assertEquals("Расписание (группы)", wb.getSheetName(0));
            assertEquals("Расписание (преподаватели)", wb.getSheetName(1));
            assertEquals("Расписание (помещения)", wb.getSheetName(2));
        }

        ExcelParser parser = new ExcelParser();

        long t0 = System.nanoTime();
        List<ScheduleItem> groups;
        try (FileInputStream fis = new FileInputStream(xlsx)) {
            groups = parser.parseGroups(fis);
        }
        long t1 = System.nanoTime();

        List<ScheduleItem> teachers;
        try (FileInputStream fis = new FileInputStream(xlsx)) {
            teachers = parser.parseTeachers(fis);
        }
        long t2 = System.nanoTime();

        long groupsMs = (t1 - t0) / 1_000_000L;
        long teachersMs = (t2 - t1) / 1_000_000L;
        System.out.println("LiteXlsxReader parseGroups=" + groupsMs + "ms, parseTeachers=" + teachersMs + "ms");

        Set<String> distinctGroups = new TreeSet<>();
        for (ScheduleItem it : groups) {
            if (it.getGroupName() != null) distinctGroups.add(it.getGroupName());
        }
        Set<String> distinctTeachers = new TreeSet<>();
        for (ScheduleItem it : teachers) {
            if (it.getTeacherName() != null) distinctTeachers.add(it.getTeacherName());
        }

        assertEquals(EXPECTED_GROUPS_ITEMS, groups.size());
        assertEquals(EXPECTED_DISTINCT_GROUPS, distinctGroups.size());
        assertEquals("Groups output must match Apache POI baseline byte-for-byte",
                EXPECTED_GROUPS_SHA256, fingerprint(groups));

        assertEquals(EXPECTED_TEACHERS_ITEMS, teachers.size());
        assertEquals(EXPECTED_DISTINCT_TEACHERS, distinctTeachers.size());
        assertEquals("Teachers output must match Apache POI baseline byte-for-byte",
                EXPECTED_TEACHERS_SHA256, fingerprint(teachers));

        assertTrue("Streaming parse should be fast (< 2000ms), was " + (groupsMs + teachersMs) + "ms",
                (groupsMs + teachersMs) < 2000L);
    }

    @Test
    public void parsesColumnAndRowReferences() {
        assertEquals(0, LiteXlsxReader.parseColIndex("A1"));
        assertEquals(25, LiteXlsxReader.parseColIndex("Z99"));
        assertEquals(26, LiteXlsxReader.parseColIndex("AA1"));
        assertEquals(54, LiteXlsxReader.parseColIndex("BC42"));
        assertEquals(0, LiteXlsxReader.parseRowIndex("A1"));
        assertEquals(41, LiteXlsxReader.parseRowIndex("BC42"));
    }

    @Test
    public void parsesRichTextSharedStringsInlineStrBooleanNumericAndMergedCells() throws Exception {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("xl/workbook.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
                        + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                        + "<sheets><sheet name=\"TestSheet\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
        files.put("xl/_rels/workbook.xml.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/></Relationships>");
        files.put("xl/sharedStrings.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                        + "<si><r><t xml:space=\"preserve\">Hello </t></r><r><t>World</t></r>"
                        + "<rPh sb=\"0\" eb=\"1\"><t>PHONETIC</t></rPh></si>"
                        + "</sst>");
        files.put("xl/worksheets/sheet1.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                        + "<sheetData>"
                        + "<row r=\"1\">"
                        + "  <c r=\"A1\" t=\"s\"><v>0</v></c>"
                        + "  <c r=\"B1\" t=\"inlineStr\"><is><t>Inline Text</t></is></c>"
                        + "  <c r=\"C1\" t=\"str\"><v>Formula Result</v></c>"
                        + "  <c r=\"D1\" t=\"b\"><v>1</v></c>"
                        + "  <c r=\"E1\"><v>42</v></c>"
                        + "  <c r=\"BC1\" t=\"n\"><v>7</v></c>"
                        + "</row>"
                        + "<row r=\"2\"><c r=\"B2\"><v>10</v></c></row>"
                        + "</sheetData>"
                        + "<mergeCells count=\"1\"><mergeCell ref=\"A1:A2\"/></mergeCells>"
                        + "</worksheet>");

        byte[] zip = buildZip(files);
        LiteXlsxReader.WorkbookData wb = LiteXlsxReader.open(new ByteArrayInputStream(zip));
        LiteXlsxReader.SheetData sheet = wb.readSheet(0, true);

        assertEquals("Hello World", sheet.getRow(0).getCell(0).asDisplayString());
        assertEquals("Inline Text", sheet.getRow(0).getCell(1).asDisplayString());
        assertEquals("Formula Result", sheet.getRow(0).getCell(2).asDisplayString());
        assertEquals("true", sheet.getRow(0).getCell(3).asDisplayString());
        assertEquals("42", sheet.getRow(0).getCell(4).asDisplayString());
        assertEquals("7", sheet.getRow(0).getCell(54).asDisplayString());
        // Merged cell A1:A2 should propagate "Hello World" into A2
        assertEquals("Hello World", sheet.getRow(1).getCell(0).asDisplayString());
    }

    @Test
    public void parsesExcelDatesAndTransfersSheet() throws Exception {
        // 46062 in Excel 1900 system = 2026-02-09
        assertEquals(LocalDate.of(2026, 2, 9), LiteXlsxReader.excelSerialToLocalDate(46062, false));
        assertEquals(LocalDate.of(2026, 2, 10), LiteXlsxReader.excelSerialToLocalDate(46063, false));

        Map<String, String> files = new LinkedHashMap<>();
        files.put("xl/workbook.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
                        + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                        + "<sheets><sheet name=\"Переносы\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
        files.put("xl/_rels/workbook.xml.rels",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/></Relationships>");
        files.put("xl/styles.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                        + "<cellXfs count=\"2\"><xf numFmtId=\"0\"/><xf numFmtId=\"14\"/></cellXfs>"
                        + "</styleSheet>");
        files.put("xl/worksheets/sheet1.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                        + "<sheetData>"
                        + "<row r=\"1\"><c r=\"A1\" t=\"inlineStr\"><is><t>ФИО преподавателя</t></is></c></row>"
                        + "<row r=\"2\">"
                        + "  <c r=\"A2\" t=\"inlineStr\"><is><t>Сизов П.В.</t></is></c>"
                        + "  <c r=\"B2\" t=\"inlineStr\"><is><t>Системное ПО</t></is></c>"
                        + "  <c r=\"C2\" t=\"inlineStr\"><is><t>ИВБ-24</t></is></c>"
                        + "  <c r=\"D2\" s=\"1\"><v>46062</v></c>"
                        + "  <c r=\"E2\" t=\"inlineStr\"><is><t>2 пара</t></is></c>"
                        + "  <c r=\"F2\" s=\"1\"><v>46063</v></c>"
                        + "  <c r=\"G2\" t=\"inlineStr\"><is><t>3 пара</t></is></c>"
                        + "  <c r=\"I2\" t=\"inlineStr\"><is><t>Г-519</t></is></c>"
                        + "</row>"
                        + "</sheetData></worksheet>");

        TransferParser tp = new TransferParser();
        List<TransferItem> items = tp.parse(new ByteArrayInputStream(buildZip(files)));
        assertEquals(2, items.size());
        assertEquals(TransferItem.KIND_REMOVAL, items.get(0).getKind());
        assertEquals("2026-02-09", items.get(0).getDate());
        assertEquals(2, items.get(0).getLessonNumber());

        assertEquals(TransferItem.KIND_ADDITION, items.get(1).getKind());
        assertEquals("2026-02-10", items.get(1).getDate());
        assertEquals(3, items.get(1).getLessonNumber());
        assertEquals("Г-519", items.get(1).getRoom());
        assertNotNull(items.get(1).getNote());
        assertTrue(items.get(1).getNote().contains("09.02.2026"));
    }

    @Test
    public void blocksZipSlipAndZipBombAndInvalidZip() throws Exception {
        // 1. Zip Slip
        Map<String, String> slip = new LinkedHashMap<>();
        slip.put("../evil.xml", "<x/>");
        try {
            LiteXlsxReader.open(new ByteArrayInputStream(buildZip(slip)));
            fail("Expected Zip Slip to be rejected");
        } catch (LiteXlsxReader.XlsxFormatException expected) {
            assertTrue(expected.getMessage().contains("Zip Slip"));
        }

        // 2. Zip Bomb (uncompressed size limit)
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 5000; i++) big.append("AAAAAAAAAA");
        Map<String, String> bomb = new LinkedHashMap<>();
        bomb.put("xl/workbook.xml", big.toString());
        try {
            LiteXlsxReader.open(new ByteArrayInputStream(buildZip(bomb)), 1024 * 1024, 1024, 100);
            fail("Expected Zip Bomb limit to trigger");
        } catch (LiteXlsxReader.XlsxFormatException expected) {
            assertTrue(expected.getMessage().contains("Zip Bomb"));
        }

        // 3. Invalid non-ZIP stream
        try {
            LiteXlsxReader.open(new ByteArrayInputStream("not a zip".getBytes(StandardCharsets.UTF_8)));
            fail("Expected invalid ZIP to throw");
        } catch (LiteXlsxReader.XlsxFormatException expected) {
            assertFalse(expected.getMessage().isEmpty());
        }
    }
}
