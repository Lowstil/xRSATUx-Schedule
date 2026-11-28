package com.university.schedule.ui.glass;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Selectable Liquid Glass ambient backdrop presets with tuned Light and Dark palettes.
 */
public enum GlassPreset {

    DEFAULT(
            "default",
            "Стандарт",
            new Palette(
                    0xFFEEF3FA, // base: airy cool pearl mist
                    0xFFD4E5FC, // blob1: sky mist
                    0xFFE5DCF9, // blob2: soft lavender
                    0xFFC9EEF2, // blob3: frost aqua
                    0xFFF7E4D0, // warm: daylight apricot glow
                    0xFF2B50D8  // accent: crisp royal indigo
            ),
            new Palette(
                    0xFF0A0F1C, // base: deep midnight navy
                    0xFF1D2C5C, // blob1: deep indigo
                    0xFF2B1B4F, // blob2: royal violet
                    0xFF0F3B4D, // blob3: deep ocean teal
                    0xFF3F2519, // warm: subtle amber glow
                    0xFF6C8CFF  // accent: luminous periwinkle
            ),
            0xFF3B6EF5,
            0xFF7C5CFA
    ),

    EMERALD(
            "emerald",
            "Изумруд",
            new Palette(
                    0xFFEDF6F3, // base: cool mint pearl
                    0xFFC8EFE1, // blob1: jade frost
                    0xFFD4EAF7, // blob2: glacial blue
                    0xFFDBF2D7, // blob3: soft sage
                    0xFFF3E8CE, // warm: sunlit sand
                    0xFF047857  // accent: deep emerald
            ),
            new Palette(
                    0xFF071614, // base: deep pine obsidian
                    0xFF0E3E36, // blob1: emerald depths
                    0xFF123349, // blob2: abyssal teal
                    0xFF1B4530, // blob3: forest moss
                    0xFF3A2D18, // warm: warm bronze
                    0xFF34D399  // accent: luminous emerald
            ),
            0xFF059669,
            0xFF34D399
    ),

    NEON(
            "neon",
            "Неон",
            new Palette(
                    0xFFF3EFFB, // base: luminous lilac mist
                    0xFFDDD4FE, // blob1: soft electric violet
                    0xFFF6CFFB, // blob2: orchid mist
                    0xFFC6E8FB, // blob3: cyan frost
                    0xFFFDE0D0, // warm: peach highlight
                    0xFF6D28D9  // accent: vivid violet
            ),
            new Palette(
                    0xFF0D081B, // base: ultraviolet void
                    0xFF381970, // blob1: electric purple
                    0xFF561760, // blob2: neon magenta
                    0xFF0E3E69, // blob3: cyber cyan
                    0xFF4F1D3E, // warm: rose flare
                    0xFFA855F7  // accent: neon violet
            ),
            0xFF7C3AED,
            0xFFEC4899
    ),

    SUNSET(
            "sunset",
            "Закат",
            new Palette(
                    0xFFFAF2EE, // base: warm pearl dawn
                    0xFFFDE0CC, // blob1: soft apricot
                    0xFFF8D6E6, // blob2: rose quartz
                    0xFFFBEDC6, // blob3: champagne gold
                    0xFFF6CEB4, // warm: golden dusk
                    0xFFC2410C  // accent: burnt terracotta
            ),
            new Palette(
                    0xFF170D12, // base: velvet dusk
                    0xFF592423, // blob1: ember crimson
                    0xFF4A1A3C, // blob2: plum twilight
                    0xFF543216, // blob3: warm amber
                    0xFF662D1A, // warm: sunset glow
                    0xFFFB923C  // accent: luminous tangerine
            ),
            0xFFEA580C,
            0xFFF472B6
    ),

    MONOCHROME(
            "monochrome",
            "Монохром",
            new Palette(
                    0xFFF1F3F6, // base: alabaster cool mist
                    0xFFE1E5EC, // blob1: brushed silver
                    0xFFE9ECF2, // blob2: cloud platinum
                    0xFFD8DEE7, // blob3: soft slate frost
                    0xFFE8E4DE, // warm: warm limestone
                    0xFF334155  // accent: crisp charcoal slate
            ),
            new Palette(
                    0xFF0C0E13, // base: graphite obsidian
                    0xFF222733, // blob1: smoked steel
                    0xFF1A1F29, // blob2: dark slate
                    0xFF2B313E, // blob3: cool pewter
                    0xFF33302C, // warm: warm charcoal
                    0xFF94A3B8  // accent: brushed silver
            ),
            0xFF475569,
            0xFF94A3B8
    );

    /**
     * Immutable color bundle for {@link AmbientBackdropView} and accent harmonization.
     */
    public static final class Palette {
        public final int baseColor;
        public final int blob1Color;
        public final int blob2Color;
        public final int blob3Color;
        public final int warmColor;
        public final int accentColor;

        public Palette(
                int baseColor,
                int blob1Color,
                int blob2Color,
                int blob3Color,
                int warmColor,
                int accentColor) {
            this.baseColor = baseColor;
            this.blob1Color = blob1Color;
            this.blob2Color = blob2Color;
            this.blob3Color = blob3Color;
            this.warmColor = warmColor;
            this.accentColor = accentColor;
        }
    }

    public final String id;
    public final String displayName;
    public final Palette light;
    public final Palette dark;
    public final int swatchStart;
    public final int swatchEnd;

    GlassPreset(
            @NonNull String id,
            @NonNull String displayName,
            @NonNull Palette light,
            @NonNull Palette dark,
            int swatchStart,
            int swatchEnd) {
        this.id = id;
        this.displayName = displayName;
        this.light = light;
        this.dark = dark;
        this.swatchStart = swatchStart;
        this.swatchEnd = swatchEnd;
    }

    @NonNull
    public Palette getPalette(boolean isDark) {
        return isDark ? dark : light;
    }

    @NonNull
    public static GlassPreset fromId(@Nullable String id) {
        if (id == null || id.trim().isEmpty()) {
            return DEFAULT;
        }
        String normalized = id.trim().toLowerCase(Locale.ROOT);
        for (GlassPreset preset : values()) {
            if (preset.id.equals(normalized)) {
                return preset;
            }
        }
        return DEFAULT;
    }
}
