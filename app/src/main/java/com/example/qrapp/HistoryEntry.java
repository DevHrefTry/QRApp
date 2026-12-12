package com.example.qrapp; // <- if your package is different, use your own package line here

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** One row of the history: a scanned or a created code. */
final class HistoryEntry {

    static final int SCANNED = 0;
    static final int CREATED = 1;

    static final int SOURCE_CAMERA = 0;
    static final int SOURCE_PICTURE = 1;
    static final int SOURCE_CREATED = 2;

    /** Database id, set when the entry is read from the database. */
    long id;
    final int kind;
    @NonNull
    final String content;
    /** ZXing BarcodeFormat name, e.g. QR_CODE or EAN_13. */
    @NonNull
    final String format;
    @Nullable
    final String contentType;
    @Nullable
    final String ecLevel;
    @Nullable
    final Integer version;
    @Nullable
    final String country;
    final int source;
    final long time;
    /** Readable title for the list, filled in when the history is loaded (not stored). */
    @Nullable
    String title;

    HistoryEntry(int kind, @NonNull String content, @NonNull String format, @Nullable String contentType,
                 @Nullable String ecLevel, @Nullable Integer version, @Nullable String country,
                 int source, long time) {
        this.kind = kind;
        this.content = content;
        this.format = format;
        this.contentType = contentType;
        this.ecLevel = ecLevel;
        this.version = version;
        this.country = country;
        this.source = source;
        this.time = time;
    }

    /** A code that was just scanned with the camera or from a picture. */
    @NonNull
    static HistoryEntry scanned(@NonNull ScanInfo info, int source) {
        return new HistoryEntry(SCANNED, info.text, info.format, info.contentType, info.ecLevel,
                info.version, info.country, source, System.currentTimeMillis());
    }

    /** A code made in the Create QR or Create barcode page. */
    @NonNull
    static HistoryEntry created(@NonNull String content, @NonNull String format, @Nullable String contentType,
                                @Nullable String ecLevel, @Nullable Integer version) {
        return new HistoryEntry(CREATED, content, format, contentType, ecLevel, version, null,
                SOURCE_CREATED, System.currentTimeMillis());
    }
}
