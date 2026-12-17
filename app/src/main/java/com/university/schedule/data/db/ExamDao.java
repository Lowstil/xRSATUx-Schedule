package com.university.schedule.data.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;

import com.university.schedule.data.db.ScheduleContract.ExamEntry;
import com.university.schedule.model.ExamItem;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * CRUD для таблицы exams (расписание экзаменационной сессии).
 */
public class ExamDao {

    private static final String TAG = "ExamDao";
    private final DatabaseHelper dbHelper;

    public ExamDao(Context context) {
        this.dbHelper = DatabaseHelper.getInstance(context);
    }

    /** Полностью заменяет расписание сессии новым набором (удаление + вставка в транзакции). */
    public void replaceAll(List<ExamItem> items) {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete(ExamEntry.TABLE_NAME, null, null);
            if (items != null) {
                for (ExamItem item : items) {
                    db.insert(ExamEntry.TABLE_NAME, null, toContentValues(item));
                }
            }
            db.setTransactionSuccessful();
            Log.d(TAG, "Расписание сессии заменено, записей: " + (items == null ? 0 : items.size()));
        } finally {
            db.endTransaction();
        }
    }

    public void clearAll() {
        SQLiteDatabase db = dbHelper.getWritableDatabase();
        int deleted = db.delete(ExamEntry.TABLE_NAME, null, null);
        Log.d(TAG, "Удалено записей сессии: " + deleted);
    }

    public boolean isEmpty() {
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        try (Cursor cursor = db.rawQuery("SELECT COUNT(*) FROM " + ExamEntry.TABLE_NAME, null)) {
            if (cursor.moveToFirst()) {
                return cursor.getInt(0) == 0;
            }
        }
        return true;
    }

    /**
     * Все экзамены/зачёты для группы. Если выбрана подгруппа (например "ИПБ-25-1"),
     * возвращает записи самой подгруппы и родительской группы ("ИПБ-25") без дубликатов.
     */
    public List<ExamItem> getForGroup(String groupName) {
        if (groupName == null || groupName.trim().isEmpty()) return new ArrayList<>();
        String target = groupName.trim();
        String parent = extractParentGroup(target);
        if (parent != null) {
            String selection = ExamEntry.COLUMN_SOURCE + " = ? AND " +
                    ExamEntry.COLUMN_GROUP_NAME + " IN (?, ?)";
            return deduplicate(query(selection, new String[]{ScheduleDao.SOURCE_GROUP, target, parent}));
        }
        String selection = ExamEntry.COLUMN_SOURCE + " = ? AND " +
                ExamEntry.COLUMN_GROUP_NAME + " = ?";
        return query(selection, new String[]{ScheduleDao.SOURCE_GROUP, target});
    }

    /** Все экзамены/зачёты для преподавателя. */
    public List<ExamItem> getForTeacher(String teacherName) {
        if (teacherName == null || teacherName.trim().isEmpty()) return new ArrayList<>();
        String selection = ExamEntry.COLUMN_SOURCE + " = ? AND " +
                ExamEntry.COLUMN_TEACHER_NAME + " = ?";
        return query(selection, new String[]{ScheduleDao.SOURCE_TEACHER, teacherName.trim()});
    }

    /** Экзамены/зачёты для группы на конкретную календарную дату (ISO YYYY-MM-DD). */
    public List<ExamItem> getForGroupOnDate(String groupName, String isoDate) {
        if (groupName == null || groupName.trim().isEmpty() || isoDate == null || isoDate.trim().isEmpty()) {
            return new ArrayList<>();
        }
        String target = groupName.trim();
        String date = isoDate.trim();
        String parent = extractParentGroup(target);
        if (parent != null) {
            String selection = ExamEntry.COLUMN_SOURCE + " = ? AND " +
                    ExamEntry.COLUMN_DATE + " = ? AND " +
                    ExamEntry.COLUMN_GROUP_NAME + " IN (?, ?)";
            return deduplicate(query(selection, new String[]{ScheduleDao.SOURCE_GROUP, date, target, parent}));
        }
        String selection = ExamEntry.COLUMN_SOURCE + " = ? AND " +
                ExamEntry.COLUMN_DATE + " = ? AND " +
                ExamEntry.COLUMN_GROUP_NAME + " = ?";
        return query(selection, new String[]{ScheduleDao.SOURCE_GROUP, date, target});
    }

    /** Экзамены/зачёты для преподавателя на конкретную календарную дату (ISO YYYY-MM-DD). */
    public List<ExamItem> getForTeacherOnDate(String teacherName, String isoDate) {
        if (teacherName == null || teacherName.trim().isEmpty() || isoDate == null || isoDate.trim().isEmpty()) {
            return new ArrayList<>();
        }
        String selection = ExamEntry.COLUMN_SOURCE + " = ? AND " +
                ExamEntry.COLUMN_DATE + " = ? AND " +
                ExamEntry.COLUMN_TEACHER_NAME + " = ?";
        return query(selection, new String[]{ScheduleDao.SOURCE_TEACHER, isoDate.trim(), teacherName.trim()});
    }

    /**
     * Если {@code groupName} имеет суффикс подгруппы {@code -N} (например, "ИПБ-25-1" -> "ИПБ-25"),
     * возвращает родительскую группу; иначе {@code null}.
     */
    static String extractParentGroup(String groupName) {
        if (groupName == null) return null;
        int lastDash = groupName.lastIndexOf('-');
        if (lastDash <= 0 || lastDash >= groupName.length() - 1) return null;
        String suffix = groupName.substring(lastDash + 1);
        for (int i = 0; i < suffix.length(); i++) {
            if (!Character.isDigit(suffix.charAt(i))) return null;
        }
        String parent = groupName.substring(0, lastDash);
        // У родительской группы должен оставаться хотя бы один дефис (например "ИПБ-25", не "ИПБ")
        if (!parent.contains("-")) return null;
        return parent;
    }

    private List<ExamItem> deduplicate(List<ExamItem> items) {
        if (items.size() <= 1) return items;
        List<ExamItem> unique = new ArrayList<>(items.size());
        Set<String> seen = new HashSet<>();
        for (ExamItem item : items) {
            String key = safe(item.getDate())
                    + "|" + item.getLessonStart() + "-" + item.getLessonEnd()
                    + "|" + safe(item.getSubjectName()).toLowerCase(Locale.ROOT)
                    + "|" + safe(item.getExamType()).toLowerCase(Locale.ROOT)
                    + "|" + safe(item.getTeacherName()).toLowerCase(Locale.ROOT)
                    + "|" + safe(item.getRoom()).toLowerCase(Locale.ROOT);
            if (seen.add(key)) {
                unique.add(item);
            }
        }
        return unique;
    }

    private List<ExamItem> query(String selection, String[] args) {
        List<ExamItem> result = new ArrayList<>();
        if (args != null) {
            for (String arg : args) {
                if (arg == null) return result;
            }
        }
        SQLiteDatabase db = dbHelper.getReadableDatabase();
        String orderBy = ExamEntry.COLUMN_DATE + " ASC, " +
                ExamEntry.COLUMN_LESSON_START + " ASC, " +
                ExamEntry.COLUMN_SUBJECT_NAME + " ASC";
        try (Cursor cursor = db.query(
                ExamEntry.TABLE_NAME, null, selection, args, null, null, orderBy)) {
            while (cursor.moveToNext()) {
                result.add(fromCursor(cursor));
            }
        }
        return result;
    }

    private ContentValues toContentValues(ExamItem item) {
        ContentValues v = new ContentValues();
        v.put(ExamEntry.COLUMN_DATE, item.getDate());
        v.put(ExamEntry.COLUMN_LESSON_START, item.getLessonStart());
        v.put(ExamEntry.COLUMN_LESSON_END, item.getLessonEnd());
        v.put(ExamEntry.COLUMN_GROUP_NAME, item.getGroupName());
        v.put(ExamEntry.COLUMN_TEACHER_NAME, item.getTeacherName());
        v.put(ExamEntry.COLUMN_SUBJECT_NAME, item.getSubjectName());
        v.put(ExamEntry.COLUMN_EXAM_TYPE, item.getExamType());
        v.put(ExamEntry.COLUMN_ROOM, item.getRoom());
        v.put(ExamEntry.COLUMN_SOURCE, item.getSource());
        v.put(ExamEntry.COLUMN_STUDY_FORM, item.getStudyForm());
        return v;
    }

    private ExamItem fromCursor(Cursor c) {
        ExamItem item = new ExamItem();
        item.setId(c.getLong(c.getColumnIndexOrThrow(ExamEntry._ID)));
        item.setDate(c.getString(c.getColumnIndexOrThrow(ExamEntry.COLUMN_DATE)));
        item.setLessonStart(c.getInt(c.getColumnIndexOrThrow(ExamEntry.COLUMN_LESSON_START)));
        item.setLessonEnd(c.getInt(c.getColumnIndexOrThrow(ExamEntry.COLUMN_LESSON_END)));
        item.setGroupName(c.getString(c.getColumnIndexOrThrow(ExamEntry.COLUMN_GROUP_NAME)));
        item.setTeacherName(c.getString(c.getColumnIndexOrThrow(ExamEntry.COLUMN_TEACHER_NAME)));
        item.setSubjectName(c.getString(c.getColumnIndexOrThrow(ExamEntry.COLUMN_SUBJECT_NAME)));
        item.setExamType(c.getString(c.getColumnIndexOrThrow(ExamEntry.COLUMN_EXAM_TYPE)));
        item.setRoom(c.getString(c.getColumnIndexOrThrow(ExamEntry.COLUMN_ROOM)));
        item.setSource(c.getString(c.getColumnIndexOrThrow(ExamEntry.COLUMN_SOURCE)));
        item.setStudyForm(c.getString(c.getColumnIndexOrThrow(ExamEntry.COLUMN_STUDY_FORM)));
        return item;
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }
}
