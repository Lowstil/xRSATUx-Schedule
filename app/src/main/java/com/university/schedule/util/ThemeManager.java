package com.university.schedule.util;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;

import com.google.android.material.color.DynamicColors;
import com.university.schedule.ui.glass.GlassPreset;

/**
 * Управление темой (Системная / Светлая / Тёмная), пресетами Liquid Glass
 * и динамическими цветами Material You (Android 12+ / API 31+).
 */
public final class ThemeManager {

    private ThemeManager() {
    }

    public static final int MODE_SYSTEM = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
    public static final int MODE_LIGHT = AppCompatDelegate.MODE_NIGHT_NO;
    public static final int MODE_DARK = AppCompatDelegate.MODE_NIGHT_YES;

    /** Читает сохранённый режим (по умолчанию — системная тема) и применяет его. */
    public static void applySavedMode(@NonNull Context context) {
        PrefsManager prefs = new PrefsManager(context);
        int mode = prefs.getThemeMode(MODE_SYSTEM);
        AppCompatDelegate.setDefaultNightMode(mode);
    }

    /** Сохраняет и сразу применяет выбранный пользователем режим темы. */
    public static void setMode(@NonNull Context context, int mode) {
        new PrefsManager(context).saveThemeMode(mode);
        AppCompatDelegate.setDefaultNightMode(mode);
    }

    public static int getSavedMode(@NonNull Context context) {
        return new PrefsManager(context).getThemeMode(MODE_SYSTEM);
    }

    /** Возвращает true на Android 12+ (API 31+), где доступен Material You. */
    public static boolean isDynamicColorSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
    }

    /** Возвращает true, если Material You поддерживается устройством и включён пользователем. */
    public static boolean isDynamicColorActive(@NonNull Context context) {
        return isDynamicColorSupported() && new PrefsManager(context).isDynamicColorEnabled();
    }

    /**
     * Применяет DynamicColors к Activity на Android 12+, если пользователь включил Material You.
     * Вызывать до {@code setContentView(...)}.
     */
    public static void applyDynamicColorsIfEnabled(@Nullable Activity activity) {
        if (activity == null) return;
        if (isDynamicColorActive(activity)) {
            DynamicColors.applyToActivityIfAvailable(activity);
        }
    }

    @NonNull
    public static GlassPreset getSavedPreset(@NonNull Context context) {
        return GlassPreset.fromId(new PrefsManager(context).getGlassPreset());
    }

    public static void setPreset(@NonNull Context context, @NonNull GlassPreset preset) {
        new PrefsManager(context).setGlassPreset(preset.id);
    }

    public static boolean isNightMode(@NonNull Context context) {
        return (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    /**
     * Возвращает актуальную палитру для {@link com.university.schedule.ui.glass.AmbientBackdropView}
     * с учётом Material You (API 31+), выбранного пресета Liquid Glass и светлой/тёмной темы.
     */
    @NonNull
    public static GlassPreset.Palette resolveBackdropPalette(@NonNull Context context, boolean dark) {
        if (isDynamicColorActive(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                return resolveSystemDynamicPalette(context, dark);
            } catch (RuntimeException ignored) {
                // Fallback to selected preset if OEM ROM omits system tonal resources
            }
        }
        return getSavedPreset(context).getPalette(dark);
    }

    /**
     * Возвращает актуальный акцентный цвет интерфейса с учётом Material You,
     * выбранного пресета Liquid Glass и светлой/тёмной темы.
     */
    public static int resolveAccentColor(@NonNull Context context) {
        boolean dark = isNightMode(context);
        return resolveBackdropPalette(context, dark).accentColor;
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    @NonNull
    private static GlassPreset.Palette resolveSystemDynamicPalette(@NonNull Context context, boolean dark) {
        int a1_50  = ContextCompat.getColor(context, android.R.color.system_accent1_50);
        int a1_100 = ContextCompat.getColor(context, android.R.color.system_accent1_100);
        int a1_200 = ContextCompat.getColor(context, android.R.color.system_accent1_200);
        int a1_600 = ContextCompat.getColor(context, android.R.color.system_accent1_600);
        int a1_800 = ContextCompat.getColor(context, android.R.color.system_accent1_800);
        int a2_100 = ContextCompat.getColor(context, android.R.color.system_accent2_100);
        int a2_800 = ContextCompat.getColor(context, android.R.color.system_accent2_800);
        int a3_100 = ContextCompat.getColor(context, android.R.color.system_accent3_100);
        int a3_800 = ContextCompat.getColor(context, android.R.color.system_accent3_800);
        int n1_50  = ContextCompat.getColor(context, android.R.color.system_neutral1_50);
        int n1_900 = ContextCompat.getColor(context, android.R.color.system_neutral1_900);

        return buildDynamicPalette(
                a1_50, a1_100, a1_200, a1_600, a1_800,
                a2_100, a2_800, a3_100, a3_800,
                n1_50, n1_900, dark
        );
    }

    /**
     * Pure JVM-testable builder that maps Android 12+ system tonal colors to a balanced
     * Liquid Glass backdrop + accent palette.
     */
    @NonNull
    public static GlassPreset.Palette buildDynamicPalette(
            int accent1_50,
            int accent1_100,
            int accent1_200,
            int accent1_600,
            int accent1_800,
            int accent2_100,
            int accent2_800,
            int accent3_100,
            int accent3_800,
            int neutral1_50,
            int neutral1_900,
            boolean dark) {
        if (dark) {
            int base = blendRgb(neutral1_900, 0xFF0A0F18, 0.55f);
            int blob1 = blendRgb(accent1_800, base, 0.18f);
            int blob2 = blendRgb(accent2_800, base, 0.22f);
            int blob3 = blendRgb(accent3_800, base, 0.20f);
            int warm = blendRgb(accent3_800, 0xFF3F2519, 0.45f);
            return new GlassPreset.Palette(base, blob1, blob2, blob3, warm, accent1_200);
        } else {
            int base = blendRgb(neutral1_50, accent1_50, 0.30f);
            int blob1 = blendRgb(accent1_100, 0xFFFFFFFF, 0.22f);
            int blob2 = blendRgb(accent2_100, 0xFFFFFFFF, 0.26f);
            int blob3 = blendRgb(accent3_100, 0xFFFFFFFF, 0.28f);
            int warm = blendRgb(accent3_100, 0xFFF7E4D0, 0.45f);
            return new GlassPreset.Palette(base, blob1, blob2, blob3, warm, accent1_600);
        }
    }

    /**
     * Pure helper for unit-testing palette resolution across preset / dynamic color states.
     */
    @NonNull
    public static GlassPreset.Palette resolvePaletteForState(
            @Nullable String presetId,
            boolean dark,
            boolean dynamicEnabled,
            boolean dynamicSupported,
            @Nullable GlassPreset.Palette dynamicPalette) {
        if (dynamicSupported && dynamicEnabled && dynamicPalette != null) {
            return dynamicPalette;
        }
        return GlassPreset.fromId(presetId).getPalette(dark);
    }

    /** Pure ARGB linear RGB blend (no android.graphics.Color dependency for JVM tests). */
    public static int blendRgb(int colorA, int colorB, float ratioB) {
        float t = Math.max(0f, Math.min(1f, ratioB));
        float inv = 1f - t;
        int r = Math.round(((colorA >> 16) & 0xFF) * inv + ((colorB >> 16) & 0xFF) * t);
        int g = Math.round(((colorA >> 8) & 0xFF) * inv + ((colorB >> 8) & 0xFF) * t);
        int b = Math.round((colorA & 0xFF) * inv + (colorB & 0xFF) * t);
        return (0xFF << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }
}
