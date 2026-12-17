package com.university.schedule.ui.activity;

import android.Manifest;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.android.material.textfield.TextInputEditText;
import com.university.schedule.BuildConfig;
import com.university.schedule.R;
import com.university.schedule.data.ScheduleRepository;
import com.university.schedule.logic.SemesterManager;
import com.university.schedule.logic.WeekCalculator;
import com.university.schedule.notification.AutoSyncScheduler;
import com.university.schedule.notification.LiveLessonService;
import com.university.schedule.notification.ReminderScheduler;
import com.university.schedule.ui.dialog.BellScheduleDialog;
import com.university.schedule.ui.dialog.RoomTeacherFinderDialog;
import com.university.schedule.ui.dialog.ScheduleDiffDialog;
import com.university.schedule.ui.dialog.SessionScheduleDialog;
import com.university.schedule.ui.dialog.UpdateAvailableDialog;
import com.university.schedule.ui.glass.AmbientBackdropView;
import com.university.schedule.ui.glass.GlassPreset;
import com.university.schedule.ui.glass.GlassSurfaceHelper;
import com.university.schedule.util.AppError;
import com.university.schedule.util.AppUpdateManager;
import com.university.schedule.util.BackupManager;
import com.university.schedule.util.DateUtils;
import com.university.schedule.util.EdgeToEdgeCompat;
import com.university.schedule.util.ExcludedSubjectsManager;
import com.university.schedule.util.PrefsManager;
import com.university.schedule.util.ScheduleExporter;
import com.university.schedule.util.ThemeManager;
import com.university.schedule.widget.WidgetUpdateHelper;

import java.io.InputStream;
import java.io.OutputStream;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SettingsActivity extends AppCompatActivity {
    private static final int RC_NOTIFICATION_PERMISSION = 3001;

    private ScheduleRepository repo;
    private PrefsManager prefs;
    private ExcludedSubjectsManager excludedManager;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();
    private TextView tvSel, tvSelectedSemester, tvSem, tvUpd, tvTransfersUpd, tvExamsUpd;
    private TextView tvAboutVersion, tvAboutLastUpdated;
    private MaterialButton btnRefresh;
    private MaterialButton btnExportBackup, btnImportBackup;
    private ActivityResultLauncher<String> exportBackupLauncher;
    private ActivityResultLauncher<String[]> importBackupLauncher;
    private MaterialButtonToggleGroup toggleTheme;
    private SwitchMaterial switchLessonReminder, switchMorningDigest, switchLiveLessonNotif,
            switchAutoSync, switchReducedTransparency, switchDynamicColor;
    private LinearLayout llGlassPresets;
    private TextView tvDynamicColorDesc;
    private MaterialButtonToggleGroup toggleReminderMinutes;
    private View cardExcludedSubjects;
    private AmbientBackdropView ambientBackdrop;
    private TextView tvExcludedSubjectsSummary;
    private MaterialButton btnSelectExcludedSubjects;
    private boolean suppressThemeCallback;
    private boolean suppressReminderCallback;
    private boolean suppressGlassCallback;
    private final List<Dialog> activeDialogs = new ArrayList<>();

    @Override
    protected void onCreate(Bundle s) {
        ThemeManager.applyDynamicColorsIfEnabled(this);
        super.onCreate(s);
        EdgeToEdgeCompat.enableEdgeToEdge(this);
        setContentView(R.layout.activity_settings);
        EdgeToEdgeCompat.applySystemBarInsets(findViewById(R.id.settingsContentContainer), true, false);
        EdgeToEdgeCompat.applySystemBarInsets(findViewById(R.id.settingsScrollView), false, true);
        repo = ScheduleRepository.getInstance(this);
        prefs = new PrefsManager(this);
        excludedManager = new ExcludedSubjectsManager(this);

        ambientBackdrop = findViewById(R.id.ambientBackdrop);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(R.string.action_settings);
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        tvSel = findViewById(R.id.tvCurrentSelection);
        tvSelectedSemester = findViewById(R.id.tvSelectedSemester);
        tvSem = findViewById(R.id.tvSemesterInfo);
        tvUpd = findViewById(R.id.tvLastUpdated);
        tvTransfersUpd = findViewById(R.id.tvTransfersLastUpdated);
        tvExamsUpd = findViewById(R.id.tvExamsLastUpdated);
        btnRefresh = findViewById(R.id.btnRefreshSchedule);
        toggleTheme = findViewById(R.id.toggleTheme);

        switchLiveLessonNotif = findViewById(R.id.switchLiveLessonNotif);
        switchLessonReminder = findViewById(R.id.switchLessonReminder);
        toggleReminderMinutes = findViewById(R.id.toggleReminderMinutes);
        switchMorningDigest = findViewById(R.id.switchMorningDigest);
        switchAutoSync = findViewById(R.id.switchAutoSync);
        switchReducedTransparency = findViewById(R.id.switchReducedTransparency);
        switchDynamicColor = findViewById(R.id.switchDynamicColor);
        tvDynamicColorDesc = findViewById(R.id.tvDynamicColorDesc);
        llGlassPresets = findViewById(R.id.llGlassPresets);

        cardExcludedSubjects = findViewById(R.id.cardExcludedSubjects);
        tvExcludedSubjectsSummary = findViewById(R.id.tvExcludedSubjectsSummary);
        btnSelectExcludedSubjects = findViewById(R.id.btnSelectExcludedSubjects);

        tvAboutVersion = findViewById(R.id.tvAboutVersion);
        tvAboutLastUpdated = findViewById(R.id.tvAboutLastUpdated);
        if (tvAboutVersion != null) {
            tvAboutVersion.setText("Версия: v" + BuildConfig.VERSION_NAME);
        }
        MaterialButton btnCheckUpdates = findViewById(R.id.btnCheckUpdates);
        if (btnCheckUpdates != null) {
            btnCheckUpdates.setOnClickListener(v -> checkUpdatesManually(btnCheckUpdates));
        }
        View btnAboutReleases = findViewById(R.id.btnAboutReleases);
        if (btnAboutReleases != null) {
            btnAboutReleases.setOnClickListener(v -> {
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://github.com/Lowstil/xRSATUx-Schedule/releases"));
                    startActivity(intent);
                } catch (Exception e) {
                    Toast.makeText(this, "Не удалось открыть браузер", Toast.LENGTH_SHORT).show();
                }
            });
        }
        View btnReplayOnboarding = findViewById(R.id.btnReplayOnboarding);
        if (btnReplayOnboarding != null) {
            btnReplayOnboarding.setOnClickListener(v -> {
                Intent intent = new Intent(this, OnboardingActivity.class);
                intent.putExtra(OnboardingActivity.EXTRA_REPLAY, true);
                startActivity(intent);
            });
        }

        findViewById(R.id.btnChangeSelection).setOnClickListener(v -> {
            Intent i = new Intent(this, SelectionActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
            finish();
        });

        findViewById(R.id.btnRoomTeacherFinder).setOnClickListener(v -> RoomTeacherFinderDialog.show(this));
        findViewById(R.id.btnBellSchedule).setOnClickListener(v -> BellScheduleDialog.show(this));
        findViewById(R.id.btnSessionSchedule).setOnClickListener(v -> SessionScheduleDialog.show(this, this::updateInfo));
        findViewById(R.id.btnShowDiff).setOnClickListener(v -> ScheduleDiffDialog.show(this));
        findViewById(R.id.btnShareSchedule).setOnClickListener(v -> ScheduleExporter.showExportDialog(this));
        findViewById(R.id.btnChangeSemester).setOnClickListener(v -> pickDate());
        btnRefresh.setOnClickListener(v -> doRefresh());

        findViewById(R.id.btnClearData).setOnClickListener(v -> showClearDataDialog());

        btnExportBackup = findViewById(R.id.btnExportBackup);
        btnImportBackup = findViewById(R.id.btnImportBackup);
        setupBackupLaunchers();
        if (btnExportBackup != null) {
            btnExportBackup.setOnClickListener(v -> {
                try {
                    exportBackupLauncher.launch(BackupManager.suggestedBackupFileName());
                } catch (Exception e) {
                    Toast.makeText(this, "Не удалось открыть выбор файла", Toast.LENGTH_SHORT).show();
                }
            });
        }
        if (btnImportBackup != null) {
            btnImportBackup.setOnClickListener(v -> showImportBackupConfirmDialog());
        }

        setupThemeToggle();
        setupGlassSettings();
        setupNotificationSettings();
        setupExcludedSubjects();
        applyGlassCards();
        updateInfo();
    }

    private void applyGlassCards() {
        int[] cardIds = {
                R.id.cardSelection,
                R.id.cardTools,
                R.id.cardShare,
                R.id.cardExcludedSubjects,
                R.id.cardNotifications,
                R.id.cardSemester,
                R.id.cardAppearance,
                R.id.cardBackup,
                R.id.cardData,
                R.id.cardAboutApp
        };
        for (int id : cardIds) {
            View card = findViewById(id);
            if (card != null) {
                GlassSurfaceHelper.applyGlassCard(card, 22f, false);
            }
        }
    }

    private void setupGlassSettings() {
        suppressGlassCallback = true;
        switchReducedTransparency.setChecked(prefs.isReducedTransparency());
        if (switchDynamicColor != null) {
            boolean supported = ThemeManager.isDynamicColorSupported();
            switchDynamicColor.setEnabled(supported);
            switchDynamicColor.setAlpha(supported ? 1f : 0.55f);
            switchDynamicColor.setChecked(supported && prefs.isDynamicColorEnabled());
            if (tvDynamicColorDesc != null) {
                tvDynamicColorDesc.setText(supported
                        ? R.string.settings_dynamic_color_desc
                        : R.string.settings_dynamic_color_unavailable);
            }
        }
        suppressGlassCallback = false;

        renderGlassPresetChips();
        applyAccentToSettings();

        switchReducedTransparency.setOnCheckedChangeListener((btn, isChecked) -> {
            if (suppressGlassCallback) return;
            prefs.setReducedTransparency(isChecked);
            refreshAppearanceLive();
        });

        if (switchDynamicColor != null) {
            switchDynamicColor.setOnCheckedChangeListener((btn, isChecked) -> {
                if (suppressGlassCallback) return;
                if (!ThemeManager.isDynamicColorSupported()) {
                    return;
                }
                prefs.setDynamicColorEnabled(isChecked);
                refreshAppearanceLive();
            });
        }
    }

    private void refreshAppearanceLive() {
        if (ambientBackdrop != null) {
            ambientBackdrop.reloadPreferences();
        }
        applyGlassCards();
        renderGlassPresetChips();
        applyAccentToSettings();
    }

    private void applyAccentToSettings() {
        int accent = ThemeManager.resolveAccentColor(this);
        if (tvSelectedSemester != null) {
            tvSelectedSemester.setTextColor(accent);
        }
        applyGlassButtons();
    }

    private void applyGlassButtons() {
        GlassSurfaceHelper.applyGlassButton(btnRefresh, GlassSurfaceHelper.ButtonVariant.PRIMARY);
        GlassSurfaceHelper.applyGlassButton(findViewById(R.id.btnCheckUpdates), GlassSurfaceHelper.ButtonVariant.PRIMARY);
        GlassSurfaceHelper.applyGlassButton(findViewById(R.id.btnClearData), GlassSurfaceHelper.ButtonVariant.DANGER);

        int[] secondaryIds = {
                R.id.btnChangeSelection,
                R.id.btnRoomTeacherFinder,
                R.id.btnBellSchedule,
                R.id.btnSessionSchedule,
                R.id.btnShowDiff,
                R.id.btnShareSchedule,
                R.id.btnSelectExcludedSubjects,
                R.id.btnChangeSemester,
                R.id.btnExportBackup,
                R.id.btnImportBackup,
                R.id.btnAboutReleases,
                R.id.btnReplayOnboarding
        };
        for (int id : secondaryIds) {
            GlassSurfaceHelper.applyGlassButton(findViewById(id), GlassSurfaceHelper.ButtonVariant.SECONDARY);
        }

        GlassSurfaceHelper.applyGlassToggleGroup(toggleTheme);
        GlassSurfaceHelper.applyGlassToggleGroup(toggleReminderMinutes);
    }

    private void renderGlassPresetChips() {
        if (llGlassPresets == null) return;
        llGlassPresets.removeAllViews();

        GlassPreset activePreset = ThemeManager.getSavedPreset(this);
        boolean dynamicActive = ThemeManager.isDynamicColorActive(this);
        boolean dark = ThemeManager.isNightMode(this);
        int textPrimary = ContextCompat.getColor(this, R.color.glass_text_primary);
        int textSecondary = ContextCompat.getColor(this, R.color.glass_text_secondary);
        float density = getResources().getDisplayMetrics().density;

        GlassPreset[] presets = GlassPreset.values();
        for (int i = 0; i < presets.length; i++) {
            final GlassPreset preset = presets[i];
            boolean isSelected = !dynamicActive && preset == activePreset;

            LinearLayout chip = new LinearLayout(this);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setPadding(
                    Math.round(11f * density),
                    Math.round(8f * density),
                    Math.round(13f * density),
                    Math.round(8f * density)
            );

            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            if (i < presets.length - 1) {
                chipLp.setMarginEnd(Math.round(8f * density));
            }
            chip.setLayoutParams(chipLp);

            GlassSurfaceHelper.applyGlassCard(chip, 999f, isSelected);
            chip.setAlpha(dynamicActive ? 0.65f : 1f);

            // Circular gradient color preview swatch
            View swatch = new View(this);
            GradientDrawable swatchBg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{preset.swatchStart, preset.swatchEnd}
            );
            swatchBg.setShape(GradientDrawable.OVAL);
            swatchBg.setStroke(
                    Math.max(1, Math.round(1.25f * density)),
                    dark ? 0x66FFFFFF : 0x400F172A
            );
            swatch.setBackground(swatchBg);
            int swatchSize = Math.round(16f * density);
            LinearLayout.LayoutParams swatchLp = new LinearLayout.LayoutParams(swatchSize, swatchSize);
            swatchLp.setMarginEnd(Math.round(7f * density));
            chip.addView(swatch, swatchLp);

            TextView label = new TextView(this);
            label.setText(preset.displayName);
            label.setTextSize(12.5f);
            label.setTypeface(label.getTypeface(), android.graphics.Typeface.BOLD);
            label.setTextColor(isSelected ? preset.getPalette(dark).accentColor : (dynamicActive ? textSecondary : textPrimary));
            chip.addView(label);

            chip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (ThemeManager.isDynamicColorActive(this)) {
                    prefs.setDynamicColorEnabled(false);
                    if (switchDynamicColor != null) {
                        suppressGlassCallback = true;
                        switchDynamicColor.setChecked(false);
                        suppressGlassCallback = false;
                    }
                }
                ThemeManager.setPreset(this, preset);
                refreshAppearanceLive();
            });

            llGlassPresets.addView(chip);
        }
    }

    private void setupNotificationSettings() {
        suppressReminderCallback = true;
        switchLiveLessonNotif.setChecked(prefs.isLiveLessonNotificationEnabled());
        switchLessonReminder.setChecked(prefs.isRemindersEnabled());
        int mins = prefs.getReminderMinutesBefore();
        if (mins == 10) toggleReminderMinutes.check(R.id.btnReminder10);
        else if (mins == 30) toggleReminderMinutes.check(R.id.btnReminder30);
        else toggleReminderMinutes.check(R.id.btnReminder15);

        switchMorningDigest.setChecked(prefs.isMorningDigestEnabled());
        if (switchAutoSync != null) {
            switchAutoSync.setChecked(prefs.isAutoSyncEnabled());
        }
        suppressReminderCallback = false;

        switchLiveLessonNotif.setOnCheckedChangeListener((btn, isChecked) -> {
            if (suppressReminderCallback) return;
            prefs.setLiveLessonNotificationEnabled(isChecked);
            if (isChecked) checkNotificationPermission();
            LiveLessonService.syncNow(this);
        });

        switchLessonReminder.setOnCheckedChangeListener((btn, isChecked) -> {
            if (suppressReminderCallback) return;
            prefs.setRemindersEnabled(isChecked);
            if (isChecked) checkNotificationPermission();
            ReminderScheduler.scheduleNextReminder(this);
        });

        toggleReminderMinutes.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked || suppressReminderCallback) return;
            int m = 15;
            if (checkedId == R.id.btnReminder10) m = 10;
            else if (checkedId == R.id.btnReminder30) m = 30;
            prefs.setReminderMinutesBefore(m);
            ReminderScheduler.scheduleNextReminder(this);
        });

        switchMorningDigest.setOnCheckedChangeListener((btn, isChecked) -> {
            if (suppressReminderCallback) return;
            prefs.setMorningDigestEnabled(isChecked);
            if (isChecked) checkNotificationPermission();
            ReminderScheduler.scheduleMorningDigest(this);
        });

        if (switchAutoSync != null) {
            switchAutoSync.setOnCheckedChangeListener((btn, isChecked) -> {
                if (suppressReminderCallback) return;
                prefs.setAutoSyncEnabled(isChecked);
                if (isChecked) checkNotificationPermission();
                ex.execute(() -> AutoSyncScheduler.syncScheduleState(this));
            });
        }
    }

    private void checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                        this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        RC_NOTIFICATION_PERMISSION
                );
            }
        }
    }

    private void setupThemeToggle() {
        int saved = ThemeManager.getSavedMode(this);
        int checkedId;
        if (saved == ThemeManager.MODE_LIGHT) checkedId = R.id.btnThemeLight;
        else if (saved == ThemeManager.MODE_DARK) checkedId = R.id.btnThemeDark;
        else checkedId = R.id.btnThemeSystem;

        suppressThemeCallback = true;
        toggleTheme.check(checkedId);
        suppressThemeCallback = false;

        toggleTheme.addOnButtonCheckedListener((group, checkedButtonId, isChecked) -> {
            if (!isChecked || suppressThemeCallback) return;
            int mode;
            if (checkedButtonId == R.id.btnThemeLight) mode = ThemeManager.MODE_LIGHT;
            else if (checkedButtonId == R.id.btnThemeDark) mode = ThemeManager.MODE_DARK;
            else mode = ThemeManager.MODE_SYSTEM;
            ThemeManager.setMode(this, mode);
            refreshAppearanceLive();
        });
    }

    private void updateInfo() {
        String t = repo.getSelectionType();
        String n = repo.getSelectionName();
        tvSel.setText(("group".equals(t) ? "Группа" : "Преподаватель") + ": " + (n != null ? n : "—"));
        String activeSemId = repo.getActiveSemesterId();
        if (activeSemId == null) activeSemId = SemesterManager.SEMESTER_FALL;
        boolean isSpring = SemesterManager.SEMESTER_SPRING.equals(activeSemId);
        if (tvSelectedSemester != null) {
            tvSelectedSemester.setText("Выбранный семестр: " + (isSpring ? "Весна" : "Осень"));
        }
        WeekCalculator semCalc = repo.getWeekCalculator(activeSemId);
        LocalDate semStart = semCalc != null ? semCalc.getMondayOfWeek(1) : null;
        if (semStart == null) {
            semStart = SemesterManager.getDefaultStartForSemester(activeSemId, DateUtils.todayMoscow());
        }
        tvSem.setText(SemesterManager.describeSemester(activeSemId, semStart));
        LocalDateTime ldt = DateUtils.parseIsoDateTime(repo.getLastUpdated());
        tvUpd.setText(ldt != null ? "Расписание обновлено: " + ldt.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")) : "Расписание ещё не обновлялось");
        if (tvAboutLastUpdated != null) {
            tvAboutLastUpdated.setText(ldt != null
                    ? "Последнее обновление расписания: " + ldt.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
                    : "Последнее обновление расписания: «Ещё не обновлялось»");
        }
        LocalDateTime tldt = DateUtils.parseIsoDateTime(repo.getTransfersLastUpdated());
        tvTransfersUpd.setText(tldt != null ? "Переносы обновлены: " + tldt.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")) : "Переносы ещё не загружались");
        if (tvExamsUpd != null) {
            LocalDateTime eldt = DateUtils.parseIsoDateTime(repo.getExamsLastUpdated());
            tvExamsUpd.setText(eldt != null ? "Сессия обновлена: " + eldt.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")) : "Сессия ещё не загружалась");
        }
    }

    private void pickDate() {
        if (isFinishing() || isDestroyed()) return;
        final String activeSemId = repo.getActiveSemesterId() != null
                ? repo.getActiveSemesterId()
                : SemesterManager.SEMESTER_FALL;
        WeekCalculator semCalc = repo.getWeekCalculator(activeSemId);
        LocalDate cur = semCalc != null ? semCalc.getMondayOfWeek(1) : null;
        if (cur == null) {
            cur = SemesterManager.getDefaultStartForSemester(activeSemId, DateUtils.todayMoscow());
        }
        DatePickerDialog dpd = new DatePickerDialog(this, R.style.ThemeOverlay_UniSchedule_DatePicker, (v, y, m, d) -> {
            LocalDate sel = LocalDate.of(y, m + 1, d);
            LocalDate mon = DateUtils.mondayOfWeek(sel);
            if (mon.isAfter(sel)) mon = mon.minusWeeks(1);
            repo.updateSemesterStart(activeSemId, mon);
            updateInfo();
            Toast.makeText(this, "Начало семестра: " + DateUtils.formatDisplayDate(mon), Toast.LENGTH_SHORT).show();
        }, cur.getYear(), cur.getMonthValue() - 1, cur.getDayOfMonth());
        trackDialog(dpd);
        dpd.show();
    }

    private void doRefresh() {
        btnRefresh.setEnabled(false);
        btnRefresh.setText(R.string.settings_refresh);
        ex.execute(() -> repo.loadScheduleFromNetwork(new ScheduleRepository.LoadCallback() {
            @Override
            public void onSuccess() {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    btnRefresh.setEnabled(true);
                    btnRefresh.setText(R.string.settings_refresh);
                    updateInfo();
                    Toast.makeText(SettingsActivity.this, "Расписание обновлено", Toast.LENGTH_SHORT).show();
                    ScheduleDiffDialog.showIfHasChanges(SettingsActivity.this);
                });
            }

            @Override
            public void onError(AppError error) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    btnRefresh.setEnabled(true);
                    btnRefresh.setText(R.string.settings_refresh);
                    Toast.makeText(SettingsActivity.this, error.userMessage, Toast.LENGTH_LONG).show();
                });
            }

            @Override
            public void onProgress(String m) { }
        }));
    }

    private void setupExcludedSubjects() {
        String type = repo.getSelectionType();
        String groupName = repo.getSelectionName();
        boolean isGroup = "group".equals(type);
        if (!isGroup || groupName == null || groupName.isEmpty()) {
            if (cardExcludedSubjects != null) cardExcludedSubjects.setVisibility(android.view.View.GONE);
            return;
        }
        if (cardExcludedSubjects != null) cardExcludedSubjects.setVisibility(android.view.View.VISIBLE);
        updateExcludedSummary(groupName);

        if (btnSelectExcludedSubjects != null) {
            btnSelectExcludedSubjects.setOnClickListener(v -> showExcludedSubjectsDialog(groupName));
        }
    }

    private void updateExcludedSummary(String groupName) {
        if (tvExcludedSubjectsSummary == null) return;
        Set<String> excluded = excludedManager.getExcludedSubjects(groupName);
        if (excluded.isEmpty()) {
            tvExcludedSubjectsSummary.setText("Нет исключённых предметов");
        } else {
            tvExcludedSubjectsSummary.setText("Исключено предметов: " + excluded.size() + "\n(будут вычеркнуты в расписании)");
        }
    }

    private void showClearDataDialog() {
        float density = getResources().getDisplayMetrics().density;
        int pad = Math.round(20f * density);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Очистить данные");
        tvTitle.setTextColor(ContextCompat.getColor(this, R.color.glass_text_primary));
        tvTitle.setTextSize(18f);
        tvTitle.setTypeface(tvTitle.getTypeface(), android.graphics.Typeface.BOLD);
        root.addView(tvTitle);

        TextView tvMessage = new TextView(this);
        tvMessage.setText("Удалить расписание и настройки?");
        tvMessage.setTextColor(ContextCompat.getColor(this, R.color.glass_text_secondary));
        tvMessage.setTextSize(14f);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        msgLp.topMargin = Math.round(8f * density);
        root.addView(tvMessage, msgLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        actionsLp.topMargin = Math.round(18f * density);
        root.addView(actions, actionsLp);

        MaterialButton btnCancel = new MaterialButton(
                this,
                null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle
        );
        btnCancel.setText("Отмена");
        GlassSurfaceHelper.applyGlassButton(btnCancel, GlassSurfaceHelper.ButtonVariant.SECONDARY);
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(0, Math.round(46f * density), 1f);
        cancelLp.setMarginEnd(Math.round(8f * density));
        actions.addView(btnCancel, cancelLp);

        MaterialButton btnDelete = new MaterialButton(this);
        btnDelete.setText("Удалить");
        GlassSurfaceHelper.applyGlassButton(btnDelete, GlassSurfaceHelper.ButtonVariant.DANGER);
        LinearLayout.LayoutParams deleteLp = new LinearLayout.LayoutParams(0, Math.round(46f * density), 1f);
        actions.addView(btnDelete, deleteLp);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setView(root)
                .create();

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnDelete.setOnClickListener(v -> {
            dialog.dismiss();
            ex.execute(() -> {
                repo.clearAllData();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, "Данные очищены", Toast.LENGTH_SHORT).show();
                    Intent i = new Intent(this, SelectionActivity.class);
                    i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(i);
                    finish();
                });
            });
        });

        trackDialog(dialog);
        dialog.show();
        GlassSurfaceHelper.applyGlassDialog(dialog, root);
    }

    private void showExcludedSubjectsDialog(String groupName) {
        ex.execute(() -> {
            List<String> subjects = repo.getDistinctSubjectsForGroup(groupName);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (subjects == null || subjects.isEmpty()) {
                    Toast.makeText(this, "Предметы группы не найдены. Обновите расписание.", Toast.LENGTH_SHORT).show();
                    return;
                }

                View view = LayoutInflater.from(this).inflate(R.layout.dialog_excluded_subjects, null);
                View btnClose = view.findViewById(R.id.btnCloseExcludedDialog);
                TextInputEditText etSearch = view.findViewById(R.id.etSearchExcludedSubjects);
                TextView tvCount = view.findViewById(R.id.tvExcludedDialogCount);
                LinearLayout llList = view.findViewById(R.id.llExcludedSubjectsList);
                TextView tvEmpty = view.findViewById(R.id.tvExcludedEmptySearch);
                MaterialButton btnCancel = view.findViewById(R.id.btnCancelExcludedSubjects);
                MaterialButton btnSave = view.findViewById(R.id.btnSaveExcludedSubjects);
                GlassSurfaceHelper.applyGlassButton(btnClose, GlassSurfaceHelper.ButtonVariant.ICON);
                GlassSurfaceHelper.applyGlassButton(btnCancel, GlassSurfaceHelper.ButtonVariant.SECONDARY);
                GlassSurfaceHelper.applyGlassButton(btnSave, GlassSurfaceHelper.ButtonVariant.PRIMARY);

                Set<String> selectedSet = new HashSet<>(excludedManager.getExcludedSubjects(groupName));
                updateExcludedDialogCount(tvCount, selectedSet.size(), subjects.size());
                renderExcludedSubjectCheckboxes(llList, tvEmpty, tvCount, subjects, selectedSet, "");

                if (etSearch != null) {
                    etSearch.addTextChangedListener(new TextWatcher() {
                        @Override
                        public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

                        @Override
                        public void onTextChanged(CharSequence s, int start, int before, int count) {
                            String query = s != null ? s.toString() : "";
                            renderExcludedSubjectCheckboxes(llList, tvEmpty, tvCount, subjects, selectedSet, query);
                        }

                        @Override
                        public void afterTextChanged(Editable s) { }
                    });
                }

                AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                        .setView(view)
                        .create();

                if (btnClose != null) {
                    btnClose.setOnClickListener(v -> dialog.dismiss());
                }
                if (btnCancel != null) {
                    btnCancel.setOnClickListener(v -> dialog.dismiss());
                }
                if (btnSave != null) {
                    btnSave.setOnClickListener(v -> {
                        excludedManager.setExcludedSubjects(groupName, selectedSet);
                        updateExcludedSummary(groupName);
                        ReminderScheduler.rescheduleAll(this);
                        Toast.makeText(this, "Настройки перезачёта сохранены", Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                    });
                }

                trackDialog(dialog);
                dialog.show();
                GlassSurfaceHelper.applyGlassDialog(dialog, view);

                if (dialog.getWindow() != null) {
                    DisplayMetrics dm = getResources().getDisplayMetrics();
                    int w = (int) (dm.widthPixels * 0.92f);
                    int h = (int) (dm.heightPixels * 0.78f);
                    dialog.getWindow().setLayout(w, h);
                }
            });
        });
    }

    private void renderExcludedSubjectCheckboxes(
            LinearLayout container,
            TextView tvEmpty,
            TextView tvCount,
            List<String> allSubjects,
            Set<String> selectedSet,
            String rawQuery) {
        container.removeAllViews();
        String query = rawQuery != null ? rawQuery.trim().toLowerCase(Locale.ROOT) : "";
        int accent = ContextCompat.getColor(this, R.color.glass_accent);
        int textPrimary = ContextCompat.getColor(this, R.color.glass_text_primary);
        int strokeColor = ContextCompat.getColor(this, R.color.glass_stroke_mid);
        ColorStateList tint = new ColorStateList(
                new int[][]{
                        new int[]{android.R.attr.state_checked},
                        new int[]{}
                },
                new int[]{accent, ContextCompat.getColor(this, R.color.glass_text_secondary)}
        );

        int shown = 0;
        float density = getResources().getDisplayMetrics().density;
        for (String subject : allSubjects) {
            if (!query.isEmpty() && !subject.toLowerCase(Locale.ROOT).contains(query)) {
                continue;
            }
            shown++;
            MaterialCheckBox cb = new MaterialCheckBox(this);
            cb.setText(subject);
            cb.setTextColor(textPrimary);
            cb.setTextSize(14f);
            cb.setButtonTintList(tint);
            cb.setPadding(Math.round(6f * density), Math.round(10f * density),
                    Math.round(6f * density), Math.round(10f * density));
            cb.setChecked(selectedSet.contains(subject));
            cb.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    selectedSet.add(subject);
                } else {
                    selectedSet.remove(subject);
                }
                updateExcludedDialogCount(tvCount, selectedSet.size(), allSubjects.size());
            });
            container.addView(cb, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));

            View divider = new View(this);
            divider.setBackgroundColor(ColorUtils.setAlphaComponent(strokeColor, 64));
            container.addView(divider, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    Math.max(1, Math.round(0.75f * density))
            ));
        }

        if (tvEmpty != null) {
            tvEmpty.setVisibility(shown == 0 ? View.VISIBLE : View.GONE);
        }
    }

    private void updateExcludedDialogCount(TextView tvCount, int selectedCount, int totalCount) {
        if (tvCount == null) return;
        tvCount.setText("Выбрано: " + selectedCount + " из " + totalCount);
    }

    private void checkUpdatesManually(MaterialButton btnCheckUpdates) {
        btnCheckUpdates.setEnabled(false);
        btnCheckUpdates.setText(R.string.update_checking);
        AppUpdateManager.checkForUpdate(this, true, new AppUpdateManager.CheckCallback() {
            @Override
            public void onUpdateAvailable(@androidx.annotation.NonNull AppUpdateManager.ReleaseInfo release) {
                if (isFinishing() || isDestroyed()) return;
                btnCheckUpdates.setEnabled(true);
                btnCheckUpdates.setText(R.string.update_check_button);
                AlertDialog dialog = UpdateAvailableDialog.show(SettingsActivity.this, release);
                trackDialog(dialog);
            }

            @Override
            public void onUpToDate() {
                if (isFinishing() || isDestroyed()) return;
                btnCheckUpdates.setEnabled(true);
                btnCheckUpdates.setText(R.string.update_check_button);
                Toast.makeText(SettingsActivity.this, R.string.update_up_to_date, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(@androidx.annotation.NonNull String message) {
                if (isFinishing() || isDestroyed()) return;
                btnCheckUpdates.setEnabled(true);
                btnCheckUpdates.setText(R.string.update_check_button);
                Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void trackDialog(Dialog dialog) {
        if (dialog == null) return;
        activeDialogs.add(dialog);
        dialog.setOnDismissListener(d -> activeDialogs.remove(dialog));
    }

    private void setupBackupLaunchers() {
        exportBackupLauncher = registerForActivityResult(
                new ActivityResultContracts.CreateDocument("application/zip"),
                uri -> {
                    if (uri == null) return;
                    runBackupExport(uri);
                }
        );
        importBackupLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(),
                uri -> {
                    if (uri == null) return;
                    runBackupImport(uri);
                }
        );
    }

    private void setBackupButtonsBusy(boolean busy, boolean isExport) {
        if (btnExportBackup != null) {
            btnExportBackup.setEnabled(!busy);
            btnExportBackup.setText(busy && isExport
                    ? R.string.settings_backup_exporting
                    : R.string.settings_backup_export);
        }
        if (btnImportBackup != null) {
            btnImportBackup.setEnabled(!busy);
            btnImportBackup.setText(busy && !isExport
                    ? R.string.settings_backup_importing
                    : R.string.settings_backup_import);
        }
    }

    private void runBackupExport(Uri uri) {
        setBackupButtonsBusy(true, true);
        ex.execute(() -> {
            try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                BackupManager.BackupSummary summary = BackupManager.exportToZip(this, os);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setBackupButtonsBusy(false, true);
                    Toast.makeText(this, summary.formatExportSummary(), Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                String msg = e.getMessage() != null && !e.getMessage().isEmpty()
                        ? e.getMessage()
                        : "Не удалось сохранить бэкап";
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setBackupButtonsBusy(false, true);
                    Toast.makeText(this, "Ошибка экспорта: " + msg, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void runBackupImport(Uri uri) {
        setBackupButtonsBusy(true, false);
        ex.execute(() -> {
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                BackupManager.BackupSummary summary = BackupManager.importFromStream(this, is);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setBackupButtonsBusy(false, false);
                    ThemeManager.applySavedMode(this);
                    syncUiFromPrefs();
                    WidgetUpdateHelper.updateAllWidgets(this);
                    showBackupSummaryDialog("Восстановление завершено", summary.formatImportSummary());
                });
            } catch (Exception e) {
                String msg = e.getMessage() != null && !e.getMessage().isEmpty()
                        ? e.getMessage()
                        : "Не удалось восстановить данные";
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    setBackupButtonsBusy(false, false);
                    showBackupSummaryDialog("Ошибка восстановления", msg);
                });
            }
        });
    }

    private void syncUiFromPrefs() {
        suppressThemeCallback = true;
        int saved = ThemeManager.getSavedMode(this);
        if (saved == ThemeManager.MODE_LIGHT) toggleTheme.check(R.id.btnThemeLight);
        else if (saved == ThemeManager.MODE_DARK) toggleTheme.check(R.id.btnThemeDark);
        else toggleTheme.check(R.id.btnThemeSystem);
        suppressThemeCallback = false;

        suppressGlassCallback = true;
        switchReducedTransparency.setChecked(prefs.isReducedTransparency());
        if (switchDynamicColor != null) {
            switchDynamicColor.setChecked(ThemeManager.isDynamicColorActive(this));
        }
        suppressGlassCallback = false;

        suppressReminderCallback = true;
        switchLiveLessonNotif.setChecked(prefs.isLiveLessonNotificationEnabled());
        switchLessonReminder.setChecked(prefs.isRemindersEnabled());
        int mins = prefs.getReminderMinutesBefore();
        if (mins == 10) toggleReminderMinutes.check(R.id.btnReminder10);
        else if (mins == 30) toggleReminderMinutes.check(R.id.btnReminder30);
        else toggleReminderMinutes.check(R.id.btnReminder15);
        switchMorningDigest.setChecked(prefs.isMorningDigestEnabled());
        if (switchAutoSync != null) {
            switchAutoSync.setChecked(prefs.isAutoSyncEnabled());
        }
        suppressReminderCallback = false;

        if (ambientBackdrop != null) {
            ambientBackdrop.reloadPreferences();
        }
        setupExcludedSubjects();
        applyGlassCards();
        renderGlassPresetChips();
        applyAccentToSettings();
        updateInfo();
    }

    private void showImportBackupConfirmDialog() {
        float density = getResources().getDisplayMetrics().density;
        int pad = Math.round(20f * density);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Восстановить из файла?");
        tvTitle.setTextColor(ContextCompat.getColor(this, R.color.glass_text_primary));
        tvTitle.setTextSize(18f);
        tvTitle.setTypeface(tvTitle.getTypeface(), android.graphics.Typeface.BOLD);
        root.addView(tvTitle);

        TextView tvMessage = new TextView(this);
        tvMessage.setText("Текущие заметки, личные события, отметки посещаемости, перезачёты, избранное и настройки будут заменены данными из файла бэкапа (.zip или .json).");
        tvMessage.setTextColor(ContextCompat.getColor(this, R.color.glass_text_secondary));
        tvMessage.setTextSize(14f);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        msgLp.topMargin = Math.round(8f * density);
        root.addView(tvMessage, msgLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        actionsLp.topMargin = Math.round(18f * density);
        root.addView(actions, actionsLp);

        MaterialButton btnCancel = new MaterialButton(
                this,
                null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle
        );
        btnCancel.setText("Отмена");
        GlassSurfaceHelper.applyGlassButton(btnCancel, GlassSurfaceHelper.ButtonVariant.SECONDARY);
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(0, Math.round(46f * density), 1f);
        cancelLp.setMarginEnd(Math.round(8f * density));
        actions.addView(btnCancel, cancelLp);

        MaterialButton btnChoose = new MaterialButton(this);
        btnChoose.setText("Выбрать файл");
        GlassSurfaceHelper.applyGlassButton(btnChoose, GlassSurfaceHelper.ButtonVariant.PRIMARY);
        LinearLayout.LayoutParams chooseLp = new LinearLayout.LayoutParams(0, Math.round(46f * density), 1f);
        actions.addView(btnChoose, chooseLp);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setView(root)
                .create();

        btnCancel.setOnClickListener(v -> dialog.dismiss());
        btnChoose.setOnClickListener(v -> {
            dialog.dismiss();
            try {
                importBackupLauncher.launch(new String[]{"application/zip", "application/json", "*/*"});
            } catch (Exception e) {
                Toast.makeText(this, "Не удалось открыть выбор файла", Toast.LENGTH_SHORT).show();
            }
        });

        trackDialog(dialog);
        dialog.show();
        GlassSurfaceHelper.applyGlassDialog(dialog, root);
    }

    private void showBackupSummaryDialog(String title, String message) {
        float density = getResources().getDisplayMetrics().density;
        int pad = Math.round(20f * density);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextColor(ContextCompat.getColor(this, R.color.glass_text_primary));
        tvTitle.setTextSize(18f);
        tvTitle.setTypeface(tvTitle.getTypeface(), android.graphics.Typeface.BOLD);
        root.addView(tvTitle);

        TextView tvMessage = new TextView(this);
        tvMessage.setText(message);
        tvMessage.setTextColor(ContextCompat.getColor(this, R.color.glass_text_secondary));
        tvMessage.setTextSize(14f);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        msgLp.topMargin = Math.round(10f * density);
        root.addView(tvMessage, msgLp);

        MaterialButton btnOk = new MaterialButton(this);
        btnOk.setText("Готово");
        GlassSurfaceHelper.applyGlassButton(btnOk, GlassSurfaceHelper.ButtonVariant.PRIMARY);
        LinearLayout.LayoutParams okLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Math.round(46f * density)
        );
        okLp.topMargin = Math.round(18f * density);
        root.addView(btnOk, okLp);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setView(root)
                .create();

        btnOk.setOnClickListener(v -> dialog.dismiss());

        trackDialog(dialog);
        dialog.show();
        GlassSurfaceHelper.applyGlassDialog(dialog, root);
    }

    @Override
    protected void onDestroy() {
        for (Dialog d : new ArrayList<>(activeDialogs)) {
            if (d != null && d.isShowing()) {
                try {
                    d.dismiss();
                } catch (Exception ignored) {
                }
            }
        }
        activeDialogs.clear();
        super.onDestroy();
        ex.shutdown();
    }
}
