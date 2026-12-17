package com.university.schedule.model;

import com.university.schedule.util.Constants;

/**
 * Запись экзаменационной сессии (экзамен, зачёт, защита, консультация),
 * привязанная к конкретной календарной дате и диапазону пар (lessonStart..lessonEnd).
 */
public class ExamItem {

    public static final String TYPE_EXAM = "Экзамен";
    public static final String TYPE_CREDIT = "Зачет";
    public static final String TYPE_DEFENSE = "Защита";
    public static final String TYPE_CONSULTATION = "Консультация";

    public static final String STUDY_FORM_FULLTIME = "fulltime";
    public static final String STUDY_FORM_PARTTIME = "parttime";

    private long id;
    private String date;        // ISO "YYYY-MM-DD"
    private int lessonStart;    // 1..7
    private int lessonEnd;      // 1..7
    private String groupName;
    private String teacherName;
    private String subjectName;
    private String examType;    // "Экзамен" | "Зачет" | "Защита" | "Консультация"
    private String room;
    private String source;      // "group" | "teacher"
    private String studyForm;   // "fulltime" | "parttime"

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getDate() {
        return date;
    }

    public void setDate(String date) {
        this.date = date;
    }

    public int getLessonStart() {
        return lessonStart;
    }

    public void setLessonStart(int lessonStart) {
        this.lessonStart = lessonStart;
    }

    public int getLessonEnd() {
        return lessonEnd;
    }

    public void setLessonEnd(int lessonEnd) {
        this.lessonEnd = lessonEnd;
    }

    public String getGroupName() {
        return groupName;
    }

    public void setGroupName(String groupName) {
        this.groupName = groupName;
    }

    public String getTeacherName() {
        return teacherName;
    }

    public void setTeacherName(String teacherName) {
        this.teacherName = teacherName;
    }

    public String getSubjectName() {
        return subjectName;
    }

    public void setSubjectName(String subjectName) {
        this.subjectName = subjectName;
    }

    public String getExamType() {
        return examType;
    }

    public void setExamType(String examType) {
        this.examType = examType;
    }

    public String getRoom() {
        return room;
    }

    public void setRoom(String room) {
        this.room = room;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getStudyForm() {
        return studyForm;
    }

    public void setStudyForm(String studyForm) {
        this.studyForm = studyForm;
    }

    /** Временной диапазон по сетке звонков сессии РГАТУ (субботняя сетка, 1-я пара с 09:00). */
    public String getTimeRange() {
        return Constants.getExamTimeRange(lessonStart, lessonEnd);
    }

    /** Подпись слота: например, "1–3 пара" или "3 пара". */
    public String getSlotLabel() {
        if (lessonStart <= 0) return "";
        if (lessonEnd > lessonStart) {
            return lessonStart + "–" + lessonEnd + " пара";
        }
        return lessonStart + " пара";
    }

    /** Короткий бейдж типа контроля для карточек UI. */
    public String getShortTypeBadge() {
        if (examType == null || examType.isEmpty()) return "";
        switch (examType) {
            case TYPE_EXAM:
                return "Экз";
            case TYPE_CREDIT:
                return "Зач";
            case TYPE_DEFENSE:
                return "Защ";
            case TYPE_CONSULTATION:
                return "Конс";
            default:
                return examType;
        }
    }
}
