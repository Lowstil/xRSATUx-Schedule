package com.university.schedule.ui.glass;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.card.MaterialCardView;
import com.university.schedule.R;
import com.university.schedule.util.Constants;
import com.university.schedule.util.PrefsManager;
import com.university.schedule.util.ThemeManager;

/**
 * Utility for applying Liquid Glass surfaces, 135° specular borders, soft glows,
 * and cross-window blur dialogs across API 26–36.
 */
public final class GlassSurfaceHelper {

    private GlassSurfaceHelper() {
    }

    /**
     * Applies Liquid Glass styling (translucent fill, 1dp 135° specular border,
     * rounded outline clipping, and API 28+ refined spot/ambient shadow) to {@code view}.
     */
    public static void applyGlassCard(@Nullable View view, float cornerRadiusDp, boolean highlight) {
        if (view == null) return;
        Context ctx = view.getContext();
        boolean night = ThemeManager.isNightMode(ctx);
        GradientDrawable glass = createGlassDrawable(ctx, cornerRadiusDp, true, highlight);
        int accent = ThemeManager.resolveAccentColor(ctx);

        int spot;
        int ambient;
        float elevationDp;
        if (night) {
            spot = highlight
                    ? ColorUtils.setAlphaComponent(accent, 118)
                    : ColorUtils.setAlphaComponent(accent, 44);
            ambient = ColorUtils.setAlphaComponent(Color.BLACK, 34);
            elevationDp = highlight ? 7f : 4f;
        } else {
            // Daylight Frost: soft cool-slate separation without harsh dark or muddy halos
            spot = highlight
                    ? ColorUtils.setAlphaComponent(accent, 68)
                    : ColorUtils.setAlphaComponent(0xFF0F172A, 22);
            ambient = ColorUtils.setAlphaComponent(0xFF0F172A, 14);
            elevationDp = highlight ? 5f : 2.5f;
        }
        applyCardBackground(view, cornerRadiusDp, glass, elevationDp, spot, ambient);
    }

    /**
     * Applies state-aware Liquid Glass highlighting for lesson cards:
     * <ul>
     *     <li>{@code 0} = normal card</li>
     *     <li>{@code 1} = current (LIVE) lesson with emerald-tinted frosted fill,
     *     1.5dp specular gradient border, and soft emerald glow</li>
     *     <li>{@code 2} = next (Следующая) lesson harmonized with the active accent color</li>
     * </ul>
     */
    public static void applyLessonStateGlass(@Nullable View view, float cornerDp, int state) {
        if (view == null) return;
        if (state != 1 && state != 2) {
            applyGlassCard(view, cornerDp, false);
            return;
        }

        Context ctx = view.getContext();
        boolean reduced = isReducedTransparency(ctx);
        boolean night = ThemeManager.isNightMode(ctx);
        int baseFill = ContextCompat.getColor(ctx,
                reduced ? R.color.glass_surface_fallback : R.color.glass_surface_strong);
        int activeAccent = ThemeManager.resolveAccentColor(ctx);

        int fillColor;
        int strokeStart;
        int strokeMid;
        int strokeEnd;
        int spotShadow;
        int ambientShadow;
        float elevationDp;

        if (state == 1) {
            int emerald = night ? 0xFF34D399 : 0xFF059669;
            int emeraldAlpha = night ? (reduced ? 34 : 46) : (reduced ? 18 : 26);
            int accentAlpha = night ? 16 : 8;
            fillColor = ColorUtils.compositeColors(
                    ColorUtils.setAlphaComponent(emerald, emeraldAlpha), baseFill);
            fillColor = ColorUtils.compositeColors(
                    ColorUtils.setAlphaComponent(activeAccent, accentAlpha), fillColor);

            if (night) {
                strokeStart = 0xB334D399;
                strokeMid = ColorUtils.setAlphaComponent(activeAccent, 68);
                strokeEnd = 0xAA34D399;
                spotShadow = ColorUtils.setAlphaComponent(0xFF10B981, 140);
                ambientShadow = ColorUtils.setAlphaComponent(0xFF10B981, 44);
                elevationDp = 8f;
            } else {
                strokeStart = 0xE6FFFFFF;
                strokeMid = 0x6610B981;
                strokeEnd = 0x99059669;
                spotShadow = ColorUtils.setAlphaComponent(0xFF059669, 72);
                ambientShadow = ColorUtils.setAlphaComponent(0xFF0F172A, 16);
                elevationDp = 5.5f;
            }
        } else {
            int accentAlpha = night ? (reduced ? 30 : 40) : (reduced ? 16 : 24);
            fillColor = ColorUtils.compositeColors(
                    ColorUtils.setAlphaComponent(activeAccent, accentAlpha), baseFill);

            if (night) {
                strokeStart = ColorUtils.setAlphaComponent(activeAccent, 160);
                strokeMid = ColorUtils.setAlphaComponent(activeAccent, 56);
                strokeEnd = ColorUtils.setAlphaComponent(activeAccent, 130);
                spotShadow = ColorUtils.setAlphaComponent(activeAccent, 115);
                ambientShadow = ColorUtils.setAlphaComponent(activeAccent, 36);
                elevationDp = 6f;
            } else {
                strokeStart = 0xE6FFFFFF;
                strokeMid = ColorUtils.setAlphaComponent(activeAccent, 72);
                strokeEnd = ColorUtils.setAlphaComponent(activeAccent, 128);
                spotShadow = ColorUtils.setAlphaComponent(activeAccent, 64);
                ambientShadow = ColorUtils.setAlphaComponent(0xFF0F172A, 14);
                elevationDp = 4.5f;
            }
        }

        GradientDrawable glass = new SpecularGlassDrawable(
                fillColor,
                dpToPx(ctx, cornerDp),
                dpToPx(ctx, 1.5f),
                strokeStart,
                strokeMid,
                strokeEnd
        );
        applyCardBackground(view, cornerDp, glass, elevationDp, spotShadow, ambientShadow);
    }

    private static void applyCardBackground(
            @NonNull View view,
            float cornerRadiusDp,
            @NonNull GradientDrawable background,
            float elevationDp,
            int spotShadowColor,
            int ambientShadowColor) {
        Context ctx = view.getContext();
        float radiusPx = dpToPx(ctx, cornerRadiusDp);
        float elevationPx = dpToPx(ctx, elevationDp);

        if (view instanceof MaterialCardView card) {
            card.setCardBackgroundColor(Color.TRANSPARENT);
            card.setStrokeWidth(0);
            card.setRadius(radiusPx);
            card.setCardElevation(elevationPx);
            card.setBackground(background);
        } else {
            view.setBackground(background);
            view.setElevation(elevationPx);
            view.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            view.setClipToOutline(true);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            view.setOutlineSpotShadowColor(spotShadowColor);
            view.setOutlineAmbientShadowColor(ambientShadowColor);
        }
    }

    /**
     * Configures a {@link Dialog} with a transparent window, subtle dim,
     * API 31+ cross-window background/behind blur (when enabled by system),
     * and 28dp Liquid Glass styling on {@code rootCard}.
     */
    public static void applyGlassDialog(@Nullable Dialog dialog, @Nullable View rootCard) {
        if (dialog != null) {
            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);

                WindowManager.LayoutParams lp = window.getAttributes();
                boolean night = ThemeManager.isNightMode(dialog.getContext());
                lp.dimAmount = night ? 0.48f : 0.28f;

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    WindowManager wm = (WindowManager) dialog.getContext()
                            .getSystemService(Context.WINDOW_SERVICE);
                    boolean blurEnabled = wm != null && wm.isCrossWindowBlurEnabled()
                            && !isReducedTransparency(dialog.getContext());
                    if (blurEnabled) {
                        window.setBackgroundBlurRadius(60);
                        window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                        lp.setBlurBehindRadius(40);
                    }
                }
                window.setAttributes(lp);
            }
        }

        if (rootCard != null) {
            applyGlassCard(rootCard, 28f, false);
        }
    }

    /**
     * Creates a {@link GradientDrawable} with a translucent Liquid Glass fill and
     * a 1dp 135° specular border gradient.
     */
    @NonNull
    public static GradientDrawable createGlassDrawable(
            @NonNull Context ctx,
            float cornerRadiusDp,
            boolean elevated,
            boolean highlight) {

        boolean reduced = isReducedTransparency(ctx);
        boolean night = ThemeManager.isNightMode(ctx);
        int fillColor;
        if (reduced) {
            fillColor = ContextCompat.getColor(ctx, R.color.glass_surface_fallback);
        } else if (elevated) {
            fillColor = ContextCompat.getColor(ctx, R.color.glass_surface_strong);
        } else {
            fillColor = ContextCompat.getColor(ctx, R.color.glass_surface);
        }

        int accent = ThemeManager.resolveAccentColor(ctx);
        if (highlight) {
            int tintAlpha = night ? (reduced ? 30 : 42) : (reduced ? 18 : 26);
            fillColor = ColorUtils.compositeColors(
                    ColorUtils.setAlphaComponent(accent, tintAlpha),
                    fillColor
            );
        }

        int strokeStart = ContextCompat.getColor(ctx, R.color.glass_stroke_start);
        int strokeMid = ContextCompat.getColor(ctx, R.color.glass_stroke_mid);
        int strokeEnd = ContextCompat.getColor(ctx, R.color.glass_stroke_end);

        if (highlight) {
            if (night) {
                strokeStart = ColorUtils.compositeColors(
                        ColorUtils.setAlphaComponent(accent, 140),
                        strokeStart
                );
                strokeEnd = ColorUtils.setAlphaComponent(accent, 96);
            } else {
                strokeStart = 0xE6FFFFFF;
                strokeMid = ColorUtils.setAlphaComponent(accent, 64);
                strokeEnd = ColorUtils.setAlphaComponent(accent, 118);
            }
        }

        float cornerPx = dpToPx(ctx, cornerRadiusDp);
        float strokePx = dpToPx(ctx, highlight ? 1.25f : 1f);

        return new SpecularGlassDrawable(
                fillColor,
                cornerPx,
                strokePx,
                strokeStart,
                strokeMid,
                strokeEnd
        );
    }

    private static boolean isReducedTransparency(@NonNull Context ctx) {
        SharedPreferences prefs = ctx.getApplicationContext()
                .getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(PrefsManager.PREF_REDUCED_TRANSPARENCY, false);
    }

    private static float dpToPx(@NonNull Context ctx, float dp) {
        return dp * ctx.getResources().getDisplayMetrics().density;
    }

    /**
     * {@link GradientDrawable} subclass that paints a 135° linear-gradient specular stroke
     * around the rounded glass surface.
     */
    private static final class SpecularGlassDrawable extends GradientDrawable {

        private final float cornerPx;
        private final float strokePx;
        private final int strokeStart;
        private final int strokeMid;
        private final int strokeEnd;
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF strokeRect = new RectF();
        private int lastW = -1;
        private int lastH = -1;

        SpecularGlassDrawable(
                int fillColor,
                float cornerPx,
                float strokePx,
                int strokeStart,
                int strokeMid,
                int strokeEnd) {
            setShape(RECTANGLE);
            setColor(fillColor);
            setCornerRadius(cornerPx);
            this.cornerPx = cornerPx;
            this.strokePx = strokePx;
            this.strokeStart = strokeStart;
            this.strokeMid = strokeMid;
            this.strokeEnd = strokeEnd;
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(strokePx);
        }

        @Override
        protected void onBoundsChange(@NonNull Rect r) {
            super.onBoundsChange(r);
            int w = r.width();
            int h = r.height();
            if (w > 0 && h > 0 && (w != lastW || h != lastH)) {
                lastW = w;
                lastH = h;
                strokePaint.setShader(new LinearGradient(
                        r.left, r.top, r.right, r.bottom,
                        new int[]{strokeStart, strokeMid, strokeEnd},
                        new float[]{0f, 0.45f, 1f},
                        Shader.TileMode.CLAMP
                ));
            }
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            super.draw(canvas);
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float half = strokePx * 0.5f;
            strokeRect.set(b.left + half, b.top + half, b.right - half, b.bottom - half);
            float r = Math.max(0f, cornerPx - half);
            canvas.drawRoundRect(strokeRect, r, r, strokePaint);
        }
    }
}
