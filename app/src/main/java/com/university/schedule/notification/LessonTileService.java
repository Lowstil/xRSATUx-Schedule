package com.university.schedule.notification;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

import com.university.schedule.data.ScheduleRepository;
import com.university.schedule.model.DaySchedule;
import com.university.schedule.model.GroupOrTeacher;
import com.university.schedule.model.NextLesson;
import com.university.schedule.model.ScheduleItem;
import com.university.schedule.ui.activity.MainActivity;
import com.university.schedule.util.Constants;
import com.university.schedule.util.DateUtils;
import com.university.schedule.util.ExcludedSubjectsManager;
import com.university.schedule.util.ScheduleClock;
import com.university.schedule.util.SkippedLessonsManager;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Quick Settings Tile (Плитка в шторке быстрых настроек):
 * показывает текущую идущую пару (ACTIVE) или ближайшую следующую пару (INACTIVE)
 * с аудиторией и временем, и открывает {@link MainActivity} по нажатию.
 */
public class LessonTileService extends TileService {

    private static final String TAG = "LessonTileService";
    private static final DateTimeFormatter TF = DateTimeFormatter.ofPattern("H:mm");
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    /**
     * Запрашивает у системы обновление состояния плитки в шторке быстрых настроек.
     */
    public static void requestUpdate(Context context) {
        if (context == null) return;
        try {
            Context appCtx = context.getApplicationContext();
            TileService.requestListeningState(appCtx, new ComponentName(appCtx, LessonTileService.class));
        } catch (Exception e) {
            Log.w(TAG, "Не удалось запросить обновление Quick Settings Tile", e);
        }
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        final Context appCtx = getApplicationContext();
        EXECUTOR.execute(() -> {
            LessonTileFormatter.TileDisplayState state;
            try {
                state = computeDisplayState(appCtx);
            } catch (Exception e) {
                Log.e(TAG, "Ошибка расчёта состояния плитки", e);
                state = LessonTileFormatter.formatNoLessons();
            }
            final LessonTileFormatter.TileDisplayState finalState = state;
            mainHandler.post(() -> applyStateToTile(finalState));
        });
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onClick() {
        super.onClick();
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            PendingIntent pi = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
            startActivityAndCollapse(pi);
        } else {
            startActivityAndCollapse(intent);
        }
    }

    private void applyStateToTile(LessonTileFormatter.TileDisplayState state) {
        Tile tile = getQsTile();
        if (tile == null || state == null) return;

        tile.setState(state.active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.setLabel(state.labelApi29Plus);
            tile.setSubtitle(state.subtitleApi29Plus);
        } else {
            tile.setLabel(state.labelApi26To28);
        }
        tile.setContentDescription(state.contentDescription);
        tile.updateTile();
    }

    private static LessonTileFormatter.TileDisplayState computeDisplayState(Context context) {
        ScheduleRepository repo = ScheduleRepository.getInstance(context);
        String selType = repo.getSelectionType();
        String selName = repo.getSelectionName();
        if (selName == null || selName.trim().isEmpty() || selType == null) {
            return LessonTileFormatter.formatNoSelection();
        }

        boolean isGroup = GroupOrTeacher.TYPE_GROUP.equals(selType);
        LocalDate today = DateUtils.todayMoscow();
        LocalTime now = DateUtils.nowTimeMoscow();
        int dow = DateUtils.toScheduleDayOfWeek(today);

        ExcludedSubjectsManager excludedMgr = new ExcludedSubjectsManager(context);
        SkippedLessonsManager skippedMgr = new SkippedLessonsManager(context);
        Set<String> excluded = isGroup ? excludedMgr.getExcludedSubjects(selName) : null;

        DaySchedule daySchedule = isGroup
                ? repo.getTodayScheduleForGroup(selName)
                : repo.getTodayScheduleForTeacher(selName);
        List<ScheduleItem> lessons = (daySchedule != null && daySchedule.hasLessons())
                ? daySchedule.getLessons() : null;

        ScheduleItem liveLesson = null;
        ScheduleClock.LessonProgress liveProgress = null;
        ScheduleItem nextToday = null;
        String nextTodayStart = null;

        if (lessons != null && !lessons.isEmpty() && dow >= 1 && dow <= 6) {
            String[][] times = Constants.getLessonTimes(dow);
            for (ScheduleItem it : lessons) {
                if (it == null || it.isCancelled()) continue;
                String sub = it.getSubjectName() != null ? it.getSubjectName().trim() : "";
                if (excluded != null && excluded.contains(sub)) continue;
                if (skippedMgr.isSkipped(today.toString(), it.getLessonNumber(), sub)) continue;

                int n = it.getLessonNumber();
                if (n < 1 || n > times.length) continue;

                LocalTime start = LocalTime.parse(times[n - 1][0], TF);
                LocalTime end = LocalTime.parse(times[n - 1][1], TF);
                if (!now.isBefore(start) && !now.isAfter(end)) {
                    liveLesson = it;
                    liveProgress = ScheduleClock.computeLessonProgress(start, end, now);
                    break;
                } else if (now.isBefore(start) && nextToday == null) {
                    nextToday = it;
                    nextTodayStart = times[n - 1][0];
                }
            }
        }

        if (liveLesson != null && liveProgress != null) {
            return LessonTileFormatter.formatLive(
                    liveLesson.getSubjectName(),
                    liveLesson.getRoom(),
                    liveProgress.remainingMinutes
            );
        }

        if (nextToday != null) {
            return LessonTileFormatter.formatNextToday(
                    nextToday.getSubjectName(),
                    nextToday.getRoom(),
                    nextTodayStart
            );
        }

        NextLesson futureNext = repo.findNextLesson(selName, isGroup, today, now, 8);
        if (futureNext != null) {
            boolean isTomorrow = today.plusDays(1).equals(futureNext.getDate());
            String dayLabel = isTomorrow
                    ? "Завтра"
                    : (futureNext.getDayOfWeek() >= 1 && futureNext.getDayOfWeek() <= 6
                            ? Constants.DAY_NAMES_SHORT[futureNext.getDayOfWeek() - 1]
                            : "");
            return LessonTileFormatter.formatNextFuture(
                    futureNext.getSubjectName(),
                    futureNext.getRoom(),
                    dayLabel,
                    futureNext.getTimeStart()
            );
        }

        return LessonTileFormatter.formatNoLessons();
    }
}
