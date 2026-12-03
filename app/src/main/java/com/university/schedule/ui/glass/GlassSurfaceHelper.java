package com.university.schedule.ui.glass;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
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

        if (dialog instanceof AlertDialog alertDialog) {
            styleAlertDialogButtons(alertDialog);
        }
    }

    /**
     * Liquid Glass button variants for unified styling across XML, programmatic buttons,
     * toggle groups, icon buttons, and AlertDialog action bars.
     */
    public enum ButtonVariant {
        /** Translucent tinted accent glass capsule with 1dp specular border and high-contrast text. */
        PRIMARY,
        /** Frosted neutral translucent glass capsule with 1dp 135° specular border. */
        SECONDARY,
        /** Subtle frosted red-tinted glass capsule for destructive actions (Delete / Clear / Reset). */
        DANGER,
        /** Subtle low-emphasis frosted glass pill (Skip / Later / Neutral). */
        GHOST,
        /** Circular frosted glass icon button (Close / Nav / Action icons). */
        ICON
    }

    /**
     * Applies unified Liquid Glass styling to any button, TextView pill, or ImageButton,
     * dynamically adapting to Light/Dark theme, active GlassPreset / Material You accent,
     * and Reduced Transparency mode.
     */
    public static void applyGlassButton(@Nullable View view, @NonNull ButtonVariant variant) {
        if (view == null) return;
        Context ctx = view.getContext();
        boolean night = ThemeManager.isNightMode(ctx);
        boolean reduced = isReducedTransparency(ctx);
        int accent = ThemeManager.resolveAccentColor(ctx);
        int danger = ContextCompat.getColor(ctx, R.color.glass_danger);

        int fillColor;
        int strokeStart;
        int strokeMid;
        int strokeEnd;
        int rippleColor;
        int contentColor;
        float cornerDp = 999f;
        float elevationDp;
        int spotShadow;
        int ambientShadow;

        switch (variant) {
            case PRIMARY: {
                int alpha = reduced ? 245 : (night ? 214 : 224);
                fillColor = ColorUtils.setAlphaComponent(accent, alpha);
                strokeStart = night ? 0x99FFFFFF : 0xD9FFFFFF;
                strokeMid = ColorUtils.setAlphaComponent(accent, night ? 140 : 96);
                strokeEnd = night ? 0x4DFFFFFF : 0x80FFFFFF;
                rippleColor = 0x40FFFFFF;
                contentColor = ColorUtils.calculateLuminance(accent) > 0.62
                        ? 0xFF0F172A
                        : Color.WHITE;
                elevationDp = night ? 3.5f : 2.5f;
                spotShadow = ColorUtils.setAlphaComponent(accent, night ? 112 : 76);
                ambientShadow = ColorUtils.setAlphaComponent(Color.BLACK, night ? 36 : 16);
                break;
            }
            case DANGER: {
                int baseFill = ContextCompat.getColor(ctx,
                        reduced ? R.color.glass_surface_fallback : R.color.glass_capsule);
                int tintAlpha = night ? (reduced ? 48 : 64) : (reduced ? 24 : 38);
                fillColor = ColorUtils.compositeColors(
                        ColorUtils.setAlphaComponent(danger, tintAlpha), baseFill);
                strokeStart = night ? 0x80FFFFFF : 0xD9FFFFFF;
                strokeMid = ColorUtils.setAlphaComponent(danger, night ? 90 : 72);
                strokeEnd = ColorUtils.setAlphaComponent(danger, night ? 150 : 128);
                rippleColor = ColorUtils.setAlphaComponent(danger, night ? 64 : 46);
                contentColor = danger;
                elevationDp = night ? 2f : 1.5f;
                spotShadow = ColorUtils.setAlphaComponent(danger, night ? 80 : 48);
                ambientShadow = ColorUtils.setAlphaComponent(Color.BLACK, night ? 28 : 12);
                break;
            }
            case GHOST: {
                int baseFill = ContextCompat.getColor(ctx,
                        reduced ? R.color.glass_surface_fallback : R.color.glass_btn_ghost_fill);
                fillColor = baseFill;
                strokeStart = ContextCompat.getColor(ctx, R.color.glass_stroke_start);
                strokeMid = ContextCompat.getColor(ctx, R.color.glass_stroke_mid);
                strokeEnd = ContextCompat.getColor(ctx, R.color.glass_btn_ghost_stroke);
                rippleColor = ColorUtils.setAlphaComponent(accent, night ? 48 : 34);
                contentColor = ContextCompat.getColor(ctx, R.color.glass_text_secondary);
                elevationDp = 0f;
                spotShadow = Color.TRANSPARENT;
                ambientShadow = Color.TRANSPARENT;
                break;
            }
            case ICON:
            case SECONDARY:
            default: {
                fillColor = ContextCompat.getColor(ctx,
                        reduced ? R.color.glass_surface_fallback : R.color.glass_capsule);
                strokeStart = ContextCompat.getColor(ctx, R.color.glass_stroke_start);
                strokeMid = ContextCompat.getColor(ctx, R.color.glass_stroke_mid);
                strokeEnd = ContextCompat.getColor(ctx, R.color.glass_stroke_end);
                rippleColor = ColorUtils.setAlphaComponent(accent, night ? 52 : 36);
                contentColor = ContextCompat.getColor(ctx, R.color.glass_text_primary);
                elevationDp = night ? 2f : 1.5f;
                spotShadow = ColorUtils.setAlphaComponent(0xFF0F172A, night ? 40 : 18);
                ambientShadow = ColorUtils.setAlphaComponent(0xFF0F172A, night ? 24 : 10);
                break;
            }
        }

        Drawable bg = createGlassRippleDrawable(
                ctx, cornerDp, variant == ButtonVariant.ICON,
                fillColor, strokeStart, strokeMid, strokeEnd, rippleColor
        );

        if (view instanceof MaterialButton mb) {
            if (mb.getParent() instanceof MaterialButtonToggleGroup) {
                mb.setBackgroundTintList(ColorStateList.valueOf(fillColor));
                mb.setStrokeColor(ColorStateList.valueOf(strokeEnd));
                mb.setStrokeWidth(Math.max(1, Math.round(dpToPx(ctx, 1f))));
                mb.setRippleColor(ColorStateList.valueOf(rippleColor));
                mb.setElevation(0f);
                mb.setStateListAnimator(null);
                mb.setAllCaps(false);
                mb.setTextColor(contentColor);
                mb.setIconTint(ColorStateList.valueOf(contentColor));
                return;
            }
            mb.setBackgroundTintList(null);
            mb.setStrokeWidth(0);
            mb.setElevation(0f);
            mb.setStateListAnimator(null);
            mb.setAllCaps(false);
            mb.setBackground(bg);
            mb.setTextColor(contentColor);
            mb.setIconTint(ColorStateList.valueOf(contentColor));
            if (variant == ButtonVariant.PRIMARY || variant == ButtonVariant.DANGER) {
                mb.setTypeface(mb.getTypeface(), Typeface.BOLD);
            }
        } else if (view instanceof ImageButton ib) {
            ib.setBackgroundTintList(null);
            ib.setStateListAnimator(null);
            ib.setBackground(bg);
        } else {
            view.setBackgroundTintList(null);
            view.setStateListAnimator(null);
            view.setBackground(bg);
            if (view instanceof TextView tv) {
                tv.setTextColor(contentColor);
                if (variant == ButtonVariant.PRIMARY || variant == ButtonVariant.DANGER) {
                    tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
                }
            }
        }

        view.setElevation(dpToPx(ctx, elevationDp));
        view.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        view.setClipToOutline(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            view.setOutlineSpotShadowColor(spotShadow);
            view.setOutlineAmbientShadowColor(ambientShadow);
        }
    }

    /**
     * Styles every {@link MaterialButton} inside a {@link MaterialButtonToggleGroup}
     * with Liquid Glass checked/unchecked states and attaches a listener so toggling
     * stays in sync with Light/Dark mode, active GlassPreset / Material You accent,
     * and Reduced Transparency.
     */
    public static void applyGlassToggleGroup(@Nullable MaterialButtonToggleGroup group) {
        if (group == null) return;
        styleToggleGroupChildren(group);
        Object tag = group.getTag(R.id.tag_glass_toggle_attached);
        if (!Boolean.TRUE.equals(tag)) {
            group.setTag(R.id.tag_glass_toggle_attached, Boolean.TRUE);
            group.addOnButtonCheckedListener((g, checkedId, isChecked) -> styleToggleGroupChildren(g));
        }
    }

    private static void styleToggleGroupChildren(@NonNull MaterialButtonToggleGroup group) {
        Context ctx = group.getContext();
        boolean night = ThemeManager.isNightMode(ctx);
        boolean reduced = isReducedTransparency(ctx);
        int accent = ThemeManager.resolveAccentColor(ctx);
        int textPrimary = ContextCompat.getColor(ctx, R.color.glass_text_primary);
        int textSecondary = ContextCompat.getColor(ctx, R.color.glass_text_secondary);
        int baseFill = ContextCompat.getColor(ctx,
                reduced ? R.color.glass_surface_fallback : R.color.glass_capsule);
        int ghostFill = ContextCompat.getColor(ctx,
                reduced ? R.color.glass_surface_fallback : R.color.glass_btn_ghost_fill);

        int count = group.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = group.getChildAt(i);
            if (!(child instanceof MaterialButton mb)) continue;
            boolean checked = mb.isChecked();

            int fillColor;
            int strokeStart;
            int strokeMid;
            int strokeEnd;
            int textColor;

            if (checked) {
                int tintAlpha = night ? (reduced ? 56 : 74) : (reduced ? 30 : 44);
                fillColor = ColorUtils.compositeColors(
                        ColorUtils.setAlphaComponent(accent, tintAlpha), baseFill);
                strokeStart = night ? ColorUtils.setAlphaComponent(accent, 180) : 0xE6FFFFFF;
                strokeMid = ColorUtils.setAlphaComponent(accent, night ? 96 : 80);
                strokeEnd = ColorUtils.setAlphaComponent(accent, night ? 156 : 148);
                textColor = accent;
            } else {
                fillColor = ghostFill;
                strokeStart = ContextCompat.getColor(ctx, R.color.glass_stroke_start);
                strokeMid = ContextCompat.getColor(ctx, R.color.glass_stroke_mid);
                strokeEnd = ContextCompat.getColor(ctx, R.color.glass_btn_ghost_stroke);
                textColor = night ? textSecondary : textPrimary;
            }

            int strokePx = Math.max(1, Math.round(dpToPx(ctx, 1f)));
            int rippleColor = ColorUtils.setAlphaComponent(accent, night ? 52 : 36);
            mb.setBackgroundTintList(ColorStateList.valueOf(fillColor));
            mb.setStrokeColor(ColorStateList.valueOf(strokeEnd));
            mb.setStrokeWidth(strokePx);
            mb.setRippleColor(ColorStateList.valueOf(rippleColor));
            mb.setElevation(0f);
            mb.setStateListAnimator(null);
            mb.setAllCaps(false);
            mb.setTextColor(textColor);
            mb.setIconTint(ColorStateList.valueOf(textColor));
            mb.setTypeface(null, checked ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    /**
     * Styles standard {@link AlertDialog} action bar buttons (Positive / Negative / Neutral)
     * with Liquid Glass capsules. Safe to call after {@code dialog.show()}.
     */
    public static void styleAlertDialogButtons(@Nullable AlertDialog dialog) {
        if (dialog == null) return;
        styleSingleDialogButton(dialog.getButton(DialogInterface.BUTTON_POSITIVE), ButtonVariant.PRIMARY);
        styleSingleDialogButton(dialog.getButton(DialogInterface.BUTTON_NEGATIVE), ButtonVariant.SECONDARY);
        styleSingleDialogButton(dialog.getButton(DialogInterface.BUTTON_NEUTRAL), ButtonVariant.GHOST);
    }

    private static void styleSingleDialogButton(@Nullable Button btn, @NonNull ButtonVariant variant) {
        if (btn == null || btn.getVisibility() != View.VISIBLE) return;
        Context ctx = btn.getContext();
        int padH = Math.round(dpToPx(ctx, 16f));
        int padV = Math.round(dpToPx(ctx, 10f));
        btn.setPadding(padH, padV, padH, padV);
        btn.setMinHeight(Math.round(dpToPx(ctx, 42f)));
        ViewGroup.LayoutParams lp = btn.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams mlp) {
            int margin = Math.round(dpToPx(ctx, 4f));
            mlp.setMarginStart(margin);
            mlp.setMarginEnd(margin);
            btn.setLayoutParams(mlp);
        }
        applyGlassButton(btn, variant);
    }

    @NonNull
    private static Drawable createGlassRippleDrawable(
            @NonNull Context ctx,
            float cornerRadiusDp,
            boolean oval,
            int fillColor,
            int strokeStart,
            int strokeMid,
            int strokeEnd,
            int rippleColor) {
        float cornerPx = dpToPx(ctx, cornerRadiusDp);
        float strokePx = dpToPx(ctx, 1f);

        SpecularGlassDrawable content = new SpecularGlassDrawable(
                fillColor, cornerPx, strokePx, strokeStart, strokeMid, strokeEnd, oval
        );
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(oval ? GradientDrawable.OVAL : GradientDrawable.RECTANGLE);
        if (!oval) {
            mask.setCornerRadius(cornerPx);
        }
        mask.setColor(Color.WHITE);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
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
        private final boolean oval;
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
            this(fillColor, cornerPx, strokePx, strokeStart, strokeMid, strokeEnd, false);
        }

        SpecularGlassDrawable(
                int fillColor,
                float cornerPx,
                float strokePx,
                int strokeStart,
                int strokeMid,
                int strokeEnd,
                boolean oval) {
            setShape(oval ? OVAL : RECTANGLE);
            setColor(fillColor);
            if (!oval) {
                setCornerRadius(cornerPx);
            }
            this.cornerPx = cornerPx;
            this.strokePx = strokePx;
            this.strokeStart = strokeStart;
            this.strokeMid = strokeMid;
            this.strokeEnd = strokeEnd;
            this.oval = oval;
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
            if (oval) {
                canvas.drawOval(strokeRect, strokePaint);
            } else {
                float maxRadius = Math.min(strokeRect.width(), strokeRect.height()) * 0.5f;
                float r = Math.min(maxRadius, Math.max(0f, cornerPx - half));
                canvas.drawRoundRect(strokeRect, r, r, strokePaint);
            }
        }
    }
}
