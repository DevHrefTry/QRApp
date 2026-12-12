package com.example.qrapp; // <- KEEP YOUR OWN package LINE HERE (the first line of your current MainActivity.java)

import android.Manifest;
import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.text.method.DigitsKeyListener;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.TorchState;
import androidx.camera.view.CameraController;
import androidx.camera.view.LifecycleCameraController;
import androidx.camera.view.PreviewView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.navigation.NavigationBarView;
import com.google.android.material.navigationrail.NavigationRailView;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.EncodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One screen with five pages:
 *  - Scan QR:        live camera (CameraX) + QR decoding (ZXing), or decoding a picture from the gallery.
 *  - Create QR:      choose a QR type (text, link, Wi-Fi, contact, payment, ...; see QrTypes), fill in
 *                    its fields and the error correction level -> QR code, saved as PNG or shared.
 *  - Scan barcode:   the same camera, looking for EAN, UPC, Code 128, Data Matrix, ... (see Barcodes).
 *  - Create barcode: barcode type + content -> barcode, saved as PNG or shared.
 *  - History:        scanned and created codes, kept in SQLite (see HistoryPage and HistoryStore).
 *
 * Phones in portrait show one page at a time, picked in the bottom bar.
 * Screens 600dp and wider (tablets, phones in landscape) have a side rail with "QR codes",
 * "Barcodes" and "History" and show scanning and creating side by side (res/layout-w600dp/activity_main.xml).
 */
public class MainActivity extends AppCompatActivity implements HistoryPage.Host {

    private static final String KEY_MODE = "mode";
    private static final String KEY_PERMISSION_ASKED = "permission_asked";
    private static final String KEY_QR_TYPE = "qr_type";
    private static final String KEY_QR_VALUES = "qr_values";
    private static final String KEY_FAMILY = "family";
    private static final String KEY_RESULTS = "scan_results";
    private static final String KEY_RESULT_FORMATS = "scan_result_formats";
    private static final String KEY_BARCODE_FORMAT = "barcode_format";
    private static final String KEY_BARCODE_TEXT = "barcode_text";
    private static final String KEY_PENDING_SAVE = "pending_save";
    private static final String KEY_HISTORY_SHOWN = "history_shown";
    private static final String KEY_HISTORY_KIND = "history_kind";
    private static final String KEY_RECORDED_QR = "recorded_qr";
    private static final String KEY_RECORDED_BARCODE = "recorded_barcode";

    private static final String PREFS = "settings";
    private static final String PREF_EC_LEVEL = "qr_error_correction";

    private static final int MODE_SCAN = 0;
    private static final int MODE_CREATE = 1;
    private static final int FAMILY_QR = 0;
    private static final int FAMILY_BARCODE = 1;

    /** Largest size of the QR card on screen. */
    private static final int MAX_QR_CARD_DP = 360;
    /** Largest width of the barcode card on screen. */
    private static final int MAX_BARCODE_CARD_DP = 480;
    /** Size of the saved/shared PNG (about this many pixels wide). */
    private static final int EXPORT_SIZE_PX = 1024;
    /** White border around QR codes, in modules (the QR standard asks for 4). */
    private static final int QR_MARGIN = 4;
    /** Wait this long after the last key press before redrawing the QR code. */
    private static final long GENERATE_DELAY_MS = 250;
    /** A format error on the field being typed in is shown only after this pause, not after every key. */
    private static final long ERROR_DELAY_MS = 900;

    // ---- Views ----
    /** Bottom bar with 5 pages (phones) or side rail with QR codes / Barcodes / History (wide screens). */
    private NavigationBarView navigation;
    private View panelScan;
    private View panelCreate;
    private View panelBarcodeCreate;
    private View panelHistory;
    /** Wide screens only: the column with the two create panels (hidden while the history is shown). */
    @Nullable
    private View createContainer;
    @Nullable
    private MenuItem deleteHistoryItem;
    private HistoryPage historyPage;
    private PreviewView previewView;
    private View scanFrame;
    private View scanHint;
    private View permissionView;
    private TextView permissionText;
    private MaterialButton permissionButton;
    private FloatingActionButton torchButton;
    private MaterialCardView resultCard;
    private TextView resultTitle;
    private TextView resultText;
    private MaterialButton openButton;
    private TextInputLayout typeLayout;
    private MaterialAutoCompleteTextView typeDropdown;
    private LinearLayout fieldsContainer;
    private View qrContentBox;
    private TextView qrContent;
    private MaterialCardView qrCard;
    private ImageView qrImage;
    private View qrPlaceholder;
    private MaterialButton saveQrButton;
    private MaterialButton shareQrButton;
    private TextInputLayout ecLayout;
    private MaterialAutoCompleteTextView ecDropdown;
    private TextView qrCapacityText;
    private TextInputLayout barcodeFormatLayout;
    private MaterialAutoCompleteTextView barcodeFormatDropdown;
    private TextInputLayout barcodeInputLayout;
    private EditText barcodeInput;
    private MaterialCardView barcodeCard;
    private ImageView barcodeImage;
    private View barcodePlaceholder;
    private TextView barcodeInfo;
    private MaterialButton saveBarcodeButton;
    private MaterialButton shareBarcodeButton;

    // ---- State ----
    private boolean twoPane;
    /** The History page is shown (instead of the scan/create pages). */
    private boolean historyShown;
    /** The QR code on screen: its text and level (for the history). */
    @Nullable
    private String currentQrPayload;
    private ErrorCorrectionLevel currentQrLevel = ErrorCorrectionLevel.M;
    /** What was last put into the history from the create pages, so the same code is not added again and again. */
    @Nullable
    private String recordedQrKey;
    @Nullable
    private String recordedBarcodeKey;
    private int mode = MODE_SCAN;
    private int family = FAMILY_QR;
    private boolean permissionAsked;
    private boolean cameraBound;
    /** Result shown on the scan page now (of the current family) and its format name. */
    @Nullable
    private String lastResult;
    @Nullable
    private String lastResultFormat;
    /** The last result of each family, so switching QR <-> barcode keeps them. */
    private String[] familyResults = new String[2];
    private String[] familyResultFormats = new String[2];
    /** Error correction chosen by the user (payment types always use M, see QrTypes). */
    private ErrorCorrectionLevel userEcLevel = ErrorCorrectionLevel.M;
    @Nullable
    private FieldView capacityField; // the Text field, whose counter shows the real QR capacity
    private Barcodes.Spec barcodeSpec = Barcodes.CREATE.get(0);
    private String barcodeText = "";
    @Nullable
    private BitMatrix currentBarcode;
    @Nullable
    private String currentBarcodeContent;
    @Nullable
    private Barcodes.Spec currentBarcodeSpec;
    /** Which picture the "save as" screen was opened for: FAMILY_QR or FAMILY_BARCODE. */
    private int pendingSave = FAMILY_QR;
    @Nullable
    private BitMatrix currentQr;
    private QrTypes.Type currentType;
    private QrTypes.TypeAdapter typeAdapter;
    /** Everything typed into the QR form, by field key. Kept when the type changes. */
    private final Map<String, String> formValues = new HashMap<>();
    /** The inputs of the form that is on screen now. */
    private final List<FieldView> fieldViews = new ArrayList<>();
    /** Set from the camera thread, read on the main thread. */
    private volatile boolean scanPaused;
    /** What the camera looks for; read on the camera thread. */
    private volatile int scanFamily = FAMILY_QR;

    // ---- Camera and decoding ----
    private LifecycleCameraController cameraController;
    /** One background thread for all decoding (camera frames and pictures). */
    private ExecutorService decodeExecutor;
    private final MultiFormatReader cameraReader = new MultiFormatReader();
    private final MultiFormatReader pictureReader = new MultiFormatReader();
    private final MultiFormatReader cameraBarcodeReader = new MultiFormatReader();
    private final MultiFormatReader pictureBarcodeReader = new MultiFormatReader();
    private byte[] lumaBytes; // reused buffer for camera frames, used only on decodeExecutor
    private byte[] uprightBytes; // reused buffer for turned camera frames (barcodes), decodeExecutor only

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable generateQrRunnable = this::generateQr;
    @Nullable
    private Runnable pendingErrorRunnable;
    private final Runnable generateBarcodeRunnable = this::generateBarcode;
    @Nullable
    private Runnable pendingBarcodeErrorRunnable;

    // ---- Results from system screens (permission dialog, photo picker, "save as") ----
    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                    granted -> updateCameraState());

    private final ActivityResultLauncher<PickVisualMediaRequest> pickImageLauncher =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) {
                    scanPicture(uri);
                }
            });

    private final ActivityResultLauncher<String> saveImageLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("image/png"), uri -> {
                if (uri != null) {
                    saveImageTo(uri);
                }
            });

    // =====================================================================================
    // Lifecycle
    // =====================================================================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        findViews();
        setUpDecoders();

        // Keep content away from the status bar, navigation bar, camera cutout and keyboard.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            boolean keyboardOpen = ime.bottom > bars.bottom;
            if (twoPane) {
                v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            } else {
                // The bottom bar reaches under the system navigation bar; it is hidden while typing.
                navigation.setVisibility(keyboardOpen ? View.GONE : View.VISIBLE);
                navigation.setPadding(0, 0, 0, bars.bottom);
                v.setPadding(bars.left, bars.top, bars.right, keyboardOpen ? ime.bottom : 0);
            }
            return WindowInsetsCompat.CONSUMED; // handled here, the bars must not add it again
        });

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        userEcLevel = parseLevel(prefs.getString(PREF_EC_LEVEL, "M"));

        if (savedInstanceState != null) {
            mode = savedInstanceState.getInt(KEY_MODE, MODE_SCAN);
            family = savedInstanceState.getInt(KEY_FAMILY, FAMILY_QR);
            permissionAsked = savedInstanceState.getBoolean(KEY_PERMISSION_ASKED, false);
            String[] results = savedInstanceState.getStringArray(KEY_RESULTS);
            String[] formats = savedInstanceState.getStringArray(KEY_RESULT_FORMATS);
            if (results != null && results.length == 2 && formats != null && formats.length == 2) {
                familyResults = results;
                familyResultFormats = formats;
            }
            barcodeSpec = Barcodes.specFor(savedInstanceState.getString(KEY_BARCODE_FORMAT));
            barcodeText = savedInstanceState.getString(KEY_BARCODE_TEXT, "");
            pendingSave = savedInstanceState.getInt(KEY_PENDING_SAVE, FAMILY_QR);
            historyShown = savedInstanceState.getBoolean(KEY_HISTORY_SHOWN, false);
            recordedQrKey = savedInstanceState.getString(KEY_RECORDED_QR);
            recordedBarcodeKey = savedInstanceState.getString(KEY_RECORDED_BARCODE);
            Bundle values = savedInstanceState.getBundle(KEY_QR_VALUES);
            if (values != null) {
                for (String key : values.keySet()) {
                    formValues.put(key, values.getString(key, ""));
                }
            }
        }
        currentType = QrTypes.byId(savedInstanceState != null ? savedInstanceState.getString(KEY_QR_TYPE) : null);

        scanFamily = family;
        lastResult = familyResults[family];
        lastResultFormat = familyResultFormats[family];

        historyPage = new HistoryPage(this, panelHistory, this, savedInstanceState != null
                ? savedInstanceState.getInt(KEY_HISTORY_KIND, HistoryEntry.SCANNED) : HistoryEntry.SCANNED);
        setUpToolbar();
        setUpNavigation();
        setUpScanPart();
        setUpCreatePart();
        setUpBarcodePart();

        updateScanTexts();
        if (lastResult != null) {
            showScanResult(lastResult, lastResultFormat, false);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Checked every time, because the user may have changed the permission in Settings.
        updateCameraState();
    }

    @Override
    protected void onPause() {
        // Leaving the app (or the screen turning) with a finished code on the create page: keep it in the history.
        recordVisibleCreatedCode();
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_MODE, mode);
        outState.putInt(KEY_FAMILY, family);
        outState.putBoolean(KEY_PERMISSION_ASKED, permissionAsked);
        familyResults[family] = lastResult;
        familyResultFormats[family] = lastResultFormat;
        outState.putStringArray(KEY_RESULTS, familyResults);
        outState.putStringArray(KEY_RESULT_FORMATS, familyResultFormats);
        outState.putString(KEY_BARCODE_FORMAT, barcodeSpec.format.name());
        outState.putString(KEY_BARCODE_TEXT, barcodeText);
        outState.putInt(KEY_PENDING_SAVE, pendingSave);
        outState.putBoolean(KEY_HISTORY_SHOWN, historyShown);
        outState.putInt(KEY_HISTORY_KIND, historyPage.getSelectedKind());
        outState.putString(KEY_RECORDED_QR, recordedQrKey);
        outState.putString(KEY_RECORDED_BARCODE, recordedBarcodeKey);
        outState.putString(KEY_QR_TYPE, currentType.id);
        Bundle values = new Bundle();
        for (Map.Entry<String, String> entry : formValues.entrySet()) {
            values.putString(entry.getKey(), entry.getValue());
        }
        outState.putBundle(KEY_QR_VALUES, values);
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null); // drop pending results and QR redraws
        cameraController.clearImageAnalysisAnalyzer();
        decodeExecutor.shutdown();
        historyPage.destroy();
        super.onDestroy();
    }

    private void findViews() {
        navigation = findViewById(R.id.navigation);
        twoPane = navigation instanceof NavigationRailView;
        panelScan = findViewById(R.id.panel_scan);
        panelCreate = findViewById(R.id.panel_create);
        panelBarcodeCreate = findViewById(R.id.panel_barcode_create);
        panelHistory = findViewById(R.id.panel_history);
        createContainer = findViewById(R.id.create_container); // null on phones
        previewView = findViewById(R.id.preview_view);
        scanFrame = findViewById(R.id.scan_frame);
        scanHint = findViewById(R.id.scan_hint);
        permissionView = findViewById(R.id.permission_view);
        permissionText = findViewById(R.id.permission_text);
        permissionButton = findViewById(R.id.btn_permission);
        torchButton = findViewById(R.id.btn_torch);
        resultCard = findViewById(R.id.result_card);
        resultTitle = findViewById(R.id.result_title);
        resultText = findViewById(R.id.result_text);
        openButton = findViewById(R.id.btn_open);
        typeLayout = findViewById(R.id.type_layout);
        typeDropdown = findViewById(R.id.type_dropdown);
        fieldsContainer = findViewById(R.id.fields_container);
        qrContentBox = findViewById(R.id.qr_content_box);
        qrContent = findViewById(R.id.qr_content);
        qrCard = findViewById(R.id.qr_card);
        qrImage = findViewById(R.id.qr_image);
        qrPlaceholder = findViewById(R.id.qr_placeholder);
        saveQrButton = findViewById(R.id.btn_save_qr);
        shareQrButton = findViewById(R.id.btn_share_qr);
        ecLayout = findViewById(R.id.ec_layout);
        ecDropdown = findViewById(R.id.ec_dropdown);
        qrCapacityText = findViewById(R.id.qr_capacity);
        barcodeFormatLayout = findViewById(R.id.barcode_format_layout);
        barcodeFormatDropdown = findViewById(R.id.barcode_format_dropdown);
        barcodeInputLayout = findViewById(R.id.barcode_input_layout);
        barcodeInput = findViewById(R.id.barcode_input);
        barcodeCard = findViewById(R.id.barcode_card);
        barcodeImage = findViewById(R.id.barcode_image);
        barcodePlaceholder = findViewById(R.id.barcode_placeholder);
        barcodeInfo = findViewById(R.id.barcode_info);
        saveBarcodeButton = findViewById(R.id.btn_save_barcode);
        shareBarcodeButton = findViewById(R.id.btn_share_barcode);
    }

    private void setUpDecoders() {
        decodeExecutor = Executors.newSingleThreadExecutor();

        Map<DecodeHintType, Object> cameraHints = new EnumMap<>(DecodeHintType.class);
        cameraHints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        cameraHints.put(DecodeHintType.ALSO_INVERTED, Boolean.TRUE); // light code on dark background
        cameraReader.setHints(cameraHints);

        Map<DecodeHintType, Object> pictureHints = new EnumMap<>(DecodeHintType.class);
        pictureHints.putAll(cameraHints);
        pictureHints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE); // slower, but a picture is decoded only once
        pictureReader.setHints(pictureHints);

        Map<DecodeHintType, Object> barcodeHints = new EnumMap<>(DecodeHintType.class);
        barcodeHints.put(DecodeHintType.POSSIBLE_FORMATS, Barcodes.SCAN_FORMATS);
        cameraBarcodeReader.setHints(barcodeHints);

        Map<DecodeHintType, Object> barcodePictureHints = new EnumMap<>(DecodeHintType.class);
        barcodePictureHints.putAll(barcodeHints);
        barcodePictureHints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        pictureBarcodeReader.setHints(barcodePictureHints);
    }

    // =====================================================================================
    // Pages: bottom bar (phones) or side rail (wide screens)
    // =====================================================================================

    /** "Delete history" button in the top bar, visible on the History page. */
    private void setUpToolbar() {
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.inflateMenu(R.menu.menu_main);
        deleteHistoryItem = toolbar.getMenu().findItem(R.id.action_delete_history);
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_delete_history) {
                historyPage.confirmDeleteAll();
                return true;
            }
            return false;
        });
    }

    private void setUpNavigation() {
        navigation.setSelectedItemId(currentNavigationItem()); // before the listener: no event now
        applyPanelVisibility();
        navigation.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_history) {
                showHistory();
                return true;
            }
            int newFamily = (id == R.id.nav_scan_barcode || id == R.id.nav_create_barcode
                    || id == R.id.nav_family_barcode) ? FAMILY_BARCODE : FAMILY_QR;
            int newMode = (id == R.id.nav_create_qr || id == R.id.nav_create_barcode) ? MODE_CREATE : MODE_SCAN;
            showPage(newFamily, twoPane ? mode : newMode);
            return true;
        });
    }

    private int currentNavigationItem() {
        if (historyShown) {
            return R.id.nav_history; // the same id in both menus
        }
        if (twoPane) {
            return family == FAMILY_BARCODE ? R.id.nav_family_barcode : R.id.nav_family_qr;
        }
        if (family == FAMILY_BARCODE) {
            return mode == MODE_CREATE ? R.id.nav_create_barcode : R.id.nav_scan_barcode;
        }
        return mode == MODE_CREATE ? R.id.nav_create_qr : R.id.nav_scan_qr;
    }

    private void showHistory() {
        if (historyShown) {
            return;
        }
        recordVisibleCreatedCode(); // leaving a create page with a finished code
        hideKeyboard();
        View focused = getCurrentFocus();
        if (focused != null) {
            focused.clearFocus();
        }
        historyShown = true;
        applyPanelVisibility();
        updateCameraState();
    }

    private void showPage(int newFamily, int newMode) {
        if (!historyShown && newFamily == family && newMode == mode) {
            return;
        }
        recordVisibleCreatedCode(); // leaving a create page with a finished code
        historyShown = false;
        hideKeyboard();
        View focused = getCurrentFocus();
        if (focused != null) {
            focused.clearFocus();
        }
        if (newFamily != family) {
            // Each family keeps its own last scan result.
            familyResults[family] = lastResult;
            familyResultFormats[family] = lastResultFormat;
            family = newFamily;
            scanFamily = newFamily;
            lastResult = familyResults[family];
            lastResultFormat = familyResultFormats[family];
            updateScanTexts();
            if (lastResult != null) {
                showScanResult(lastResult, lastResultFormat, false);
            } else {
                scanAgain();
            }
        }
        mode = newMode;
        applyPanelVisibility();
        updateCameraState();
    }

    private void applyPanelVisibility() {
        boolean create = !historyShown && (twoPane || mode == MODE_CREATE);
        panelScan.setVisibility(isScanPartVisible() ? View.VISIBLE : View.GONE);
        if (createContainer != null) {
            createContainer.setVisibility(historyShown ? View.GONE : View.VISIBLE);
        }
        panelCreate.setVisibility(create && family == FAMILY_QR ? View.VISIBLE : View.GONE);
        panelBarcodeCreate.setVisibility(create && family == FAMILY_BARCODE ? View.VISIBLE : View.GONE);
        panelHistory.setVisibility(historyShown ? View.VISIBLE : View.GONE);
        historyPage.setShown(historyShown);
        if (deleteHistoryItem != null) {
            deleteHistoryItem.setVisible(historyShown);
        }
    }

    private boolean isScanPartVisible() {
        return !historyShown && (twoPane || mode == MODE_SCAN);
    }

    /** The create page of the current family is on screen (with or without a finished code). */
    private boolean isCreatePartVisible() {
        return !historyShown && (twoPane || mode == MODE_CREATE);
    }

    // =====================================================================================
    // Scan part
    // =====================================================================================

    private void setUpScanPart() {
        cameraController = new LifecycleCameraController(this);
        cameraController.setCameraSelector(CameraSelector.DEFAULT_BACK_CAMERA);
        cameraController.setEnabledUseCases(CameraController.IMAGE_ANALYSIS); // preview + analysis, no photos
        cameraController.setImageAnalysisAnalyzer(decodeExecutor, this::analyzeFrame);
        previewView.setController(cameraController);
        // Cut the camera picture to the rounded corners of its card.
        findViewById(R.id.camera_card).setClipToOutline(true);

        // Flashlight button: icon follows the real torch state.
        torchButton.setOnClickListener(v -> {
            Integer state = cameraController.getTorchState().getValue();
            boolean isOn = state != null && state == TorchState.ON;
            cameraController.enableTorch(!isOn);
        });
        cameraController.getTorchState().observe(this, state -> {
            boolean isOn = state != null && state == TorchState.ON;
            torchButton.setImageResource(isOn ? R.drawable.ic_flashlight_off : R.drawable.ic_flashlight_on);
        });

        findViewById(R.id.btn_from_image).setOnClickListener(v ->
                pickImageLauncher.launch(new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                        .build()));

        permissionButton.setOnClickListener(v -> {
            if (isPermissionPermanentlyDenied()) {
                openAppSettings();
            } else {
                permissionAsked = true;
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
            }
        });

        // Result card buttons
        findViewById(R.id.btn_copy).setOnClickListener(v -> copyResult());
        openButton.setOnClickListener(v -> openResult());
        findViewById(R.id.btn_share_text).setOnClickListener(v -> shareResultText());
        findViewById(R.id.btn_scan_again).setOnClickListener(v -> scanAgain());

        // The frame in the middle of the camera: a square for QR codes, a wide box for barcodes.
        findViewById(R.id.camera_container).addOnLayoutChangeListener(
                (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> updateScanFrameSize());
    }

    private void updateScanFrameSize() {
        View container = findViewById(R.id.camera_container);
        int width = container.getWidth();
        int height = container.getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        if (family == FAMILY_BARCODE) {
            int frameWidth = Math.round(width * 0.8f);
            resizeView(scanFrame, frameWidth, Math.round(Math.min(frameWidth * 0.5f, height * 0.45f)));
        } else {
            int side = Math.round(Math.min(width, height) * 0.6f);
            resizeView(scanFrame, side, side);
        }
    }

    /** Hint over the camera and frame shape follow what is being scanned. */
    private void updateScanTexts() {
        ((TextView) scanHint).setText(family == FAMILY_BARCODE ? R.string.scan_hint_barcode : R.string.scan_hint);
        updateScanFrameSize();
    }

    /** Shows the camera, or the explanation why it can't be shown, and starts/stops the camera. */
    private void updateCameraState() {
        PackageManager pm = getPackageManager();

        if (!pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            showCameraMessage(R.string.no_camera_text, false);
            setCameraBound(false);
            return;
        }

        boolean granted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
        if (!granted) {
            showCameraMessage(R.string.camera_permission_text, true);
            permissionButton.setText(isPermissionPermanentlyDenied()
                    ? R.string.camera_permission_settings
                    : R.string.camera_permission_button);
            setCameraBound(false);
            // Ask automatically once, the first time the scan part is shown.
            if (isScanPartVisible() && !permissionAsked) {
                permissionAsked = true;
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
            }
            return;
        }

        permissionView.setVisibility(View.GONE);
        scanFrame.setVisibility(View.VISIBLE);
        scanHint.setVisibility(lastResult == null ? View.VISIBLE : View.GONE);
        torchButton.setVisibility(pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)
                ? View.VISIBLE : View.GONE);
        // The camera runs only while the scan part is on screen (saves battery).
        setCameraBound(isScanPartVisible());
    }

    private void showCameraMessage(@StringRes int message, boolean showButton) {
        permissionText.setText(message);
        permissionButton.setVisibility(showButton ? View.VISIBLE : View.GONE);
        permissionView.setVisibility(View.VISIBLE);
        scanFrame.setVisibility(View.GONE);
        scanHint.setVisibility(View.GONE);
        torchButton.setVisibility(View.GONE);
    }

    /** True after the user said "Don't ask again" (or denied twice on Android 11+). */
    private boolean isPermissionPermanentlyDenied() {
        return permissionAsked
                && !ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.CAMERA);
    }

    private void openAppSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            toast(R.string.error_no_app);
        }
    }

    private void setCameraBound(boolean bind) {
        if (bind == cameraBound) {
            return;
        }
        cameraBound = bind;
        if (bind) {
            cameraController.bindToLifecycle(this);
        } else {
            cameraController.unbind();
        }
    }

    /** Runs on decodeExecutor for every camera frame (older frames are skipped automatically). */
    private void analyzeFrame(@NonNull ImageProxy image) {
        try {
            if (scanPaused) {
                return;
            }
            int frameFamily = scanFamily;
            Result result;
            if (frameFamily == FAMILY_QR) {
                result = decode(lumaSourceFrom(image), cameraReader); // QR codes are found at any angle
            } else {
                result = decodeBarcodeFrame(image);
            }
            if (result != null && !scanPaused) {
                scanPaused = true;
                ScanInfo info = ScanInfo.from(result); // format, QR level and version, content type...
                String format = Barcodes.displayName(result.getBarcodeFormat());
                mainHandler.post(() -> {
                    if (family == frameFamily && !isDestroyed()) { // the user may have switched pages meanwhile
                        showScanResult(info.text, format, true);
                        historyPage.record(HistoryEntry.scanned(info, HistoryEntry.SOURCE_CAMERA));
                    } else {
                        scanPaused = lastResult != null;
                    }
                });
            }
        } finally {
            image.close(); // must always be closed, otherwise the camera stops sending frames
        }
    }

    /**
     * Linear barcodes are read along rows of pixels, so the frame is first turned upright (as the
     * user sees it). If nothing is found, the frame is also tried as it comes from the sensor,
     * which catches barcodes held across the screen.
     */
    @Nullable
    private Result decodeBarcodeFrame(@NonNull ImageProxy image) {
        LuminanceSource sensor = lumaSourceFrom(image);
        int rotation = image.getImageInfo().getRotationDegrees();
        if (rotation == 0) {
            return decode(sensor, cameraBarcodeReader);
        }
        int width = image.getWidth();
        int height = image.getHeight();
        byte[] upright = Barcodes.rotate(lumaBytes, image.getPlanes()[0].getRowStride(), width, height, rotation,
                uprightBytes);
        uprightBytes = upright;
        boolean swapped = rotation == 90 || rotation == 270;
        int uprightWidth = swapped ? height : width;
        int uprightHeight = swapped ? width : height;
        Result result = decode(new PlanarYUVLuminanceSource(upright, uprightWidth, uprightHeight,
                0, 0, uprightWidth, uprightHeight, false), cameraBarcodeReader);
        return result != null ? result : decode(sensor, cameraBarcodeReader);
    }

    /**
     * Camera frames are YUV_420_888. The first plane (Y) is a grayscale picture,
     * which is all ZXing needs. Rows may be padded, so rowStride can be wider than the image.
     */
    private LuminanceSource lumaSourceFrom(@NonNull ImageProxy image) {
        ImageProxy.PlaneProxy yPlane = image.getPlanes()[0];
        ByteBuffer buffer = yPlane.getBuffer();
        int width = image.getWidth();
        int height = image.getHeight();
        int rowStride = yPlane.getRowStride();
        int size = rowStride * height;
        if (lumaBytes == null || lumaBytes.length != size) {
            lumaBytes = new byte[size];
        }
        buffer.rewind();
        buffer.get(lumaBytes, 0, Math.min(buffer.remaining(), size));
        return new PlanarYUVLuminanceSource(lumaBytes, rowStride, height, 0, 0, width, height, false);
    }

    /** Returns what was found (text and format), or null when there is no code. */
    @Nullable
    private static Result decode(@NonNull LuminanceSource source, @NonNull MultiFormatReader reader) {
        try {
            return reader.decodeWithState(new BinaryBitmap(new HybridBinarizer(source)));
        } catch (NotFoundException e) {
            return null;
        } finally {
            reader.reset();
        }
    }

    /** Decodes a QR code or barcode (depending on the page) from a picture chosen in the photo picker. */
    private void scanPicture(@NonNull Uri uri) {
        int pictureFamily = family;
        decodeExecutor.execute(() -> {
            Result found = null;
            boolean loaded = false;
            try {
                Bitmap bitmap = loadScaledBitmap(uri, 2000);
                if (bitmap != null) {
                    loaded = true;
                    int w = bitmap.getWidth();
                    int h = bitmap.getHeight();
                    int[] pixels = new int[w * h];
                    bitmap.getPixels(pixels, 0, w, 0, 0, w, h);
                    bitmap.recycle();
                    RGBLuminanceSource source = new RGBLuminanceSource(w, h, pixels);
                    if (pictureFamily == FAMILY_QR) {
                        found = decode(source, pictureReader);
                    } else {
                        found = decode(source, pictureBarcodeReader);
                        if (found == null) {
                            // a barcode standing upright in the picture: turn the picture by 90 degrees
                            byte[] turned = Barcodes.rotate(source.getMatrix(), w, w, h, 90);
                            found = decode(new PlanarYUVLuminanceSource(turned, h, w, 0, 0, h, w, false),
                                    pictureBarcodeReader);
                        }
                    }
                }
            } catch (IOException | SecurityException | OutOfMemoryError e) {
                // handled below: loaded stays false or found stays null
            }
            final Result result = found;
            final boolean wasLoaded = loaded;
            mainHandler.post(() -> {
                if (isDestroyed()) {
                    return;
                }
                if (result != null && family == pictureFamily) {
                    ScanInfo info = ScanInfo.from(result);
                    showScanResult(info.text, Barcodes.displayName(result.getBarcodeFormat()), true);
                    historyPage.record(HistoryEntry.scanned(info, HistoryEntry.SOURCE_PICTURE));
                } else if (result == null) {
                    toast(!wasLoaded ? R.string.error_image_load
                            : pictureFamily == FAMILY_QR ? R.string.error_no_qr_in_image
                            : R.string.error_no_barcode_in_image);
                }
            });
        });
    }

    /** Loads a picture, made smaller when its longer side is over maxSide pixels. */
    @Nullable
    private Bitmap loadScaledBitmap(@NonNull Uri uri, int maxSide) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / sample > maxSide) {
            sample *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(in, null, options);
        }
    }

    private void showScanResult(@NonNull String text, @Nullable String format, boolean vibrate) {
        if (isDestroyed()) {
            return;
        }
        lastResult = text;
        lastResultFormat = format;
        scanPaused = true;
        // QR page: "Scanned text"; barcode page: the format, for example "EAN-13".
        if (family == FAMILY_BARCODE && format != null) {
            resultTitle.setText(format);
        } else {
            resultTitle.setText(R.string.scan_result_title);
        }
        resultText.setText(text);
        resultText.scrollTo(0, 0);
        // Links, e-mails, phone numbers... can be opened; other barcodes (product numbers) can be searched.
        boolean canOpen = buildOpenIntent(text) != null;
        openButton.setText(canOpen ? R.string.action_open : R.string.action_search);
        openButton.setIconResource(canOpen ? R.drawable.ic_open : R.drawable.ic_search);
        openButton.setVisibility(canOpen || family == FAMILY_BARCODE ? View.VISIBLE : View.GONE);
        resultCard.setVisibility(View.VISIBLE);
        scanHint.setVisibility(View.GONE);
        if (vibrate) {
            resultCard.performHapticFeedback(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? HapticFeedbackConstants.CONFIRM
                    : HapticFeedbackConstants.VIRTUAL_KEY);
        }
    }

    private void scanAgain() {
        lastResult = null;
        lastResultFormat = null;
        resultCard.setVisibility(View.GONE);
        if (permissionView.getVisibility() != View.VISIBLE) {
            scanHint.setVisibility(View.VISIBLE);
        }
        scanPaused = false;
    }

    private void copyResult() {
        if (lastResult != null) {
            copyText(lastResult);
        }
    }

    @Override
    public void copyText(@NonNull String text) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text));
            // Android 13+ shows its own "Copied" confirmation.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                toast(R.string.toast_copied);
            }
        }
    }

    private void openResult() {
        if (lastResult != null) {
            openText(lastResult);
        }
    }

    @Override
    public boolean canOpenText(@NonNull String text) {
        return buildOpenIntent(text) != null;
    }

    @Override
    public void openText(@NonNull String text) {
        Intent intent = buildOpenIntent(text);
        if (intent == null) {
            // For example a product number from EAN-13: search for it on the web.
            intent = new Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text);
        }
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            toast(R.string.error_no_app);
        }
    }

    /** Web links, e-mail, phone numbers, SMS and map positions can be opened in another app. */
    @Nullable
    private static Intent buildOpenIntent(@NonNull String text) {
        String trimmed = text.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        Uri uri = null;
        if (lower.startsWith("http://") || lower.startsWith("https://")
                || lower.startsWith("mailto:") || lower.startsWith("tel:")
                || lower.startsWith("sms:") || lower.startsWith("smsto:")
                || lower.startsWith("geo:")) {
            uri = Uri.parse(trimmed);
        } else if (lower.startsWith("www.") && !trimmed.contains(" ")) {
            uri = Uri.parse("https://" + trimmed);
        }
        return uri == null ? null : new Intent(Intent.ACTION_VIEW, uri);
    }

    private void shareResultText() {
        if (lastResult == null) {
            return;
        }
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, lastResult);
        startActivity(Intent.createChooser(send, getString(R.string.share_chooser_title)));
    }

    // =====================================================================================
    // Create part
    // =====================================================================================

    private void setUpCreatePart() {
        setUpTypeMenu();
        setUpErrorCorrectionMenu();
        buildForm();

        saveQrButton.setOnClickListener(v -> {
            recordCreatedQr();
            pendingSave = FAMILY_QR;
            saveImageLauncher.launch(getString(R.string.qr_file_name));
        });
        shareQrButton.setOnClickListener(v -> {
            if (currentQr != null) {
                recordCreatedQr();
                shareImage(renderQrForExport(currentQr), getString(R.string.qr_file_name));
            }
        });

        // Keep the QR card square: as wide as the space allows, but at most MAX_QR_CARD_DP.
        int maxCardPx = Math.round(MAX_QR_CARD_DP * getResources().getDisplayMetrics().density);
        findViewById(R.id.qr_frame).addOnLayoutChangeListener(
                (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                        resizeSquare(qrCard, Math.min(right - left, maxCardPx)));

        generateQr();
    }

    // ---- Error correction level ----

    private static final ErrorCorrectionLevel[] LEVELS = {
            ErrorCorrectionLevel.L, ErrorCorrectionLevel.M, ErrorCorrectionLevel.Q, ErrorCorrectionLevel.H};
    /** Share of the code that can be damaged and still be read (ISO/IEC 18004). */
    private static final int[] LEVEL_PERCENT = {7, 15, 25, 30};

    private void setUpErrorCorrectionMenu() {
        NumberFormat numbers = NumberFormat.getIntegerInstance();
        String[] items = new String[LEVELS.length];
        for (int i = 0; i < LEVELS.length; i++) {
            items[i] = getString(R.string.ec_item, LEVELS[i].name(), LEVEL_PERCENT[i],
                    numbers.format(QrCapacity.maxBytes(LEVELS[i])));
        }
        ecDropdown.setSimpleItems(items);
        ecDropdown.setOnItemClickListener((parent, view, position, id) -> {
            userEcLevel = LEVELS[position];
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putString(PREF_EC_LEVEL, userEcLevel.name()).apply();
            updateCapacityCounter();
            generateQr();
        });
        showEcLevelInMenu();
    }

    /** Payment types use level M (their standards say so); everything else uses the user's choice. */
    @NonNull
    private ErrorCorrectionLevel effectiveEcLevel() {
        return currentType.fixedEcLevel != null ? parseLevel(currentType.fixedEcLevel) : userEcLevel;
    }

    @NonNull
    private static ErrorCorrectionLevel parseLevel(@Nullable String name) {
        for (ErrorCorrectionLevel level : LEVELS) {
            if (level.name().equals(name)) {
                return level;
            }
        }
        return ErrorCorrectionLevel.M;
    }

    private void showEcLevelInMenu() {
        ErrorCorrectionLevel level = effectiveEcLevel();
        int index = 1;
        for (int i = 0; i < LEVELS.length; i++) {
            if (LEVELS[i] == level) {
                index = i;
            }
        }
        // the text of the chosen item; false = don't filter the list
        Object item = ecDropdown.getAdapter() != null ? ecDropdown.getAdapter().getItem(index) : null;
        ecDropdown.setText(item != null ? item.toString() : level.name(), false);
        boolean fixed = currentType.fixedEcLevel != null;
        ecLayout.setEnabled(!fixed);
        ecLayout.setHelperText(getString(fixed ? R.string.ec_fixed_payment : R.string.ec_helper));
    }

    /** Text field of the "Text" type: the counter shows the real space left in the QR code. */
    private void updateCapacityCounter() {
        FieldView fieldView = capacityField;
        if (fieldView == null || fieldView.layout == null || fieldView.edit == null) {
            return;
        }
        ErrorCorrectionLevel level = effectiveEcLevel();
        QrCapacity.Usage usage = QrCapacity.measure(fieldView.edit.getText().toString(), level);
        fieldView.layout.setCounterMaxLength(usage.max);
        int helper = usage.unit == QrCapacity.Unit.DIGITS ? R.string.capacity_helper_digits
                : usage.unit == QrCapacity.Unit.CHARACTERS ? R.string.capacity_helper_characters
                : R.string.capacity_helper_bytes;
        fieldView.layout.setHelperText(getString(helper, level.name()));
    }

    @NonNull
    private String unitName(@NonNull QrCapacity.Unit unit) {
        return getString(unit == QrCapacity.Unit.DIGITS ? R.string.unit_digits
                : unit == QrCapacity.Unit.CHARACTERS ? R.string.unit_characters : R.string.unit_bytes);
    }

    // ---- QR type menu (drop-down with search) ----

    private void setUpTypeMenu() {
        typeAdapter = new QrTypes.TypeAdapter(this);
        typeDropdown.setAdapter(typeAdapter);
        showTypeInMenu();

        // Tapping the menu opens the whole list (Material's drop-down does the opening);
        // typing filters it, for example "wifi", "kontakt", "platba", "insta".
        View.OnFocusChangeListener materialListener = typeDropdown.getOnFocusChangeListener();
        typeDropdown.setOnFocusChangeListener((v, hasFocus) -> {
            if (materialListener != null) {
                materialListener.onFocusChange(v, hasFocus); // keeps the arrow icon working
            }
            if (hasFocus) {
                typeAdapter.showAll();
                typeLayout.setStartIconDrawable(R.drawable.ic_search);
            } else {
                showTypeInMenu(); // put the name of the chosen type back after a search
            }
        });

        typeDropdown.setOnItemClickListener((parent, view, position, id) ->
                selectType(typeAdapter.getItem(position)));

        // Keyboard "Done" picks the first search result.
        typeDropdown.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) {
                return false;
            }
            String typed = QrTypes.normalize(typeDropdown.getText());
            boolean searched = !typed.isEmpty()
                    && !typed.equals(QrTypes.normalize(getString(currentType.label)));
            if (searched && typeAdapter.getCount() > 0) {
                selectType(typeAdapter.getItem(0));
            } else {
                finishTypeSearch();
            }
            return true;
        });
    }

    private void selectType(@NonNull QrTypes.Type type) {
        boolean changed = type != currentType;
        currentType = type;
        finishTypeSearch();
        if (changed) {
            buildForm();
            showEcLevelInMenu();
            generateQr();
        }
    }

    private void finishTypeSearch() {
        typeDropdown.dismissDropDown();
        hideKeyboard();
        typeDropdown.clearFocus(); // focus goes to the panel itself (see panel_create.xml)
        showTypeInMenu();
    }

    /** Shows the chosen type's name and icon in the menu field. */
    private void showTypeInMenu() {
        typeDropdown.setText(getString(currentType.label), false); // false = don't filter the list
        typeLayout.setStartIconDrawable(currentType.icon);
        typeAdapter.showAll();
    }

    // ---- The form of the chosen type ----

    /** One input of the form and the views that show it. */
    private static final class FieldView {
        final QrTypes.Field field;
        @Nullable
        TextInputLayout layout; // null for a check box
        @Nullable
        EditText edit;          // null for a check box

        FieldView(QrTypes.Field field) {
            this.field = field;
        }
    }

    /** Creates the inputs of currentType. Values typed earlier under the same key are filled in again. */
    private void buildForm() {
        cancelPendingWork();
        fieldsContainer.removeAllViews();
        fieldViews.clear();
        capacityField = null;
        LayoutInflater inflater = getLayoutInflater();
        for (QrTypes.Field field : currentType.fields) {
            FieldView fieldView = new FieldView(field);
            fieldViews.add(fieldView);
            switch (field.kind) {
                case CHECK:
                    fieldsContainer.addView(createCheckBox(inflater, field));
                    break;
                case CHOICE:
                    fieldsContainer.addView(createChoice(inflater, fieldView));
                    break;
                default:
                    fieldsContainer.addView(createTextField(inflater, fieldView));
                    break;
            }
        }
    }

    private View createCheckBox(LayoutInflater inflater, QrTypes.Field field) {
        MaterialCheckBox box = (MaterialCheckBox) inflater.inflate(R.layout.item_qr_check, fieldsContainer, false);
        box.setText(field.label);
        box.setSaveEnabled(false); // the form keeps its own state (formValues)
        box.setChecked("true".equals(formValues.get(field.key)));
        box.setOnCheckedChangeListener((button, checked) -> {
            formValues.put(field.key, String.valueOf(checked));
            scheduleGenerate();
        });
        return box;
    }

    private View createChoice(LayoutInflater inflater, FieldView fieldView) {
        QrTypes.Field field = fieldView.field;
        TextInputLayout layout = (TextInputLayout) inflater.inflate(R.layout.item_qr_choice, fieldsContainer, false);
        MaterialAutoCompleteTextView menu = (MaterialAutoCompleteTextView) layout.getEditText();
        layout.setHint(field.label);
        String[] labels = new String[field.choiceLabels.length];
        int selected = 0;
        for (int i = 0; i < labels.length; i++) {
            labels[i] = getString(field.choiceLabels[i]);
            if (field.choiceValues[i].equals(formValues.get(field.key))) {
                selected = i;
            }
        }
        formValues.put(field.key, field.choiceValues[selected]);
        if (menu != null) {
            menu.setSaveEnabled(false);
            menu.setSimpleItems(labels);
            menu.setText(labels[selected], false);
            menu.setOnItemClickListener((parent, view, position, id) -> {
                formValues.put(field.key, field.choiceValues[position]);
                scheduleGenerate();
            });
        }
        fieldView.layout = layout;
        fieldView.edit = menu;
        return layout;
    }

    private View createTextField(LayoutInflater inflater, FieldView fieldView) {
        QrTypes.Field field = fieldView.field;
        TextInputLayout layout = (TextInputLayout) inflater.inflate(R.layout.item_qr_field, fieldsContainer, false);
        EditText edit = layout.getEditText();
        fieldView.layout = layout;
        fieldView.edit = edit;
        if (edit == null) {
            return layout;
        }
        layout.setHint(field.required ? getString(field.label) + " *" : getString(field.label));
        if (field.helper != 0) {
            layout.setHelperText(getString(field.helper));
        }
        if (field.qrCapacity) {
            // Counts what the QR code really stores (bytes, or digits/characters for number-only
            // and A-Z texts) against the real maximum for the chosen error correction level.
            capacityField = fieldView;
            edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7089)}); // never more fits
            layout.setCounterEnabled(true);
            layout.setLengthCounter(text ->
                    text == null ? 0 : QrCapacity.measure(text.toString(), effectiveEcLevel()).used);
        } else if (field.maxLength > 0) {
            edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(field.maxLength)});
            layout.setCounterEnabled(true);
            layout.setCounterMaxLength(field.maxLength);
        }
        setKeyboard(edit, field.kind);
        edit.setSaveEnabled(false); // the form keeps its own state (formValues)

        String saved = formValues.get(field.key);
        edit.setText(saved == null ? "" : saved);
        // The text may have been shortened by the length limit of this field.
        formValues.put(field.key, edit.getText().toString());

        if (field.qrCapacity) {
            updateCapacityCounter();
        }
        if (field.kind == QrTypes.Kind.DATETIME) {
            edit.setOnClickListener(v -> pickDateTime(fieldView));
            updateDateIcon(fieldView);
        } else {
            layout.setEndIconMode(TextInputLayout.END_ICON_CLEAR_TEXT);
        }
        edit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                formValues.put(field.key, s.toString());
                if (field.kind == QrTypes.Kind.DATETIME) {
                    updateDateIcon(fieldView);
                }
                if (field.qrCapacity) {
                    updateCapacityCounter();
                }
                scheduleGenerate();
            }
        });
        return layout;
    }

    /** Picks the keyboard that fits the field (numbers, e-mail, phone, ...). */
    private static void setKeyboard(@NonNull EditText edit, @NonNull QrTypes.Kind kind) {
        switch (kind) {
            case TEXT_MULTI:
                edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                        | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                edit.setMinLines(2);
                edit.setMaxLines(6);
                edit.setGravity(Gravity.TOP | Gravity.START);
                break;
            case NAME:
                edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PERSON_NAME
                        | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
                break;
            case URI:
            case USERNAME:
                edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
                break;
            case EMAIL:
                edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
                break;
            case PHONE:
                edit.setInputType(InputType.TYPE_CLASS_PHONE);
                break;
            case NUMBER:
                edit.setInputType(InputType.TYPE_CLASS_NUMBER);
                break;
            case DECIMAL:
            case SIGNED_DECIMAL:
                // Accept both 250.50 and 250,50 (Czech keyboards often show only the comma).
                boolean signed = kind == QrTypes.Kind.SIGNED_DECIMAL;
                edit.setKeyListener(DigitsKeyListener.getInstance(signed ? "0123456789.,-" : "0123456789.,"));
                edit.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL
                        | (signed ? InputType.TYPE_NUMBER_FLAG_SIGNED : 0));
                break;
            case PASSWORD:
                // Visible on purpose: the password ends up readable in the QR code anyway.
                edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
                break;
            case DATETIME:
                // Not typed: a tap opens the date and time pickers.
                edit.setInputType(InputType.TYPE_NULL);
                edit.setKeyListener(null);
                edit.setFocusable(false);
                edit.setCursorVisible(false);
                edit.setLongClickable(false);
                break;
            case TEXT:
            default:
                edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
                break;
        }
    }

    // ---- Date and time fields (calendar event) ----

    private static final Pattern DATE_TIME = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2}) (\\d{2}):(\\d{2})");

    /** Calendar icon opens the pickers; an optional field that has a date gets a clear icon instead. */
    private void updateDateIcon(@NonNull FieldView fieldView) {
        TextInputLayout layout = fieldView.layout;
        if (layout == null) {
            return;
        }
        boolean canClear = !fieldView.field.required && !getValue(fieldView.field.key).isEmpty();
        layout.setEndIconMode(TextInputLayout.END_ICON_CUSTOM);
        if (canClear) {
            layout.setEndIconDrawable(R.drawable.ic_close);
            layout.setEndIconContentDescription(R.string.action_clear);
            layout.setEndIconOnClickListener(v -> {
                if (fieldView.edit != null) {
                    fieldView.edit.setText("");
                }
            });
        } else {
            layout.setEndIconDrawable(R.drawable.ic_pick_date);
            layout.setEndIconContentDescription(R.string.action_pick_date);
            layout.setEndIconOnClickListener(v -> pickDateTime(fieldView));
        }
    }

    /** Date picker, then time picker; the result is written as "yyyy-MM-dd HH:mm". */
    private void pickDateTime(@NonNull FieldView fieldView) {
        Calendar initial = parseDateTime(getValue(fieldView.field.key));
        if (initial == null && "end".equals(fieldView.field.key)) {
            initial = parseDateTime(getValue("start")); // end: one hour after the start
            if (initial != null) {
                initial.add(Calendar.HOUR_OF_DAY, 1);
            }
        }
        if (initial == null) {
            initial = Calendar.getInstance(); // the next full hour
            initial.add(Calendar.HOUR_OF_DAY, 1);
            initial.set(Calendar.MINUTE, 0);
        }
        int hour = initial.get(Calendar.HOUR_OF_DAY);
        int minute = initial.get(Calendar.MINUTE);

        // The date picker works with midnight UTC of the chosen day.
        Calendar utcDay = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utcDay.clear();
        utcDay.set(initial.get(Calendar.YEAR), initial.get(Calendar.MONTH), initial.get(Calendar.DAY_OF_MONTH));

        MaterialDatePicker<Long> datePicker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.pick_date)
                .setSelection(utcDay.getTimeInMillis())
                .build();
        datePicker.addOnPositiveButtonClickListener(selection -> {
            Calendar day = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            day.setTimeInMillis(selection);
            MaterialTimePicker timePicker = new MaterialTimePicker.Builder()
                    .setTimeFormat(DateFormat.is24HourFormat(this) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                    .setHour(hour)
                    .setMinute(minute)
                    .setTitleText(R.string.pick_time)
                    .build();
            timePicker.addOnPositiveButtonClickListener(v -> {
                String value = String.format(Locale.ROOT, "%04d-%02d-%02d %02d:%02d",
                        day.get(Calendar.YEAR), day.get(Calendar.MONTH) + 1, day.get(Calendar.DAY_OF_MONTH),
                        timePicker.getHour(), timePicker.getMinute());
                if (fieldView.edit != null) {
                    fieldView.edit.setText(value); // the text watcher saves it and redraws the code
                }
            });
            timePicker.show(getSupportFragmentManager(), "qr_time_picker");
        });
        datePicker.show(getSupportFragmentManager(), "qr_date_picker");
    }

    @Nullable
    private static Calendar parseDateTime(@NonNull String value) {
        Matcher m = DATE_TIME.matcher(value.trim());
        if (!m.matches()) {
            return null;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)) - 1, Integer.parseInt(m.group(3)),
                Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)));
        return calendar;
    }

    // ---- Making the code ----

    @NonNull
    private String getValue(@NonNull String key) {
        String value = formValues.get(key);
        return value == null ? "" : value;
    }

    /** Redraw shortly after the user stops typing, not on every key press. */
    private void scheduleGenerate() {
        cancelPendingWork();
        mainHandler.postDelayed(generateQrRunnable, GENERATE_DELAY_MS);
    }

    private void cancelPendingWork() {
        mainHandler.removeCallbacks(generateQrRunnable);
        if (pendingErrorRunnable != null) {
            mainHandler.removeCallbacks(pendingErrorRunnable);
            pendingErrorRunnable = null;
        }
    }

    private void generateQr() {
        cancelPendingWork();
        for (FieldView fieldView : fieldViews) {
            clearError(fieldView);
        }
        String payload;
        try {
            payload = currentType.build(new QrTypes.Values(formValues));
        } catch (QrPayloads.FieldException e) {
            showQr(null, null);
            showFieldError(e.field, errorText(e.reason));
            return;
        }
        if (payload == null) {
            showQr(null, null); // a required field is still empty
            return;
        }
        ErrorCorrectionLevel level = effectiveEcLevel();
        QrCapacity.Usage usage = QrCapacity.measure(payload, level);
        try {
            currentQrLevel = level;
            showQr(encodeQr(payload, level), payload);
            showCapacity(usage, level);
        } catch (WriterException | IllegalArgumentException e) {
            showQr(null, null);
            NumberFormat numbers = NumberFormat.getIntegerInstance();
            showFieldError(longestFieldKey(), getString(R.string.error_too_long_level, level.name(),
                    numbers.format(usage.used), numbers.format(usage.max), unitName(usage.unit)));
        }
    }

    /** "1,234 of 2,331 bytes (53 %) · version 27 · level M" under the code. */
    private void showCapacity(@NonNull QrCapacity.Usage usage, @NonNull ErrorCorrectionLevel level) {
        if (currentQr == null) {
            return;
        }
        NumberFormat numbers = NumberFormat.getIntegerInstance();
        int percent = usage.max > 0 ? (int) Math.ceil(usage.used * 100.0 / usage.max) : 0;
        int version = (currentQr.getWidth() - 2 * QR_MARGIN - 17) / 4; // a version-v code is 4v+17 modules wide
        qrCapacityText.setText(getString(R.string.qr_capacity, numbers.format(usage.used),
                numbers.format(usage.max), unitName(usage.unit), percent, version, level.name()));
    }

    private void showFieldError(@Nullable String key, @StringRes int message) {
        showFieldError(key, getString(message));
    }

    /** Shows the error under the field; while the user is typing in it, only after a short pause. */
    private void showFieldError(@Nullable String key, @NonNull String message) {
        FieldView target = null;
        for (FieldView fieldView : fieldViews) {
            if (fieldView.field.key.equals(key) && fieldView.layout != null) {
                target = fieldView;
            }
        }
        if (target == null) {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            return;
        }
        TextInputLayout layout = target.layout;
        Runnable show = () -> layout.setError(message);
        if (target.edit != null && target.edit.hasFocus()) {
            pendingErrorRunnable = show;
            mainHandler.postDelayed(show, ERROR_DELAY_MS);
        } else {
            show.run();
        }
    }

    private static void clearError(@NonNull FieldView fieldView) {
        if (fieldView.layout != null && fieldView.layout.getError() != null) {
            fieldView.layout.setError(null);
            fieldView.layout.setErrorEnabled(false); // gives back the space the error text took
        }
    }

    @Nullable
    private String longestFieldKey() {
        String best = null;
        int bestLength = -1;
        for (FieldView fieldView : fieldViews) {
            int length = getValue(fieldView.field.key).length();
            if (fieldView.layout != null && length > bestLength) {
                best = fieldView.field.key;
                bestLength = length;
            }
        }
        return best;
    }

    @StringRes
    private static int errorText(@NonNull String reason) {
        switch (reason) {
            case QrPayloads.INVALID_NUMBER:
                return R.string.error_number;
            case QrPayloads.INVALID_IBAN:
                return R.string.error_iban;
            case QrPayloads.INVALID_ACCOUNT:
                return R.string.error_account;
            case QrPayloads.INVALID_AMOUNT:
                return R.string.error_amount;
            case QrPayloads.INVALID_LATITUDE:
                return R.string.error_latitude;
            case QrPayloads.INVALID_LONGITUDE:
                return R.string.error_longitude;
            case QrPayloads.INVALID_DATE:
                return R.string.error_date;
            case QrPayloads.END_BEFORE_START:
                return R.string.error_end_before_start;
            case QrPayloads.TOO_LONG:
                return R.string.error_too_long;
            default:
                return R.string.error_invalid;
        }
    }

    /**
     * Encodes the text as a QR code (1 element of the matrix = 1 module of the code).
     * Plain ASCII text (most links) is encoded without a character-set marker, which every scanner reads.
     * Text with other characters (for example Czech letters) is encoded as UTF-8 and marked as such.
     */
    private static BitMatrix encodeQr(@NonNull String text, @NonNull ErrorCorrectionLevel level)
            throws WriterException {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.ERROR_CORRECTION, level); // L 7 %, M 15 %, Q 25 %, H 30 % may be damaged
        hints.put(EncodeHintType.MARGIN, QR_MARGIN); // the white border the QR standard asks for, in modules
        if (!isAscii(text)) {
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        }
        return new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints);
    }

    private static boolean isAscii(@NonNull String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) > 127) {
                return false;
            }
        }
        return true;
    }

    private void showQr(@Nullable BitMatrix matrix, @Nullable String payload) {
        currentQr = matrix;
        currentQrPayload = matrix != null ? payload : null;
        boolean hasQr = matrix != null;
        qrContentBox.setVisibility(hasQr ? View.VISIBLE : View.GONE);
        qrContent.setText(hasQr ? payload : null);
        if (!hasQr) {
            qrCapacityText.setText(null);
        }
        qrPlaceholder.setVisibility(hasQr ? View.GONE : View.VISIBLE);
        qrImage.setVisibility(hasQr ? View.VISIBLE : View.GONE);
        saveQrButton.setEnabled(hasQr);
        shareQrButton.setEnabled(hasQr);
        // White card under the code (also in dark mode), themed card for the empty state.
        qrCard.setCardBackgroundColor(hasQr
                ? Color.WHITE
                : MaterialColors.getColor(qrCard, com.google.android.material.R.attr.colorSurfaceContainerHigh));
        if (hasQr) {
            int scale = Math.max(1, (int) Math.ceil(600.0 / matrix.getWidth()));
            BitmapDrawable drawable = new BitmapDrawable(getResources(), renderQr(matrix, scale));
            drawable.setFilterBitmap(false); // sharp edges when the picture is scaled up
            qrImage.setImageDrawable(drawable);
        } else {
            qrImage.setImageDrawable(null);
        }
    }

    /** Draws the code black on white; every module becomes a scale x scale square of pixels. */
    private static Bitmap renderQr(@NonNull BitMatrix matrix, int scale) {
        int width = matrix.getWidth() * scale;
        int height = matrix.getHeight() * scale;
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            int rowStart = y * width;
            int moduleY = y / scale;
            for (int x = 0; x < width; x++) {
                pixels[rowStart + x] = matrix.get(x / scale, moduleY) ? Color.BLACK : Color.WHITE;
            }
        }
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
        return bitmap;
    }

    private Bitmap renderQrForExport(@NonNull BitMatrix matrix) {
        return renderQr(matrix, Math.max(1, EXPORT_SIZE_PX / matrix.getWidth()));
    }

    /** Writes the PNG to the place the user picked in the "save as" screen (no storage permission needed). */
    private void saveImageTo(@NonNull Uri uri) {
        Bitmap bitmap = pendingSave == FAMILY_BARCODE
                ? renderBarcodeForExport()
                : currentQr != null ? renderQrForExport(currentQr) : null;
        if (bitmap == null) {
            return;
        }
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) {
                throw new IOException("No output stream for " + uri);
            }
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            toast(R.string.toast_saved);
        } catch (IOException | SecurityException e) {
            toast(R.string.error_save);
        }
    }

    /** Saves the PNG into the app's cache and shares it through FileProvider (see AndroidManifest.xml). */
    @Override
    public void shareImage(@NonNull Bitmap bitmap, @NonNull String fileName) {
        try {
            File folder = new File(getCacheDir(), "shared");
            if (!folder.isDirectory() && !folder.mkdirs()) {
                throw new IOException("Cannot create " + folder);
            }
            File file = new File(folder, fileName);
            try (OutputStream out = new FileOutputStream(file)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent send = new Intent(Intent.ACTION_SEND)
                    .setType("image/png")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri("", uri)); // shows a preview in the share sheet
            startActivity(Intent.createChooser(send, getString(R.string.share_chooser_title)));
        } catch (IOException | IllegalArgumentException e) {
            toast(R.string.error_save);
        }
    }

    // =====================================================================================
    // Barcode creating part
    // =====================================================================================

    private int lastBarcodeCardWidth;

    private void setUpBarcodePart() {
        String[] names = new String[Barcodes.CREATE.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = Barcodes.CREATE.get(i).name();
        }
        barcodeFormatDropdown.setSimpleItems(names);
        barcodeFormatDropdown.setText(barcodeSpec.name(), false); // false = don't filter the list
        barcodeFormatDropdown.setOnItemClickListener((parent, view, position, id) -> {
            barcodeSpec = Barcodes.CREATE.get(position);
            applyBarcodeSpec();
            generateBarcode();
        });

        applyBarcodeSpec();
        barcodeInput.setText(barcodeText);
        barcodeText = barcodeInput.getText().toString(); // the filters of the format may have changed it
        barcodeInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                barcodeText = s.toString();
                cancelBarcodeWork();
                mainHandler.postDelayed(generateBarcodeRunnable, GENERATE_DELAY_MS);
            }
        });
        barcodeInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                hideKeyboard();
                barcodeInput.clearFocus();
                return true;
            }
            return false;
        });

        saveBarcodeButton.setOnClickListener(v -> {
            recordCreatedBarcode();
            pendingSave = FAMILY_BARCODE;
            saveImageLauncher.launch(getString(R.string.barcode_file_name));
        });
        shareBarcodeButton.setOnClickListener(v -> {
            Bitmap bitmap = renderBarcodeForExport();
            if (bitmap != null) {
                recordCreatedBarcode();
                shareImage(bitmap, getString(R.string.barcode_file_name));
            }
        });

        // Card: as wide as the space allows, at most MAX_BARCODE_CARD_DP; redrawn sharp for its width.
        int maxCardPx = Math.round(MAX_BARCODE_CARD_DP * getResources().getDisplayMetrics().density);
        findViewById(R.id.barcode_frame).addOnLayoutChangeListener(
                (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                    int width = Math.min(right - left, maxCardPx);
                    resizeView(barcodeCard, width, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (width > 0 && width != lastBarcodeCardWidth) {
                        lastBarcodeCardWidth = width;
                        v.post(() -> showBarcode(currentBarcode, currentBarcodeContent, currentBarcodeSpec));
                    }
                });

        generateBarcode();
    }

    /** Keyboard, length limit, capitals and help text for the chosen barcode type. */
    private void applyBarcodeSpec() {
        Barcodes.Spec spec = barcodeSpec;
        barcodeInputLayout.setHelperText(getString(spec.helper));
        List<InputFilter> filters = new ArrayList<>();
        if (spec.maxLength > 0) {
            filters.add(new InputFilter.LengthFilter(spec.maxLength));
        }
        if (spec.upperCase) {
            filters.add(new InputFilter.AllCaps());
        }
        barcodeInput.setFilters(filters.toArray(new InputFilter[0]));
        barcodeInputLayout.setCounterEnabled(spec.maxLength > 0);
        if (spec.maxLength > 0) {
            barcodeInputLayout.setCounterMaxLength(spec.maxLength);
        }
        int inputType;
        if (spec.digitsOnly) {
            inputType = InputType.TYPE_CLASS_NUMBER;
        } else if (spec.twoD) {
            inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        } else if (spec.upperCase) {
            inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        } else {
            inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        }
        barcodeInput.setInputType(inputType);
        if (spec.twoD) {
            barcodeInput.setMaxLines(6);
        }
        // Run the new filters over the text that is already there (e.g. capitals for Code 39).
        barcodeInput.setText(barcodeInput.getText().toString());
        barcodeInput.setSelection(barcodeInput.getText().length());
    }

    private void cancelBarcodeWork() {
        mainHandler.removeCallbacks(generateBarcodeRunnable);
        if (pendingBarcodeErrorRunnable != null) {
            mainHandler.removeCallbacks(pendingBarcodeErrorRunnable);
            pendingBarcodeErrorRunnable = null;
        }
    }

    private void generateBarcode() {
        cancelBarcodeWork();
        if (barcodeInputLayout.getError() != null) {
            barcodeInputLayout.setError(null);
            barcodeInputLayout.setErrorEnabled(false);
        }
        String input = barcodeText;
        if (input.trim().isEmpty()) {
            showBarcode(null, null, null);
            return;
        }
        Barcodes.Spec spec = barcodeSpec;
        try {
            String content = Barcodes.prepare(spec, input);
            showBarcode(Barcodes.encode(spec, content), content, spec);
        } catch (Barcodes.InputException e) {
            showBarcode(null, null, null);
            showBarcodeError(barcodeErrorText(e));
        } catch (WriterException e) {
            showBarcode(null, null, null);
            showBarcodeError(getString(R.string.barcode_error_too_long));
        }
    }

    @NonNull
    private String barcodeErrorText(@NonNull Barcodes.InputException e) {
        switch (e.reason) {
            case Barcodes.DIGITS_ONLY:
                return getString(R.string.barcode_error_digits);
            case Barcodes.LENGTH: {
                String[] lengths = e.detail.split("/");
                return getString(R.string.barcode_error_length, lengths[0], lengths[lengths.length - 1]);
            }
            case Barcodes.MIN_LENGTH:
                return getString(R.string.barcode_error_min_length, e.detail);
            case Barcodes.CHECK_DIGIT:
                return getString(R.string.barcode_error_check_digit, e.detail);
            case Barcodes.NUMBER_SYSTEM:
                return getString(R.string.barcode_error_upce_system);
            case Barcodes.EVEN_LENGTH:
                return getString(R.string.barcode_error_even);
            case Barcodes.CHARACTER:
                return getString(R.string.barcode_error_character, e.detail);
            default:
                return getString(R.string.barcode_error_too_long);
        }
    }

    /** Like the QR form: while typing, the error appears only after a short pause. */
    private void showBarcodeError(@NonNull String message) {
        Runnable show = () -> barcodeInputLayout.setError(message);
        if (barcodeInput.hasFocus()) {
            pendingBarcodeErrorRunnable = show;
            mainHandler.postDelayed(show, ERROR_DELAY_MS);
        } else {
            show.run();
        }
    }

    private void showBarcode(@Nullable BitMatrix matrix, @Nullable String content, @Nullable Barcodes.Spec spec) {
        currentBarcode = matrix;
        currentBarcodeContent = content;
        currentBarcodeSpec = spec;
        boolean has = matrix != null && content != null && spec != null;
        barcodePlaceholder.setVisibility(has ? View.GONE : View.VISIBLE);
        barcodeImage.setVisibility(has ? View.VISIBLE : View.GONE);
        saveBarcodeButton.setEnabled(has);
        shareBarcodeButton.setEnabled(has);
        barcodeCard.setCardBackgroundColor(has
                ? Color.WHITE
                : MaterialColors.getColor(barcodeCard, com.google.android.material.R.attr.colorSurfaceContainerHigh));
        // "Encoded: 5901234123457" when the check digit was added or the text was changed.
        boolean changed = has && !content.equals(barcodeText);
        barcodeInfo.setVisibility(changed ? View.VISIBLE : View.GONE);
        barcodeInfo.setText(changed ? getString(R.string.barcode_encoded, content) : null);
        if (!has) {
            barcodeImage.setImageDrawable(null);
            return;
        }
        // Drawn pixel for pixel for the space on screen, so bars and text stay sharp.
        int available = barcodeCard.getWidth() - barcodeImage.getPaddingLeft() - barcodeImage.getPaddingRight();
        if (available <= 0) {
            available = 600;
        }
        Bitmap bitmap = renderBarcode(matrix, content, spec, available, false);
        barcodeImage.setScaleType(bitmap.getWidth() > available
                ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER);
        BitmapDrawable drawable = new BitmapDrawable(getResources(), bitmap);
        drawable.setFilterBitmap(bitmap.getWidth() > available); // smooth only when it must shrink
        barcodeImage.setImageDrawable(drawable);
    }

    @Nullable
    private Bitmap renderBarcodeForExport() {
        if (currentBarcode == null || currentBarcodeContent == null || currentBarcodeSpec == null) {
            return null;
        }
        return renderBarcode(currentBarcode, currentBarcodeContent, currentBarcodeSpec, EXPORT_SIZE_PX, true);
    }

    /**
     * Draws a barcode black on white. Linear barcodes get tall bars, a quiet zone left and right and
     * their text underneath; 2D symbols get a white border. atLeast = true: at least targetWidth pixels
     * wide (for the PNG), false: at most targetWidth if possible (for the screen).
     */
    @NonNull
    private static Bitmap renderBarcode(@NonNull BitMatrix matrix, @NonNull String content,
                                        @NonNull Barcodes.Spec spec, int targetWidth, boolean atLeast) {
        if (spec.twoD) {
            int quiet = Barcodes.MATRIX_QUIET_ZONE;
            int modulesWide = matrix.getWidth() + 2 * quiet;
            int scale = moduleScale(targetWidth, modulesWide, atLeast);
            int width = modulesWide * scale;
            int height = (matrix.getHeight() + 2 * quiet) * scale;
            return toBitmap(Barcodes.toPixels(matrix, scale, scale, quiet, quiet), width, height);
        }
        int quiet = Barcodes.LINEAR_QUIET_ZONE;
        int modulesWide = matrix.getWidth() + 2 * quiet;
        int scale = moduleScale(targetWidth, modulesWide, atLeast);
        int width = modulesWide * scale;
        int barHeight = Math.round(Math.min(modulesWide * Barcodes.LINEAR_HEIGHT_RATIO, 80f) * scale);
        int[] bars = Barcodes.toPixels(matrix, scale, barHeight, quiet, 0); // the 1-row matrix, made tall

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.BLACK);
        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextAlign(Paint.Align.CENTER);
        float textSize = Math.min(width * 0.08f, 12f * scale);
        paint.setTextSize(textSize);
        while (textSize > 6f && paint.measureText(content) > width * 0.92f) {
            textSize *= 0.9f;
            paint.setTextSize(textSize);
        }
        Paint.FontMetrics metrics = paint.getFontMetrics();
        int pad = 4 * scale;
        int gap = Math.round(textSize * 0.25f);
        int textHeight = Math.round(metrics.descent - metrics.ascent);
        int height = pad + barHeight + gap + textHeight + pad;

        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.WHITE);
        bitmap.setPixels(bars, 0, width, 0, pad, width, barHeight);
        new Canvas(bitmap).drawText(content, width / 2f, pad + barHeight + gap - metrics.ascent, paint);
        return bitmap;
    }

    private static int moduleScale(int targetWidth, int modules, boolean atLeast) {
        int scale = atLeast ? (int) Math.ceil((double) targetWidth / modules) : targetWidth / modules;
        return Math.max(1, scale);
    }

    private static Bitmap toBitmap(@NonNull int[] pixels, int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
        return bitmap;
    }

    // =====================================================================================
    // History (the page itself is in HistoryPage.java)
    // =====================================================================================

    /**
     * Created codes go into the history when they are saved or shared, or when the user leaves the
     * create page (or the app) with a finished code on it. The same code is not added twice in a row.
     */
    private void recordVisibleCreatedCode() {
        if (historyPage == null || !isCreatePartVisible()) {
            return;
        }
        if (family == FAMILY_QR) {
            recordCreatedQr();
        } else {
            recordCreatedBarcode();
        }
    }

    private void recordCreatedQr() {
        BitMatrix matrix = currentQr;
        String payload = currentQrPayload;
        if (matrix == null || payload == null) {
            return;
        }
        String key = currentType.id + "\n" + currentQrLevel.name() + "\n" + payload;
        if (key.equals(recordedQrKey)) {
            return;
        }
        recordedQrKey = key;
        int version = (matrix.getWidth() - 2 * QR_MARGIN - 17) / 4;
        historyPage.record(HistoryEntry.created(payload, BarcodeFormat.QR_CODE.name(), currentType.id,
                currentQrLevel.name(), version));
    }

    private void recordCreatedBarcode() {
        String content = currentBarcodeContent;
        Barcodes.Spec spec = currentBarcodeSpec;
        if (currentBarcode == null || content == null || spec == null) {
            return;
        }
        String key = spec.format.name() + "\n" + content;
        if (key.equals(recordedBarcodeKey)) {
            return;
        }
        recordedBarcodeKey = key;
        historyPage.record(HistoryEntry.created(content, spec.format.name(), null, null, null));
    }

    /**
     * Draws a code from the history again. QR codes use their stored level; barcodes are checked like
     * on the create page. Returns null for formats ZXing can read but not write (e.g. GS1 DataBar).
     */
    @Override
    @Nullable
    public Bitmap renderHistoryCode(@NonNull HistoryEntry entry, int targetWidth, boolean atLeast) {
        try {
            BarcodeFormat format = BarcodeFormat.valueOf(entry.format);
            if (format == BarcodeFormat.QR_CODE) {
                BitMatrix matrix = encodeQr(entry.content, parseLevel(entry.ecLevel));
                return renderQr(matrix, moduleScale(targetWidth, matrix.getWidth(), atLeast));
            }
            Barcodes.Spec spec = Barcodes.specFor(entry.format);
            if (spec.format != format) {
                return null; // not one of the formats the app can create
            }
            String content = Barcodes.prepare(spec, entry.content);
            return renderBarcode(Barcodes.encode(spec, content), content, spec, targetWidth, atLeast);
        } catch (WriterException | Barcodes.InputException | IllegalArgumentException e) {
            return null;
        }
    }

    // =====================================================================================
    // Small helpers
    // =====================================================================================

    /** Makes the view a square of the given size (only when the size really changes). */
    private static void resizeSquare(@NonNull View view, int side) {
        resizeView(view, side, side);
    }

    /** Sets the view's size; height can also be ViewGroup.LayoutParams.WRAP_CONTENT. */
    private static void resizeView(@NonNull View view, int width, int height) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (width <= 0 || (params.width == width && params.height == height)) {
            return;
        }
        params.width = width;
        params.height = height;
        // Not allowed in the middle of a layout pass, so do it right after.
        view.post(view::requestLayout);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            View focused = getCurrentFocus();
            View view = focused != null ? focused : getWindow().getDecorView();
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    private void toast(@StringRes int message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
