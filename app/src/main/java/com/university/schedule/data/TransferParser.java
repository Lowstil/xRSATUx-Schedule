package com.university.schedule.data;

import android.util.Log;

import com.university.schedule.model.TransferItem;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Парсер файла "Журнал переносов" (отдельный .xlsx, отдельный от основного
 * расписания). Содержит два листа:
 *
 * "Переносы" — столбцы фиксированы по ПОЗИЦИИ (не по названию, т.к. в файле
 * встречаются опечатки в заголовках вроде "пропущеного"):
 *   0=ФИО преподавателя, 1=Дисциплина, 2=Группа/поток,
 *   3=Дата пропущенного занятия, 4=Пара пропущенного занятия,
 *   5=Дата проведения занятия, 6=Пара проведения занятия,
 *   7=Заменяющий преподаватель, 8=Аудитория.
 * Одна строка листа порождает:
 *   - TransferItem(REMOVAL) на старую дату/пару, если она указана
 *     (бывают строки без неё — устоявшийся перенос без явной старой пары);
 *   - TransferItem(ADDITION) на новую дату/пару, если она указана
 *     (бывают строки-отмены без новой пары — занятие просто снимается).
 *   REMOVAL и ADDITION одной строки связаны linkId, чтобы UI мог показать
 *   их как одну логическую замену ("перенесено на ...").
 *
 * "Аудитории" — столбцы фиксированы по позиции:
 *   0=Дата проведения, 1=Время проведения, 2=ФИО преподавателя, 3=Кафедра,
 *   4=Дисциплина, 5=Группа/поток, 6=Аудитория, 7=Примечания.
 * Каждая строка — TransferItem(ROOM_CHANGE): день/пара из обычного
 * расписания сохраняются, но аудитория меняется.
 */
public class TransferParser {

    private static final String TAG = "TransferParser";
    private static final long MAX_XLSX_SIZE_BYTES = 50L * 1024 * 1024; // 50 МБ

    public List<TransferItem> parse(InputStream in) throws Exception {
        List<TransferItem> result = new ArrayList<>();
        LiteXlsxReader.WorkbookData wb = LiteXlsxReader.open(
                in, MAX_XLSX_SIZE_BYTES,
                LiteXlsxReader.DEFAULT_MAX_UNCOMPRESSED_BYTES,
                LiteXlsxReader.DEFAULT_MAX_ENTRIES);
        boolean date1904 = wb.isDate1904();

        int transfersIdx = findSheetIndex(wb, "Перенос");
        if (transfersIdx >= 0) {
            result.addAll(parseTransfersSheet(wb.readSheet(transfersIdx, true), date1904));
        } else {
            Log.w(TAG, "Лист \"Переносы\" не найден");
        }
        int roomsIdx = findSheetIndex(wb, "Аудитор");
        if (roomsIdx >= 0) {
            result.addAll(parseRoomsSheet(wb.readSheet(roomsIdx, true), date1904));
        } else {
            Log.w(TAG, "Лист \"Аудитории\" не найден (необязательный)");
        }
        Log.d(TAG, "Распознано переносов/замен: " + result.size());
        return result;
    }

    /** Ищет лист, чьё имя содержит фрагмент (без учёта регистра) — устойчиво к вариациям названия. */
    private int findSheetIndex(LiteXlsxReader.WorkbookData wb, String nameContains) {
        String lowContains = nameContains.toLowerCase(Locale.ROOT);
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (name != null && name.toLowerCase(Locale.ROOT).contains(lowContains)) {
                return i;
            }
        }
        return -1;
    }

    private List<TransferItem> parseTransfersSheet(LiteXlsxReader.SheetData sheet, boolean date1904) {
        List<TransferItem> out = new ArrayList<>();
        int headerRow = findHeaderRow(sheet, 0, "ФИО преподавателя");
        if (headerRow < 0) {
            Log.w(TAG, "Не найдена шапка на листе \"Переносы\"");
            return out;
        }
        long nextLinkId = 1;
        for (int r = headerRow + 1; r <= sheet.getLastRowNum(); r++) {
            LiteXlsxReader.RowData row = sheet.getRow(r);
            if (row == null) continue;

            String teacher = trim(getStr(row.getCell(0)));
            String subject = trim(getStr(row.getCell(1)));
            String group = trim(getStr(row.getCell(2)));
            if (teacher.isEmpty() && subject.isEmpty() && group.isEmpty()) continue; // пустая строка

            LocalDate removalDate = getDate(row.getCell(3), date1904);
            int removalLesson = parseLessonNumber(getStr(row.getCell(4)));
            LocalDate additionDate = getDate(row.getCell(5), date1904);
            int additionLesson = parseLessonNumber(getStr(row.getCell(6)));
            String substitute = trim(getStr(row.getCell(7)));
            String room = trim(getStr(row.getCell(8)));

            long linkId = nextLinkId++;

            if (removalDate != null && removalLesson > 0) {
                TransferItem removal = new TransferItem();
                removal.setKind(TransferItem.KIND_REMOVAL);
                removal.setDate(removalDate.toString());
                removal.setLessonNumber(removalLesson);
                removal.setGroupName(group);
                removal.setSubjectName(subject);
                removal.setTeacherName(teacher);
                removal.setSubstituteTeacher(substitute.isEmpty() ? null : substitute);
                removal.setLinkId(linkId);
                out.add(removal);
            }
            if (additionDate != null && additionLesson > 0) {
                TransferItem addition = new TransferItem();
                addition.setKind(TransferItem.KIND_ADDITION);
                addition.setDate(additionDate.toString());
                addition.setLessonNumber(additionLesson);
                addition.setGroupName(group);
                addition.setSubjectName(subject);
                addition.setTeacherName(teacher);
                addition.setSubstituteTeacher(substitute.isEmpty() ? null : substitute);
                addition.setRoom(room.isEmpty() ? null : room);
                addition.setLinkId(linkId);
                if (removalDate != null) {
                    if (removalLesson > 0) {
                        addition.setNote("Перенесено с " + formatRu(removalDate) + ", " + removalLesson + " пара");
                    } else {
                        addition.setNote("Перенесено с " + formatRu(removalDate));
                    }
                }
                out.add(addition);
            }
        }
        return out;
    }

    private List<TransferItem> parseRoomsSheet(LiteXlsxReader.SheetData sheet, boolean date1904) {
        List<TransferItem> out = new ArrayList<>();
        int headerRow = findHeaderRow(sheet, 0, "Дата проведения");
        if (headerRow < 0) {
            Log.w(TAG, "Не найдена шапка на листе \"Аудитории\"");
            return out;
        }
        for (int r = headerRow + 1; r <= sheet.getLastRowNum(); r++) {
            LiteXlsxReader.RowData row = sheet.getRow(r);
            if (row == null) continue;

            LocalDate date = getDate(row.getCell(0), date1904);
            int lesson = parseLessonNumber(getStr(row.getCell(1)));
            String teacher = trim(getStr(row.getCell(2)));
            String subject = trim(getStr(row.getCell(4)));
            String group = trim(getStr(row.getCell(5)));
            String room = trim(getStr(row.getCell(6)));
            String note = trim(getStr(row.getCell(7)));
            if (date == null || lesson <= 0) continue;
            if (teacher.isEmpty() && subject.isEmpty() && group.isEmpty()) continue;

            TransferItem item = new TransferItem();
            item.setKind(TransferItem.KIND_ROOM_CHANGE);
            item.setDate(date.toString());
            item.setLessonNumber(lesson);
            item.setGroupName(group);
            item.setSubjectName(subject);
            item.setTeacherName(teacher);
            item.setRoom(room.isEmpty() ? null : room);
            item.setNote(note.isEmpty() ? null : note);
            out.add(item);
        }
        return out;
    }

    private int findHeaderRow(LiteXlsxReader.SheetData sheet, int col, String expectedContains) {
        int limit = Math.min(9, sheet.getLastRowNum() + 1);
        String expectedLow = expectedContains.toLowerCase(Locale.ROOT);
        for (int r = 0; r < limit; r++) {
            LiteXlsxReader.RowData row = sheet.getRow(r);
            if (row == null) continue;
            String v = trim(getStr(row.getCell(col)));
            if (v.toLowerCase(Locale.ROOT).contains(expectedLow)) return r;
        }
        return -1;
    }

    /** Лениво извлекает номер пары ("1 пара", "3пара ", "5  пара", "–" -> -1). */
    private int parseLessonNumber(String s) {
        if (s == null) return -1;
        String digits = s.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return -1;
        try {
            int n = Integer.parseInt(digits);
            return (n >= 1 && n <= 7) ? n : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static final java.time.format.DateTimeFormatter[] DATE_FORMATTERS = new java.time.format.DateTimeFormatter[] {
        java.time.format.DateTimeFormatter.ISO_LOCAL_DATE,
        java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"),
        java.time.format.DateTimeFormatter.ofPattern("d.M.yyyy"),
        java.time.format.DateTimeFormatter.ofPattern("dd.MM.yy")
    };

    private LocalDate getDate(LiteXlsxReader.CellValue cell, boolean date1904) {
        if (cell == null) return null;
        try {
            if (cell.type == LiteXlsxReader.CellType.NUMERIC) {
                double val = cell.numericValue;
                if (cell.dateFormatted || (val >= 35000 && val <= 70000)) {
                    return LiteXlsxReader.excelSerialToLocalDate(val, date1904);
                }
            }
            if (cell.type == LiteXlsxReader.CellType.STRING) {
                String s = cell.stringValue;
                if (s == null || s.trim().isEmpty()) return null;
                String clean = s.trim();
                for (java.time.format.DateTimeFormatter df : DATE_FORMATTERS) {
                    try {
                        return LocalDate.parse(clean, df);
                    } catch (Exception ignored) {}
                }
            }
        } catch (Exception e) {
            return null;
        }
        return null;
    }

    private String formatRu(LocalDate d) {
        return String.format(Locale.ROOT, "%02d.%02d.%04d", d.getDayOfMonth(), d.getMonthValue(), d.getYear());
    }

    private String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private String getStr(LiteXlsxReader.CellValue cell) {
        if (cell == null) return null;
        if (cell.type == LiteXlsxReader.CellType.NUMERIC && cell.dateFormatted) {
            return null; // даты читаются через getDate()
        }
        return cell.asDisplayString();
    }
}
