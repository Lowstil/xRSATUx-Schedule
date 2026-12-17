package com.university.schedule.data.db;

import android.provider.BaseColumns;

/**
 * Имена таблиц/столбцов SQLite и SQL для их создания/удаления.
 *
 * schedule хранит плоский список пар. source отличает строки листа "группы"
 * (source='group') от строк листа "преподаватели" (source='teacher').
 * group_name / teacher_name = заголовок колонки листа (одна группа / один
 * преподаватель), поэтому поиск идёт точным равенством. week_spec хранит
 * диапазон/список недель строкой в том виде, как в файле.
 */
public final class ScheduleContract {

    private ScheduleContract() {
    }

    public static final String DATABASE_NAME = "unischedule.db";
    public static final int DATABASE_VERSION = 7; // v7: добавлена таблица exams (расписание сессии)

    /**
     * Переносы занятий (лист "Переносы" в отдельном xlsx-файле). В отличие от
     * schedule (повторяющееся расписание по чётности недели), перенос — это
     * разовое событие, привязанное к КОНКРЕТНОЙ календарной дате, а не к дню
     * недели + чётности. Поэтому источник/дата пропуска и дата/время
     * проведения хранятся как обычные даты ISO ("2026-02-09"), а не как
     * day_of_week/week_type.
     *
     * Одна строка листа "Переносы" может порождать до двух записей здесь:
     * - "removal" — пометка, что исходное занятие в старую дату/пару НЕ проводится;
     * - "addition" — новое занятие в новую дату/пару (может быть пустым,
     *   если это просто отмена без переноса — на практике в файле такого нет,
     *   но парсер это допускает).
     * Дополнительно из листа "Аудитории" загружаются chunk'и с kind="room_change" —
     * тот же день/пара, только меняется аудитория (и, возможно, преподаватель).
     */
    public static final class TransferEntry implements BaseColumns {
        public static final String TABLE_NAME = "transfers";
        public static final String COLUMN_KIND = "kind";                 // "removal" | "addition" | "room_change"
        public static final String COLUMN_DATE = "date";                 // ISO "2026-02-09"
        public static final String COLUMN_LESSON_NUMBER = "lesson_number"; // 1..7
        public static final String COLUMN_GROUP_NAME = "group_name";     // может содержать несколько групп через пробел
        public static final String COLUMN_SUBJECT_NAME = "subject_name";
        public static final String COLUMN_TEACHER_NAME = "teacher_name"; // основной преподаватель по журналу
        public static final String COLUMN_SUBSTITUTE_TEACHER = "substitute_teacher"; // заменяющий, если есть
        public static final String COLUMN_ROOM = "room";
        public static final String COLUMN_LINK_ID = "link_id";           // связывает removal+addition одной строки листа
        public static final String COLUMN_NOTE = "note";                 // например "Перенос из 1-210"

        public static final String INDEX_DATE_GROUP = "idx_transfers_date_group";
    }

    public static final class UserSettingsEntry implements BaseColumns {
        public static final String TABLE_NAME = "user_settings";
        public static final String COLUMN_SELECTION_TYPE = "selection_type";
        public static final String COLUMN_SELECTION_NAME = "selection_name";
        public static final String COLUMN_SEMESTER_START = "semester_start";
        public static final String COLUMN_LAST_UPDATED = "last_updated";
    }

    public static final class ScheduleEntry implements BaseColumns {
        public static final String TABLE_NAME = "schedule";
        public static final String COLUMN_WEEK_TYPE = "week_type";
        public static final String COLUMN_DAY_OF_WEEK = "day_of_week";
        public static final String COLUMN_LESSON_NUMBER = "lesson_number";
        public static final String COLUMN_GROUP_NAME = "group_name";
        public static final String COLUMN_TEACHER_NAME = "teacher_name";
        public static final String COLUMN_SUBJECT_NAME = "subject_name";
        public static final String COLUMN_LESSON_TYPE = "lesson_type";
        public static final String COLUMN_ROOM = "room";
        public static final String COLUMN_WEEK_SPEC = "week_spec";
        public static final String COLUMN_SOURCE = "source";
        public static final String COLUMN_SEMESTER_ID = "semester_id";

        public static final String INDEX_GROUP = "idx_schedule_group";
        public static final String INDEX_TEACHER = "idx_schedule_teacher";
        public static final String INDEX_SEMESTER = "idx_schedule_semester";
    }

    public static final class HolidayEntry implements BaseColumns {
        public static final String TABLE_NAME = "holidays";
        public static final String COLUMN_MONTH = "month";
        public static final String COLUMN_DAY = "day";
        public static final String COLUMN_YEAR = "year";
        public static final String COLUMN_NAME = "name";
    }

    public static final class NoteEntry implements BaseColumns {
        public static final String TABLE_NAME = "notes";
        public static final String COLUMN_DATE = "date";
        public static final String COLUMN_LESSON_NUMBER = "lesson_number";
        public static final String COLUMN_SUBJECT_NAME = "subject_name";
        public static final String COLUMN_NOTE_TEXT = "note_text";
        public static final String COLUMN_IMAGE_PATH = "image_path";
        public static final String COLUMN_IS_COMPLETED = "is_completed";
        public static final String COLUMN_CREATED_AT = "created_at";
        public static final String INDEX_NOTES = "idx_notes_date_lesson";
    }

    public static final class CustomEventEntry implements BaseColumns {
        public static final String TABLE_NAME = "custom_events";
        public static final String COLUMN_GROUP_NAME = "group_name";
        public static final String COLUMN_IS_GROUP = "is_group";
        public static final String COLUMN_DATE_ISO = "date_iso";
        public static final String COLUMN_DAY_OF_WEEK = "day_of_week";
        public static final String COLUMN_WEEK_TYPE = "week_type";
        public static final String COLUMN_LESSON_NUMBER = "lesson_number";
        public static final String COLUMN_SUBJECT_NAME = "subject_name";
        public static final String COLUMN_TEACHER_NAME = "teacher_name";
        public static final String COLUMN_ROOM = "room";
        public static final String COLUMN_NOTE = "note";
        public static final String INDEX_CUSTOM_EVENTS = "idx_custom_events_target";
    }

    public static final class ExamEntry implements BaseColumns {
        public static final String TABLE_NAME = "exams";
        public static final String COLUMN_DATE = "date";
        public static final String COLUMN_LESSON_START = "lesson_start";
        public static final String COLUMN_LESSON_END = "lesson_end";
        public static final String COLUMN_GROUP_NAME = "group_name";
        public static final String COLUMN_TEACHER_NAME = "teacher_name";
        public static final String COLUMN_SUBJECT_NAME = "subject_name";
        public static final String COLUMN_EXAM_TYPE = "exam_type";
        public static final String COLUMN_ROOM = "room";
        public static final String COLUMN_SOURCE = "source";
        public static final String COLUMN_STUDY_FORM = "study_form";

        public static final String INDEX_GROUP = "idx_exams_group";
        public static final String INDEX_TEACHER = "idx_exams_teacher";
    }

    public static final String SQL_CREATE_USER_SETTINGS =
            "CREATE TABLE " + UserSettingsEntry.TABLE_NAME + " (" +
                    UserSettingsEntry._ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    UserSettingsEntry.COLUMN_SELECTION_TYPE + " TEXT NOT NULL, " +
                    UserSettingsEntry.COLUMN_SELECTION_NAME + " TEXT NOT NULL, " +
                    UserSettingsEntry.COLUMN_SEMESTER_START + " TEXT NOT NULL, " +
                    UserSettingsEntry.COLUMN_LAST_UPDATED + " TEXT)";

    public static final String SQL_CREATE_SCHEDULE =
            "CREATE TABLE " + ScheduleEntry.TABLE_NAME + " (" +
                    ScheduleEntry._ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    ScheduleEntry.COLUMN_WEEK_TYPE + " TEXT NOT NULL, " +
                    ScheduleEntry.COLUMN_DAY_OF_WEEK + " INTEGER NOT NULL, " +
                    ScheduleEntry.COLUMN_LESSON_NUMBER + " INTEGER NOT NULL, " +
                    ScheduleEntry.COLUMN_GROUP_NAME + " TEXT, " +
                    ScheduleEntry.COLUMN_TEACHER_NAME + " TEXT, " +
                    ScheduleEntry.COLUMN_SUBJECT_NAME + " TEXT NOT NULL, " +
                    ScheduleEntry.COLUMN_LESSON_TYPE + " TEXT NOT NULL, " +
                    ScheduleEntry.COLUMN_ROOM + " TEXT, " +
                    ScheduleEntry.COLUMN_WEEK_SPEC + " TEXT, " +
                    ScheduleEntry.COLUMN_SOURCE + " TEXT NOT NULL, " +
                    ScheduleEntry.COLUMN_SEMESTER_ID + " TEXT NOT NULL DEFAULT 'fall')";

    public static final String SQL_CREATE_INDEX_GROUP =
            "CREATE INDEX " + ScheduleEntry.INDEX_GROUP + " ON " + ScheduleEntry.TABLE_NAME +
                    "(" + ScheduleEntry.COLUMN_GROUP_NAME + ", " +
                    ScheduleEntry.COLUMN_SOURCE + ", " +
                    ScheduleEntry.COLUMN_WEEK_TYPE + ", " +
                    ScheduleEntry.COLUMN_DAY_OF_WEEK + ")";

    public static final String SQL_CREATE_INDEX_TEACHER =
            "CREATE INDEX " + ScheduleEntry.INDEX_TEACHER + " ON " + ScheduleEntry.TABLE_NAME +
                    "(" + ScheduleEntry.COLUMN_TEACHER_NAME + ", " +
                    ScheduleEntry.COLUMN_SOURCE + ", " +
                    ScheduleEntry.COLUMN_WEEK_TYPE + ", " +
                    ScheduleEntry.COLUMN_DAY_OF_WEEK + ")";

    public static final String SQL_CREATE_INDEX_SEMESTER =
            "CREATE INDEX IF NOT EXISTS " + ScheduleEntry.INDEX_SEMESTER + " ON " + ScheduleEntry.TABLE_NAME +
                    "(" + ScheduleEntry.COLUMN_SEMESTER_ID + ")";

    public static final String SQL_CREATE_HOLIDAYS =
            "CREATE TABLE " + HolidayEntry.TABLE_NAME + " (" +
                    HolidayEntry._ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    HolidayEntry.COLUMN_MONTH + " INTEGER NOT NULL, " +
                    HolidayEntry.COLUMN_DAY + " INTEGER NOT NULL, " +
                    HolidayEntry.COLUMN_YEAR + " INTEGER NOT NULL DEFAULT 0, " +
                    HolidayEntry.COLUMN_NAME + " TEXT NOT NULL)";

    public static final String SQL_CREATE_TRANSFERS =
            "CREATE TABLE " + TransferEntry.TABLE_NAME + " (" +
                    TransferEntry._ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    TransferEntry.COLUMN_KIND + " TEXT NOT NULL, " +
                    TransferEntry.COLUMN_DATE + " TEXT NOT NULL, " +
                    TransferEntry.COLUMN_LESSON_NUMBER + " INTEGER NOT NULL, " +
                    TransferEntry.COLUMN_GROUP_NAME + " TEXT, " +
                    TransferEntry.COLUMN_SUBJECT_NAME + " TEXT, " +
                    TransferEntry.COLUMN_TEACHER_NAME + " TEXT, " +
                    TransferEntry.COLUMN_SUBSTITUTE_TEACHER + " TEXT, " +
                    TransferEntry.COLUMN_ROOM + " TEXT, " +
                    TransferEntry.COLUMN_LINK_ID + " INTEGER, " +
                    TransferEntry.COLUMN_NOTE + " TEXT)";

    public static final String SQL_CREATE_INDEX_TRANSFERS =
            "CREATE INDEX " + TransferEntry.INDEX_DATE_GROUP + " ON " + TransferEntry.TABLE_NAME +
                    "(" + TransferEntry.COLUMN_DATE + ", " + TransferEntry.COLUMN_GROUP_NAME + ")";

    public static final String SQL_CREATE_NOTES =
            "CREATE TABLE IF NOT EXISTS " + NoteEntry.TABLE_NAME + " (" +
                    NoteEntry._ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    NoteEntry.COLUMN_DATE + " TEXT NOT NULL, " +
                    NoteEntry.COLUMN_LESSON_NUMBER + " INTEGER NOT NULL, " +
                    NoteEntry.COLUMN_SUBJECT_NAME + " TEXT NOT NULL, " +
                    NoteEntry.COLUMN_NOTE_TEXT + " TEXT NOT NULL, " +
                    NoteEntry.COLUMN_IMAGE_PATH + " TEXT, " +
                    NoteEntry.COLUMN_IS_COMPLETED + " INTEGER DEFAULT 0, " +
                    NoteEntry.COLUMN_CREATED_AT + " TEXT)";

    public static final String SQL_CREATE_INDEX_NOTES =
            "CREATE INDEX IF NOT EXISTS " + NoteEntry.INDEX_NOTES + " ON " + NoteEntry.TABLE_NAME +
                    "(" + NoteEntry.COLUMN_DATE + ", " + NoteEntry.COLUMN_LESSON_NUMBER + ")";

    public static final String SQL_CREATE_CUSTOM_EVENTS =
            "CREATE TABLE IF NOT EXISTS " + CustomEventEntry.TABLE_NAME + " (" +
                    CustomEventEntry._ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    CustomEventEntry.COLUMN_GROUP_NAME + " TEXT, " +
                    CustomEventEntry.COLUMN_IS_GROUP + " INTEGER NOT NULL DEFAULT 1, " +
                    CustomEventEntry.COLUMN_DATE_ISO + " TEXT, " +
                    CustomEventEntry.COLUMN_DAY_OF_WEEK + " INTEGER NOT NULL DEFAULT 0, " +
                    CustomEventEntry.COLUMN_WEEK_TYPE + " TEXT, " +
                    CustomEventEntry.COLUMN_LESSON_NUMBER + " INTEGER NOT NULL, " +
                    CustomEventEntry.COLUMN_SUBJECT_NAME + " TEXT NOT NULL, " +
                    CustomEventEntry.COLUMN_TEACHER_NAME + " TEXT, " +
                    CustomEventEntry.COLUMN_ROOM + " TEXT, " +
                    CustomEventEntry.COLUMN_NOTE + " TEXT)";

    public static final String SQL_CREATE_INDEX_CUSTOM_EVENTS =
            "CREATE INDEX IF NOT EXISTS " + CustomEventEntry.INDEX_CUSTOM_EVENTS + " ON " + CustomEventEntry.TABLE_NAME +
                    "(" + CustomEventEntry.COLUMN_GROUP_NAME + ", " + CustomEventEntry.COLUMN_IS_GROUP + ")";

    public static final String SQL_CREATE_EXAMS =
            "CREATE TABLE IF NOT EXISTS " + ExamEntry.TABLE_NAME + " (" +
                    ExamEntry._ID + " INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    ExamEntry.COLUMN_DATE + " TEXT NOT NULL, " +
                    ExamEntry.COLUMN_LESSON_START + " INTEGER NOT NULL, " +
                    ExamEntry.COLUMN_LESSON_END + " INTEGER NOT NULL, " +
                    ExamEntry.COLUMN_GROUP_NAME + " TEXT, " +
                    ExamEntry.COLUMN_TEACHER_NAME + " TEXT, " +
                    ExamEntry.COLUMN_SUBJECT_NAME + " TEXT NOT NULL, " +
                    ExamEntry.COLUMN_EXAM_TYPE + " TEXT NOT NULL, " +
                    ExamEntry.COLUMN_ROOM + " TEXT, " +
                    ExamEntry.COLUMN_SOURCE + " TEXT NOT NULL, " +
                    ExamEntry.COLUMN_STUDY_FORM + " TEXT)";

    public static final String SQL_CREATE_INDEX_EXAMS_GROUP =
            "CREATE INDEX IF NOT EXISTS " + ExamEntry.INDEX_GROUP + " ON " + ExamEntry.TABLE_NAME +
                    "(" + ExamEntry.COLUMN_GROUP_NAME + ", " +
                    ExamEntry.COLUMN_SOURCE + ", " +
                    ExamEntry.COLUMN_DATE + ")";

    public static final String SQL_CREATE_INDEX_EXAMS_TEACHER =
            "CREATE INDEX IF NOT EXISTS " + ExamEntry.INDEX_TEACHER + " ON " + ExamEntry.TABLE_NAME +
                    "(" + ExamEntry.COLUMN_TEACHER_NAME + ", " +
                    ExamEntry.COLUMN_SOURCE + ", " +
                    ExamEntry.COLUMN_DATE + ")";

    public static final String SQL_DELETE_USER_SETTINGS =
            "DROP TABLE IF EXISTS " + UserSettingsEntry.TABLE_NAME;
    public static final String SQL_DELETE_SCHEDULE =
            "DROP TABLE IF EXISTS " + ScheduleEntry.TABLE_NAME;
    public static final String SQL_DELETE_HOLIDAYS =
            "DROP TABLE IF EXISTS " + HolidayEntry.TABLE_NAME;
    public static final String SQL_DELETE_TRANSFERS =
            "DROP TABLE IF EXISTS " + TransferEntry.TABLE_NAME;
    public static final String SQL_DELETE_NOTES =
            "DROP TABLE IF EXISTS " + NoteEntry.TABLE_NAME;
    public static final String SQL_DELETE_CUSTOM_EVENTS =
            "DROP TABLE IF EXISTS " + CustomEventEntry.TABLE_NAME;
    public static final String SQL_DELETE_EXAMS =
            "DROP TABLE IF EXISTS " + ExamEntry.TABLE_NAME;
}