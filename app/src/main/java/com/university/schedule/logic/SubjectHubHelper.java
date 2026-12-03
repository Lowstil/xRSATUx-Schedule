package com.university.schedule.logic;

import com.university.schedule.model.LessonNote;
import com.university.schedule.model.ScheduleItem;
import com.university.schedule.model.SemesterInfo;
import com.university.schedule.model.TransferItem;
import com.university.schedule.util.AttendanceManager;
import com.university.schedule.util.Constants;
import com.university.schedule.util.DateUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java business logic for «Досье предмета» (Subject Hub):
 * - semester course progress calculation (passed / total / remaining / %)
 * - unique teachers grouped by lesson type
 * - attendance stats & budget evaluation for a subject
 * - note & board photo filtering for a subject
 * - safe URL normalization for useful links
 */
public final class SubjectHubHelper {

    private static final DateTimeFormatter TF = DateTimeFormatter.ofPattern("H:mm");

    public static final String TYPE_LECTURE = "Лекция";
    public static final String TYPE_PRACTICE = "Практика";
    public static final String TYPE_LAB = "Лабораторная";
    public static final String TYPE_EXAM = "Экзамен";
    public static final String TYPE_OTHER = "Занятие";

    public static final class CourseProgress {
        public final int totalLessons;
        public final int passedLessons;
        public final int remainingLessons;
        public final int progressPercent;

        public CourseProgress(int totalLessons, int passedLessons) {
            this.totalLessons = Math.max(0, totalLessons);
            this.passedLessons = Math.max(0, Math.min(this.totalLessons, passedLessons));
            this.remainingLessons = Math.max(0, this.totalLessons - this.passedLessons);
            this.progressPercent = this.totalLessons > 0
                    ? Math.round((float) this.passedLessons * 100f / this.totalLessons)
                    : 0;
        }

        public String formatSummary() {
            if (totalLessons <= 0) {
                return "Нет запланированных пар в семестре";
            }
            if (remainingLessons == 0) {
                return "Пройдено " + passedLessons + " из " + totalLessons + " пар · курс завершён";
            }
            return "Пройдено " + passedLessons + " из " + totalLessons + " пар · осталось " + remainingLessons;
        }
    }

    public static final class TeacherTypeGroup {
        public final String lessonTypeLabel;
        public final String rawTypeCode;
        public final List<String> teachers;

        public TeacherTypeGroup(String lessonTypeLabel, String rawTypeCode, List<String> teachers) {
            this.lessonTypeLabel = lessonTypeLabel;
            this.rawTypeCode = rawTypeCode;
            this.teachers = teachers != null ? Collections.unmodifiableList(new ArrayList<>(teachers)) : Collections.emptyList();
        }
    }

    public static final class SubjectAttendanceSummary {
        public final int attendedCount;
        public final int missedCount;
        public final int totalPlanned;
        public final int attendancePercent;
        public final int skipLimitPercent;
        public final AttendanceManager.BudgetHealth health;
        public final String budgetStatusText;
        public final String skipsFormatted;

        public SubjectAttendanceSummary(
                int attendedCount,
                int missedCount,
                int totalPlanned,
                int attendancePercent,
                int skipLimitPercent,
                AttendanceManager.BudgetHealth health,
                String budgetStatusText,
                String skipsFormatted
        ) {
            this.attendedCount = attendedCount;
            this.missedCount = missedCount;
            this.totalPlanned = totalPlanned;
            this.attendancePercent = attendancePercent;
            this.skipLimitPercent = skipLimitPercent;
            this.health = health;
            this.budgetStatusText = budgetStatusText;
            this.skipsFormatted = skipsFormatted;
        }
    }

    private SubjectHubHelper() {
    }

    /**
     * Computes total, passed, and remaining lessons of {@code subjectName} across the 18-week semester.
     * Accounts for odd/even weeks, {@link ScheduleItem#isActiveOnWeek(int)}, holidays, and transfers.
     */
    public static CourseProgress computeCourseProgress(
            String subjectName,
            String groupOrTeacherName,
            boolean isGroup,
            LocalDate semesterStart,
            LocalDate today,
            LocalTime nowTime,
            List<ScheduleItem> oddLessons,
            List<ScheduleItem> evenLessons,
            List<TransferItem> semesterTransfers,
            HolidayChecker holidayChecker
    ) {
        if (subjectName == null || subjectName.trim().isEmpty() || semesterStart == null) {
            return new CourseProgress(0, 0);
        }
        String targetSubject = subjectName.trim();
        String targetProfile = groupOrTeacherName != null ? groupOrTeacherName.trim() : "";
        LocalDate effectiveToday = today != null ? today : LocalDate.now();
        WeekCalculator calc = new WeekCalculator(new SemesterInfo(semesterStart));

        LocalDate semEnd = semesterStart.plusWeeks(SemesterInfo.TOTAL_WEEKS).minusDays(1);

        Map<String, List<TransferItem>> transfersByDate = new HashMap<>();
        if (semesterTransfers != null) {
            for (TransferItem t : semesterTransfers) {
                if (t != null && t.getDate() != null && !t.getDate().isEmpty()) {
                    transfersByDate.computeIfAbsent(t.getDate(), k -> new ArrayList<>()).add(t);
                }
            }
        }

        int total = 0;
        int passed = 0;

        LocalDate cursor = semesterStart;
        while (!cursor.isAfter(semEnd)) {
            int dow = DateUtils.toScheduleDayOfWeek(cursor);
            if (dow >= 1 && dow <= 6 && (holidayChecker == null || !holidayChecker.isDayOff(cursor))) {
                int weekNum = calc.getWeekNumber(cursor);
                if (weekNum >= 1 && weekNum <= SemesterInfo.TOTAL_WEEKS) {
                    List<ScheduleItem> rawLessons = (weekNum % 2 == 0) ? evenLessons : oddLessons;
                    String dateStr = cursor.toString();
                    List<TransferItem> dayTransfers = transfersByDate.get(dateStr);

                    Map<Integer, Integer> removalsByLesson = null;
                    if (dayTransfers != null) {
                        for (TransferItem t : dayTransfers) {
                            if (TransferItem.KIND_REMOVAL.equals(t.getKind())
                                    && matchesTransferProfile(t, targetProfile, isGroup)) {
                                if (removalsByLesson == null) removalsByLesson = new HashMap<>();
                                int ln = t.getLessonNumber();
                                removalsByLesson.put(ln, removalsByLesson.getOrDefault(ln, 0) + 1);
                            }
                        }
                    }

                    if (rawLessons != null) {
                        for (ScheduleItem item : rawLessons) {
                            if (item == null || item.getDayOfWeek() != dow || item.isCancelled()) continue;
                            if (!item.isActiveOnWeek(weekNum)) continue;

                            if (removalsByLesson != null) {
                                int remCount = removalsByLesson.getOrDefault(item.getLessonNumber(), 0);
                                if (remCount > 0) {
                                    removalsByLesson.put(item.getLessonNumber(), remCount - 1);
                                    continue;
                                }
                            }

                            if (!equalsSubject(item.getSubjectName(), targetSubject)) continue;

                            total++;
                            if (isLessonPassed(cursor, dow, item.getLessonNumber(), effectiveToday, nowTime)) {
                                passed++;
                            }
                        }
                    }

                    if (dayTransfers != null) {
                        for (TransferItem t : dayTransfers) {
                            if (!TransferItem.KIND_ADDITION.equals(t.getKind())) continue;
                            if (!matchesTransferProfile(t, targetProfile, isGroup)) continue;
                            if (!equalsSubject(t.getSubjectName(), targetSubject)) continue;

                            total++;
                            if (isLessonPassed(cursor, dow, t.getLessonNumber(), effectiveToday, nowTime)) {
                                passed++;
                            }
                        }
                    }
                }
            }
            cursor = cursor.plusDays(1);
        }

        return new CourseProgress(total, passed);
    }

    private static boolean matchesTransferProfile(TransferItem t, String profile, boolean isGroup) {
        if (t == null || profile == null || profile.isEmpty()) return false;
        return isGroup ? t.matchesGroup(profile) : t.matchesTeacher(profile);
    }

    private static boolean isLessonPassed(
            LocalDate lessonDate,
            int dow,
            int lessonNumber,
            LocalDate today,
            LocalTime nowTime
    ) {
        if (lessonDate.isBefore(today)) {
            return true;
        }
        if (lessonDate.isAfter(today)) {
            return false;
        }
        if (nowTime == null) {
            return true;
        }
        String[][] times = Constants.getLessonTimes(dow);
        if (lessonNumber >= 1 && lessonNumber <= times.length) {
            try {
                LocalTime end = LocalTime.parse(times[lessonNumber - 1][1], TF);
                return !nowTime.isBefore(end);
            } catch (Exception ignored) {
                return true;
            }
        }
        return true;
    }

    /**
     * Collects unique teachers for {@code subjectName}, grouped by normalized lesson type
     * (Лекция / Практика / Лабораторная / Экзамен / Занятие).
     */
    public static List<TeacherTypeGroup> collectTeachersByLessonType(
            String subjectName,
            List<ScheduleItem> oddLessons,
            List<ScheduleItem> evenLessons,
            List<TransferItem> semesterTransfers
    ) {
        if (subjectName == null || subjectName.trim().isEmpty()) {
            return Collections.emptyList();
        }
        String target = subjectName.trim();

        Map<String, LinkedHashSet<String>> grouped = new LinkedHashMap<>();
        Map<String, String> rawCodes = new HashMap<>();

        collectFromItems(target, oddLessons, grouped, rawCodes);
        collectFromItems(target, evenLessons, grouped, rawCodes);

        if (semesterTransfers != null) {
            for (TransferItem t : semesterTransfers) {
                if (t == null || !TransferItem.KIND_ADDITION.equals(t.getKind())) continue;
                if (!equalsSubject(t.getSubjectName(), target)) continue;
                String teacher = t.getTeacherName() != null ? t.getTeacherName().trim() : "";
                if (teacher.isEmpty()) continue;
                String label = normalizeLessonType(null);
                grouped.computeIfAbsent(label, k -> new LinkedHashSet<>()).add(teacher);
                rawCodes.putIfAbsent(label, "");
            }
        }

        List<TeacherTypeGroup> result = new ArrayList<>();
        String[] orderedTypes = {TYPE_LECTURE, TYPE_PRACTICE, TYPE_LAB, TYPE_EXAM, TYPE_OTHER};
        Set<String> emitted = new LinkedHashSet<>();

        for (String type : orderedTypes) {
            LinkedHashSet<String> teachers = grouped.get(type);
            if (teachers != null && !teachers.isEmpty()) {
                result.add(new TeacherTypeGroup(type, rawCodes.getOrDefault(type, ""), new ArrayList<>(teachers)));
                emitted.add(type);
            }
        }
        for (Map.Entry<String, LinkedHashSet<String>> entry : grouped.entrySet()) {
            if (!emitted.contains(entry.getKey()) && !entry.getValue().isEmpty()) {
                result.add(new TeacherTypeGroup(
                        entry.getKey(),
                        rawCodes.getOrDefault(entry.getKey(), ""),
                        new ArrayList<>(entry.getValue())
                ));
            }
        }

        return result;
    }

    private static void collectFromItems(
            String targetSubject,
            List<ScheduleItem> items,
            Map<String, LinkedHashSet<String>> grouped,
            Map<String, String> rawCodes
    ) {
        if (items == null) return;
        for (ScheduleItem item : items) {
            if (item == null || item.isCancelled()) continue;
            if (!equalsSubject(item.getSubjectName(), targetSubject)) continue;
            String teacher = item.getTeacherName() != null ? item.getTeacherName().trim() : "";
            if (teacher.isEmpty()) continue;
            String rawType = item.getLessonType() != null ? item.getLessonType().trim() : "";
            String label = normalizeLessonType(rawType);
            grouped.computeIfAbsent(label, k -> new LinkedHashSet<>()).add(teacher);
            rawCodes.putIfAbsent(label, rawType);
        }
    }

    public static String normalizeLessonType(String rawType) {
        if (rawType == null || rawType.trim().isEmpty()) {
            return TYPE_OTHER;
        }
        String t = rawType.trim();
        if (t.equalsIgnoreCase(Constants.LESSON_TYPE_LECTURE)
                || t.equalsIgnoreCase(Constants.LESSON_TYPE_ONLINE_LECTURE)
                || t.toLowerCase(Locale.ROOT).startsWith("лекц")) {
            return TYPE_LECTURE;
        }
        if (t.equalsIgnoreCase(Constants.LESSON_TYPE_PRACTICE)
                || t.equalsIgnoreCase(Constants.LESSON_TYPE_ONLINE_PRACTICE)
                || t.toLowerCase(Locale.ROOT).startsWith("практ")) {
            return TYPE_PRACTICE;
        }
        if (t.equalsIgnoreCase(Constants.LESSON_TYPE_LAB)
                || t.toLowerCase(Locale.ROOT).startsWith("лаб")) {
            return TYPE_LAB;
        }
        if (t.equalsIgnoreCase(Constants.LESSON_TYPE_EXAM)
                || t.toLowerCase(Locale.ROOT).startsWith("экз")) {
            return TYPE_EXAM;
        }
        return t;
    }

    public static SubjectAttendanceSummary computeAttendanceSummary(
            AttendanceManager.SubjectAttendance sa,
            int skipLimitPercent
    ) {
        if (sa == null) {
            return computeAttendanceSummary(0, 0, 0, skipLimitPercent);
        }
        return computeAttendanceSummary(sa.attendedCount, sa.missedCount, sa.totalPlanned, skipLimitPercent);
    }

    public static SubjectAttendanceSummary computeAttendanceSummary(
            int attendedCount,
            int missedCount,
            int totalPlanned,
            int skipLimitPercent
    ) {
        int safeTotal = Math.max(0, totalPlanned);
        int safeMissed = Math.max(0, missedCount);
        int safeAttended = Math.max(0, attendedCount);
        int pct = safeTotal > 0
                ? Math.round((float) safeAttended * 100f / safeTotal)
                : 100;
        AttendanceManager.BudgetHealth health = AttendanceManager.evaluateBudgetHealth(
                safeMissed, safeTotal, skipLimitPercent);
        String budgetText = AttendanceManager.formatBudgetStatus(safeMissed, safeTotal, skipLimitPercent);
        String skipsText = AttendanceManager.formatSkips(safeMissed);
        return new SubjectAttendanceSummary(
                safeAttended, safeMissed, safeTotal, pct, skipLimitPercent, health, budgetText, skipsText);
    }

    /**
     * Filters notes matching {@code subjectName} (optionally bounded to the semester window).
     * Active (uncompleted) notes appear first, then sorted by date descending.
     */
    public static List<LessonNote> filterNotesForSubject(
            List<LessonNote> allNotes,
            String subjectName,
            LocalDate semesterStart
    ) {
        if (allNotes == null || allNotes.isEmpty() || subjectName == null || subjectName.trim().isEmpty()) {
            return Collections.emptyList();
        }
        String target = subjectName.trim();
        LocalDate minDate = semesterStart != null ? semesterStart.minusDays(7) : null;
        LocalDate maxDate = semesterStart != null ? semesterStart.plusWeeks(SemesterInfo.TOTAL_WEEKS + 2) : null;

        List<LessonNote> filtered = new ArrayList<>();
        for (LessonNote note : allNotes) {
            if (note == null || !equalsSubject(note.getSubjectName(), target)) continue;
            if (minDate != null && note.getDate() != null && !note.getDate().isEmpty()) {
                try {
                    LocalDate d = LocalDate.parse(note.getDate().trim());
                    if (d.isBefore(minDate) || d.isAfter(maxDate)) {
                        continue;
                    }
                } catch (Exception ignored) {
                    // keep note if date is unparseable
                }
            }
            filtered.add(note);
        }

        filtered.sort(Comparator
                .comparing(LessonNote::isCompleted)
                .thenComparing((LessonNote a, LessonNote b) -> {
                    String da = a.getDate() != null ? a.getDate() : "";
                    String db = b.getDate() != null ? b.getDate() : "";
                    return db.compareTo(da);
                })
                .thenComparingInt(LessonNote::getLessonNumber));

        return filtered;
    }

    /**
     * Extracts unique non-empty photo paths from a list of subject notes.
     */
    public static List<String> extractPhotoPaths(List<LessonNote> notes) {
        if (notes == null || notes.isEmpty()) {
            return Collections.emptyList();
        }
        LinkedHashSet<String> paths = new LinkedHashSet<>();
        for (LessonNote note : notes) {
            if (note == null) continue;
            String p = note.getImagePath();
            if (p != null && !p.trim().isEmpty()) {
                paths.add(p.trim());
            }
        }
        return new ArrayList<>(paths);
    }

    /**
     * Normalizes user-entered URL for safe ACTION_VIEW opening:
     * prepends {@code https://} if missing scheme, rejects non-http(s) schemes and invalid hosts.
     *
     * @return normalized URL or {@code null} if invalid.
     */
    public static String normalizeUrl(String rawUrl) {
        if (rawUrl == null) return null;
        String s = rawUrl.trim();
        if (s.isEmpty() || s.contains(" ") || s.contains("\n") || s.contains("\r") || s.contains("\t")) {
            return null;
        }
        String lower = s.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            // keep as is
        } else if (s.contains("://") || lower.startsWith("javascript:") || lower.startsWith("file:") || lower.startsWith("content:")) {
            return null;
        } else {
            s = "https://" + s;
        }

        int schemeEnd = s.indexOf("://");
        if (schemeEnd < 0) return null;
        String rest = s.substring(schemeEnd + 3);
        int slash = rest.indexOf('/');
        String host = slash >= 0 ? rest.substring(0, slash) : rest;
        if (host.isEmpty() || !host.contains(".") || host.startsWith(".") || host.endsWith(".")) {
            return null;
        }
        return s;
    }

    public static String extractHostLabel(String url) {
        if (url == null) return "";
        String s = url.trim();
        int idx = s.indexOf("://");
        if (idx >= 0) {
            s = s.substring(idx + 3);
        }
        if (s.startsWith("www.")) {
            s = s.substring(4);
        }
        int slash = s.indexOf('/');
        return slash >= 0 ? s.substring(0, slash) : s;
    }

    public static boolean equalsSubject(String a, String b) {
        if (a == null || b == null) return false;
        return a.trim().equalsIgnoreCase(b.trim());
    }
}
