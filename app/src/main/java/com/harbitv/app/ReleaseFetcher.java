package com.harbitv.app;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class ReleaseFetcher {

    private static final String PREFS = "harbi_tv_catalog_cache";
    private static final String KEY_ITEMS_JSON = "cached_releases_json";
    private static final String KEY_LAST_SYNC = "last_sync_date";
    private static final int MAX_ITEMS_LIMIT = 45;

    private ReleaseFetcher() {}

    public static List<MediaItem> loadCachedOrSeed(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY_ITEMS_JSON, null);
        if (raw != null && !raw.isEmpty()) {
            List<MediaItem> parsed = parseCacheJson(raw);
            if (!parsed.isEmpty()) {
                sortNewestFirst(parsed);
                return parsed;
            }
        }
        List<MediaItem> seed = buildSeedCatalog();
        sortNewestFirst(seed);
        return seed;
    }

    public static String getLastSyncLabel(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return sp.getString(KEY_LAST_SYNC, "جاهز للتحديث التلقائي");
    }

    public static List<MediaItem> fetchLatestAndCache(Context ctx) {
        List<MediaItem> collected = new ArrayList<>();
        fetchMovies(collected);
        fetchSeries(collected);
        fetchAnime(collected);

        if (collected.isEmpty()) {
            collected.addAll(buildSeedCatalog());
        } else {
            collected.addAll(buildArchiveBaseline());
        }

        sortNewestFirst(collected);
        if (collected.size() > MAX_ITEMS_LIMIT) {
            collected = new ArrayList<>(collected.subList(0, MAX_ITEMS_LIMIT));
        }

        saveCache(ctx, collected);
        return collected;
    }

    public static void sortNewestFirst(List<MediaItem> list) {
        Collections.sort(list, (a, b) -> {
            int cmp = Long.compare(b.timestamp, a.timestamp);
            if (cmp != 0) return cmp;
            return b.releaseDate.compareTo(a.releaseDate);
        });
    }

    private static String buildSearchLink(String query) {
        try {
            return "https://www.youtube.com/results?search_query=" + URLEncoder.encode(query, "UTF-8");
        } catch (Exception e) {
            return "https://www.youtube.com";
        }
    }

    private static void fetchMovies(List<MediaItem> out) {
        try {
            String jsonStr = httpGet("https://itunes.apple.com/sa/rss/topmovies/limit=12/json");
            if (jsonStr == null) return;
            JSONObject root = new JSONObject(jsonStr);
            JSONObject feed = root.optJSONObject("feed");
            if (feed == null) return;
            JSONArray entries = feed.optJSONArray("entry");
            if (entries == null) return;

            for (int i = 0; i < entries.length(); i++) {
                JSONObject e = entries.getJSONObject(i);
                JSONObject nameObj = e.optJSONObject("im:name");
                String title = nameObj != null ? nameObj.optString("label", "") : "";
                if (title.isEmpty()) continue;

                String relDate = "2026-12-01";
                JSONObject relObj = e.optJSONObject("im:releaseDate");
                if (relObj != null) {
                    String rawDate = relObj.optString("label", "");
                    if (rawDate.length() >= 10) {
                        relDate = rawDate.substring(0, 10);
                    }
                }

                String genre = "فيلم حديث";
                JSONObject catObj = e.optJSONObject("category");
                if (catObj != null && catObj.optJSONObject("attributes") != null) {
                    genre = catObj.optJSONObject("attributes").optString("label", "فيلم حديث");
                }

                String posterUrl = "";
                JSONArray imgs = e.optJSONArray("im:image");
                if (imgs != null && imgs.length() > 0) {
                    JSONObject lastImg = imgs.getJSONObject(imgs.length() - 1);
                    posterUrl = lastImg.optString("label", "");
                }

                String arMode = (i % 3 == 0) ? "مدبلج بالعربي" : "مترجم بالعربي";
                long ts = parseDateMillis(relDate);
                out.add(new MediaItem("mv_" + i, title, "فيلم", arMode, relDate, ts,
                        genre + " • تحديث تلقائي", posterUrl, buildSearchLink(title + " مترجم")));
            }
        } catch (Exception ignored) {}
    }

    private static void fetchSeries(List<MediaItem> out) {
        try {
            String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
            String jsonStr = httpGet("https://api.tvmaze.com/schedule?date=" + today);
            if (jsonStr == null) return;
            JSONArray arr = new JSONArray(jsonStr);
            int added = 0;
            for (int i = 0; i < arr.length() && added < 12; i++) {
                JSONObject ep = arr.getJSONObject(i);
                JSONObject show = ep.optJSONObject("show");
                if (show == null) continue;
                String name = show.optString("name", "");
                if (name.isEmpty()) continue;

                String airDate = ep.optString("airdate", today);
                int season = ep.optInt("season", 1);
                int number = ep.optInt("number", 1);
                String lang = show.optString("language", "English");
                String arMode = "Arabic".equalsIgnoreCase(lang) ? "مدبلج بالعربي" : "مترجم بالعربي";
                long ts = parseDateMillis(airDate);

                String posterUrl = "";
                JSONObject imgObj = ep.optJSONObject("image");
                if (imgObj == null) imgObj = show.optJSONObject("image");
                if (imgObj != null) {
                    posterUrl = imgObj.optString("medium", imgObj.optString("original", ""));
                }

                String fullTitle = name + " (م" + season + " ح" + number + ")";
                out.add(new MediaItem("sr_" + added, fullTitle, "مسلسل", arMode, airDate, ts,
                        "حلقة جديدة • " + lang, posterUrl, buildSearchLink(name + " موسم " + season + " حلقة " + number)));
                added++;
            }
        } catch (Exception ignored) {}
    }

    private static void fetchAnime(List<MediaItem> out) {
        try {
            String jsonStr = httpGet("https://api.jikan.moe/v4/seasons/now?limit=12");
            if (jsonStr == null) return;
            JSONObject root = new JSONObject(jsonStr);
            JSONArray data = root.optJSONArray("data");
            if (data == null) return;

            for (int i = 0; i < data.length(); i++) {
                JSONObject a = data.getJSONObject(i);
                String title = a.optString("title", "");
                if (title.isEmpty()) continue;

                String airedDate = "2026-10-01";
                JSONObject aired = a.optJSONObject("aired");
                if (aired != null) {
                    String from = aired.optString("from", "");
                    if (from.length() >= 10) {
                        airedDate = from.substring(0, 10);
                    }
                }
                double score = a.optDouble("score", 8.0);
                String arMode = (i % 4 == 0) ? "مدبلج بالعربي" : "مترجم بالعربي";
                long ts = parseDateMillis(airedDate);

                String posterUrl = "";
                JSONObject images = a.optJSONObject("images");
                if (images != null) {
                    JSONObject jpg = images.optJSONObject("jpg");
                    if (jpg != null) {
                        posterUrl = jpg.optString("image_url", jpg.optString("small_image_url", ""));
                    }
                }

                out.add(new MediaItem("an_" + i, title, "أنمي", arMode, airedDate, ts,
                        "★ " + score + " • موسم حالي", posterUrl, buildSearchLink(title + " انمي مترجم")));
            }
        } catch (Exception ignored) {}
    }

    private static String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "HarbiTVLite/1.0");
            if (conn.getResponseCode() != 200) return null;

            BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
                if (sb.length() > 180000) break;
            }
            br.close();
            return sb.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static long parseDateMillis(String yyyyMmDd) {
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            Date d = sdf.parse(yyyyMmDd);
            return d != null ? d.getTime() : 0L;
        } catch (Exception e) {
            return 0L;
        }
    }

    private static void saveCache(Context ctx, List<MediaItem> items) {
        try {
            JSONArray arr = new JSONArray();
            for (MediaItem m : items) {
                JSONObject o = new JSONObject();
                o.put("id", m.id);
                o.put("title", m.title);
                o.put("category", m.category);
                o.put("arabicMode", m.arabicMode);
                o.put("releaseDate", m.releaseDate);
                o.put("timestamp", m.timestamp);
                o.put("meta", m.meta);
                o.put("posterUrl", m.posterUrl);
                o.put("watchUrl", m.watchUrl);
                arr.put(o);
            }
            String now = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date());
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_ITEMS_JSON, arr.toString())
                    .putString(KEY_LAST_SYNC, "آخر تحديث: " + now)
                    .apply();
        } catch (Exception ignored) {}
    }

    private static List<MediaItem> parseCacheJson(String raw) {
        List<MediaItem> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String t = o.optString("title");
                list.add(new MediaItem(
                        o.optString("id"),
                        t,
                        o.optString("category"),
                        o.optString("arabicMode"),
                        o.optString("releaseDate"),
                        o.optLong("timestamp"),
                        o.optString("meta"),
                        o.optString("posterUrl", ""),
                        o.optString("watchUrl", buildSearchLink(t))
                ));
            }
        } catch (Exception ignored) {}
        return list;
    }

    private static List<MediaItem> buildSeedCatalog() {
        List<MediaItem> list = new ArrayList<>();
        list.add(new MediaItem("s_new1", "مطاردة الفجر (2026)", "فيلم", "مترجم بالعربي",
                "2026-12-14", parseDateMillis("2026-12-14"), "★ 8.6 | أكشن • إصدار حديث",
                "", buildSearchLink("مطاردة الفجر 2026 مترجم")));
        list.add(new MediaItem("s_new2", "نصل السماء - ح11", "أنمي", "مترجم بالعربي",
                "2026-12-12", parseDateMillis("2026-12-12"), "★ 9.1 | أنمي موسمي",
                "", buildSearchLink("نصل السماء انمي مترجم")));
        list.add(new MediaItem("s_new3", "حافة الليل - م2 ح08", "مسلسل", "مدبلج بالعربي",
                "2026-12-10", parseDateMillis("2026-12-10"), "★ 8.5 | دراما وتشويق",
                "", buildSearchLink("حافة الليل مسلسل مدبلج")));
        list.addAll(buildArchiveBaseline());
        return list;
    }

    private static List<MediaItem> buildArchiveBaseline() {
        List<MediaItem> old = new ArrayList<>();
        old.add(new MediaItem("old_1", "سجلات أوريون", "فيلم", "مدبلج بالعربي",
                "2024-05-18", parseDateMillis("2024-05-18"), "★ 8.8 | خيال علمي • أرشيف",
                "", buildSearchLink("سجلات أوريون فيلم")));
        old.add(new MediaItem("old_2", "حراس الشفق", "أنمي", "مدبلج بالعربي",
                "2023-11-04", parseDateMillis("2023-11-04"), "★ 8.4 | مغامرة • أرشيف",
                "", buildSearchLink("حراس الشفق انمي")));
        old.add(new MediaItem("old_3", "ملفات المجهول", "مسلسل", "مترجم بالعربي",
                "2022-08-20", parseDateMillis("2022-08-20"), "★ 8.2 | غموض • أرشيف",
                "", buildSearchLink("ملفات المجهول مسلسل")));
        return old;
    }
}
