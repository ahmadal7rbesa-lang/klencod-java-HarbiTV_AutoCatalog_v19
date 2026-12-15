package com.harbitv.app;

import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private static final String PREFS = "harbi_tv_saved_v18";
    private static final String KEY_SAVED = "saved_ids";

    private LinearLayout sideMenu;
    private TextView tvBrandTitle, tvStatus, tvHeroTitle, tvHeroMeta, tvSec1, tvSec2;
    private ImageView ivHeroPoster;
    private Button btnMenuToggle, btnRefresh, btnPhoneText, btnApply, btnOpenItem, btnShowAll, btnSave;
    private LinearLayout boxPhoneInput;
    private EditText etInput;
    private RecyclerView rvRow1, rvRow2;

    private MediaAdapter adapter1, adapter2;
    private final List<MediaItem> catalog = new ArrayList<>();
    private MediaItem current;
    private SharedPreferences prefs;

    private final ExecutorService netExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean showAllMode = false;
    private boolean menuCollapsed = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        sideMenu = findViewById(R.id.sideMenu);
        tvBrandTitle = findViewById(R.id.tvBrandTitle);
        tvStatus = findViewById(R.id.tvStatus);
        tvHeroTitle = findViewById(R.id.tvHeroTitle);
        tvHeroMeta = findViewById(R.id.tvHeroMeta);
        tvSec1 = findViewById(R.id.tvSec1);
        tvSec2 = findViewById(R.id.tvSec2);
        ivHeroPoster = findViewById(R.id.ivHeroPoster);

        btnMenuToggle = findViewById(R.id.btnMenuToggle);
        btnRefresh = findViewById(R.id.btnRefresh);
        btnPhoneText = findViewById(R.id.btnPhoneText);
        btnApply = findViewById(R.id.btnApply);
        btnOpenItem = findViewById(R.id.btnOpenItem);
        btnShowAll = findViewById(R.id.btnShowAll);
        btnSave = findViewById(R.id.btnSave);

        boxPhoneInput = findViewById(R.id.boxPhoneInput);
        etInput = findViewById(R.id.etInput);

        rvRow1 = findViewById(R.id.rvRow1);
        rvRow2 = findViewById(R.id.rvRow2);

        setHorizontalMode();

        MediaAdapter.Listener selListener = new MediaAdapter.Listener() {
            @Override
            public void onSelect(MediaItem item) {
                setHero(item);
            }

            @Override
            public void onOpen(MediaItem item) {
                setHero(item);
                setMenuCollapsed(true);
                openItemDialog(item);
            }
        };

        adapter1 = new MediaAdapter(new ArrayList<>(), selListener);
        adapter2 = new MediaAdapter(new ArrayList<>(), selListener);

        rvRow1.setAdapter(adapter1);
        rvRow2.setAdapter(adapter2);

        catalog.clear();
        catalog.addAll(ReleaseFetcher.loadCachedOrSeed(this));
        renderHomeRows();

        bindNav();
        bindTopAndHero();
        updateStatusLine(ReleaseFetcher.getLastSyncLabel(this));
        handleIntent(getIntent());

        syncLatestReleases(true);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        netExecutor.shutdownNow();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_MODERATE) {
            boxPhoneInput.setVisibility(View.GONE);
        }
    }

    private void setMenuCollapsed(boolean collapse) {
        menuCollapsed = collapse;
        ViewGroup.LayoutParams lp = sideMenu.getLayoutParams();
        float density = getResources().getDisplayMetrics().density;
        int targetWidthDp = collapse ? 54 : 184;
        lp.width = Math.round(targetWidthDp * density);
        sideMenu.setLayoutParams(lp);

        tvBrandTitle.setText(collapse ? "H" : getString(R.string.app_name));
        setNavLabel(R.id.navSearch, collapse ? "[?]" : getString(R.string.nav_search));
        setNavLabel(R.id.navHome, collapse ? "[H]" : getString(R.string.nav_home));
        setNavLabel(R.id.navShowAll, collapse ? "[A]" : getString(R.string.nav_show_all));
        setNavLabel(R.id.navMovies, collapse ? "[M]" : getString(R.string.nav_movies));
        setNavLabel(R.id.navSeries, collapse ? "[S]" : getString(R.string.nav_series));
        setNavLabel(R.id.navAnime, collapse ? "[N]" : getString(R.string.nav_anime));
        setNavLabel(R.id.navArOnly, collapse ? "[AR]" : getString(R.string.nav_ar_only));
        setNavLabel(R.id.navLibrary, collapse ? "[*]" : getString(R.string.nav_library));
        sideMenu.requestLayout();
    }

    private void setNavLabel(int viewId, String text) {
        View v = findViewById(viewId);
        if (v instanceof TextView) {
            ((TextView) v).setText(text);
        }
    }

    private void openItemDialog(MediaItem item) {
        if (item == null) return;
        StringBuilder sb = new StringBuilder();
        sb.append("Type: ").append(item.category).append("\n");
        sb.append("Language: ").append(item.arabicMode).append("\n");
        sb.append("Date: ").append(item.releaseDate).append("\n");
        sb.append("Info: ").append(item.meta);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(item.title)
                .setMessage(sb.toString())
                .setPositiveButton("Watch / Search", (dialog, which) -> launchWatchIntent(item))
                .setNegativeButton("Close", null);

        boolean isSaved = getSavedIds().contains(item.id);
        builder.setNeutralButton(isSaved ? "Remove Saved" : "Save Item", (dialog, which) -> toggleSaveItem(item));
        builder.show();
    }

    private void launchWatchIntent(MediaItem item) {
        if (item == null || item.watchUrl == null || item.watchUrl.isEmpty()) {
            Toast.makeText(this, "No link available", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(item.watchUrl));
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Cannot open link", Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleSaveItem(MediaItem item) {
        if (item == null) return;
        Set<String> set = new HashSet<>(getSavedIds());
        if (set.contains(item.id)) {
            set.remove(item.id);
            Toast.makeText(this, "Removed from library", Toast.LENGTH_SHORT).show();
        } else {
            set.add(item.id);
            Toast.makeText(this, "Saved to library", Toast.LENGTH_SHORT).show();
        }
        prefs.edit().putStringSet(KEY_SAVED, set).apply();
        refreshSaveLabel();
    }

    private void syncLatestReleases(boolean silent) {
        if (!silent) {
            Toast.makeText(this, "Syncing releases...", Toast.LENGTH_SHORT).show();
        }
        netExecutor.execute(() -> {
            List<MediaItem> updated = ReleaseFetcher.fetchLatestAndCache(getApplicationContext());
            mainHandler.post(() -> {
                catalog.clear();
                catalog.addAll(updated);
                if (showAllMode) {
                    showAllNewestFirst();
                } else {
                    renderHomeRows();
                }
                updateStatusLine(ReleaseFetcher.getLastSyncLabel(MainActivity.this));
                if (!silent) {
                    Toast.makeText(MainActivity.this, "Updated (" + catalog.size() + ")", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void updateStatusLine(String syncText) {
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        long mb = 0;
        if (am != null) {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            mb = mi.availMem / (1024L * 1024L);
        }
        tvStatus.setText(syncText + " | Free RAM: " + mb + " MB");
    }

    private void setHorizontalMode() {
        showAllMode = false;
        rvRow1.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        rvRow2.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        tvSec2.setVisibility(View.VISIBLE);
        rvRow2.setVisibility(View.VISIBLE);
    }

    private void showAllNewestFirst() {
        showAllMode = true;
        List<MediaItem> sortedAll = new ArrayList<>(catalog);
        ReleaseFetcher.sortNewestFirst(sortedAll);

        rvRow1.setLayoutManager(new GridLayoutManager(this, 3));
        tvSec1.setText(getString(R.string.nav_show_all) + " (" + sortedAll.size() + ")");
        tvSec2.setVisibility(View.GONE);
        rvRow2.setVisibility(View.GONE);

        adapter1.setData(sortedAll);
        if (!sortedAll.isEmpty()) {
            setHero(sortedAll.get(0));
        }
    }

    private void renderHomeRows() {
        setHorizontalMode();
        List<MediaItem> newest = new ArrayList<>(catalog);
        ReleaseFetcher.sortNewestFirst(newest);

        List<MediaItem> arSubOrDub = new ArrayList<>();
        for (MediaItem m : newest) {
            if (m.arabicMode.contains("مترجم") || m.arabicMode.contains("مدبلج")) {
                arSubOrDub.add(m);
            }
        }

        tvSec1.setText(getString(R.string.sec_latest));
        tvSec2.setText(getString(R.string.sec_ar));
        adapter1.setData(newest);
        adapter2.setData(arSubOrDub);

        if (!newest.isEmpty()) {
            setHero(newest.get(0));
        }
    }

    private void filterCategory(String cat, String title) {
        setHorizontalMode();
        List<MediaItem> list = new ArrayList<>();
        for (MediaItem m : catalog) {
            if (cat.equals(m.category)) {
                list.add(m);
            }
        }
        ReleaseFetcher.sortNewestFirst(list);
        tvSec1.setText(title + " (" + list.size() + ")");
        adapter1.setData(list);
        if (!list.isEmpty()) {
            setHero(list.get(0));
        }
    }

    private void bindNav() {
        findViewById(R.id.navSearch).setOnClickListener(v -> {
            setMenuCollapsed(false);
            boxPhoneInput.setVisibility(View.VISIBLE);
            etInput.requestFocus();
        });

        findViewById(R.id.navHome).setOnClickListener(v -> {
            renderHomeRows();
            setMenuCollapsed(true);
        });

        findViewById(R.id.navShowAll).setOnClickListener(v -> {
            showAllNewestFirst();
            setMenuCollapsed(true);
        });

        findViewById(R.id.navMovies).setOnClickListener(v -> {
            filterCategory("فيلم", getString(R.string.nav_movies));
            setMenuCollapsed(true);
        });

        findViewById(R.id.navSeries).setOnClickListener(v -> {
            filterCategory("مسلسل", getString(R.string.nav_series));
            setMenuCollapsed(true);
        });

        findViewById(R.id.navAnime).setOnClickListener(v -> {
            filterCategory("أنمي", getString(R.string.nav_anime));
            setMenuCollapsed(true);
        });

        findViewById(R.id.navArOnly).setOnClickListener(v -> {
            setHorizontalMode();
            List<MediaItem> arList = new ArrayList<>();
            for (MediaItem m : catalog) {
                if (m.arabicMode.contains("عربي")) arList.add(m);
            }
            ReleaseFetcher.sortNewestFirst(arList);
            tvSec1.setText(getString(R.string.nav_ar_only) + " (" + arList.size() + ")");
            adapter1.setData(arList);
            setMenuCollapsed(true);
        });

        findViewById(R.id.navLibrary).setOnClickListener(v -> {
            setHorizontalMode();
            Set<String> saved = getSavedIds();
            List<MediaItem> out = new ArrayList<>();
            for (MediaItem m : catalog) {
                if (saved.contains(m.id)) out.add(m);
            }
            ReleaseFetcher.sortNewestFirst(out);
            tvSec1.setText(getString(R.string.nav_library) + " (" + out.size() + ")");
            adapter1.setData(out);
            setMenuCollapsed(true);
        });
    }

    private void bindTopAndHero() {
        btnMenuToggle.setOnClickListener(v -> setMenuCollapsed(!menuCollapsed));
        btnRefresh.setOnClickListener(v -> syncLatestReleases(false));
        btnOpenItem.setOnClickListener(v -> openItemDialog(current));
        btnShowAll.setOnClickListener(v -> showAllNewestFirst());

        btnPhoneText.setOnClickListener(v -> {
            boolean show = boxPhoneInput.getVisibility() != View.VISIBLE;
            boxPhoneInput.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) etInput.requestFocus();
        });

        btnApply.setOnClickListener(v -> {
            String q = etInput.getText() != null ? etInput.getText().toString().trim() : "";
            filterQuery(q);
        });

        etInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterQuery(s != null ? s.toString().trim() : "");
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        btnSave.setOnClickListener(v -> toggleSaveItem(current));
    }

    private void filterQuery(String q) {
        if (q.isEmpty()) {
            if (showAllMode) showAllNewestFirst();
            else renderHomeRows();
            return;
        }
        String low = q.toLowerCase();
        List<MediaItem> matches = new ArrayList<>();
        for (MediaItem m : catalog) {
            if (m.title.toLowerCase().contains(low)
                    || m.category.contains(q)
                    || m.arabicMode.contains(q)
                    || m.meta.toLowerCase().contains(low)) {
                matches.add(m);
            }
        }
        ReleaseFetcher.sortNewestFirst(matches);
        tvSec1.setText(getString(R.string.nav_search) + " (" + matches.size() + ")");
        adapter1.setData(matches);
    }

    private void setHero(MediaItem item) {
        if (item == null) return;
        current = item;
        tvHeroTitle.setText(item.title);
        tvHeroMeta.setText(item.category + " | " + item.arabicMode + " | " + item.releaseDate + " | " + item.meta);
        PosterLoader.load(ivHeroPoster, item.posterUrl, item.title, item.category);
        adapter1.setSelectedId(item.id);
        adapter2.setSelectedId(item.id);
        refreshSaveLabel();
    }

    private void refreshSaveLabel() {
        if (current == null) return;
        boolean exists = getSavedIds().contains(current.id);
        btnSave.setText(exists ? getString(R.string.btn_saved) : getString(R.string.btn_save));
    }

    private Set<String> getSavedIds() {
        Set<String> s = prefs.getStringSet(KEY_SAVED, null);
        return s != null ? s : new HashSet<>();
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        if (Intent.ACTION_SEND.equals(intent.getAction()) && "text/plain".equals(intent.getType())) {
            String txt = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (txt != null && !txt.trim().isEmpty()) {
                boxPhoneInput.setVisibility(View.VISIBLE);
                etInput.setText(txt.trim());
                filterQuery(txt.trim());
            }
        }
    }
}