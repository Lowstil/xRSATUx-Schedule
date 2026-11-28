package com.university.schedule.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AppUpdateManagerTest {

    @Test
    public void isNewerVersion_basicAndPrefix() {
        assertTrue(AppUpdateManager.isNewerVersion("3.4", "v3.5"));
        assertTrue(AppUpdateManager.isNewerVersion("v3.4", "3.5"));
        assertTrue(AppUpdateManager.isNewerVersion("3.4", "V3.5.0"));
        assertTrue(AppUpdateManager.isNewerVersion("3.5", "3.5.1"));
        assertFalse(AppUpdateManager.isNewerVersion("3.5.1", "v3.5"));
        assertFalse(AppUpdateManager.isNewerVersion("3.5", "3.4"));
    }

    @Test
    public void isNewerVersion_trailingZeroEquivalence() {
        assertFalse(AppUpdateManager.isNewerVersion("3.5", "3.5.0"));
        assertFalse(AppUpdateManager.isNewerVersion("3.5.0", "v3.5"));
        assertFalse(AppUpdateManager.isNewerVersion("3.5.0.0", "3.5"));
    }

    @Test
    public void isNewerVersion_numericMultiDigitSegments() {
        assertTrue(AppUpdateManager.isNewerVersion("3.4", "3.10"));
        assertFalse(AppUpdateManager.isNewerVersion("3.10", "3.4"));
        assertTrue(AppUpdateManager.isNewerVersion("3.9.9", "3.10.0"));
    }

    @Test
    public void isNewerVersion_prereleaseAndBuildMetadata() {
        assertTrue(AppUpdateManager.isNewerVersion("3.5.0-beta.1", "3.5.0"));
        assertFalse(AppUpdateManager.isNewerVersion("3.5.0", "3.5.0-beta.1"));
        assertTrue(AppUpdateManager.isNewerVersion("3.5.0-alpha.1", "3.5.0-beta.1"));
        assertTrue(AppUpdateManager.isNewerVersion("3.5.0-rc.2", "3.5.0-rc.10"));
        assertFalse(AppUpdateManager.isNewerVersion("3.5.0+build1", "3.5.0+build2"));
    }

    @Test
    public void isNewerVersion_malformedOrNullInputs() {
        assertFalse(AppUpdateManager.isNewerVersion(null, "3.5"));
        assertFalse(AppUpdateManager.isNewerVersion("3.4", null));
        assertFalse(AppUpdateManager.isNewerVersion("", "3.5"));
        assertFalse(AppUpdateManager.isNewerVersion("3.4", ""));
        assertFalse(AppUpdateManager.isNewerVersion("3.4", "v"));
        assertFalse(AppUpdateManager.isNewerVersion("3.4", "not-a-version"));
        assertFalse(AppUpdateManager.isNewerVersion("abc", "3.5"));
        assertFalse(AppUpdateManager.isNewerVersion("3.4", "3.5-"));
        assertFalse(AppUpdateManager.isNewerVersion("3.4", "3..5"));
    }

    @Test
    public void parseReleaseJson_extractsApkAssetAndMetadata() {
        String json = "{"
                + "\"tag_name\": \"v3.5\","
                + "\"name\": \"xRSATUx Schedule 3.5\","
                + "\"html_url\": \"https://github.com/Lowstil/xRSATUx-Schedule/releases/tag/v3.5\","
                + "\"body\": \"## Новое\\n- Встроенное обновление\\n- Онбординг\","
                + "\"assets\": ["
                + "  {\"name\": \"checksums.txt\", \"size\": 256, \"browser_download_url\": \"https://example.com/checksums.txt\"},"
                + "  {\"name\": \"xRSATUx-Schedule-v3.5.apk\", \"size\": 12582912, \"browser_download_url\": \"https://example.com/app-v3.5.apk\"}"
                + "]"
                + "}";

        AppUpdateManager.ReleaseInfo info = AppUpdateManager.parseReleaseJson(json);
        assertNotNull(info);
        assertEquals("v3.5", info.tagName);
        assertEquals("v3.5", info.getDisplayVersion());
        assertEquals("xRSATUx Schedule 3.5", info.releaseName);
        assertTrue(info.hasApkAsset());
        assertEquals("https://example.com/app-v3.5.apk", info.apkDownloadUrl);
        assertEquals("xRSATUx-Schedule-v3.5.apk", info.apkFileName);
        assertEquals(12582912L, info.apkSizeBytes);
        assertEquals("12.0 МБ", AppUpdateManager.formatFileSize(info.apkSizeBytes));
        assertEquals("Новое\n• Встроенное обновление\n• Онбординг", AppUpdateManager.formatChangelog(info.changelog));
    }

    @Test
    public void parseReleaseJson_withoutApkAsset() {
        String json = "{"
                + "\"tag_name\": \"3.5.1\","
                + "\"name\": \"Patch\","
                + "\"body\": \"Bug fixes\","
                + "\"assets\": []"
                + "}";

        AppUpdateManager.ReleaseInfo info = AppUpdateManager.parseReleaseJson(json);
        assertNotNull(info);
        assertEquals("3.5.1", info.tagName);
        assertEquals("v3.5.1", info.getDisplayVersion());
        assertFalse(info.hasApkAsset());
        assertEquals("", info.apkDownloadUrl);
    }

    @Test
    public void parseReleaseJson_malformedOrMissingTagReturnsNull() {
        assertNull(AppUpdateManager.parseReleaseJson(null));
        assertNull(AppUpdateManager.parseReleaseJson(""));
        assertNull(AppUpdateManager.parseReleaseJson("{invalid json"));
        assertNull(AppUpdateManager.parseReleaseJson("{\"name\": \"No tag\"}"));
    }

    @Test
    public void shouldAutoCheck_respects48HourWindow() {
        long now = 1_700_000_000_000L;
        assertTrue(AppUpdateManager.shouldAutoCheck(0L, now));
        assertFalse(AppUpdateManager.shouldAutoCheck(now - (47L * 3600L * 1000L), now));
        assertTrue(AppUpdateManager.shouldAutoCheck(now - (48L * 3600L * 1000L), now));
    }

    @Test
    public void isVersionSkipped_normalizesPrefixAndSemver() {
        assertTrue(AppUpdateManager.isVersionSkipped("v3.5", "3.5"));
        assertTrue(AppUpdateManager.isVersionSkipped("3.5", "v3.5.0"));
        assertFalse(AppUpdateManager.isVersionSkipped("v3.5", "v3.5.1"));
        assertFalse(AppUpdateManager.isVersionSkipped(null, "v3.5"));
    }
}
