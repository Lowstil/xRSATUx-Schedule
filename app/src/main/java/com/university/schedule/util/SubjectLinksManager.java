package com.university.schedule.util;

import android.content.Context;
import android.content.SharedPreferences;

import com.university.schedule.logic.SubjectHubHelper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Хранилище полезных ссылок по предметам (Чат предмета / СДО / Материалы и др.)
 * с ключом {@code semesterId + profile + subjectName} в SharedPreferences
 * и методами {@link #exportAll()} / {@link #replaceAll(Map)} для резервного копирования.
 */
public class SubjectLinksManager {

    private static final String PREF_SUBJECT_LINKS_JSON = "subject_links_json_v1";

    public static final class SubjectLink {
        public final String id;
        public final String title;
        public final String url;

        public SubjectLink(String id, String title, String url) {
            this.id = (id != null && !id.trim().isEmpty()) ? id.trim() : UUID.randomUUID().toString();
            this.title = title != null ? title.trim() : "";
            this.url = url != null ? url.trim() : "";
        }
    }

    private final SharedPreferences prefs;

    public SubjectLinksManager(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static String buildBucketKey(String semesterId, String profile, String subjectName) {
        String sem = semesterId != null ? semesterId.trim().toLowerCase(Locale.ROOT) : "fall";
        String prof = profile != null ? profile.trim().toLowerCase(Locale.ROOT) : "";
        String subj = subjectName != null ? subjectName.trim().toLowerCase(Locale.ROOT) : "";
        return sem + "|" + prof + "|" + subj;
    }

    public synchronized List<SubjectLink> getLinks(String semesterId, String profile, String subjectName) {
        if (subjectName == null || subjectName.trim().isEmpty()) {
            return Collections.emptyList();
        }
        Map<String, List<SubjectLink>> all = loadAllInternal();
        String key = buildBucketKey(semesterId, profile, subjectName);
        List<SubjectLink> list = all.get(key);
        return list != null ? new ArrayList<>(list) : new ArrayList<>();
    }

    public synchronized SubjectLink addLink(
            String semesterId,
            String profile,
            String subjectName,
            String title,
            String rawUrl
    ) {
        if (subjectName == null || subjectName.trim().isEmpty()) {
            return null;
        }
        String normalizedUrl = SubjectHubHelper.normalizeUrl(rawUrl);
        if (normalizedUrl == null) {
            return null;
        }
        String cleanTitle = (title != null && !title.trim().isEmpty())
                ? title.trim()
                : SubjectHubHelper.extractHostLabel(normalizedUrl);

        Map<String, List<SubjectLink>> all = loadAllInternal();
        String key = buildBucketKey(semesterId, profile, subjectName);
        List<SubjectLink> bucket = all.computeIfAbsent(key, k -> new ArrayList<>());
        SubjectLink link = new SubjectLink(UUID.randomUUID().toString(), cleanTitle, normalizedUrl);
        bucket.add(link);
        saveAllInternal(all);
        return link;
    }

    public synchronized boolean removeLink(
            String semesterId,
            String profile,
            String subjectName,
            String linkId
    ) {
        if (subjectName == null || linkId == null || linkId.trim().isEmpty()) {
            return false;
        }
        Map<String, List<SubjectLink>> all = loadAllInternal();
        String key = buildBucketKey(semesterId, profile, subjectName);
        List<SubjectLink> bucket = all.get(key);
        if (bucket == null || bucket.isEmpty()) {
            return false;
        }
        boolean removed = bucket.removeIf(l -> linkId.equals(l.id));
        if (removed) {
            if (bucket.isEmpty()) {
                all.remove(key);
            }
            saveAllInternal(all);
        }
        return removed;
    }

    /** Экспортирует все ссылки всех предметов для бэкапа. */
    public synchronized Map<String, List<SubjectLink>> exportAll() {
        Map<String, List<SubjectLink>> raw = loadAllInternal();
        Map<String, List<SubjectLink>> copy = new LinkedHashMap<>();
        for (Map.Entry<String, List<SubjectLink>> e : raw.entrySet()) {
            if (e.getKey() != null && e.getValue() != null && !e.getValue().isEmpty()) {
                copy.put(e.getKey(), new ArrayList<>(e.getValue()));
            }
        }
        return copy;
    }

    /** Полностью заменяет сохранённые ссылки (при восстановлении бэкапа). */
    public synchronized void replaceAll(Map<String, List<SubjectLink>> allLinks) {
        Map<String, List<SubjectLink>> clean = new LinkedHashMap<>();
        if (allLinks != null) {
            for (Map.Entry<String, List<SubjectLink>> e : allLinks.entrySet()) {
                String key = e.getKey();
                List<SubjectLink> items = e.getValue();
                if (key == null || key.trim().isEmpty() || items == null || items.isEmpty()) continue;
                List<SubjectLink> valid = new ArrayList<>();
                for (SubjectLink item : items) {
                    if (item == null) continue;
                    String normalized = SubjectHubHelper.normalizeUrl(item.url);
                    if (normalized == null) continue;
                    String title = (item.title != null && !item.title.trim().isEmpty())
                            ? item.title.trim()
                            : SubjectHubHelper.extractHostLabel(normalized);
                    valid.add(new SubjectLink(item.id, title, normalized));
                }
                if (!valid.isEmpty()) {
                    clean.put(key.trim(), valid);
                }
            }
        }
        saveAllInternal(clean);
    }

    private Map<String, List<SubjectLink>> loadAllInternal() {
        String raw = prefs.getString(PREF_SUBJECT_LINKS_JSON, null);
        return deserializeMap(raw);
    }

    private void saveAllInternal(Map<String, List<SubjectLink>> data) {
        String json = serializeMap(data);
        prefs.edit().putString(PREF_SUBJECT_LINKS_JSON, json).apply();
    }

    public static String serializeMap(Map<String, List<SubjectLink>> data) {
        JSONObject root = new JSONObject();
        if (data != null) {
            for (Map.Entry<String, List<SubjectLink>> e : data.entrySet()) {
                String key = e.getKey();
                List<SubjectLink> list = e.getValue();
                if (key == null || key.isEmpty() || list == null || list.isEmpty()) continue;
                JSONArray arr = new JSONArray();
                for (SubjectLink link : list) {
                    if (link == null || link.url == null || link.url.isEmpty()) continue;
                    try {
                        JSONObject obj = new JSONObject();
                        obj.put("id", link.id);
                        obj.put("title", link.title);
                        obj.put("url", link.url);
                        arr.put(obj);
                    } catch (Exception ignored) {
                    }
                }
                if (arr.length() > 0) {
                    try {
                        root.put(key, arr);
                    } catch (Exception ignored) {
                    }
                }
            }
        }
        return root.toString();
    }

    public static Map<String, List<SubjectLink>> deserializeMap(String rawJson) {
        Map<String, List<SubjectLink>> result = new LinkedHashMap<>();
        if (rawJson == null || rawJson.trim().isEmpty()) {
            return result;
        }
        try {
            JSONObject root = new JSONObject(rawJson);
            Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                JSONArray arr = root.optJSONArray(key);
                if (arr == null) continue;
                List<SubjectLink> list = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject obj = arr.optJSONObject(i);
                    if (obj == null) continue;
                    String url = obj.optString("url", "").trim();
                    if (url.isEmpty()) continue;
                    String id = obj.optString("id", "");
                    String title = obj.optString("title", "");
                    list.add(new SubjectLink(id, title, url));
                }
                if (!list.isEmpty()) {
                    result.put(key, list);
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }
}
