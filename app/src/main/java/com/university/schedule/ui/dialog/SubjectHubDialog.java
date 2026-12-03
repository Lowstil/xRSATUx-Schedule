package com.university.schedule.ui.dialog;

import android.app.Dialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.university.schedule.R;
import com.university.schedule.data.ScheduleRepository;
import com.university.schedule.data.db.NoteDao;
import com.university.schedule.logic.SemesterManager;
import com.university.schedule.logic.SubjectHubHelper;
import com.university.schedule.model.GroupOrTeacher;
import com.university.schedule.model.LessonNote;
import com.university.schedule.model.ScheduleItem;
import com.university.schedule.model.SemesterInfo;
import com.university.schedule.model.TransferItem;
import com.university.schedule.ui.glass.GlassSurfaceHelper;
import com.university.schedule.ui.view.CircularProgressRingView;
import com.university.schedule.util.AttendanceManager;
import com.university.schedule.util.Constants;
import com.university.schedule.util.DateUtils;
import com.university.schedule.util.SubjectLinksManager;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Liquid Glass диалог «Досье предмета» (Subject Hub):
 * - прогресс курса по семестру
 * - преподаватели по типам занятий (тап открывает расписание преподавателя)
 * - мини-карточка посещаемости с CircularProgressRingView
 * - заметки и горизонтальная галерея фото доски с полноэкранным зумом
 * - полезные ссылки (Чат предмета / СДО / Материалы) с добавлением и удалением
 */
public final class SubjectHubDialog {

    public interface OnOpenDateListener {
        void onOpenDate(@NonNull LocalDate date);
    }

    private SubjectHubDialog() {
    }

    public static void show(@NonNull AppCompatActivity activity, @NonNull String subjectName) {
        show(activity, subjectName, null);
    }

    public static void show(@NonNull AppCompatActivity activity,
                            @NonNull String subjectName,
                            @Nullable OnOpenDateListener onOpenDate) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        String cleanSubject = subjectName.trim();
        if (cleanSubject.isEmpty()) return;

        ScheduleRepository repo = ScheduleRepository.getInstance(activity);
        String semesterId = repo.getActiveSemesterId();
        if (semesterId == null || semesterId.isEmpty()) {
            semesterId = SemesterManager.SEMESTER_FALL;
        }
        String selType = repo.getSelectionType();
        String selName = repo.getSelectionName();
        boolean isGroup = GroupOrTeacher.TYPE_GROUP.equals(selType);
        String profileName = selName != null ? selName.trim() : "";

        View dialogView = LayoutInflater.from(activity).inflate(R.layout.dialog_subject_hub, null);
        View rootCard = dialogView.findViewById(R.id.cardSubjectHubRoot);
        View cardProgress = dialogView.findViewById(R.id.cardCourseProgress);
        View cardTeachers = dialogView.findViewById(R.id.cardSubjectTeachers);
        View cardAttendance = dialogView.findViewById(R.id.cardSubjectAttendance);
        View cardNotes = dialogView.findViewById(R.id.cardSubjectNotes);
        View cardLinks = dialogView.findViewById(R.id.cardSubjectLinks);

        GlassSurfaceHelper.applyGlassCard(cardProgress, 20f, true);
        GlassSurfaceHelper.applyGlassCard(cardTeachers, 20f, false);
        GlassSurfaceHelper.applyGlassCard(cardAttendance, 20f, false);
        GlassSurfaceHelper.applyGlassCard(cardNotes, 20f, false);
        GlassSurfaceHelper.applyGlassCard(cardLinks, 20f, false);

        TextView tvTitle = dialogView.findViewById(R.id.tvSubjectHubTitle);
        TextView tvSubtitle = dialogView.findViewById(R.id.tvSubjectHubSubtitle);
        ImageButton btnCloseTop = dialogView.findViewById(R.id.btnCloseSubjectHub);
        MaterialButton btnCloseBottom = dialogView.findViewById(R.id.btnCloseSubjectHubBottom);

        TextView tvProgressPct = dialogView.findViewById(R.id.tvCourseProgressPct);
        ProgressBar pbCourseProgress = dialogView.findViewById(R.id.pbCourseProgress);
        TextView tvProgressSummary = dialogView.findViewById(R.id.tvCourseProgressSummary);

        LinearLayout containerTeachers = dialogView.findViewById(R.id.containerSubjectTeachers);
        TextView tvTeachersEmpty = dialogView.findViewById(R.id.tvSubjectTeachersEmpty);

        CircularProgressRingView ringAttendance = dialogView.findViewById(R.id.ringSubjectHubAttendance);
        ringAttendance.setStrokeWidthDp(6.5f);
        ringAttendance.setCenterTextSizeSp(14f);
        TextView tvAttSummary = dialogView.findViewById(R.id.tvSubjectAttSummary);
        TextView tvAttBudget = dialogView.findViewById(R.id.tvSubjectAttBudget);

        TextView tvNotesCount = dialogView.findViewById(R.id.tvSubjectNotesCount);
        HorizontalScrollView hsvPhotos = dialogView.findViewById(R.id.hsvSubjectPhotos);
        LinearLayout containerPhotos = dialogView.findViewById(R.id.containerSubjectPhotos);
        LinearLayout containerNotes = dialogView.findViewById(R.id.containerSubjectNotes);
        TextView tvNotesEmpty = dialogView.findViewById(R.id.tvSubjectNotesEmpty);

        TextView btnAddLink = dialogView.findViewById(R.id.btnAddSubjectLink);
        LinearLayout containerLinks = dialogView.findViewById(R.id.containerSubjectLinks);
        TextView tvLinksEmpty = dialogView.findViewById(R.id.tvSubjectLinksEmpty);

        tvTitle.setText(cleanSubject);
        LocalDate semStart = repo.getSemesterStart();
        String semLabel = SemesterManager.describeSemester(semesterId, semStart);
        tvSubtitle.setText(!profileName.isEmpty() ? (semLabel + " · " + profileName) : semLabel);

        int accent = ContextCompat.getColor(activity, R.color.glass_accent);
        tvProgressPct.setBackground(createPillBackground(activity, withAlpha(accent, 34), 999f));
        btnAddLink.setBackground(createPillBackground(activity, withAlpha(accent, 30), 999f));
        tvNotesCount.setBackground(createPillBackground(
                activity, ContextCompat.getColor(activity, R.color.glass_capsule), 999f));

        if (!isGroup) {
            cardAttendance.setVisibility(View.GONE);
        }

        SubjectLinksManager linksManager = new SubjectLinksManager(activity);
        final String finalSemesterId = semesterId;
        final AlertDialog[] dialogRef = new AlertDialog[1];

        Runnable renderLinks = () -> renderLinksSection(
                activity, linksManager, finalSemesterId, profileName, cleanSubject,
                containerLinks, tvLinksEmpty
        );
        renderLinks.run();

        btnAddLink.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            showAddLinkDialog(activity, linksManager, finalSemesterId, profileName, cleanSubject, renderLinks);
        });

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setView(dialogView)
                .create();
        dialogRef[0] = dialog;

        ExecutorService ex = Executors.newSingleThreadExecutor();
        dialog.setOnDismissListener(d -> ex.shutdown());
        btnCloseTop.setOnClickListener(v -> dialog.dismiss());
        btnCloseBottom.setOnClickListener(v -> dialog.dismiss());
        GlassSurfaceHelper.applyGlassButton(btnCloseTop, GlassSurfaceHelper.ButtonVariant.ICON);
        GlassSurfaceHelper.applyGlassButton(btnCloseBottom, GlassSurfaceHelper.ButtonVariant.SECONDARY);

        // Async load of schedule, attendance, notes, and board photos
        ex.execute(() -> {
            List<ScheduleItem> oddLessons = isGroup
                    ? repo.getScheduleForGroupAndWeekType(profileName, Constants.WEEK_TYPE_ODD, finalSemesterId)
                    : repo.getScheduleForTeacherAndWeekType(profileName, Constants.WEEK_TYPE_ODD, finalSemesterId);
            List<ScheduleItem> evenLessons = isGroup
                    ? repo.getScheduleForGroupAndWeekType(profileName, Constants.WEEK_TYPE_EVEN, finalSemesterId)
                    : repo.getScheduleForTeacherAndWeekType(profileName, Constants.WEEK_TYPE_EVEN, finalSemesterId);

            LocalDate effectiveSemStart = semStart != null
                    ? semStart
                    : SemesterManager.getDefaultStartForSemester(finalSemesterId, DateUtils.todayMoscow());
            LocalDate semEnd = effectiveSemStart.plusWeeks(SemesterInfo.TOTAL_WEEKS);
            List<TransferItem> transfers = repo.getTransfersForDateRange(
                    effectiveSemStart.toString(), semEnd.toString());

            LocalDate today = DateUtils.todayMoscow();
            LocalTime now = DateUtils.nowTimeMoscow();

            SubjectHubHelper.CourseProgress progress = SubjectHubHelper.computeCourseProgress(
                    cleanSubject, profileName, isGroup, effectiveSemStart, today, now,
                    oddLessons, evenLessons, transfers, repo.getHolidayChecker()
            );

            List<SubjectHubHelper.TeacherTypeGroup> teacherGroups = SubjectHubHelper.collectTeachersByLessonType(
                    cleanSubject, oddLessons, evenLessons, transfers
            );

            SubjectHubHelper.SubjectAttendanceSummary attSummary = null;
            if (isGroup && !profileName.isEmpty()) {
                AttendanceManager attMgr = new AttendanceManager(activity);
                Map<String, AttendanceManager.SubjectAttendance> statsMap = attMgr.getStatsMap(profileName);
                AttendanceManager.SubjectAttendance sa = findSubjectAttendance(statsMap, cleanSubject);
                attSummary = SubjectHubHelper.computeAttendanceSummary(sa, attMgr.getSkipLimitPercent());
            }

            NoteDao noteDao = new NoteDao(activity);
            List<LessonNote> subjectNotes = SubjectHubHelper.filterNotesForSubject(
                    noteDao.getAllNotes(), cleanSubject, effectiveSemStart);
            List<String> rawPhotos = SubjectHubHelper.extractPhotoPaths(subjectNotes);
            List<String> existingPhotos = new ArrayList<>();
            for (String p : rawPhotos) {
                if (new File(p).exists()) {
                    existingPhotos.add(p);
                }
            }

            final SubjectHubHelper.SubjectAttendanceSummary finalAtt = attSummary;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed() || !dialog.isShowing()) return;

                // 1. Course progress
                pbCourseProgress.setProgress(progress.progressPercent);
                tvProgressPct.setText(progress.progressPercent + "%");
                tvProgressSummary.setText(progress.formatSummary());

                // 2. Teachers & lesson types
                renderTeachersSection(activity, teacherGroups, containerTeachers, tvTeachersEmpty);

                // 3. Attendance mini-card
                if (finalAtt != null) {
                    cardAttendance.setVisibility(View.VISIBLE);
                    int healthColor = resolveHealthColor(activity, finalAtt.health);
                    ringAttendance.setRingColor(healthColor);
                    ringAttendance.setProgress(finalAtt.attendancePercent, true);
                    tvAttSummary.setText("Посещено: " + finalAtt.attendedCount
                            + " · " + finalAtt.skipsFormatted
                            + " · Всего: " + finalAtt.totalPlanned);
                    tvAttBudget.setText(finalAtt.budgetStatusText);
                    tvAttBudget.setTextColor(healthColor);
                    tvAttBudget.setBackground(createPillBackground(activity, withAlpha(healthColor, 32), 10f));
                }

                // 4. Notes & Photo Gallery
                renderNotesAndPhotosSection(
                        activity, subjectNotes, existingPhotos,
                        tvNotesCount, hsvPhotos, containerPhotos, containerNotes, tvNotesEmpty,
                        dialogRef[0], onOpenDate
                );
            });
        });

        dialog.show();
        GlassSurfaceHelper.applyGlassDialog(dialog, rootCard);

        Window window = dialog.getWindow();
        if (window != null) {
            int maxWidth = dpToPx(activity, 460);
            int width = Math.min((int) (activity.getResources().getDisplayMetrics().widthPixels * 0.94f), maxWidth);
            int height = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.86f);
            window.setLayout(width, height);
        }
    }

    @Nullable
    private static AttendanceManager.SubjectAttendance findSubjectAttendance(
            @Nullable Map<String, AttendanceManager.SubjectAttendance> map,
            @NonNull String subjectName
    ) {
        if (map == null || map.isEmpty()) return null;
        AttendanceManager.SubjectAttendance exact = map.get(subjectName);
        if (exact != null) return exact;
        for (Map.Entry<String, AttendanceManager.SubjectAttendance> e : map.entrySet()) {
            if (SubjectHubHelper.equalsSubject(e.getKey(), subjectName)) {
                return e.getValue();
            }
        }
        return null;
    }

    private static void renderTeachersSection(
            @NonNull AppCompatActivity activity,
            @NonNull List<SubjectHubHelper.TeacherTypeGroup> groups,
            @NonNull LinearLayout container,
            @NonNull TextView tvEmpty
    ) {
        container.removeAllViews();
        if (groups.isEmpty()) {
            tvEmpty.setVisibility(View.VISIBLE);
            return;
        }
        tvEmpty.setVisibility(View.GONE);
        boolean dark = isNightMode(activity);
        int textPrimary = ContextCompat.getColor(activity, R.color.glass_text_primary);
        int textSecondary = ContextCompat.getColor(activity, R.color.glass_text_secondary);

        for (int i = 0; i < groups.size(); i++) {
            SubjectHubHelper.TeacherTypeGroup grp = groups.get(i);
            int typeColor = resolveTypeColor(grp.lessonTypeLabel, dark);

            LinearLayout groupBox = new LinearLayout(activity);
            groupBox.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams groupLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) groupLp.topMargin = dpToPx(activity, 8);
            groupBox.setLayoutParams(groupLp);

            TextView tvTypeBadge = new TextView(activity);
            tvTypeBadge.setText(grp.lessonTypeLabel);
            tvTypeBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            tvTypeBadge.setTypeface(null, Typeface.BOLD);
            tvTypeBadge.setTextColor(typeColor);
            tvTypeBadge.setPadding(dpToPx(activity, 8), dpToPx(activity, 2), dpToPx(activity, 8), dpToPx(activity, 2));
            tvTypeBadge.setBackground(createPillBackground(activity, withAlpha(typeColor, dark ? 52 : 34), 8f));
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            groupBox.addView(tvTypeBadge, badgeLp);

            for (String teacher : grp.teachers) {
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setClickable(true);
                row.setFocusable(true);
                row.setPadding(dpToPx(activity, 10), dpToPx(activity, 8), dpToPx(activity, 10), dpToPx(activity, 8));
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rowLp.topMargin = dpToPx(activity, 5);
                row.setLayoutParams(rowLp);
                GlassSurfaceHelper.applyGlassCard(row, 14f, false);

                TextView tvName = new TextView(activity);
                tvName.setText(teacher);
                tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                tvName.setTypeface(null, Typeface.BOLD);
                tvName.setTextColor(textPrimary);
                row.addView(tvName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView tvArrow = new TextView(activity);
                tvArrow.setText("Расписание →");
                tvArrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                tvArrow.setTextColor(textSecondary);
                row.addView(tvArrow);

                row.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    RoomTeacherFinderDialog.showForTeacher(activity, teacher);
                });
                groupBox.addView(row);
            }

            container.addView(groupBox);
        }
    }

    private static void renderNotesAndPhotosSection(
            @NonNull AppCompatActivity activity,
            @NonNull List<LessonNote> notes,
            @NonNull List<String> photoPaths,
            @NonNull TextView tvCount,
            @NonNull HorizontalScrollView hsvPhotos,
            @NonNull LinearLayout containerPhotos,
            @NonNull LinearLayout containerNotes,
            @NonNull TextView tvEmpty,
            @Nullable AlertDialog parentDialog,
            @Nullable OnOpenDateListener onOpenDate
    ) {
        tvCount.setText(String.valueOf(notes.size()));
        containerPhotos.removeAllViews();
        containerNotes.removeAllViews();

        if (photoPaths.isEmpty()) {
            hsvPhotos.setVisibility(View.GONE);
        } else {
            hsvPhotos.setVisibility(View.VISIBLE);
            int thumbSize = dpToPx(activity, 84);
            int marginEnd = dpToPx(activity, 8);
            for (String path : photoPaths) {
                FrameLayout thumbWrap = new FrameLayout(activity);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(thumbSize, thumbSize);
                lp.setMarginEnd(marginEnd);
                thumbWrap.setLayoutParams(lp);
                GlassSurfaceHelper.applyGlassCard(thumbWrap, 14f, false);

                ImageView iv = new ImageView(activity);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                LessonNoteDialog.displayImageThumb(iv, path);
                thumbWrap.addView(iv);

                thumbWrap.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    showFullScreenPhotoWithZoom(activity, path);
                });
                containerPhotos.addView(thumbWrap);
            }
        }

        if (notes.isEmpty()) {
            tvEmpty.setVisibility(View.VISIBLE);
            return;
        }
        tvEmpty.setVisibility(View.GONE);

        int textPrimary = ContextCompat.getColor(activity, R.color.glass_text_primary);
        int textSecondary = ContextCompat.getColor(activity, R.color.glass_text_secondary);
        int successColor = ContextCompat.getColor(activity, R.color.glass_success);

        for (int i = 0; i < notes.size(); i++) {
            LessonNote note = notes.get(i);
            boolean done = note.isCompleted();

            LinearLayout itemRow = new LinearLayout(activity);
            itemRow.setOrientation(LinearLayout.VERTICAL);
            itemRow.setPadding(dpToPx(activity, 10), dpToPx(activity, 8), dpToPx(activity, 10), dpToPx(activity, 8));
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) rowLp.topMargin = dpToPx(activity, 6);
            itemRow.setLayoutParams(rowLp);
            GlassSurfaceHelper.applyGlassCard(itemRow, 14f, false);

            TextView tvMeta = new TextView(activity);
            String dateLabel = formatNoteDate(note.getDate());
            String prefix = done ? "✓ " : "📝 ";
            tvMeta.setText(prefix + dateLabel + " · " + note.getLessonNumber() + " пара");
            tvMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            tvMeta.setTypeface(null, Typeface.BOLD);
            tvMeta.setTextColor(done ? successColor : textSecondary);
            itemRow.addView(tvMeta);

            String text = note.getNoteText() != null ? note.getNoteText().trim() : "";
            if (!text.isEmpty()) {
                TextView tvBody = new TextView(activity);
                tvBody.setText(text);
                tvBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                tvBody.setTextColor(textPrimary);
                tvBody.setAlpha(done ? 0.6f : 1f);
                if (done) {
                    tvBody.setPaintFlags(tvBody.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                }
                LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bodyLp.topMargin = dpToPx(activity, 3);
                itemRow.addView(tvBody, bodyLp);
            }

            if (onOpenDate != null && note.getDate() != null && !note.getDate().isEmpty()) {
                itemRow.setClickable(true);
                itemRow.setFocusable(true);
                itemRow.setOnClickListener(v -> {
                    try {
                        LocalDate target = LocalDate.parse(note.getDate().trim());
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        if (parentDialog != null) parentDialog.dismiss();
                        onOpenDate.onOpenDate(target);
                    } catch (Exception ignored) {
                    }
                });
            }

            containerNotes.addView(itemRow);
        }
    }

    private static void renderLinksSection(
            @NonNull AppCompatActivity activity,
            @NonNull SubjectLinksManager linksManager,
            @NonNull String semesterId,
            @NonNull String profileName,
            @NonNull String subjectName,
            @NonNull LinearLayout container,
            @NonNull TextView tvEmpty
    ) {
        container.removeAllViews();
        List<SubjectLinksManager.SubjectLink> links = linksManager.getLinks(semesterId, profileName, subjectName);
        if (links.isEmpty()) {
            tvEmpty.setVisibility(View.VISIBLE);
            return;
        }
        tvEmpty.setVisibility(View.GONE);

        int textPrimary = ContextCompat.getColor(activity, R.color.glass_text_primary);
        int textSecondary = ContextCompat.getColor(activity, R.color.glass_text_secondary);
        int dangerColor = ContextCompat.getColor(activity, R.color.glass_danger);

        for (int i = 0; i < links.size(); i++) {
            SubjectLinksManager.SubjectLink link = links.get(i);

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dpToPx(activity, 10), dpToPx(activity, 8), dpToPx(activity, 6), dpToPx(activity, 8));
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) rowLp.topMargin = dpToPx(activity, 6);
            row.setLayoutParams(rowLp);
            GlassSurfaceHelper.applyGlassCard(row, 14f, false);

            LinearLayout textCol = new LinearLayout(activity);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setClickable(true);
            textCol.setFocusable(true);

            TextView tvLinkTitle = new TextView(activity);
            tvLinkTitle.setText("🔗 " + (link.title.isEmpty() ? SubjectHubHelper.extractHostLabel(link.url) : link.title));
            tvLinkTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            tvLinkTitle.setTypeface(null, Typeface.BOLD);
            tvLinkTitle.setTextColor(textPrimary);
            tvLinkTitle.setMaxLines(1);
            tvLinkTitle.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(tvLinkTitle);

            TextView tvLinkUrl = new TextView(activity);
            tvLinkUrl.setText(SubjectHubHelper.extractHostLabel(link.url));
            tvLinkUrl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            tvLinkUrl.setTextColor(textSecondary);
            tvLinkUrl.setMaxLines(1);
            tvLinkUrl.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(tvLinkUrl);

            textCol.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                openUrlSafely(activity, link.url);
            });
            row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView btnDelete = new TextView(activity);
            btnDelete.setText("✕");
            btnDelete.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            btnDelete.setTypeface(null, Typeface.BOLD);
            btnDelete.setTextColor(dangerColor);
            btnDelete.setGravity(Gravity.CENTER);
            btnDelete.setPadding(dpToPx(activity, 10), dpToPx(activity, 6), dpToPx(activity, 10), dpToPx(activity, 6));
            btnDelete.setClickable(true);
            btnDelete.setFocusable(true);
            btnDelete.setContentDescription("Удалить ссылку");
            btnDelete.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                linksManager.removeLink(semesterId, profileName, subjectName, link.id);
                renderLinksSection(activity, linksManager, semesterId, profileName, subjectName, container, tvEmpty);
                Toast.makeText(activity, "Ссылка удалена", Toast.LENGTH_SHORT).show();
            });
            row.addView(btnDelete);

            container.addView(row);
        }
    }

    private static void showAddLinkDialog(
            @NonNull AppCompatActivity activity,
            @NonNull SubjectLinksManager linksManager,
            @NonNull String semesterId,
            @NonNull String profileName,
            @NonNull String subjectName,
            @NonNull Runnable onAdded
    ) {
        if (activity.isFinishing() || activity.isDestroyed()) return;

        int pad = dpToPx(activity, 20);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, dpToPx(activity, 16));

        TextView tvHeader = new TextView(activity);
        tvHeader.setText("Добавить ссылку");
        tvHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        tvHeader.setTypeface(null, Typeface.BOLD);
        tvHeader.setTextColor(ContextCompat.getColor(activity, R.color.glass_text_primary));
        root.addView(tvHeader);

        // Quick preset chips: Чат предмета / СДО / Материалы
        LinearLayout presetsRow = new LinearLayout(activity);
        presetsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams presetsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        presetsLp.topMargin = dpToPx(activity, 12);
        presetsRow.setLayoutParams(presetsLp);

        EditText etTitle = new EditText(activity);
        etTitle.setHint("Название (например: Чат предмета)");
        etTitle.setTextColor(ContextCompat.getColor(activity, R.color.glass_text_primary));
        etTitle.setHintTextColor(ContextCompat.getColor(activity, R.color.glass_text_secondary));
        etTitle.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        etTitle.setSingleLine(true);

        int accent = ContextCompat.getColor(activity, R.color.glass_accent);
        String[] presets = {"Чат предмета", "СДО", "Материалы"};
        for (int i = 0; i < presets.length; i++) {
            String preset = presets[i];
            TextView chip = new TextView(activity);
            chip.setText(preset);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setTextColor(accent);
            chip.setPadding(dpToPx(activity, 10), dpToPx(activity, 5), dpToPx(activity, 10), dpToPx(activity, 5));
            chip.setBackground(createPillBackground(activity, withAlpha(accent, 30), 999f));
            chip.setClickable(true);
            chip.setFocusable(true);
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) chipLp.setMarginStart(dpToPx(activity, 6));
            chip.setLayoutParams(chipLp);
            chip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                etTitle.setText(preset);
                etTitle.setSelection(preset.length());
            });
            presetsRow.addView(chip);
        }
        root.addView(presetsRow);

        LinearLayout.LayoutParams etTitleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etTitleLp.topMargin = dpToPx(activity, 10);
        root.addView(etTitle, etTitleLp);

        EditText etUrl = new EditText(activity);
        etUrl.setHint("URL (например: t.me/... или sdo.rsatu.ru)");
        etUrl.setTextColor(ContextCompat.getColor(activity, R.color.glass_text_primary));
        etUrl.setHintTextColor(ContextCompat.getColor(activity, R.color.glass_text_secondary));
        etUrl.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        etUrl.setSingleLine(true);
        LinearLayout.LayoutParams etUrlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etUrlLp.topMargin = dpToPx(activity, 8);
        root.addView(etUrl, etUrlLp);

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = dpToPx(activity, 16);
        actions.setLayoutParams(actLp);

        TextView btnCancel = createActionPill(activity, "Отмена",
                ContextCompat.getColor(activity, R.color.glass_text_secondary), false);
        TextView btnSave = createActionPill(activity, "Сохранить", accent, true);
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saveLp.setMarginStart(dpToPx(activity, 10));
        btnSave.setLayoutParams(saveLp);

        actions.addView(btnCancel);
        actions.addView(btnSave);
        root.addView(actions);

        AlertDialog addDialog = new MaterialAlertDialogBuilder(activity)
                .setView(root)
                .create();

        btnCancel.setOnClickListener(v -> addDialog.dismiss());
        btnSave.setOnClickListener(v -> {
            String title = etTitle.getText() != null ? etTitle.getText().toString().trim() : "";
            String rawUrl = etUrl.getText() != null ? etUrl.getText().toString().trim() : "";
            String normalized = SubjectHubHelper.normalizeUrl(rawUrl);
            if (normalized == null) {
                Toast.makeText(activity, "Введите корректный адрес ссылки", Toast.LENGTH_SHORT).show();
                return;
            }
            SubjectLinksManager.SubjectLink added = linksManager.addLink(
                    semesterId, profileName, subjectName, title, normalized);
            if (added != null) {
                onAdded.run();
                addDialog.dismiss();
            } else {
                Toast.makeText(activity, "Не удалось сохранить ссылку", Toast.LENGTH_SHORT).show();
            }
        });

        addDialog.show();
        GlassSurfaceHelper.applyGlassDialog(addDialog, root);
        Window w = addDialog.getWindow();
        if (w != null) {
            int width = (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.90f);
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private static void openUrlSafely(@NonNull AppCompatActivity activity, @Nullable String rawUrl) {
        String normalized = SubjectHubHelper.normalizeUrl(rawUrl);
        if (normalized == null) {
            Toast.makeText(activity, "Некорректная ссылка", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(normalized));
            activity.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(activity, "Не найдено приложение для открытия ссылки", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Full-screen photo viewer with pinch-to-zoom, pan, and double-tap zoom.
     */
    public static void showFullScreenPhotoWithZoom(@NonNull AppCompatActivity activity, @Nullable String path) {
        if (path == null || !new File(path).exists() || activity.isFinishing() || activity.isDestroyed()) return;
        Bitmap bmp;
        try {
            bmp = BitmapFactory.decodeFile(path);
        } catch (Throwable t) {
            return;
        }
        if (bmp == null) return;

        Dialog d = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout container = new FrameLayout(activity);
        container.setBackgroundColor(Color.BLACK);

        ZoomablePhotoView photoView = new ZoomablePhotoView(activity, bmp, d::dismiss);
        container.addView(photoView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ImageButton btnClose = new ImageButton(activity);
        btnClose.setImageResource(R.drawable.ic_close);
        btnClose.setColorFilter(Color.WHITE);
        btnClose.setBackground(createPillBackground(activity, 0x88000000, 999f));
        btnClose.setPadding(dpToPx(activity, 8), dpToPx(activity, 8), dpToPx(activity, 8), dpToPx(activity, 8));
        btnClose.setContentDescription("Закрыть");
        btnClose.setOnClickListener(v -> d.dismiss());
        FrameLayout.LayoutParams closeLp = new FrameLayout.LayoutParams(dpToPx(activity, 40), dpToPx(activity, 40));
        closeLp.gravity = Gravity.TOP | Gravity.END;
        closeLp.topMargin = dpToPx(activity, 36);
        closeLp.setMarginEnd(dpToPx(activity, 16));
        container.addView(btnClose, closeLp);

        d.setContentView(container);
        d.show();
    }

    /** Lightweight ImageView supporting pinch zoom, drag pan, double-tap zoom, and single-tap dismiss. */
    private static final class ZoomablePhotoView extends androidx.appcompat.widget.AppCompatImageView {
        private final Matrix imageMatrix = new Matrix();
        private final ScaleGestureDetector scaleDetector;
        private final GestureDetector gestureDetector;
        private final PointF lastTouch = new PointF();
        private float baseScale = 1f;
        private float currentScale = 1f;
        private boolean isDragging = false;
        private boolean initialized = false;

        ZoomablePhotoView(@NonNull AppCompatActivity ctx, @NonNull Bitmap bmp, @NonNull Runnable onSingleTap) {
            super(ctx);
            setScaleType(ScaleType.MATRIX);
            setImageBitmap(bmp);

            scaleDetector = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(@NonNull ScaleGestureDetector detector) {
                    float factor = detector.getScaleFactor();
                    float target = Math.max(1f, Math.min(5f, currentScale * factor));
                    float applied = target / currentScale;
                    currentScale = target;
                    imageMatrix.postScale(applied, applied, detector.getFocusX(), detector.getFocusY());
                    setImageMatrix(imageMatrix);
                    return true;
                }
            });

            gestureDetector = new GestureDetector(ctx, new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
                    if (currentScale <= 1.05f) {
                        onSingleTap.run();
                    }
                    return true;
                }

                @Override
                public boolean onDoubleTap(@NonNull MotionEvent e) {
                    if (currentScale > 1.2f) {
                        fitToView();
                    } else {
                        float applied = 2.5f / currentScale;
                        currentScale = 2.5f;
                        imageMatrix.postScale(applied, applied, e.getX(), e.getY());
                        setImageMatrix(imageMatrix);
                    }
                    return true;
                }
            });
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (!initialized && w > 0 && h > 0) {
                initialized = true;
                fitToView();
            }
        }

        private void fitToView() {
            if (getDrawable() == null || getWidth() == 0 || getHeight() == 0) return;
            float vw = getWidth();
            float vh = getHeight();
            float dw = getDrawable().getIntrinsicWidth();
            float dh = getDrawable().getIntrinsicHeight();
            if (dw <= 0 || dh <= 0) return;
            baseScale = Math.min(vw / dw, vh / dh);
            currentScale = 1f;
            imageMatrix.reset();
            imageMatrix.postScale(baseScale, baseScale);
            imageMatrix.postTranslate((vw - dw * baseScale) * 0.5f, (vh - dh * baseScale) * 0.5f);
            setImageMatrix(imageMatrix);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            scaleDetector.onTouchEvent(event);
            gestureDetector.onTouchEvent(event);

            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastTouch.set(event.getX(), event.getY());
                    isDragging = true;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (isDragging && !scaleDetector.isInProgress() && currentScale > 1.02f) {
                        float dx = event.getX() - lastTouch.x;
                        float dy = event.getY() - lastTouch.y;
                        imageMatrix.postTranslate(dx, dy);
                        setImageMatrix(imageMatrix);
                        lastTouch.set(event.getX(), event.getY());
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    isDragging = false;
                    break;
            }
            return true;
        }
    }

    private static TextView createActionPill(@NonNull AppCompatActivity activity, String label,
                                             @ColorInt int textColor, boolean highlight) {
        TextView btn = new TextView(activity);
        btn.setText(label);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setMinHeight(dpToPx(activity, 40));
        btn.setPadding(dpToPx(activity, 18), dpToPx(activity, 9), dpToPx(activity, 18), dpToPx(activity, 9));
        btn.setClickable(true);
        btn.setFocusable(true);
        GlassSurfaceHelper.applyGlassButton(btn,
                highlight ? GlassSurfaceHelper.ButtonVariant.PRIMARY : GlassSurfaceHelper.ButtonVariant.SECONDARY);
        return btn;
    }

    private static String formatNoteDate(@Nullable String iso) {
        if (iso == null || iso.trim().isEmpty()) return "";
        try {
            return DateUtils.formatDisplayDate(LocalDate.parse(iso.trim()));
        } catch (Exception e) {
            return iso;
        }
    }

    @ColorInt
    private static int resolveHealthColor(@NonNull AppCompatActivity activity, AttendanceManager.BudgetHealth health) {
        if (health == AttendanceManager.BudgetHealth.EXCEEDED) {
            return ContextCompat.getColor(activity, R.color.glass_danger);
        }
        if (health == AttendanceManager.BudgetHealth.WARNING) {
            return ContextCompat.getColor(activity, R.color.glass_warning);
        }
        return ContextCompat.getColor(activity, R.color.glass_success);
    }

    @ColorInt
    private static int resolveTypeColor(@NonNull String typeLabel, boolean dark) {
        if (SubjectHubHelper.TYPE_LECTURE.equals(typeLabel)) return dark ? 0xFF6C8CFF : 0xFF4361EE;
        if (SubjectHubHelper.TYPE_PRACTICE.equals(typeLabel)) return dark ? 0xFF34D399 : 0xFF059669;
        if (SubjectHubHelper.TYPE_LAB.equals(typeLabel)) return dark ? 0xFFFBBF24 : 0xFFD97706;
        if (SubjectHubHelper.TYPE_EXAM.equals(typeLabel)) return dark ? 0xFFF87171 : 0xFFDC2626;
        return dark ? 0xFF94A3B8 : 0xFF64748B;
    }

    private static GradientDrawable createPillBackground(@NonNull AppCompatActivity activity,
                                                         @ColorInt int fillColor,
                                                         float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fillColor);
        gd.setCornerRadius(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, radiusDp, activity.getResources().getDisplayMetrics()));
        return gd;
    }

    @ColorInt
    private static int withAlpha(@ColorInt int color, int alpha) {
        return ColorUtils.setAlphaComponent(color, Math.max(0, Math.min(255, alpha)));
    }

    private static boolean isNightMode(@NonNull AppCompatActivity activity) {
        return (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private static int dpToPx(@NonNull AppCompatActivity activity, int dp) {
        return Math.round(dp * activity.getResources().getDisplayMetrics().density);
    }
}
