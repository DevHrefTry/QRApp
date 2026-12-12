package com.example.qrapp; // <- if your package is different, use your own package line here

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateUtils;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;
import com.google.zxing.BarcodeFormat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The History page: tabs "Scanned" and "Created", the list of codes, the details of a code,
 * and deleting (one entry, a whole category or everything, always after a question).
 * The data is in SQLite (HistoryStore); the database is used only on HistoryStore.IO.
 */
final class HistoryPage {

    /** What the page needs from MainActivity. */
    interface Host {
        /** The code drawn black on white, about targetWidth pixels wide, or null if it can't be drawn. */
        @Nullable
        Bitmap renderHistoryCode(@NonNull HistoryEntry entry, int targetWidth, boolean atLeast);

        boolean canOpenText(@NonNull String text);

        /** Opens a link, phone number... or searches the web for other text. */
        void openText(@NonNull String text);

        void copyText(@NonNull String text);

        void shareImage(@NonNull Bitmap bitmap, @NonNull String fileName);
    }

    private static final int EXPORT_SIZE_PX = 1024;
    private static final int MAX_DIALOG_CODE_DP = 280;

    private final AppCompatActivity activity;
    private final Host host;
    private final HistoryStore store;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final TabLayout tabs;
    private final ListView list;
    private final View emptyView;
    private final TextView emptyText;
    private final EntryAdapter adapter = new EntryAdapter();

    /** HistoryEntry.SCANNED or CREATED: the tab shown. */
    private int kind;
    private final int[] counts = new int[2];
    private boolean shown;
    private boolean destroyed;
    /** Counts the loads, so an older load that finishes late is ignored. */
    private int loadNumber;
    /** The tab was changed: show the new list from its top once it is loaded. */
    private boolean scrollToTopOnLoad;

    HistoryPage(@NonNull AppCompatActivity activity, @NonNull View panel, @NonNull Host host, int selectedKind) {
        this.activity = activity;
        this.host = host;
        this.store = HistoryStore.get(activity);
        this.kind = selectedKind == HistoryEntry.CREATED ? HistoryEntry.CREATED : HistoryEntry.SCANNED;
        tabs = panel.findViewById(R.id.history_tabs);
        list = panel.findViewById(R.id.history_list);
        emptyView = panel.findViewById(R.id.history_empty);
        emptyText = panel.findViewById(R.id.history_empty_text);

        tabs.addTab(tabs.newTab().setText(R.string.history_tab_scanned), kind == HistoryEntry.SCANNED);
        tabs.addTab(tabs.newTab().setText(R.string.history_tab_created), kind == HistoryEntry.CREATED);
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                kind = tab.getPosition() == 1 ? HistoryEntry.CREATED : HistoryEntry.SCANNED;
                // Don't show the other tab's codes while the new list loads. No setSelection() here:
                // on an empty list it made ListView ask for the id of row 0, which crashed the app.
                adapter.setEntries(Collections.emptyList());
                scrollToTopOnLoad = true;
                refresh();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                if (adapter.getCount() > 0) {
                    list.smoothScrollToPosition(0);
                }
            }
        });

        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < adapter.getCount()) {
                showDetails(adapter.getItem(position));
            }
        });
    }

    int getSelectedKind() {
        return kind;
    }

    /** Called when the page appears or disappears; it loads the list when it appears. */
    void setShown(boolean shown) {
        boolean appearing = shown && !this.shown;
        this.shown = shown;
        if (appearing) {
            refresh();
        }
    }

    void destroy() {
        destroyed = true;
        mainHandler.removeCallbacksAndMessages(null);
    }

    /** Saves a scanned or created code (in the background); the list updates if it is on screen. */
    void record(@NonNull HistoryEntry entry) {
        HistoryStore.IO.execute(() -> {
            try {
                store.add(entry);
            } catch (RuntimeException e) {
                return; // e.g. disk full: the history is not important enough to bother the user
            }
            mainHandler.post(() -> {
                if (!destroyed && shown) {
                    refresh();
                }
            });
        });
    }

    /** Reads the chosen category and the counts in the background, then shows them. */
    void refresh() {
        final int requestedKind = kind;
        final int number = ++loadNumber;
        HistoryStore.IO.execute(() -> {
            List<HistoryEntry> entries;
            int scanned;
            int created;
            try {
                entries = store.list(requestedKind);
                for (HistoryEntry entry : entries) {
                    entry.title = ScanInfo.title(entry.content, entry.format);
                }
                scanned = store.count(HistoryEntry.SCANNED);
                created = store.count(HistoryEntry.CREATED);
            } catch (RuntimeException e) {
                entries = new ArrayList<>();
                scanned = 0;
                created = 0;
            }
            final List<HistoryEntry> result = entries;
            final int scannedCount = scanned;
            final int createdCount = created;
            mainHandler.post(() -> {
                if (destroyed || number != loadNumber) {
                    return;
                }
                counts[HistoryEntry.SCANNED] = scannedCount;
                counts[HistoryEntry.CREATED] = createdCount;
                adapter.setEntries(result);
                if (scrollToTopOnLoad) {
                    scrollToTopOnLoad = false;
                    if (!result.isEmpty()) {
                        list.setSelection(0);
                    }
                }
                updateTabsAndEmptyView();
            });
        });
    }

    private void updateTabsAndEmptyView() {
        TabLayout.Tab scannedTab = tabs.getTabAt(0);
        TabLayout.Tab createdTab = tabs.getTabAt(1);
        if (scannedTab != null) {
            scannedTab.setText(tabText(R.string.history_tab_scanned, counts[HistoryEntry.SCANNED]));
        }
        if (createdTab != null) {
            createdTab.setText(tabText(R.string.history_tab_created, counts[HistoryEntry.CREATED]));
        }
        boolean empty = adapter.getCount() == 0;
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        list.setVisibility(empty ? View.GONE : View.VISIBLE);
        emptyText.setText(kind == HistoryEntry.SCANNED ? R.string.history_empty_scanned : R.string.history_empty_created);
    }

    @NonNull
    private String tabText(int label, int count) {
        return count > 0 ? activity.getString(R.string.history_tab_count, activity.getString(label), count)
                : activity.getString(label);
    }

    // =====================================================================================
    // Deleting
    // =====================================================================================

    /** Trash button of a row (and Delete in the details): asks first. */
    private void confirmDelete(@NonNull HistoryEntry entry) {
        String preview = entry.title != null ? entry.title : entry.content;
        if (preview.length() > 120) {
            preview = preview.substring(0, 120) + "…";
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.history_delete_one_title)
                .setMessage(preview)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_delete, (dialog, which) -> runAndRefresh(() -> store.delete(entry.id)))
                .show();
    }

    /** "Delete history" in the top bar: choose what, then confirm once more. */
    void confirmDeleteAll() {
        int scanned = counts[HistoryEntry.SCANNED];
        int created = counts[HistoryEntry.CREATED];
        if (scanned + created == 0) {
            Toast.makeText(activity, R.string.history_is_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        final String[] options = {
                activity.getString(R.string.history_delete_scanned, scanned),
                activity.getString(R.string.history_delete_created, created),
                activity.getString(R.string.history_delete_everything, scanned + created)};
        final int[] choice = {2}; // the whole history is preselected
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.history_delete_all_title)
                .setSingleChoiceItems(options, choice[0], (dialog, which) -> choice[0] = which)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_delete, (dialog, which) ->
                        new MaterialAlertDialogBuilder(activity)
                                .setTitle(R.string.history_delete_all)
                                .setMessage(activity.getString(R.string.history_delete_all_confirm, options[choice[0]]))
                                .setNegativeButton(R.string.action_cancel, null)
                                .setPositiveButton(R.string.action_delete, (d, w) -> {
                                    int selected = choice[0];
                                    runAndRefresh(() -> {
                                        if (selected == 0) {
                                            store.deleteKind(HistoryEntry.SCANNED);
                                        } else if (selected == 1) {
                                            store.deleteKind(HistoryEntry.CREATED);
                                        } else {
                                            store.deleteAll();
                                        }
                                    });
                                    Toast.makeText(activity, R.string.history_deleted, Toast.LENGTH_SHORT).show();
                                })
                                .show())
                .show();
    }

    private void runAndRefresh(@NonNull Runnable databaseWork) {
        HistoryStore.IO.execute(() -> {
            try {
                databaseWork.run();
            } catch (RuntimeException ignored) {
                // the list below shows what is really in the database
            }
            mainHandler.post(() -> {
                if (!destroyed) {
                    refresh();
                }
            });
        });
    }

    // =====================================================================================
    // Details of one entry
    // =====================================================================================

    private void showDetails(@NonNull HistoryEntry entry) {
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_history_item, null, false);
        ImageView image = view.findViewById(R.id.history_code_image);
        View card = view.findViewById(R.id.history_code_card);
        DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
        int maxWidth = Math.min(metrics.widthPixels - Math.round(112 * metrics.density),
                Math.round(MAX_DIALOG_CODE_DP * metrics.density));
        Bitmap bitmap = host.renderHistoryCode(entry, maxWidth, false);
        if (bitmap != null) {
            image.setImageBitmap(bitmap);
        } else {
            card.setVisibility(View.GONE); // e.g. GS1 DataBar: ZXing can read it but not draw it
        }
        ((TextView) view.findViewById(R.id.history_detail_content)).setText(entry.content);
        ((TextView) view.findViewById(R.id.history_detail_info)).setText(detailText(entry));

        view.findViewById(R.id.btn_history_copy).setOnClickListener(v -> host.copyText(entry.content));
        MaterialButton open = view.findViewById(R.id.btn_history_open);
        boolean canOpen = host.canOpenText(entry.content);
        open.setText(canOpen ? R.string.action_open : R.string.action_search);
        open.setIconResource(canOpen ? R.drawable.ic_open : R.drawable.ic_search);
        open.setOnClickListener(v -> host.openText(entry.content));
        View share = view.findViewById(R.id.btn_history_share);
        share.setVisibility(bitmap != null ? View.VISIBLE : View.GONE);
        share.setOnClickListener(v -> {
            Bitmap large = host.renderHistoryCode(entry, EXPORT_SIZE_PX, true);
            if (large != null) {
                host.shareImage(large, activity.getString(BarcodeFormat.QR_CODE.name().equals(entry.format)
                        ? R.string.qr_file_name : R.string.barcode_file_name));
            }
        });

        new MaterialAlertDialogBuilder(activity)
                .setView(view)
                .setNeutralButton(R.string.action_delete, (dialog, which) -> confirmDelete(entry))
                .setPositiveButton(R.string.action_close, null)
                .show();
    }

    /** All known facts about the code, one per line. */
    @NonNull
    private String detailText(@NonNull HistoryEntry entry) {
        List<String> lines = new ArrayList<>();
        lines.add(activity.getString(R.string.detail_format, formatName(entry.format)));
        String type = contentTypeLabel(entry);
        if (type != null) {
            lines.add(activity.getString(R.string.detail_content_type, type));
        }
        if (entry.ecLevel != null) {
            if (BarcodeFormat.QR_CODE.name().equals(entry.format)) {
                lines.add(activity.getString(R.string.detail_ec_qr, entry.ecLevel, qrLevelPercent(entry.ecLevel)));
            } else if (BarcodeFormat.PDF_417.name().equals(entry.format)) {
                lines.add(activity.getString(R.string.detail_ec_pdf417, entry.ecLevel));
            } else if (BarcodeFormat.AZTEC.name().equals(entry.format)) {
                lines.add(activity.getString(R.string.detail_ec_aztec, entry.ecLevel));
            }
        }
        if (entry.version != null) {
            lines.add(activity.getString(R.string.detail_version, entry.version, 4 * entry.version + 17));
        }
        if (entry.country != null) {
            lines.add(activity.getString(R.string.detail_country, countryNames(entry.country)));
        }
        lines.add(activity.getString(entry.source == HistoryEntry.SOURCE_CAMERA ? R.string.detail_scanned_camera
                : entry.source == HistoryEntry.SOURCE_PICTURE ? R.string.detail_scanned_picture
                : R.string.detail_created));
        lines.add(activity.getString(R.string.detail_time, DateUtils.formatDateTime(activity, entry.time,
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_YEAR | DateUtils.FORMAT_SHOW_TIME
                        | DateUtils.FORMAT_SHOW_WEEKDAY)));
        return QrPayloads.join("\n", lines);
    }

    // =====================================================================================
    // Names and icons
    // =====================================================================================

    @NonNull
    private String formatName(@NonNull String format) {
        if (BarcodeFormat.QR_CODE.name().equals(format)) {
            return activity.getString(R.string.format_qr);
        }
        try {
            return Barcodes.displayName(BarcodeFormat.valueOf(format));
        } catch (IllegalArgumentException e) {
            return format;
        }
    }

    /** "Wi-Fi network", "Product number"... or null when there is nothing to add to the format. */
    @Nullable
    private String contentTypeLabel(@NonNull HistoryEntry entry) {
        String id = entry.contentType;
        if (id == null || ("text".equals(id) && !BarcodeFormat.QR_CODE.name().equals(entry.format))) {
            return null; // plain text in a barcode: the format says enough
        }
        switch (id) {
            case "product": return activity.getString(R.string.content_product);
            case "isbn": return activity.getString(R.string.content_isbn);
            case "vin": return activity.getString(R.string.content_vin);
            default:
                QrTypes.Type type = QrTypes.find(id);
                return type != null ? activity.getString(type.label) : null;
        }
    }

    @DrawableRes
    private static int iconFor(@NonNull HistoryEntry entry) {
        String id = entry.contentType;
        boolean qr = BarcodeFormat.QR_CODE.name().equals(entry.format);
        if (id != null && (qr || !"text".equals(id))) {
            switch (id) {
                case "product": return R.drawable.ic_type_product;
                case "isbn": return R.drawable.ic_type_isbn;
                case "vin": return R.drawable.ic_type_vin;
                default:
                    QrTypes.Type type = QrTypes.find(id);
                    if (type != null) {
                        return type.icon;
                    }
            }
        }
        if (qr) {
            return entry.kind == HistoryEntry.CREATED ? R.drawable.ic_qr_create : R.drawable.ic_qr_scan;
        }
        return entry.kind == HistoryEntry.CREATED ? R.drawable.ic_barcode_create : R.drawable.ic_barcode_scan;
    }

    /** Short facts for the list row: "QR code · Wi-Fi network · level M · version 2". */
    @NonNull
    private String metaText(@NonNull HistoryEntry entry) {
        List<String> parts = new ArrayList<>();
        parts.add(formatName(entry.format));
        String type = contentTypeLabel(entry);
        if (type != null) {
            parts.add(type);
        }
        if (entry.ecLevel != null) {
            parts.add(BarcodeFormat.QR_CODE.name().equals(entry.format)
                    ? activity.getString(R.string.meta_level, entry.ecLevel)
                    : activity.getString(R.string.meta_ec, entry.ecLevel));
        }
        if (entry.version != null) {
            parts.add(activity.getString(R.string.meta_version, entry.version));
        }
        if (entry.country != null) {
            parts.add(countryNames(entry.country));
        }
        return QrPayloads.join(" · ", parts);
    }

    @NonNull
    private String timeText(@NonNull HistoryEntry entry) {
        String time = DateUtils.formatDateTime(activity, entry.time, DateUtils.FORMAT_SHOW_DATE
                | DateUtils.FORMAT_SHOW_YEAR | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH);
        if (entry.source == HistoryEntry.SOURCE_CAMERA) {
            return activity.getString(R.string.history_time_camera, time);
        }
        if (entry.source == HistoryEntry.SOURCE_PICTURE) {
            return activity.getString(R.string.history_time_picture, time);
        }
        return time;
    }

    /** "CZ" -> "Czechia" (in the phone's language); ZXing gives some prefixes as "US/CA". */
    @NonNull
    private static String countryNames(@NonNull String codes) {
        List<String> names = new ArrayList<>();
        for (String code : codes.split("/")) {
            String trimmed = code.trim();
            String name;
            try {
                name = new Locale.Builder().setRegion(trimmed).build().getDisplayCountry();
            } catch (RuntimeException e) { // not a valid country code
                name = "";
            }
            names.add(name.isEmpty() ? trimmed : name);
        }
        return QrPayloads.join(" / ", names);
    }

    private static int qrLevelPercent(@NonNull String level) {
        switch (level) {
            case "L": return 7;
            case "Q": return 25;
            case "H": return 30;
            default: return 15;
        }
    }

    // =====================================================================================
    // List adapter
    // =====================================================================================

    private final class EntryAdapter extends BaseAdapter {
        private List<HistoryEntry> entries = new ArrayList<>();

        void setEntries(@NonNull List<HistoryEntry> entries) {
            this.entries = entries;
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return entries.size();
        }

        @Override
        public HistoryEntry getItem(int position) {
            return entries.get(position);
        }

        @Override
        public long getItemId(int position) {
            // ListView may ask about a row while the list is being replaced: answer safely.
            return position >= 0 && position < entries.size() ? entries.get(position).id : ListView.INVALID_ROW_ID;
        }

        @Override
        public boolean hasStableIds() {
            return true;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View view = convertView;
            if (view == null) {
                view = LayoutInflater.from(activity).inflate(R.layout.item_history, parent, false);
            }
            HistoryEntry entry = getItem(position);
            ((ImageView) view.findViewById(R.id.history_icon)).setImageResource(iconFor(entry));
            ((TextView) view.findViewById(R.id.history_title)).setText(entry.title != null ? entry.title : entry.content);
            ((TextView) view.findViewById(R.id.history_meta)).setText(metaText(entry));
            ((TextView) view.findViewById(R.id.history_time)).setText(timeText(entry));
            view.findViewById(R.id.history_delete).setOnClickListener(v -> confirmDelete(entry));
            return view;
        }
    }
}
