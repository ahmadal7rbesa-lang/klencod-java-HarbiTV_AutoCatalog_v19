package com.harbitv.app;

public final class MediaItem {
    public final String id;
    public final String title;
    public final String category;
    public final String arabicMode;
    public final String releaseDate;
    public final long timestamp;
    public final String meta;
    public final String posterUrl;
    public final String watchUrl;

    public MediaItem(String id, String title, String category, String arabicMode,
                     String releaseDate, long timestamp, String meta,
                     String posterUrl, String watchUrl) {
        this.id = id;
        this.title = title;
        this.category = category;
        this.arabicMode = arabicMode;
        this.releaseDate = releaseDate;
        this.timestamp = timestamp;
        this.meta = meta;
        this.posterUrl = posterUrl != null ? posterUrl : "";
        this.watchUrl = watchUrl != null ? watchUrl : "";
    }
}
