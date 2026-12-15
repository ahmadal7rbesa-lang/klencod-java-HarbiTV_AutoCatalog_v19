package com.harbitv.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class PosterLoader {

    private static final int CACHE_KB = 4096;
    private static final LruCache<String, Bitmap> memCache = new LruCache<String, Bitmap>(CACHE_KB) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount() / 1024;
        }
    };

    private static final ExecutorService pool = Executors.newFixedThreadPool(3);
    private static final Handler main = new Handler(Looper.getMainLooper());

    private PosterLoader() {}

    public static void load(ImageView view, String url, String fallbackTitle, String category) {
        if (view == null) return;
        String safeUrl = url != null ? url.trim() : "";
        String cacheKey = safeUrl.isEmpty() ? ("gen_" + category + "_" + fallbackTitle) : safeUrl;

        view.setTag(cacheKey);
        Bitmap cached = memCache.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            view.setImageBitmap(cached);
            return;
        }

        Bitmap placeholder = createStyledPoster(fallbackTitle, category);
        view.setImageBitmap(placeholder);

        if (safeUrl.isEmpty()) {
            memCache.put(cacheKey, placeholder);
            return;
        }

        pool.execute(() -> {
            Bitmap downloaded = fetchBitmap(safeUrl);
            Bitmap chosen = downloaded != null ? downloaded : placeholder;
            memCache.put(cacheKey, chosen);
            main.post(() -> {
                if (cacheKey.equals(view.getTag())) {
                    view.setImageBitmap(chosen);
                }
            });
        });
    }

    private static Bitmap fetchBitmap(String urlStr) {
        HttpURLConnection conn = null;
        InputStream in = null;
        try {
            URL u = new URL(urlStr);
            conn = (HttpURLConnection) u.openConnection();
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setRequestProperty("User-Agent", "HarbiTVLite/1.0");
            if (conn.getResponseCode() != 200) return null;
            in = conn.getInputStream();

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(in, null, opts);
            in.close();

            int reqW = 240;
            int reqH = 160;
            int sample = 1;
            while ((opts.outWidth / sample) > reqW * 2 || (opts.outHeight / sample) > reqH * 2) {
                sample *= 2;
            }

            conn.disconnect();
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setRequestProperty("User-Agent", "HarbiTVLite/1.0");
            in = conn.getInputStream();

            BitmapFactory.Options decOpts = new BitmapFactory.Options();
            decOpts.inSampleSize = Math.max(1, sample);
            decOpts.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap bm = BitmapFactory.decodeStream(in, null, decOpts);
            if (bm == null) return null;
            return Bitmap.createScaledBitmap(bm, reqW, reqH, true);
        } catch (Exception e) {
            return null;
        } finally {
            try {
                if (in != null) in.close();
            } catch (Exception ignored) {}
            if (conn != null) conn.disconnect();
        }
    }

    private static Bitmap createStyledPoster(String title, String category) {
        int w = 240;
        int h = 160;
        Bitmap bm = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        Canvas c = new Canvas(bm);

        int bg = Color.parseColor("#162136");
        int accent = Color.parseColor("#F5B82E");
        if ("أنمي".equals(category)) {
            bg = Color.parseColor("#1B1734");
            accent = Color.parseColor("#60A5FA");
        } else if ("مسلسل".equals(category)) {
            bg = Color.parseColor("#122624");
            accent = Color.parseColor("#34D399");
        }
        c.drawColor(bg);

        Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        accentPaint.setColor(accent);
        accentPaint.setStyle(Paint.Style.FILL);
        c.drawRect(0, 0, w, 8, accentPaint);

        Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        titlePaint.setColor(Color.WHITE);
        titlePaint.setTextSize(18f);
        titlePaint.setTextAlign(Paint.Align.CENTER);

        String shortTitle = (title != null && !title.isEmpty()) ? title : "حربي TV";
        if (shortTitle.length() > 18) {
            shortTitle = shortTitle.substring(0, 18) + "...";
        }
        c.drawText(shortTitle, w / 2f, h / 2f + 4f, titlePaint);

        Paint catPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        catPaint.setColor(accent);
        catPaint.setTextSize(13f);
        catPaint.setTextAlign(Paint.Align.CENTER);
        c.drawText(category != null ? category : "محتوى", w / 2f, h - 20f, catPaint);

        return bm;
    }
}
