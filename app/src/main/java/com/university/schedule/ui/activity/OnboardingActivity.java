package com.university.schedule.ui.activity;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.university.schedule.R;
import com.university.schedule.data.ScheduleRepository;
import com.university.schedule.model.GroupOrTeacher;
import com.university.schedule.notification.AutoSyncScheduler;
import com.university.schedule.notification.LiveLessonService;
import com.university.schedule.notification.ReminderScheduler;
import com.university.schedule.ui.adapter.SelectionAdapter;
import com.university.schedule.ui.glass.GlassSurfaceHelper;
import com.university.schedule.util.AppError;
import com.university.schedule.util.EdgeToEdgeCompat;
import com.university.schedule.util.FavoritesManager;
import com.university.schedule.util.PrefsManager;
import com.university.schedule.util.ThemeManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Interactive 3-screen Liquid Glass onboarding:
 * 1) Welcome + inline group/teacher picker
 * 2) Notifications, Auto-Sync & Live Timer toggles + API 33+ permission grant
 * 3) Gestures & power features overview
 */
public class OnboardingActivity extends AppCompatActivity {

    public static final String EXTRA_REPLAY = "extra_replay";
    private static final int PAGE_COUNT = 3;

    private ViewPager2 viewPager;
    private TextView tvStep;
    private LinearLayout llDots;
    private MaterialButton btnBack, btnNext, btnSkip;

    private PrefsManager prefs;
    private ScheduleRepository repo;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();
    private boolean isReplay;
    private boolean selectionChangedDuringReplay = false;

    // Slide 1 state
    private int pickerMode = 0; // 0 = groups, 1 = teachers
    private String pickerQuery = "";
    private final List<GroupOrTeacher> allPickerItems = new ArrayList<>();
    private final List<GroupOrTeacher> filteredPickerItems = new ArrayList<>();
    private SelectionAdapter pickerAdapter;
    private TextView tvSelectedBadge, tvLoadStatus, tvPickerEmpty;
    private View llLoading;
    private boolean isFetchingSchedule = false;

    // Slide 2 state
    private TextView tvPermStatus;
    private MaterialButton btnGrantNotif;
    private ActivityResultLauncher<String> notifPermissionLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeManager.applyDynamicColorsIfEnabled(this);
        super.onCreate(savedInstanceState);
        EdgeToEdgeCompat.enableEdgeToEdge(this);
        setContentView(R.layout.activity_onboarding);

        isReplay = getIntent().getBooleanExtra(EXTRA_REPLAY, false);
        prefs = new PrefsManager(this);
        repo = ScheduleRepository.getInstance(this);

        EdgeToEdgeCompat.applySystemBarInsets(findViewById(R.id.onboardingRoot), true, true);
        GlassSurfaceHelper.applyGlassCard(findViewById(R.id.onboardingBottomBar), 24f, false);

        viewPager = findViewById(R.id.onboardingViewPager);
        tvStep = findViewById(R.id.tvOnboardingStep);
        llDots = findViewById(R.id.llOnboardingDots);
        btnBack = findViewById(R.id.btnOnboardingBack);
        btnNext = findViewById(R.id.btnOnboardingNext);
        btnSkip = findViewById(R.id.btnOnboardingSkip);

        GlassSurfaceHelper.applyGlassCard(tvStep, 999f, true);
        GlassSurfaceHelper.applyGlassButton(btnSkip, GlassSurfaceHelper.ButtonVariant.GHOST);
        GlassSurfaceHelper.applyGlassButton(btnBack, GlassSurfaceHelper.ButtonVariant.SECONDARY);
        GlassSurfaceHelper.applyGlassButton(btnNext, GlassSurfaceHelper.ButtonVariant.PRIMARY);

        notifPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                isGranted -> {
                    updateNotificationPermissionUi();
                    if (isGranted) {
                        ReminderScheduler.rescheduleAll(this);
                        LiveLessonService.syncNow(this);
                        Toast.makeText(this, "Уведомления включены", Toast.LENGTH_SHORT).show();
                    }
                }
        );

        viewPager.setAdapter(new OnboardingPagerAdapter());
        viewPager.setOffscreenPageLimit(2);
        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                updateChromeForPage(position);
            }
        });

        btnBack.setOnClickListener(v -> {
            int cur = viewPager.getCurrentItem();
            if (cur > 0) {
                viewPager.setCurrentItem(cur - 1, true);
            }
        });

        btnNext.setOnClickListener(v -> {
            int cur = viewPager.getCurrentItem();
            if (cur < PAGE_COUNT - 1) {
                viewPager.setCurrentItem(cur + 1, true);
            } else {
                completeOnboarding();
            }
        });

        btnSkip.setOnClickListener(v -> completeOnboarding());

        updateChromeForPage(0);
    }

    private void updateChromeForPage(int position) {
        tvStep.setText((position + 1) + " / " + PAGE_COUNT);
        btnBack.setVisibility(position == 0 ? View.INVISIBLE : View.VISIBLE);
        btnNext.setText(position == PAGE_COUNT - 1 ? R.string.onboarding_finish : R.string.onboarding_next);
        renderDots(position);
    }

    private void renderDots(int activeIndex) {
        llDots.removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        int dotHeight = Math.round(8f * density);
        int activeWidth = Math.round(24f * density);
        int inactiveWidth = Math.round(8f * density);
        int margin = Math.round(4f * density);
        int activeColor = ContextCompat.getColor(this, R.color.glass_accent);
        int inactiveColor = ContextCompat.getColor(this, R.color.glass_stroke_start);

        for (int i = 0; i < PAGE_COUNT; i++) {
            View dot = new View(this);
            boolean active = (i == activeIndex);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(dotHeight / 2f);
            bg.setColor(active ? activeColor : inactiveColor);
            dot.setBackground(bg);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    active ? activeWidth : inactiveWidth,
                    dotHeight
            );
            lp.setMarginStart(margin);
            lp.setMarginEnd(margin);
            llDots.addView(dot, lp);
        }
    }

    private void completeOnboarding() {
        prefs.setOnboardingCompleted(true);
        prefs.setFirstLaunchCompleted(true);

        if (isReplay && !selectionChangedDuringReplay) {
            finish();
            return;
        }

        Class<?> target = prefs.hasSelection() ? MainActivity.class : SelectionActivity.class;
        Intent intent = new Intent(this, target);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    // -------------------------------------------------------------------------
    // Slide 1: Welcome + inline group/teacher picker
    // -------------------------------------------------------------------------

    private void bindWelcomeSlide(@NonNull View root) {
        GlassSurfaceHelper.applyGlassCard(root.findViewById(R.id.cardOnboardingHero), 22f, true);
        GlassSurfaceHelper.applyGlassCard(root.findViewById(R.id.cardOnboardingPicker), 22f, false);
        GlassSurfaceHelper.applyGlassCard(root.findViewById(R.id.onboardingSearchCapsule), 999f, false);

        tvSelectedBadge = root.findViewById(R.id.tvOnboardingSelectedBadge);
        llLoading = root.findViewById(R.id.llOnboardingLoading);
        tvLoadStatus = root.findViewById(R.id.tvOnboardingLoadStatus);
        tvPickerEmpty = root.findViewById(R.id.tvOnboardingPickerEmpty);
        MaterialButtonToggleGroup toggleMode = root.findViewById(R.id.toggleOnboardingMode);
        EditText etSearch = root.findViewById(R.id.etOnboardingSearch);
        RecyclerView rvPicker = root.findViewById(R.id.rvOnboardingPicker);
        MaterialButton btnOpenSelection = root.findViewById(R.id.btnOnboardingOpenSelection);

        GlassSurfaceHelper.applyGlassCard(tvSelectedBadge, 14f, true);
        updateSelectedBadgeUi();

        pickerAdapter = new SelectionAdapter(filteredPickerItems, item -> {
            repo.saveSelection(item.getType(), item.getName());
            FavoritesManager.addFavorite(this, item.getType(), item.getName());
            selectionChangedDuringReplay = true;
            pickerAdapter.setCurrentSelection(item.getName(), item.getType());
            updateSelectedBadgeUi();
            Toast.makeText(this, "Выбрано: " + item.getName(), Toast.LENGTH_SHORT).show();
        });
        pickerAdapter.setCurrentSelection(repo.getSelectionName(), repo.getSelectionType());

        rvPicker.setLayoutManager(new LinearLayoutManager(this));
        rvPicker.setAdapter(pickerAdapter);

        GlassSurfaceHelper.applyGlassToggleGroup(toggleMode);
        GlassSurfaceHelper.applyGlassButton(btnOpenSelection, GlassSurfaceHelper.ButtonVariant.SECONDARY);

        toggleMode.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            pickerMode = (checkedId == R.id.btnOnboardingTeachers) ? 1 : 0;
            loadPickerData();
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                pickerQuery = s != null ? s.toString() : "";
                applyPickerFilter();
            }

            @Override
            public void afterTextChanged(Editable s) { }
        });

        btnOpenSelection.setOnClickListener(v -> {
            prefs.setOnboardingCompleted(true);
            prefs.setFirstLaunchCompleted(true);
            Intent intent = new Intent(this, SelectionActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });

        loadPickerDataOrFetch();
    }

    private void updateSelectedBadgeUi() {
        if (tvSelectedBadge == null) return;
        String selName = repo.getSelectionName();
        String selType = repo.getSelectionType();
        if (selName != null && !selName.trim().isEmpty()) {
            String prefix = GroupOrTeacher.TYPE_TEACHER.equals(selType) ? "Преподаватель: " : "Группа: ";
            tvSelectedBadge.setText("✓ " + prefix + selName);
            tvSelectedBadge.setVisibility(View.VISIBLE);
        } else {
            tvSelectedBadge.setVisibility(View.GONE);
        }
    }

    private void loadPickerDataOrFetch() {
        ex.execute(() -> {
            boolean hasData = repo.hasScheduleData();
            if (!hasData) {
                hasData = repo.loadFromCache();
            }
            if (hasData) {
                loadPickerDataOnWorker();
            } else {
                runOnUiThread(this::fetchScheduleForPicker);
            }
        });
    }

    private void fetchScheduleForPicker() {
        if (isFetchingSchedule) return;
        isFetchingSchedule = true;
        if (llLoading != null) llLoading.setVisibility(View.VISIBLE);
        if (tvLoadStatus != null) tvLoadStatus.setText("Загрузка расписания…");
        if (tvPickerEmpty != null) tvPickerEmpty.setVisibility(View.GONE);

        ex.execute(() -> repo.loadScheduleFromNetwork(new ScheduleRepository.LoadCallback() {
            @Override
            public void onSuccess() {
                isFetchingSchedule = false;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (llLoading != null) llLoading.setVisibility(View.GONE);
                    loadPickerData();
                });
            }

            @Override
            public void onError(AppError error) {
                isFetchingSchedule = false;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (llLoading != null) llLoading.setVisibility(View.GONE);
                    if (tvPickerEmpty != null) {
                        tvPickerEmpty.setText(error.userMessage + "\nВы можете открыть полный список позже.");
                        tvPickerEmpty.setVisibility(View.VISIBLE);
                    }
                });
            }

            @Override
            public void onProgress(String message) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (tvLoadStatus != null && message != null && !message.isEmpty()) {
                        tvLoadStatus.setText(message);
                    }
                });
            }
        }));
    }

    private void loadPickerData() {
        ex.execute(this::loadPickerDataOnWorker);
    }

    private void loadPickerDataOnWorker() {
        int modeSnapshot = pickerMode;
        List<GroupOrTeacher> loaded = new ArrayList<>();
        if (modeSnapshot == 1) {
            for (String t : repo.getAllTeachers()) {
                loaded.add(new GroupOrTeacher(t, GroupOrTeacher.TYPE_TEACHER));
            }
        } else {
            for (String g : repo.getAllGroups()) {
                loaded.add(new GroupOrTeacher(g, GroupOrTeacher.TYPE_GROUP));
            }
        }
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (llLoading != null) llLoading.setVisibility(View.GONE);
            allPickerItems.clear();
            allPickerItems.addAll(loaded);
            applyPickerFilter();
        });
    }

    private void applyPickerFilter() {
        if (pickerAdapter == null) return;
        filteredPickerItems.clear();
        String q = pickerQuery != null ? pickerQuery.trim().toLowerCase(Locale.ROOT) : "";
        for (GroupOrTeacher item : allPickerItems) {
            if (q.isEmpty() || item.getName().toLowerCase(Locale.ROOT).contains(q)) {
                filteredPickerItems.add(item);
            }
        }
        pickerAdapter.updateData(filteredPickerItems);
        if (tvPickerEmpty != null && !isFetchingSchedule) {
            tvPickerEmpty.setText(R.string.empty_list);
            tvPickerEmpty.setVisibility(filteredPickerItems.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    // -------------------------------------------------------------------------
    // Slide 2: Notifications, Auto-Sync & Live Timer
    // -------------------------------------------------------------------------

    private void bindNotificationsSlide(@NonNull View root) {
        GlassSurfaceHelper.applyGlassCard(root.findViewById(R.id.cardOnboardingNotifHero), 22f, true);
        GlassSurfaceHelper.applyGlassCard(root.findViewById(R.id.cardOnboardingNotifToggles), 22f, false);
        GlassSurfaceHelper.applyGlassCard(root.findViewById(R.id.cardOnboardingNotifPermission), 22f, false);

        SwitchMaterial switchReminders = root.findViewById(R.id.switchOnboardingReminders);
        SwitchMaterial switchAutoSync = root.findViewById(R.id.switchOnboardingAutoSync);
        SwitchMaterial switchLiveTimer = root.findViewById(R.id.switchOnboardingLiveTimer);
        tvPermStatus = root.findViewById(R.id.tvOnboardingPermStatus);
        btnGrantNotif = root.findViewById(R.id.btnOnboardingGrantNotif);
        GlassSurfaceHelper.applyGlassButton(btnGrantNotif, GlassSurfaceHelper.ButtonVariant.PRIMARY);

        switchReminders.setChecked(prefs.isRemindersEnabled());
        switchAutoSync.setChecked(prefs.isAutoSyncEnabled());
        switchLiveTimer.setChecked(prefs.isLiveLessonNotificationEnabled());

        switchReminders.setOnCheckedChangeListener((btn, isChecked) -> {
            prefs.setRemindersEnabled(isChecked);
            ReminderScheduler.scheduleNextReminder(this);
        });

        switchAutoSync.setOnCheckedChangeListener((btn, isChecked) -> {
            prefs.setAutoSyncEnabled(isChecked);
            ex.execute(() -> AutoSyncScheduler.syncScheduleState(this));
        });

        switchLiveTimer.setOnCheckedChangeListener((btn, isChecked) -> {
            prefs.setLiveLessonNotificationEnabled(isChecked);
            LiveLessonService.syncNow(this);
        });

        btnGrantNotif.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        });

        updateNotificationPermissionUi();
    }

    private void updateNotificationPermissionUi() {
        if (tvPermStatus == null || btnGrantNotif == null) return;
        boolean granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;

        if (granted) {
            tvPermStatus.setText(R.string.onboarding_notifications_granted);
            tvPermStatus.setTextColor(ContextCompat.getColor(this, R.color.glass_success));
            btnGrantNotif.setVisibility(View.GONE);
        } else {
            tvPermStatus.setText("На Android 13+ нужно системное разрешение, чтобы напоминания и таймер приходили вовремя.");
            tvPermStatus.setTextColor(ContextCompat.getColor(this, R.color.glass_text_secondary));
            btnGrantNotif.setVisibility(View.VISIBLE);
        }
    }

    // -------------------------------------------------------------------------
    // Slide 3: Gestures & Features
    // -------------------------------------------------------------------------

    private void bindGesturesSlide(@NonNull View root) {
        GlassSurfaceHelper.applyGlassCard(root.findViewById(R.id.cardOnboardingGesturesHero), 22f, true);
        GlassSurfaceHelper.applyGlassCard(root.findViewById(R.id.cardFeatureSwipe), 18f, false);
        GlassSurfaceHelper.applyGlassCard(root.findViewById(R.id.cardFeatureGrid), 18f, false);
        GlassSurfaceHelper.applyGlassCard(root.findViewById(R.id.cardFeatureLongPress), 18f, false);
        GlassSurfaceHelper.applyGlassCard(root.findViewById(R.id.cardFeatureTap), 18f, false);
    }

    private final class OnboardingPagerAdapter extends RecyclerView.Adapter<OnboardingPagerAdapter.PageVH> {

        @Override
        public int getItemViewType(int position) {
            return position;
        }

        @NonNull
        @Override
        public PageVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            int layoutRes;
            if (viewType == 0) {
                layoutRes = R.layout.page_onboarding_welcome;
            } else if (viewType == 1) {
                layoutRes = R.layout.page_onboarding_notifications;
            } else {
                layoutRes = R.layout.page_onboarding_gestures;
            }
            View view = inflater.inflate(layoutRes, parent, false);
            return new PageVH(view);
        }

        @Override
        public void onBindViewHolder(@NonNull PageVH holder, int position) {
            if (position == 0) {
                bindWelcomeSlide(holder.itemView);
            } else if (position == 1) {
                bindNotificationsSlide(holder.itemView);
            } else {
                bindGesturesSlide(holder.itemView);
            }
        }

        @Override
        public int getItemCount() {
            return PAGE_COUNT;
        }

        final class PageVH extends RecyclerView.ViewHolder {
            PageVH(@NonNull View itemView) {
                super(itemView);
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ex.shutdown();
    }
}
