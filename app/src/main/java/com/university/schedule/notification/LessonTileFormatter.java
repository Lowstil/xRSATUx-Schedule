package com.university.schedule.notification;

import com.university.schedule.util.RoomFormatter;

import java.util.Locale;

/**
 * Pure-Java formatter for Quick Settings Tile ({@link LessonTileService}) states.
 * Produces API 29+ label/subtitle pairs and concise API 26–28 single-label strings.
 */
public final class LessonTileFormatter {

    public static final int MAX_SUBJECT_LEN_API29 = 22;
    public static final int MAX_SUBJECT_LEN_API26 = 14;

    public static final class TileDisplayState {
        public final boolean active;
        public final String labelApi29Plus;
        public final String subtitleApi29Plus;
        public final String labelApi26To28;
        public final String contentDescription;

        public TileDisplayState(
                boolean active,
                String labelApi29Plus,
                String subtitleApi29Plus,
                String labelApi26To28,
                String contentDescription
        ) {
            this.active = active;
            this.labelApi29Plus = labelApi29Plus;
            this.subtitleApi29Plus = subtitleApi29Plus;
            this.labelApi26To28 = labelApi26To28;
            this.contentDescription = contentDescription;
        }
    }

    private LessonTileFormatter() {
    }

    /** Formats tile when a lesson is currently live. */
    public static TileDisplayState formatLive(String subjectName, String rawRoom, int minutesLeft) {
        String subjLong = shortenSubject(subjectName, MAX_SUBJECT_LEN_API29);
        if (subjLong.isEmpty()) subjLong = "Идёт пара";
        String subjShort = shortenSubject(subjectName, MAX_SUBJECT_LEN_API26);
        if (subjShort.isEmpty()) subjShort = "Пара";

        String room = formatShortRoom(rawRoom);
        int safeMins = Math.max(0, minutesLeft);
        String timeStr = safeMins + " мин";

        String subtitle = !room.isEmpty() ? (room + " · " + timeStr) : ("ост. " + timeStr);
        String legacyLabel = !room.isEmpty()
                ? (subjShort + " · " + room + " (" + safeMins + "м)")
                : (subjShort + " (" + safeMins + "м)");
        String desc = "Сейчас идёт: " + (subjectName != null ? subjectName.trim() : subjLong)
                + (!room.isEmpty() ? ", " + room : "")
                + ", осталось " + safeMins + " мин";

        return new TileDisplayState(true, subjLong, subtitle, legacyLabel, desc);
    }

    /** Formats tile when waiting for the next lesson later today. */
    public static TileDisplayState formatNextToday(String subjectName, String rawRoom, String timeStart) {
        String subjLong = shortenSubject(subjectName, MAX_SUBJECT_LEN_API29);
        if (subjLong.isEmpty()) subjLong = "Следующая пара";
        String subjShort = shortenSubject(subjectName, MAX_SUBJECT_LEN_API26);
        if (subjShort.isEmpty()) subjShort = "Пара";

        String room = formatShortRoom(rawRoom);
        String time = timeStart != null ? timeStart.trim() : "";

        StringBuilder sub = new StringBuilder();
        if (!time.isEmpty()) {
            sub.append("в ").append(time);
        }
        if (!room.isEmpty()) {
            if (sub.length() > 0) sub.append(" · ");
            sub.append(room);
        }

        StringBuilder legacy = new StringBuilder();
        if (!time.isEmpty()) {
            legacy.append(time).append(" ");
        }
        legacy.append(subjShort);
        if (!room.isEmpty()) {
            legacy.append(" · ").append(room);
        }

        String desc = "Следующая пара: " + (subjectName != null ? subjectName.trim() : subjLong)
                + (sub.length() > 0 ? ", " + sub : "");

        return new TileDisplayState(false, subjLong, sub.toString(), legacy.toString(), desc);
    }

    /** Formats tile when the next lesson is on a future day (e.g., tomorrow or Monday). */
    public static TileDisplayState formatNextFuture(
            String subjectName,
            String rawRoom,
            String dayLabel,
            String timeStart
    ) {
        String subjLong = shortenSubject(subjectName, MAX_SUBJECT_LEN_API29);
        if (subjLong.isEmpty()) subjLong = "Ближайшая пара";
        String subjShort = shortenSubject(subjectName, MAX_SUBJECT_LEN_API26);
        if (subjShort.isEmpty()) subjShort = "Пара";

        String room = formatShortRoom(rawRoom);
        String day = dayLabel != null ? dayLabel.trim() : "";
        String time = timeStart != null ? timeStart.trim() : "";

        StringBuilder sub = new StringBuilder();
        if (!day.isEmpty()) {
            sub.append(day);
        }
        if (!time.isEmpty()) {
            if (sub.length() > 0) sub.append(" ");
            sub.append(time);
        }
        if (!room.isEmpty()) {
            if (sub.length() > 0) sub.append(" · ");
            sub.append(room);
        }

        StringBuilder legacy = new StringBuilder();
        if (!day.isEmpty()) {
            legacy.append(day).append(" ");
        }
        if (!time.isEmpty()) {
            legacy.append(time).append(" ");
        }
        legacy.append(subjShort);

        String desc = "Ближайшая пара: " + (subjectName != null ? subjectName.trim() : subjLong)
                + (sub.length() > 0 ? ", " + sub : "");

        return new TileDisplayState(false, subjLong, sub.toString(), legacy.toString(), desc);
    }

    /** Formats tile when there are no upcoming lessons. */
    public static TileDisplayState formatNoLessons() {
        return new TileDisplayState(
                false,
                "Нет пар",
                "Расписание свободно",
                "Нет пар",
                "Ближайших пар нет"
        );
    }

    /** Formats tile when user hasn't chosen a group or teacher yet. */
    public static TileDisplayState formatNoSelection() {
        return new TileDisplayState(
                false,
                "Расписание",
                "Выберите группу",
                "Выберите группу",
                "Откройте приложение и выберите группу"
        );
    }

    /**
     * Compact room string for Quick Settings tile:
     * "Г-214" -> "214 Гл.", "1-305" -> "305 К1", "2-104" -> "104 К2", "3-201" -> "201 К3".
     */
    public static String formatShortRoom(String rawRoom) {
        if (rawRoom == null) return "";
        String trimmed = rawRoom.trim();
        if (trimmed.isEmpty()) return "";

        RoomFormatter.RoomInfo info = RoomFormatter.parse(trimmed, false);
        if (info == null) return trimmed;

        String b = info.building != null ? info.building : "";
        String r = info.room != null ? info.room.trim() : "";
        String bLow = b.toLowerCase(Locale.ROOT);

        if (bLow.contains("онлайн")) return "Онлайн";
        if (bLow.contains("спортзал")) return "Спортзал";
        if (bLow.contains("точка кипения")) return "Точка";
        if (bLow.contains("практик")) return "Практика";

        String shortBld;
        if (bLow.startsWith("главн")) {
            shortBld = "Гл.";
        } else if (bLow.startsWith("перв")) {
            shortBld = "К1";
        } else if (bLow.startsWith("втор")) {
            shortBld = "К2";
        } else if (bLow.startsWith("трет")) {
            shortBld = "К3";
        } else {
            shortBld = b;
        }

        if (!r.isEmpty()) {
            return r + " " + shortBld;
        }
        return shortBld;
    }

    public static String shortenSubject(String subject, int maxLen) {
        if (subject == null) return "";
        String clean = subject.trim().replaceAll("\\s+", " ");
        if (clean.isEmpty() || maxLen <= 0) return "";
        if (clean.length() <= maxLen) return clean;
        if (maxLen <= 1) return "…";
        return clean.substring(0, maxLen - 1).trim() + "…";
    }
}
