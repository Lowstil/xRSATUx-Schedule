package com.university.schedule.data;

import android.util.Log;

import com.university.schedule.data.db.ScheduleDao;
import com.university.schedule.model.ExamItem;
import com.university.schedule.util.Constants;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Парсер файлов расписания экзаменационной сессии РГАТУ (очной и заочной/ФЗО форм).
 *
 * Структура обоих .xlsx идентична:
 * - Лист 0: "Сессия (группы)" (A1='Дата', B1='Группа', C1+ = названия групп/подгрупп)
 * - Лист 1: "Сессия (преподаватели)" (A1='Дата', B1='Преподаватель', C1+ = ФИО преподавателей)
 *
 * Ячейки разбираются СПРАВА НАЛЕВО по грамматике:
 *   <GROUP_LIST> <SUBJECT> <CONTROL_TYPE> <TEACHER_SURNAME I.I.> <ROOM>
 * Это исключает ложные срабатывания на предметах со словом "защита"
 * (например, "Тепловая защита и системы охлаждения ГТД Экзамен ...").
 *
 * Подряд идущие пары одного и того же экзамена (например, 1, 2, 3 пара) объединяются
 * в один ExamItem с диапазоном lessonStart..lessonEnd. При объединении очного и
 * заочного файлов дубликаты (особенно на листе преподавателей) автоматически удаляются.
 */
public class ExamParser {

    private static final String TAG = "ExamParser";
    private static final long MAX_XLSX_SIZE_BYTES = 50L * 1024 * 1024;

    private static final Pattern TEACHER_PATTERN = Pattern.compile(
            "([А-ЯЁA-Z][а-яёa-z]+(?:-[А-ЯЁA-Z][а-яёa-z]+)?\\s+[А-ЯЁA-Z]\\.(?:\\s*[А-ЯЁA-Z]\\.)?)");

    private static final Pattern CONTROL_TYPE_END_PATTERN = Pattern.compile(
            "(?:^|\\s)(Диф\\.\\s*зач[её]т|Экзамен|Зач[её]т|Защита|Консультация)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Pattern GROUP_TOKEN = Pattern.compile(
            "^[A-Za-zА-Яа-яЁё][A-Za-zА-Яа-яЁё0-9()]*-\\d+[A-Za-zА-Яа-яЁё0-9().-]*$");

    private static final Pattern LESSON_NUM_PATTERN = Pattern.compile("(\\d+)");

    private static final DateTimeFormatter[] DATE_FORMATTERS = {
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("dd.MM.yyyy"),
            DateTimeFormatter.ofPattern("d.M.yyyy")
    };

    /** Разбирает один файл расписания сессии (оба листа: группы + преподаватели) и объединяет смежные пары. */
    public List<ExamItem> parse(InputStream in, String studyForm) throws Exception {
        List<ExamItem> raw = parseRawSlots(in, studyForm);
        return deduplicateAndMerge(raw);
    }

    /**
     * Разбирает очный и заочный (ФЗО) файлы расписания сессии, удаляет дубликаты
     * и объединяет подряд идущие слоты. Любой из потоков может быть {@code null}.
     */
    public List<ExamItem> parseAndMerge(InputStream fulltimeIn, InputStream parttimeIn) throws Exception {
        List<ExamItem> raw = new ArrayList<>();
        if (fulltimeIn != null) {
            raw.addAll(parseRawSlots(fulltimeIn, ExamItem.STUDY_FORM_FULLTIME));
        }
        if (parttimeIn != null) {
            raw.addAll(parseRawSlots(parttimeIn, ExamItem.STUDY_FORM_PARTTIME));
        }
        return deduplicateAndMerge(raw);
    }

    List<ExamItem> parseRawSlots(InputStream in, String studyForm) throws Exception {
        List<ExamItem> raw = new ArrayList<>();
        if (in == null) return raw;

        String form = (studyForm != null && !studyForm.isEmpty())
                ? studyForm : ExamItem.STUDY_FORM_FULLTIME;

        LiteXlsxReader.WorkbookData wb = LiteXlsxReader.open(
                in, MAX_XLSX_SIZE_BYTES,
                LiteXlsxReader.DEFAULT_MAX_UNCOMPRESSED_BYTES,
                LiteXlsxReader.DEFAULT_MAX_ENTRIES);
        boolean date1904 = wb.isDate1904();

        int groupsIdx = findTargetSheetIndex(wb, "групп", Constants.SHEET_INDEX_GROUPS, ScheduleDao.SOURCE_GROUP);
        if (groupsIdx >= 0) {
            raw.addAll(parseSheet(wb.readSheet(groupsIdx, true), date1904, ScheduleDao.SOURCE_GROUP, form));
        } else {
            Log.w(TAG, "Лист сессии (группы) не найден");
        }

        int teachersIdx = findTargetSheetIndex(wb, "преподават", Constants.SHEET_INDEX_TEACHERS, ScheduleDao.SOURCE_TEACHER);
        if (teachersIdx >= 0) {
            raw.addAll(parseSheet(wb.readSheet(teachersIdx, true), date1904, ScheduleDao.SOURCE_TEACHER, form));
        } else {
            Log.w(TAG, "Лист сессии (преподаватели) не найден");
        }

        Log.d(TAG, "Распознано сырых слотов сессии (" + form + "): " + raw.size());
        return raw;
    }

    private int findTargetSheetIndex(LiteXlsxReader.WorkbookData wb, String keyword, int defaultIndex, String source) {
        if (keyword != null) {
            String lowKeyword = keyword.toLowerCase(Locale.ROOT);
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                String name = wb.getSheetName(i);
                if (name == null) continue;
                String low = name.toLowerCase(Locale.ROOT);
                if (ScheduleDao.SOURCE_GROUP.equals(source)) {
                    if (low.contains(lowKeyword) && !low.contains("преподават") && !low.contains("помещен")) {
                        return i;
                    }
                } else if (ScheduleDao.SOURCE_TEACHER.equals(source)) {
                    if (low.contains(lowKeyword)) {
                        return i;
                    }
                }
            }
        }
        if (defaultIndex >= 0 && defaultIndex < wb.getNumberOfSheets()) {
            return defaultIndex;
        }
        return -1;
    }

    private List<ExamItem> parseSheet(LiteXlsxReader.SheetData sheet, boolean date1904,
                                      String source, String studyForm) {
        List<ExamItem> out = new ArrayList<>();
        int headerRowIdx = findHeaderRow(sheet);
        if (headerRowIdx < 0) {
            Log.w(TAG, "Не найдена строка-шапка на листе " + sheet.getName());
            return out;
        }

        LiteXlsxReader.RowData headerRow = sheet.getRow(headerRowIdx);
        int headerLen = headerRow.getLastCellNum();
        if (headerLen <= 2) return out;

        String[] header = new String[headerLen];
        for (int c = 0; c < headerLen; c++) {
            header[c] = trim(getStr(headerRow.getCell(c)));
        }

        LocalDate currentDate = null;
        for (int r = headerRowIdx + 1; r <= sheet.getLastRowNum(); r++) {
            LiteXlsxReader.RowData row = sheet.getRow(r);
            if (row == null) continue;

            LocalDate rowDate = parseDate(row.getCell(0), date1904);
            if (rowDate != null) {
                currentDate = rowDate;
            }
            if (currentDate == null) continue;

            String lessonRaw = trim(getStr(row.getCell(1)));
            int lesson = parseLessonNumber(lessonRaw);
            if (lesson < 1 || lesson > 7) continue;

            String isoDate = currentDate.toString();
            int last = Math.min(row.getLastCellNum(), headerLen);
            for (int c = 2; c < last; c++) {
                String colName = header[c];
                if (colName == null || colName.isEmpty()) continue;
                String cell = getStr(row.getCell(c));
                if (cell == null || cell.trim().isEmpty()) continue;

                for (String line : cell.split("\\r?\\n")) {
                    ExamItem item = parseCell(line, isoDate, lesson, colName, source, studyForm);
                    if (item != null) {
                        out.add(item);
                    }
                }
            }
        }
        return out;
    }

    private int findHeaderRow(LiteXlsxReader.SheetData sheet) {
        int limit = Math.min(6, sheet.getLastRowNum() + 1);
        for (int r = 0; r < limit; r++) {
            LiteXlsxReader.RowData row = sheet.getRow(r);
            if (row == null) continue;
            String c0 = trim(getStr(row.getCell(0))).toLowerCase(Locale.ROOT);
            String c1 = trim(getStr(row.getCell(1))).toLowerCase(Locale.ROOT);
            if (c0.contains("дат") || c1.contains("групп") || c1.contains("преподават")) {
                return r;
            }
        }
        return -1;
    }

    /**
     * Разбор одной непустой ячейки экзамена справа налево:
     * {@code <GROUP_LIST> <SUBJECT> <CONTROL_TYPE> <TEACHER_SURNAME I.I.> <ROOM>}
     */
    ExamItem parseCell(String raw, String isoDate, int lessonNumber,
                       String colName, String source, String studyForm) {
        if (raw == null) return null;
        String line = raw.trim().replaceAll("\\s+", " ");
        if (line.isEmpty()) return null;

        // 1 & 2. Ищем последнее вхождение <TEACHER> (Фамилия И.О. или Фамилия-Вторая И.О.).
        // Всё, что идёт после преподавателя — это аудитория (<ROOM>).
        String teacher = "";
        String room = "";
        String beforeTeacher = line;

        Matcher tm = TEACHER_PATTERN.matcher(line);
        int lastTeacherStart = -1;
        int lastTeacherEnd = -1;
        String lastTeacherMatch = null;
        while (tm.find()) {
            lastTeacherStart = tm.start(1);
            lastTeacherEnd = tm.end(1);
            lastTeacherMatch = tm.group(1);
        }

        if (lastTeacherStart >= 0) {
            teacher = normalizeTeacher(lastTeacherMatch);
            room = line.substring(lastTeacherEnd).trim();
            beforeTeacher = line.substring(0, lastTeacherStart).trim();
        }

        // 3. Ищем <CONTROL_TYPE> строго в конце beforeTeacher (непосредственно перед преподавателем).
        String examType = ExamItem.TYPE_EXAM;
        String beforeType = beforeTeacher;
        Matcher ctm = CONTROL_TYPE_END_PATTERN.matcher(beforeTeacher);
        if (ctm.find()) {
            examType = normalizeExamType(ctm.group(1));
            beforeType = beforeTeacher.substring(0, ctm.start()).trim();
        }

        // 4. Отделяем ведущие токены групп (<GROUP_LIST>) от названия предмета (<SUBJECT>).
        String[] tokens = beforeType.isEmpty() ? new String[0] : beforeType.split("\\s+");
        int idx = 0;
        StringBuilder groupsSb = new StringBuilder();
        while (idx < tokens.length) {
            String tok = tokens[idx];
            boolean isGroup = GROUP_TOKEN.matcher(tok).matches()
                    || (groupsSb.length() > 0 && "К".equals(tok));
            if (isGroup) {
                if (groupsSb.length() > 0) groupsSb.append(' ');
                groupsSb.append(tok);
                idx++;
            } else {
                break;
            }
        }

        StringBuilder subjectSb = new StringBuilder();
        for (int i = idx; i < tokens.length; i++) {
            if (subjectSb.length() > 0) subjectSb.append(' ');
            subjectSb.append(tokens[i]);
        }

        String extractedGroups = groupsSb.toString().trim();
        String subject = subjectSb.toString().trim();
        if (subject.isEmpty()) {
            subject = beforeType;
        }
        if (subject.isEmpty()) return null;

        ExamItem item = new ExamItem();
        item.setDate(isoDate);
        item.setLessonStart(lessonNumber);
        item.setLessonEnd(lessonNumber);
        item.setSubjectName(subject);
        item.setExamType(examType);
        item.setRoom(room);
        item.setSource(source);
        item.setStudyForm(studyForm);

        if (ScheduleDao.SOURCE_GROUP.equals(source)) {
            item.setGroupName(colName);
            item.setTeacherName(teacher);
        } else {
            item.setTeacherName(colName);
            item.setGroupName(extractedGroups);
        }
        return item;
    }

    /**
     * Удаляет дубликаты по (source, targetKey, group, teacher, date, slot, subject, examType, room)
     * и склеивает подряд идущие пары (lessonStart..lessonEnd) одного экзамена.
     */
    static List<ExamItem> deduplicateAndMerge(List<ExamItem> rawItems) {
        if (rawItems == null || rawItems.isEmpty()) {
            return new ArrayList<>();
        }

        // Группируем по ключу экзамена; внутри храним TreeMap по номеру пары (дедупликация + сортировка).
        Map<String, TreeMap<Integer, ExamItem>> grouped = new LinkedHashMap<>();
        for (ExamItem item : rawItems) {
            if (item == null || item.getDate() == null) continue;
            String key = mergeKey(item);
            TreeMap<Integer, ExamItem> bySlot = grouped.get(key);
            if (bySlot == null) {
                bySlot = new TreeMap<>();
                grouped.put(key, bySlot);
            }
            // putIfAbsent: если слот есть и в очном, и в заочном файле, сохраняем первый (очный)
            int start = item.getLessonStart();
            int end = Math.max(start, item.getLessonEnd());
            for (int slot = start; slot <= end; slot++) {
                if (!bySlot.containsKey(slot)) {
                    ExamItem copy = copyForSlot(item, slot);
                    bySlot.put(slot, copy);
                }
            }
        }

        List<ExamItem> merged = new ArrayList<>();
        for (TreeMap<Integer, ExamItem> bySlot : grouped.values()) {
            ExamItem current = null;
            for (Map.Entry<Integer, ExamItem> entry : bySlot.entrySet()) {
                int slot = entry.getKey();
                ExamItem next = entry.getValue();
                if (current == null) {
                    current = copyForSlot(next, slot);
                } else if (slot == current.getLessonEnd() + 1) {
                    current.setLessonEnd(slot);
                } else {
                    merged.add(current);
                    current = copyForSlot(next, slot);
                }
            }
            if (current != null) {
                merged.add(current);
            }
        }

        merged.sort(Comparator
                .comparing((ExamItem e) -> safe(e.getDate()))
                .thenComparingInt(ExamItem::getLessonStart)
                .thenComparingInt(ExamItem::getLessonEnd)
                .thenComparing(e -> safe(e.getSource()))
                .thenComparing(e -> safe(e.getGroupName()))
                .thenComparing(e -> safe(e.getTeacherName()))
                .thenComparing(e -> safe(e.getSubjectName())));

        return merged;
    }

    private static String mergeKey(ExamItem item) {
        return safe(item.getSource())
                + "|" + safe(item.getGroupName())
                + "|" + safe(item.getTeacherName())
                + "|" + safe(item.getDate())
                + "|" + safe(item.getSubjectName()).toLowerCase(Locale.ROOT)
                + "|" + safe(item.getExamType()).toLowerCase(Locale.ROOT)
                + "|" + safe(item.getRoom()).toLowerCase(Locale.ROOT);
    }

    private static ExamItem copyForSlot(ExamItem src, int slot) {
        ExamItem copy = new ExamItem();
        copy.setDate(src.getDate());
        copy.setLessonStart(slot);
        copy.setLessonEnd(slot);
        copy.setGroupName(src.getGroupName());
        copy.setTeacherName(src.getTeacherName());
        copy.setSubjectName(src.getSubjectName());
        copy.setExamType(src.getExamType());
        copy.setRoom(src.getRoom());
        copy.setSource(src.getSource());
        copy.setStudyForm(src.getStudyForm());
        return copy;
    }

    private static String normalizeTeacher(String raw) {
        if (raw == null) return "";
        String cleaned = raw.trim().replaceAll("\\s+", " ");
        // "Иванов И. И." -> "Иванов И.И."
        return cleaned.replaceAll("\\.\\s+([А-ЯЁA-Z]\\.)", ".$1");
    }

    private static String normalizeExamType(String raw) {
        if (raw == null) return ExamItem.TYPE_EXAM;
        String low = raw.trim().toLowerCase(Locale.ROOT);
        if (low.contains("зачет") || low.contains("зачёт")) {
            return ExamItem.TYPE_CREDIT;
        }
        if (low.contains("защит")) {
            return ExamItem.TYPE_DEFENSE;
        }
        if (low.contains("консультац")) {
            return ExamItem.TYPE_CONSULTATION;
        }
        return ExamItem.TYPE_EXAM;
    }

    private static LocalDate parseDate(LiteXlsxReader.CellValue cell, boolean date1904) {
        if (cell == null) return null;
        if (cell.type == LiteXlsxReader.CellType.NUMERIC) {
            if (cell.dateFormatted || (cell.numericValue >= 20000d && cell.numericValue <= 100000d)) {
                return LiteXlsxReader.excelSerialToLocalDate(cell.numericValue, date1904);
            }
            return null;
        }
        if (cell.type == LiteXlsxReader.CellType.STRING && cell.stringValue != null) {
            String s = cell.stringValue.trim();
            if (s.isEmpty()) return null;
            for (DateTimeFormatter fmt : DATE_FORMATTERS) {
                try {
                    return LocalDate.parse(s, fmt);
                } catch (Exception ignored) {
                }
            }
        }
        return null;
    }

    private static int parseLessonNumber(String s) {
        if (s == null || s.isEmpty()) return -1;
        Matcher m = LESSON_NUM_PATTERN.matcher(s);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {
            }
        }
        return -1;
    }

    private static String getStr(LiteXlsxReader.CellValue cell) {
        return cell == null ? null : cell.asDisplayString();
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }
}
