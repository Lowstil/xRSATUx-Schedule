package com.university.schedule.ui.dialog;

import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageButton;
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
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.university.schedule.R;
import com.university.schedule.data.ScheduleRepository;
import com.university.schedule.model.ExamItem;
import com.university.schedule.model.GroupOrTeacher;
import com.university.schedule.ui.glass.GlassSurfaceHelper;
import com.university.schedule.util.AppError;
import com.university.schedule.util.DateUtils;
import com.university.schedule.util.RoomFormatter;
import com.university.schedule.util.ThemeManager;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Liquid Glass диалог расписания экзаменационной сессии (РГАТУ).
 */
public final class SessionScheduleDialog {

    private static final String[] MONTHS_SHORT_RU = {
            "", "янв", "фев", "мар", "апр", "май", "июн",
            "июл", "авг", "сен", "окт", "ноя", "дек"
    };

    private static final String[] DOW_SHORT_RU = {
            "", "ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС"
    };

    private static final DateTimeFormatter UPDATED_FMT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    private SessionScheduleDialog() {
    }

    public static void show(@NonNull AppCompatActivity activity) {
        show(activity, null);
    }

    public static void show(@NonNull AppCompatActivity activity, @Nullable Runnable onDataRefreshed) {
        if (activity.isFinishing() || activity.isDestroyed()) return;

        ScheduleRepository repo = ScheduleRepository.getInstance(activity);
        String selType = repo.getSelectionType();
        String selName = repo.getSelectionName();
        boolean isGroup = GroupOrTeacher.TYPE_GROUP.equals(selType);

        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_session_schedule, null);
        View rootCard = view.findViewById(R.id.cardSessionRoot);
        View summaryCard = view.findViewById(R.id.cardSessionSummary);
        TextView tvSubtitle = view.findViewById(R.id.tvSessionSubtitle);
        TextView tvCountdown = view.findViewById(R.id.tvSessionCountdown);
        TextView tvCountBadge = view.findViewById(R.id.tvSessionCountBadge);
        ImageButton btnClose = view.findViewById(R.id.btnCloseSession);
        MaterialButtonToggleGroup toggleFilter = view.findViewById(R.id.toggleSessionFilter);
        RecyclerView rvExams = view.findViewById(R.id.rvSessionExams);
        LinearLayout layoutEmpty = view.findViewById(R.id.layoutSessionEmpty);
        TextView tvEmptyTitle = view.findViewById(R.id.tvSessionEmptyTitle);
        TextView tvEmptyHint = view.findViewById(R.id.tvSessionEmptyHint);
        ProgressBar pbRefresh = view.findViewById(R.id.pbSessionRefresh);
        MaterialButton btnRefresh = view.findViewById(R.id.btnSessionRefresh);

        GlassSurfaceHelper.applyGlassCard(summaryCard, 16f, true);
        GlassSurfaceHelper.applyGlassButton(btnClose, GlassSurfaceHelper.ButtonVariant.ICON);
        GlassSurfaceHelper.applyGlassButton(btnRefresh, GlassSurfaceHelper.ButtonVariant.PRIMARY);
        GlassSurfaceHelper.applyGlassToggleGroup(toggleFilter);

        rvExams.setLayoutManager(new LinearLayoutManager(activity));
        ExamAdapter adapter = new ExamAdapter(activity, isGroup);
        rvExams.setAdapter(adapter);

        ExecutorService ex = Executors.newSingleThreadExecutor();
        List<ExamItem> allExams = new ArrayList<>();
        final boolean[] showUpcomingOnly = new boolean[]{true};

        Runnable updateSubtitle = () -> {
            String target = (selName != null && !selName.trim().isEmpty()) ? selName.trim() : "Не выбрано";
            String prefix = isGroup ? "Группа " : "";
            LocalDateTime updated = DateUtils.parseIsoDateTime(repo.getExamsLastUpdated());
            if (updated != null) {
                tvSubtitle.setText(prefix + target + " · обновлено " + updated.format(UPDATED_FMT));
            } else {
                tvSubtitle.setText(prefix + target + " · ещё не обновлялось");
            }
        };

        Runnable render = () -> {
            LocalDate today = DateUtils.todayMoscow();
            List<ExamItem> upcoming = new ArrayList<>();
            ExamItem nearest = null;
            long nearestDays = Long.MAX_VALUE;

            for (ExamItem item : allExams) {
                LocalDate d = DateUtils.parseIsoDate(item.getDate());
                if (d == null) {
                    upcoming.add(item);
                    continue;
                }
                long diff = ChronoUnit.DAYS.between(today, d);
                if (diff >= 0) {
                    upcoming.add(item);
                    if (diff < nearestDays) {
                        nearestDays = diff;
                        nearest = item;
                    }
                }
            }

            if (allExams.isEmpty()) {
                tvCountdown.setText("Экзамены пока не найдены");
                tvCountBadge.setVisibility(View.GONE);
            } else {
                if (nearest != null) {
                    if (nearestDays == 0) {
                        tvCountdown.setText("Ближайший экзамен: сегодня!");
                    } else if (nearestDays == 1) {
                        tvCountdown.setText("Ближайший экзамен: завтра");
                    } else {
                        tvCountdown.setText("Ближайший экзамен: через " + nearestDays + " дн.");
                    }
                } else {
                    tvCountdown.setText("Все экзамены сессии уже прошли");
                }
                tvCountBadge.setText(upcoming.size() + " / " + allExams.size());
                tvCountBadge.setBackground(createPillBackground(
                        activity, ContextCompat.getColor(activity, R.color.glass_capsule), 999f));
                tvCountBadge.setVisibility(View.VISIBLE);
            }

            List<ExamItem> display = showUpcomingOnly[0] ? upcoming : allExams;
            if (display.isEmpty()) {
                rvExams.setVisibility(View.GONE);
                layoutEmpty.setVisibility(View.VISIBLE);
                if (!allExams.isEmpty() && showUpcomingOnly[0]) {
                    tvEmptyTitle.setText("Предстоящих экзаменов нет");
                    tvEmptyHint.setText("Переключите фильтр на «Все», чтобы посмотреть прошедшие экзамены (" + allExams.size() + ")");
                } else {
                    tvEmptyTitle.setText("Расписание сессии не найдено для выбранной группы/преподавателя или ещё не опубликовано");
                    tvEmptyHint.setText("Нажмите «Обновить с сайта», чтобы загрузить актуальные файлы сессии с rsatu.ru");
                }
            } else {
                rvExams.setVisibility(View.VISIBLE);
                layoutEmpty.setVisibility(View.GONE);
                adapter.setData(display, today);
            }
        };

        Runnable loadFromDb = () -> ex.execute(() -> {
            List<ExamItem> loaded;
            if (selName == null || selName.trim().isEmpty()) {
                loaded = new ArrayList<>();
            } else {
                loaded = isGroup ? repo.getExamsForGroup(selName) : repo.getExamsForTeacher(selName);
            }
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                allExams.clear();
                if (loaded != null) {
                    allExams.addAll(loaded);
                }
                updateSubtitle.run();
                render.run();
            });
        });

        toggleFilter.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            group.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            showUpcomingOnly[0] = (checkedId == R.id.btnFilterUpcoming);
            render.run();
        });

        btnRefresh.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            btnRefresh.setEnabled(false);
            btnRefresh.setText("Обновление...");
            pbRefresh.setVisibility(View.VISIBLE);
            ex.execute(() -> repo.loadScheduleFromNetwork(new ScheduleRepository.LoadCallback() {
                @Override
                public void onSuccess() {
                    activity.runOnUiThread(() -> {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        btnRefresh.setEnabled(true);
                        btnRefresh.setText("Обновить с сайта");
                        pbRefresh.setVisibility(View.GONE);
                        loadFromDb.run();
                        if (onDataRefreshed != null) {
                            onDataRefreshed.run();
                        }
                        Toast.makeText(activity, "Расписание и сессия обновлены", Toast.LENGTH_SHORT).show();
                    });
                }

                @Override
                public void onError(AppError error) {
                    activity.runOnUiThread(() -> {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        btnRefresh.setEnabled(true);
                        btnRefresh.setText("Обновить с сайта");
                        pbRefresh.setVisibility(View.GONE);
                        Toast.makeText(activity, error != null ? error.userMessage : "Ошибка обновления", Toast.LENGTH_LONG).show();
                    });
                }

                @Override
                public void onProgress(String message) {
                    activity.runOnUiThread(() -> {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        if (message != null && !message.isEmpty()) {
                            tvEmptyHint.setText(message);
                        }
                    });
                }
            }));
        });

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setView(view)
                .create();

        btnClose.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> ex.shutdown());

        updateSubtitle.run();
        loadFromDb.run();

        dialog.show();
        GlassSurfaceHelper.applyGlassDialog(dialog, rootCard);

        Window window = dialog.getWindow();
        if (window != null) {
            int maxWidth = (int) TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP, 480f, activity.getResources().getDisplayMetrics());
            int width = Math.min((int) (activity.getResources().getDisplayMetrics().widthPixels * 0.94f), maxWidth);
            int height = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.85f);
            window.setLayout(width, height);
        }
    }

    /**
     * Форматирует компактную подпись ближайшего экзамена для чипа на главном экране.
     * Возвращает {@code null}, если предстоящих экзаменов нет.
     */
    @Nullable
    public static String formatUpcomingPillText(@Nullable List<ExamItem> exams, @NonNull LocalDate today) {
        if (exams == null || exams.isEmpty()) return null;
        long nearestDays = Long.MAX_VALUE;
        for (ExamItem item : exams) {
            LocalDate d = DateUtils.parseIsoDate(item.getDate());
            if (d == null) continue;
            long diff = ChronoUnit.DAYS.between(today, d);
            if (diff >= 0 && diff < nearestDays) {
                nearestDays = diff;
            }
        }
        if (nearestDays == Long.MAX_VALUE) return null;
        if (nearestDays == 0) return "🎓 Сессия · сегодня";
        if (nearestDays == 1) return "🎓 Сессия · завтра";
        return "🎓 Сессия · через " + nearestDays + " дн.";
    }

    /**
     * Подсчитывает количество предстоящих (включая сегодня) экзаменов.
     */
    public static int countUpcomingExams(@Nullable List<ExamItem> exams, @NonNull LocalDate today) {
        if (exams == null || exams.isEmpty()) return 0;
        int count = 0;
        for (ExamItem item : exams) {
            LocalDate d = DateUtils.parseIsoDate(item.getDate());
            if (d == null || !d.isBefore(today)) {
                count++;
            }
        }
        return count;
    }

    private static String formatDateHeader(@Nullable LocalDate date, @Nullable String fallbackIso) {
        if (date == null) return fallbackIso != null ? fallbackIso : "—";
        int month = date.getMonthValue();
        int dow = date.getDayOfWeek().getValue();
        String monthStr = (month >= 1 && month < MONTHS_SHORT_RU.length) ? MONTHS_SHORT_RU[month] : "";
        String dowStr = (dow >= 1 && dow < DOW_SHORT_RU.length) ? DOW_SHORT_RU[dow] : "";
        return date.getDayOfMonth() + " " + monthStr + " · " + dowStr;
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

    private static final class ExamAdapter extends RecyclerView.Adapter<ExamAdapter.ViewHolder> {

        private final AppCompatActivity activity;
        private final boolean isGroupMode;
        private final List<ExamItem> items = new ArrayList<>();
        private LocalDate today = DateUtils.todayMoscow();

        ExamAdapter(@NonNull AppCompatActivity activity, boolean isGroupMode) {
            this.activity = activity;
            this.isGroupMode = isGroupMode;
        }

        void setData(@NonNull List<ExamItem> newItems, @NonNull LocalDate today) {
            this.items.clear();
            this.items.addAll(newItems);
            this.today = today;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(activity).inflate(R.layout.item_exam, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            ExamItem exam = items.get(position);
            LocalDate date = DateUtils.parseIsoDate(exam.getDate());
            long diff = date != null ? ChronoUnit.DAYS.between(today, date) : 0L;
            boolean isPast = date != null && diff < 0;
            boolean isImminent = date != null && (diff == 0 || diff == 1);

            GlassSurfaceHelper.applyGlassCard(holder.cardRoot, 18f, isImminent);
            holder.cardRoot.setAlpha(isPast ? 0.65f : 1f);

            holder.tvDateHeader.setText(formatDateHeader(date, exam.getDate()));
            bindStatusPill(holder.tvStatusPill, date, diff);
            bindTypePill(holder.tvTypePill, exam.getExamType());

            String subject = exam.getSubjectName() != null && !exam.getSubjectName().trim().isEmpty()
                    ? exam.getSubjectName().trim()
                    : "Экзамен";
            holder.tvSubject.setText(subject);

            int accent = ThemeManager.resolveAccentColor(activity);
            holder.tvTime.setTextColor(accent);
            String timeRange = exam.getTimeRange();
            String slotLabel = exam.getSlotLabel();
            if (timeRange != null && !timeRange.isEmpty() && slotLabel != null && !slotLabel.isEmpty()) {
                holder.tvTime.setText(timeRange + " · " + slotLabel);
            } else if (timeRange != null && !timeRange.isEmpty()) {
                holder.tvTime.setText(timeRange);
            } else {
                holder.tvTime.setText(slotLabel != null ? slotLabel : "");
            }

            String personText = isGroupMode ? exam.getTeacherName() : exam.getGroupName();
            if (personText != null && !personText.trim().isEmpty()) {
                holder.tvPerson.setText(personText.trim());
                holder.tvPerson.setVisibility(View.VISIBLE);
            } else {
                holder.tvPerson.setText("");
                holder.tvPerson.setVisibility(View.INVISIBLE);
            }

            String room = exam.getRoom() != null ? exam.getRoom().trim() : "";
            if (!room.isEmpty()) {
                holder.tvRoomChip.setVisibility(View.VISIBLE);
                holder.tvRoomChip.setText(room);
                boolean isNight = (activity.getResources().getConfiguration().uiMode
                        & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
                RoomFormatter.RoomInfo roomInfo = RoomFormatter.parse(room, isNight);
                int roomAccent = roomInfo != null
                        ? roomInfo.color
                        : ContextCompat.getColor(activity, R.color.glass_accent);
                int bgAlpha = isNight ? 52 : 28;
                GradientDrawable roomBg = createPillBackground(
                        activity, ColorUtils.setAlphaComponent(roomAccent, bgAlpha), 999f);
                roomBg.setStroke(
                        Math.max(1, Math.round(activity.getResources().getDisplayMetrics().density)),
                        ColorUtils.setAlphaComponent(roomAccent, isNight ? 130 : 90));
                holder.tvRoomChip.setBackground(roomBg);
                holder.tvRoomChip.setTextColor(roomAccent);
                holder.tvRoomChip.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    BuildingInfoDialog.show(activity, room);
                });
            } else {
                holder.tvRoomChip.setVisibility(View.GONE);
                holder.tvRoomChip.setOnClickListener(null);
            }
        }

        private void bindStatusPill(@NonNull TextView tv, @Nullable LocalDate date, long diff) {
            if (date == null) {
                tv.setVisibility(View.GONE);
                return;
            }
            tv.setVisibility(View.VISIBLE);
            int bgColor;
            int textColor;
            String label;
            if (diff < 0) {
                label = "Прошёл";
                bgColor = ContextCompat.getColor(activity, R.color.badge_skipped_bg);
                textColor = ContextCompat.getColor(activity, R.color.badge_skipped_text);
            } else if (diff == 0) {
                label = "Сегодня";
                bgColor = ContextCompat.getColor(activity, R.color.badge_today_bg);
                textColor = ContextCompat.getColor(activity, R.color.badge_today_text);
            } else if (diff == 1) {
                label = "Завтра";
                bgColor = ContextCompat.getColor(activity, R.color.badge_tomorrow_bg);
                textColor = ContextCompat.getColor(activity, R.color.badge_tomorrow_text);
            } else {
                label = "Через " + diff + " дн.";
                bgColor = ContextCompat.getColor(activity, R.color.badge_future_bg);
                textColor = ContextCompat.getColor(activity, R.color.badge_future_text);
            }
            tv.setText(label);
            tv.setTextColor(textColor);
            tv.setBackground(createPillBackground(activity, bgColor, 999f));
        }

        private void bindTypePill(@NonNull TextView tv, @Nullable String examType) {
            if (examType == null || examType.trim().isEmpty()) {
                tv.setVisibility(View.GONE);
                return;
            }
            tv.setVisibility(View.VISIBLE);
            String type = examType.trim();
            int colorRes;
            if (ExamItem.TYPE_EXAM.equalsIgnoreCase(type)) {
                colorRes = R.color.badge_exam;
            } else if (ExamItem.TYPE_CREDIT.equalsIgnoreCase(type) || "Зачёт".equalsIgnoreCase(type)) {
                colorRes = R.color.badge_practice;
            } else if (ExamItem.TYPE_DEFENSE.equalsIgnoreCase(type)) {
                colorRes = R.color.badge_lab;
            } else if (ExamItem.TYPE_CONSULTATION.equalsIgnoreCase(type)) {
                colorRes = R.color.badge_lecture;
            } else {
                colorRes = R.color.badge_default;
            }
            int baseColor = ContextCompat.getColor(activity, colorRes);
            boolean night = ThemeManager.isNightMode(activity);
            int bgColor = ColorUtils.setAlphaComponent(baseColor, night ? 56 : 28);
            tv.setText(type);
            tv.setTextColor(baseColor);
            tv.setBackground(createPillBackground(activity, bgColor, 999f));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static final class ViewHolder extends RecyclerView.ViewHolder {
            final View cardRoot;
            final TextView tvDateHeader;
            final TextView tvStatusPill;
            final TextView tvTypePill;
            final TextView tvSubject;
            final TextView tvTime;
            final TextView tvPerson;
            final TextView tvRoomChip;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                cardRoot = itemView.findViewById(R.id.cardExamRoot);
                tvDateHeader = itemView.findViewById(R.id.tvExamDateHeader);
                tvStatusPill = itemView.findViewById(R.id.tvExamStatusPill);
                tvTypePill = itemView.findViewById(R.id.tvExamTypePill);
                tvSubject = itemView.findViewById(R.id.tvExamSubject);
                tvTime = itemView.findViewById(R.id.tvExamTime);
                tvPerson = itemView.findViewById(R.id.tvExamPerson);
                tvRoomChip = itemView.findViewById(R.id.tvExamRoomChip);
            }
        }
    }
}
