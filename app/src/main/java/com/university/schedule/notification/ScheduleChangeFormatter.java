package com.university.schedule.notification;

import com.university.schedule.model.ExamItem;
import com.university.schedule.model.ScheduleDiff;
import com.university.schedule.model.TransferItem;
import com.university.schedule.util.AppError;
import com.university.schedule.util.Constants;
import com.university.schedule.util.DateUtils;

import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java логика для фоновой автосинхронизации:
 *  - фильтрация и вычисление новых переносов, затрагивающих выбранную группу/преподавателя;
 *  - форматирование {@link ScheduleDiff} и новых {@link TransferItem} в текст push-уведомления;
 *  - принятие решения о повторе (retry) при транзиентных сетевых ошибках.
 */
public final class ScheduleChangeFormatter {

    public static final int MAX_LINES_IN_NOTIFICATION = 8;
    public static final int MAX_RETRY_ATTEMPTS = 3;

    private ScheduleChangeFormatter() {
    }

    public static final class FormattedNotification {
        public final String title;
        public final String summary;
        public final String bigText;
        public final int changeCount;

        public FormattedNotification(String title, String summary, String bigText, int changeCount) {
            this.title = title;
            this.summary = summary;
            this.bigText = bigText;
            this.changeCount = changeCount;
        }
    }

    public static final class ExamChange {
        public enum ChangeType { ADDED, REMOVED, MODIFIED }

        public final ChangeType type;
        public final ExamItem oldExam;
        public final ExamItem newExam;

        public ExamChange(ChangeType type, ExamItem oldExam, ExamItem newExam) {
            this.type = type;
            this.oldExam = oldExam;
            this.newExam = newExam;
        }
    }

    /**
     * Отбирает переносы, относящиеся к выбранной группе или преподавателю.
     */
    public static List<TransferItem> filterTransfersForSelection(
            List<TransferItem> transfers, String selectionType, String selectionName) {
        if (transfers == null || transfers.isEmpty()
                || selectionName == null || selectionName.trim().isEmpty()) {
            return Collections.emptyList();
        }
        String target = selectionName.trim();
        boolean isGroup = "group".equals(selectionType);
        List<TransferItem> matched = new ArrayList<>();
        for (TransferItem item : transfers) {
            if (item == null) continue;
            boolean affects = isGroup ? item.matchesGroup(target) : item.matchesTeacher(target);
            if (affects) {
                matched.add(item);
            }
        }
        return matched;
    }

    /**
     * Возвращает переносы из {@code newTransfers}, которых не было в {@code oldTransfers}
     * (сравнение по каноническому ключу без учёта БД-id).
     */
    public static List<TransferItem> findNewTransfers(
            List<TransferItem> oldTransfers, List<TransferItem> newTransfers) {
        if (newTransfers == null || newTransfers.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> oldKeys = new HashSet<>();
        if (oldTransfers != null) {
            for (TransferItem item : oldTransfers) {
                if (item != null) {
                    oldKeys.add(transferSignature(item));
                }
            }
        }
        Set<String> seenNew = new HashSet<>();
        List<TransferItem> added = new ArrayList<>();
        for (TransferItem item : newTransfers) {
            if (item == null) continue;
            String key = transferSignature(item);
            if (!oldKeys.contains(key) && seenNew.add(key)) {
                added.add(item);
            }
        }
        return added;
    }

    static String transferSignature(TransferItem item) {
        return norm(item.getKind()).toLowerCase()
                + "|" + norm(item.getDate())
                + "|" + item.getLessonNumber()
                + "|" + norm(item.getSubjectName()).toLowerCase()
                + "|" + norm(item.getRoom()).toLowerCase()
                + "|" + norm(item.getEffectiveTeacher()).toLowerCase()
                + "|" + norm(item.getNote()).toLowerCase();
    }

    /**
     * Сравнивает старый и новый списки экзаменов пользователя и возвращает добавленные,
     * изменённые (дата/пара/аудитория/преподаватель) и удалённые записи.
     */
    public static List<ExamChange> findExamChanges(
            List<ExamItem> oldExams, List<ExamItem> newExams) {
        List<ExamItem> oldList = oldExams != null ? oldExams : Collections.emptyList();
        List<ExamItem> newList = newExams != null ? newExams : Collections.emptyList();
        if (oldList.isEmpty() && newList.isEmpty()) {
            return Collections.emptyList();
        }

        Map<String, Integer> oldSigCounts = new HashMap<>();
        for (ExamItem item : oldList) {
            if (item == null) continue;
            String sig = examSignature(item);
            oldSigCounts.put(sig, oldSigCounts.getOrDefault(sig, 0) + 1);
        }

        Map<String, Integer> newSigCounts = new HashMap<>();
        for (ExamItem item : newList) {
            if (item == null) continue;
            String sig = examSignature(item);
            newSigCounts.put(sig, newSigCounts.getOrDefault(sig, 0) + 1);
        }

        List<ExamItem> oldOnly = new ArrayList<>();
        Map<String, Integer> consumedNew = new HashMap<>(newSigCounts);
        for (ExamItem item : oldList) {
            if (item == null) continue;
            String sig = examSignature(item);
            int rem = consumedNew.getOrDefault(sig, 0);
            if (rem > 0) {
                consumedNew.put(sig, rem - 1);
            } else {
                oldOnly.add(item);
            }
        }

        List<ExamItem> newOnly = new ArrayList<>();
        Map<String, Integer> consumedOld = new HashMap<>(oldSigCounts);
        for (ExamItem item : newList) {
            if (item == null) continue;
            String sig = examSignature(item);
            int rem = consumedOld.getOrDefault(sig, 0);
            if (rem > 0) {
                consumedOld.put(sig, rem - 1);
            } else {
                newOnly.add(item);
            }
        }

        if (oldOnly.isEmpty() && newOnly.isEmpty()) {
            return Collections.emptyList();
        }

        Map<String, Deque<ExamItem>> oldByKey = new HashMap<>();
        for (ExamItem item : oldOnly) {
            String key = examLogicalKey(item);
            Deque<ExamItem> q = oldByKey.get(key);
            if (q == null) {
                q = new ArrayDeque<>();
                oldByKey.put(key, q);
            }
            q.addLast(item);
        }

        List<ExamChange> changes = new ArrayList<>();
        for (ExamItem added : newOnly) {
            String key = examLogicalKey(added);
            Deque<ExamItem> q = oldByKey.get(key);
            if (q != null && !q.isEmpty()) {
                ExamItem prev = q.removeFirst();
                changes.add(new ExamChange(ExamChange.ChangeType.MODIFIED, prev, added));
            } else {
                changes.add(new ExamChange(ExamChange.ChangeType.ADDED, null, added));
            }
        }

        for (ExamItem oldItem : oldOnly) {
            String key = examLogicalKey(oldItem);
            Deque<ExamItem> q = oldByKey.get(key);
            if (q != null && q.remove(oldItem)) {
                changes.add(new ExamChange(ExamChange.ChangeType.REMOVED, oldItem, null));
            }
        }

        return changes;
    }

    static String examSignature(ExamItem item) {
        return norm(item.getDate())
                + "|" + item.getLessonStart() + "-" + item.getLessonEnd()
                + "|" + norm(item.getSubjectName()).toLowerCase(Locale.ROOT)
                + "|" + norm(item.getExamType()).toLowerCase(Locale.ROOT)
                + "|" + norm(item.getTeacherName()).toLowerCase(Locale.ROOT)
                + "|" + norm(item.getRoom()).toLowerCase(Locale.ROOT)
                + "|" + norm(item.getGroupName()).toLowerCase(Locale.ROOT);
    }

    private static String examLogicalKey(ExamItem item) {
        return norm(item.getSubjectName()).toLowerCase(Locale.ROOT)
                + "|" + norm(item.getExamType()).toLowerCase(Locale.ROOT);
    }

    /**
     * Формирует заголовок, краткое описание и подробный BigText-список изменений.
     * Возвращает {@code null}, если реальных изменений нет.
     */
    public static FormattedNotification format(
            String selectionName, ScheduleDiff diff, List<TransferItem> newTransfers) {
        return format(selectionName, diff, newTransfers, Collections.emptyList());
    }

    /**
     * Формирует уведомление с учётом изменений основного расписания, переносов и сессии.
     * Возвращает {@code null}, если реальных изменений нет.
     */
    public static FormattedNotification format(
            String selectionName,
            ScheduleDiff diff,
            List<TransferItem> newTransfers,
            List<ExamChange> examChanges) {
        List<String> lines = new ArrayList<>();

        if (diff != null && diff.hasChanges()) {
            for (ScheduleDiff.DiffEntry entry : diff.getEntries()) {
                lines.add(formatDiffEntry(entry));
            }
        }
        if (newTransfers != null) {
            for (TransferItem transfer : newTransfers) {
                if (transfer != null) {
                    lines.add(formatTransferEntry(transfer));
                }
            }
        }
        if (examChanges != null) {
            for (ExamChange change : examChanges) {
                if (change != null) {
                    lines.add(formatExamChangeEntry(change));
                }
            }
        }

        if (lines.isEmpty()) {
            return null;
        }

        int total = lines.size();
        String targetSuffix = (selectionName != null && !selectionName.trim().isEmpty())
                ? " (" + selectionName.trim() + ")"
                : "";
        String title = "Расписание изменилось" + targetSuffix;

        String summary;
        if (total == 1) {
            summary = lines.get(0);
        } else {
            summary = "Найдено " + total + " " + pluralChanges(total) + ": " + lines.get(0);
        }

        StringBuilder bigText = new StringBuilder();
        int limit = Math.min(total, MAX_LINES_IN_NOTIFICATION);
        for (int i = 0; i < limit; i++) {
            if (i > 0) bigText.append('\n');
            bigText.append(lines.get(i));
        }
        if (total > MAX_LINES_IN_NOTIFICATION) {
            int remaining = total - MAX_LINES_IN_NOTIFICATION;
            bigText.append("\n… и ещё ").append(remaining).append(' ').append(pluralChanges(remaining));
        }

        return new FormattedNotification(title, summary, bigText.toString(), total);
    }

    static String formatDiffEntry(ScheduleDiff.DiffEntry entry) {
        String dayName = (entry.dayOfWeek >= 1 && entry.dayOfWeek <= 6)
                ? Constants.DAY_NAMES_SHORT[entry.dayOfWeek - 1]
                : "";
        String weekLabel = Constants.WEEK_TYPE_EVEN.equals(entry.weekType) ? "чёт." : "нечёт.";
        String slotPrefix = dayName + " (" + weekLabel + "), " + entry.lessonNumber + " пара: " + norm(entry.subjectName);

        switch (entry.type) {
            case ADDED:
                return "+ " + slotPrefix + (norm(entry.newValue).isEmpty() ? "" : " (" + norm(entry.newValue) + ")");
            case REMOVED:
                return "− " + slotPrefix + " (отменена)";
            case ROOM_CHANGED:
                return "⇄ " + slotPrefix + " — ауд. " + safeVal(entry.oldValue) + " → " + safeVal(entry.newValue);
            case TEACHER_CHANGED:
            default:
                return "⇄ " + slotPrefix + " — " + safeVal(entry.oldValue) + " → " + safeVal(entry.newValue);
        }
    }

    static String formatTransferEntry(TransferItem item) {
        String dateLabel = formatShortDate(item.getDate());
        String subject = norm(item.getSubjectName());
        String slot = (dateLabel.isEmpty() ? "" : dateLabel + ", ")
                + item.getLessonNumber() + " пара"
                + (subject.isEmpty() ? "" : ": " + subject);

        String kind = norm(item.getKind());
        String room = norm(item.getRoom());
        String subTeacher = norm(item.getSubstituteTeacher());

        if (TransferItem.KIND_REMOVAL.equals(kind)) {
            return "− " + slot + " (перенос/отмена)";
        }
        if (TransferItem.KIND_ADDITION.equals(kind)) {
            StringBuilder sb = new StringBuilder("+ ").append(slot);
            if (!room.isEmpty()) sb.append(" · ауд. ").append(room);
            if (!subTeacher.isEmpty()) sb.append(" · ").append(subTeacher);
            sb.append(" (перенос)");
            return sb.toString();
        }
        // KIND_ROOM_CHANGE или иной вид замены
        StringBuilder sb = new StringBuilder("⇄ ").append(slot);
        if (!room.isEmpty()) sb.append(" · ауд. ").append(room);
        if (!subTeacher.isEmpty()) sb.append(" · ").append(subTeacher);
        return sb.toString();
    }

    static String formatExamChangeEntry(ExamChange change) {
        switch (change.type) {
            case ADDED: {
                ExamItem e = change.newExam;
                return "+ Сессия: " + formatExamSummary(e);
            }
            case REMOVED: {
                ExamItem e = change.oldExam;
                return "− Сессия: " + formatExamSummary(e) + " (отменён)";
            }
            case MODIFIED:
            default: {
                ExamItem oldE = change.oldExam;
                ExamItem newE = change.newExam;
                String subject = norm(newE != null ? newE.getSubjectName() : (oldE != null ? oldE.getSubjectName() : ""));
                String type = norm(newE != null ? newE.getExamType() : (oldE != null ? oldE.getExamType() : ""));
                StringBuilder sb = new StringBuilder("⇄ Сессия: ").append(subject);
                if (!type.isEmpty()) sb.append(" (").append(type).append(')');
                sb.append(" — ").append(formatExamWhenWhere(oldE))
                        .append(" → ").append(formatExamWhenWhere(newE));
                return sb.toString();
            }
        }
    }

    private static String formatExamSummary(ExamItem e) {
        if (e == null) return "";
        String dateLabel = formatShortDate(e.getDate());
        String slotLabel = e.getSlotLabel();
        String subject = norm(e.getSubjectName());
        String type = norm(e.getExamType());
        String room = norm(e.getRoom());

        StringBuilder sb = new StringBuilder();
        if (!dateLabel.isEmpty()) sb.append(dateLabel);
        if (!slotLabel.isEmpty()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(slotLabel);
        }
        if (!subject.isEmpty()) {
            if (sb.length() > 0) sb.append(": ");
            sb.append(subject);
        }
        if (!type.isEmpty() || !room.isEmpty()) {
            sb.append(" (");
            if (!type.isEmpty()) sb.append(type);
            if (!room.isEmpty()) {
                if (!type.isEmpty()) sb.append(" · ");
                sb.append("ауд. ").append(room);
            }
            sb.append(')');
        }
        return sb.toString();
    }

    private static String formatExamWhenWhere(ExamItem e) {
        if (e == null) return "—";
        String dateLabel = formatShortDate(e.getDate());
        String slotLabel = e.getSlotLabel();
        String room = norm(e.getRoom());
        StringBuilder sb = new StringBuilder();
        if (!dateLabel.isEmpty()) sb.append(dateLabel);
        if (!slotLabel.isEmpty()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(slotLabel);
        }
        if (!room.isEmpty()) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append("ауд. ").append(room);
        }
        return sb.length() > 0 ? sb.toString() : "—";
    }

    /**
     * Решает, стоит ли повторять фоновую попытку синхронизации в WorkManager.
     * Повторяем только при транзиентных сетевых ошибках и до {@link #MAX_RETRY_ATTEMPTS} попыток.
     */
    public static boolean shouldRetry(AppError error, int runAttemptCount) {
        if (runAttemptCount >= MAX_RETRY_ATTEMPTS) {
            return false;
        }
        if (error == null || error.category == null) {
            return false;
        }
        return error.category == AppError.Category.NO_INTERNET
                || error.category == AppError.Category.SERVER_UNAVAILABLE
                || error.category == AppError.Category.TIMEOUT;
    }

    private static String formatShortDate(String isoDate) {
        LocalDate parsed = DateUtils.parseIsoDate(isoDate);
        if (parsed != null) {
            return DateUtils.formatDisplayDateShort(parsed);
        }
        return norm(isoDate);
    }

    private static String safeVal(String s) {
        String trimmed = norm(s);
        return trimmed.isEmpty() ? "—" : trimmed;
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim();
    }

    static String pluralChanges(int n) {
        int rem100 = n % 100;
        int rem10 = n % 10;
        if (rem100 >= 11 && rem100 <= 14) return "изменений";
        if (rem10 == 1) return "изменение";
        if (rem10 >= 2 && rem10 <= 4) return "изменения";
        return "изменений";
    }
}
