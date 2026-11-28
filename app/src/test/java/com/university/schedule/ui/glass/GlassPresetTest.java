package com.university.schedule.ui.glass;

import com.university.schedule.util.ThemeManager;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for {@link GlassPreset} and {@link ThemeManager} palette/dynamic-color resolution.
 */
public class GlassPresetTest {

    @Test
    public void fromId_resolvesAllFivePresetsAndFallsBackToDefault() {
        assertEquals(GlassPreset.DEFAULT, GlassPreset.fromId("default"));
        assertEquals(GlassPreset.EMERALD, GlassPreset.fromId("emerald"));
        assertEquals(GlassPreset.NEON, GlassPreset.fromId("neon"));
        assertEquals(GlassPreset.SUNSET, GlassPreset.fromId("sunset"));
        assertEquals(GlassPreset.MONOCHROME, GlassPreset.fromId("monochrome"));

        // Case-insensitive & whitespace tolerant
        assertEquals(GlassPreset.EMERALD, GlassPreset.fromId("  EMERALD "));
        assertEquals(GlassPreset.SUNSET, GlassPreset.fromId("Sunset"));

        // Unknown / empty / null fallback
        assertEquals(GlassPreset.DEFAULT, GlassPreset.fromId(null));
        assertEquals(GlassPreset.DEFAULT, GlassPreset.fromId(""));
        assertEquals(GlassPreset.DEFAULT, GlassPreset.fromId("unknown_preset"));
    }

    @Test
    public void allPresets_haveUniqueIdsDistinctLightDarkPalettesAndOpaqueColors() {
        Set<String> ids = new HashSet<>();
        assertEquals(5, GlassPreset.values().length);

        for (GlassPreset preset : GlassPreset.values()) {
            assertTrue("Duplicate preset id: " + preset.id, ids.add(preset.id));
            assertNotNull(preset.displayName);
            assertTrue(!preset.displayName.isEmpty());

            GlassPreset.Palette light = preset.getPalette(false);
            GlassPreset.Palette dark = preset.getPalette(true);
            assertNotNull(light);
            assertNotNull(dark);

            // Light base must be brighter than dark base
            assertTrue("Light base should be bright for " + preset.id,
                    relativeLuminance(light.baseColor) > 0.70);
            assertTrue("Dark base should be deep dark for " + preset.id,
                    relativeLuminance(dark.baseColor) < 0.05);

            // Light and dark accents must be distinct
            assertNotEquals(light.accentColor, dark.accentColor);

            // All palette colors must be fully opaque (alpha == 0xFF)
            assertOpaque(light.baseColor);
            assertOpaque(light.blob1Color);
            assertOpaque(light.blob2Color);
            assertOpaque(light.blob3Color);
            assertOpaque(light.warmColor);
            assertOpaque(light.accentColor);

            assertOpaque(dark.baseColor);
            assertOpaque(dark.blob1Color);
            assertOpaque(dark.blob2Color);
            assertOpaque(dark.blob3Color);
            assertOpaque(dark.warmColor);
            assertOpaque(dark.accentColor);
        }
    }

    @Test
    public void lightTheme_textAndAccentsMeetWcagContrastOnMilkyGlassSurface() {
        // Composite milky glass surface (#D9FFFFFF) over Daylight Frost base (#EEF3FA)
        int lightSurface = compositeOverOpaque(0xD9FFFFFF, GlassPreset.DEFAULT.light.baseColor);
        int textPrimary = 0xFF0F172A;
        int textSecondary = 0xFF475569;

        double primaryRatio = contrastRatio(textPrimary, lightSurface);
        double secondaryRatio = contrastRatio(textSecondary, lightSurface);

        assertTrue("Light primary text contrast should be >= 7:1, got " + primaryRatio,
                primaryRatio >= 7.0);
        assertTrue("Light secondary text contrast should be >= 4.5:1, got " + secondaryRatio,
                secondaryRatio >= 4.5);

        // Every preset's light accent must be at least 4.5:1 legible on light glass card
        for (GlassPreset preset : GlassPreset.values()) {
            int presetSurface = compositeOverOpaque(0xD9FFFFFF, preset.light.baseColor);
            double accentRatio = contrastRatio(preset.light.accentColor, presetSurface);
            assertTrue("Preset " + preset.id + " light accent contrast should be >= 4.5:1, got " + accentRatio,
                    accentRatio >= 4.5);
        }
    }

    @Test
    public void buildDynamicPalette_producesAiryLightAndDeepDarkPalettes() {
        // Sample Material You tonal colors (e.g. blue-teal wallpaper)
        int a1_50 = 0xFFECF3FE;
        int a1_100 = 0xFFD2E3FC;
        int a1_200 = 0xFFAECbfa;
        int a1_600 = 0xFF1A73E8;
        int a1_800 = 0xFF185ABC;
        int a2_100 = 0xFFD6E4F0;
        int a2_800 = 0xFF284B63;
        int a3_100 = 0xFFE6DFF5;
        int a3_800 = 0xFF4B3B73;
        int n1_50 = 0xFFF8F9FA;
        int n1_900 = 0xFF1F1F1F;

        GlassPreset.Palette light = ThemeManager.buildDynamicPalette(
                a1_50, a1_100, a1_200, a1_600, a1_800,
                a2_100, a2_800, a3_100, a3_800,
                n1_50, n1_900, false
        );
        GlassPreset.Palette dark = ThemeManager.buildDynamicPalette(
                a1_50, a1_100, a1_200, a1_600, a1_800,
                a2_100, a2_800, a3_100, a3_800,
                n1_50, n1_900, true
        );

        assertEquals(a1_600, light.accentColor);
        assertEquals(a1_200, dark.accentColor);
        assertTrue("Dynamic light base should be bright", relativeLuminance(light.baseColor) > 0.80);
        assertTrue("Dynamic dark base should be deep dark", relativeLuminance(dark.baseColor) < 0.05);
    }

    @Test
    public void resolvePaletteForState_respectsDynamicSupportAndToggle() {
        GlassPreset.Palette dynamic = new GlassPreset.Palette(
                0xFF111111, 0xFF222222, 0xFF333333, 0xFF444444, 0xFF555555, 0xFF66AAFF
        );

        // Dynamic supported + enabled -> returns dynamic palette
        assertSame(dynamic, ThemeManager.resolvePaletteForState("sunset", true, true, true, dynamic));

        // Dynamic enabled on API 26-30 (not supported) -> falls back to selected preset
        assertSame(GlassPreset.SUNSET.dark,
                ThemeManager.resolvePaletteForState("sunset", true, true, false, dynamic));

        // Dynamic supported but disabled -> returns selected preset
        assertSame(GlassPreset.EMERALD.light,
                ThemeManager.resolvePaletteForState("emerald", false, false, true, dynamic));

        // Unknown preset id -> falls back to DEFAULT
        assertSame(GlassPreset.DEFAULT.light,
                ThemeManager.resolvePaletteForState("nonexistent", false, false, true, dynamic));
    }

    private static void assertOpaque(int argb) {
        assertEquals(0xFF, (argb >>> 24) & 0xFF);
    }

    private static int compositeOverOpaque(int fgArgb, int bgRgb) {
        float a = ((fgArgb >>> 24) & 0xFF) / 255f;
        float inv = 1f - a;
        int r = Math.round(((fgArgb >> 16) & 0xFF) * a + ((bgRgb >> 16) & 0xFF) * inv);
        int g = Math.round(((fgArgb >> 8) & 0xFF) * a + ((bgRgb >> 8) & 0xFF) * inv);
        int b = Math.round((fgArgb & 0xFF) * a + (bgRgb & 0xFF) * inv);
        return (0xFF << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    private static double relativeLuminance(int argb) {
        double r = linearize(((argb >> 16) & 0xFF) / 255.0);
        double g = linearize(((argb >> 8) & 0xFF) / 255.0);
        double b = linearize((argb & 0xFF) / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double linearize(double c) {
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double contrastRatio(int fg, int bg) {
        double l1 = relativeLuminance(fg);
        double l2 = relativeLuminance(bg);
        double lighter = Math.max(l1, l2);
        double darker = Math.min(l1, l2);
        return (lighter + 0.05) / (darker + 0.05);
    }
}
