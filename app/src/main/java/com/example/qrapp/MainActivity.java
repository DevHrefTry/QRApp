package com.example.qrapp; // <- KEEP YOUR OWN package LINE HERE (the first line of your current MainActivity.java)

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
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

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.EncodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.RGBLuminanceSource;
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
import java.util.Collections;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One screen with two parts:
 *  - Scan:   live camera (CameraX) + QR decoding (ZXing), or decoding a picture from the gallery.
 *  - Create: text field -> QR code (ZXing), which can be saved as PNG or shared.
 *
 * Phones in portrait show one part at a time (switched by the buttons at the top).
 * Screens 600dp and wider (tablets, phones in landscape) show both parts side by side,
 * thanks to res/layout-w600dp/activity_main.xml.
 */
public class MainActivity extends AppCompatActivity {

    private static final String KEY_MODE = "mode";
    private static final String KEY_RESULT = "scan_result";
    private static final String KEY_PERMISSION_ASKED = "permission_asked";

    private static final int MODE_SCAN = 0;
    private static final int MODE_CREATE = 1;

    /** Largest size of the QR card on screen. */
    private static final int MAX_QR_CARD_DP = 360;
    /** Size of the saved/shared PNG (about this many pixels wide). */
    private static final int EXPORT_SIZE_PX = 1024;
    /** Wait this long after the last key press before redrawing the QR code. */
    private static final long GENERATE_DELAY_MS = 250;

    // ---- Views ----
    @Nullable
    private MaterialButtonToggleGroup modeToggle; // null on wide screens (both parts are visible)
    private View panelScan;
    private View panelCreate;
    private PreviewView previewView;
    private View scanFrame;
    private View scanHint;
    private View permissionView;
    private TextView permissionText;
    private MaterialButton permissionButton;
    private FloatingActionButton torchButton;
    private MaterialCardView resultCard;
    private TextView resultText;
    private MaterialButton openButton;
    private TextInputLayout inputLayout;
    private TextInputEditText inputText;
    private MaterialCardView qrCard;
    private ImageView qrImage;
    private View qrPlaceholder;
    private MaterialButton saveQrButton;
    private MaterialButton shareQrButton;

    // ---- State ----
    private boolean twoPane;
    private int mode = MODE_SCAN;
    private boolean permissionAsked;
    private boolean cameraBound;
    @Nullable
    private String lastResult;
    @Nullable
    private BitMatrix currentQr;
    /** Set from the camera thread, read on the main thread. */
    private volatile boolean scanPaused;

    // ---- Camera and decoding ----
    private LifecycleCameraController cameraController;
    /** One background thread for all decoding (camera frames and pictures). */
    private ExecutorService decodeExecutor;
    private final MultiFormatReader cameraReader = new MultiFormatReader();
    private final MultiFormatReader pictureReader = new MultiFormatReader();
    private byte[] lumaBytes; // reused buffer for camera frames, used only on decodeExecutor

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable generateQrRunnable = this::generateQr;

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

    private final ActivityResultLauncher<String> saveQrLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("image/png"), uri -> {
                if (uri != null) {
                    saveQrTo(uri);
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

        // Keep content away from the status bar, navigation bar, camera cutout and keyboard.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return insets;
        });

        findViews();
        setUpDecoders();

        if (savedInstanceState != null) {
            mode = savedInstanceState.getInt(KEY_MODE, MODE_SCAN);
            permissionAsked = savedInstanceState.getBoolean(KEY_PERMISSION_ASKED, false);
            lastResult = savedInstanceState.getString(KEY_RESULT);
        }

        setUpModeSwitch();
        setUpScanPart();
        setUpCreatePart();

        if (lastResult != null) {
            showScanResult(lastResult, false);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Checked every time, because the user may have changed the permission in Settings.
        updateCameraState();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_MODE, mode);
        outState.putBoolean(KEY_PERMISSION_ASKED, permissionAsked);
        outState.putString(KEY_RESULT, lastResult);
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null); // drop pending results and QR redraws
        cameraController.clearImageAnalysisAnalyzer();
        decodeExecutor.shutdown();
        super.onDestroy();
    }

    private void findViews() {
        modeToggle = findViewById(R.id.toggle_mode);
        twoPane = modeToggle == null;
        panelScan = findViewById(R.id.panel_scan);
        panelCreate = findViewById(R.id.panel_create);
        previewView = findViewById(R.id.preview_view);
        scanFrame = findViewById(R.id.scan_frame);
        scanHint = findViewById(R.id.scan_hint);
        permissionView = findViewById(R.id.permission_view);
        permissionText = findViewById(R.id.permission_text);
        permissionButton = findViewById(R.id.btn_permission);
        torchButton = findViewById(R.id.btn_torch);
        resultCard = findViewById(R.id.result_card);
        resultText = findViewById(R.id.result_text);
        openButton = findViewById(R.id.btn_open);
        inputLayout = findViewById(R.id.input_layout);
        inputText = findViewById(R.id.input_text);
        qrCard = findViewById(R.id.qr_card);
        qrImage = findViewById(R.id.qr_image);
        qrPlaceholder = findViewById(R.id.qr_placeholder);
        saveQrButton = findViewById(R.id.btn_save_qr);
        shareQrButton = findViewById(R.id.btn_share_qr);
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
    }

    // =====================================================================================
    // Switching between Scan and Create (phones in portrait only)
    // =====================================================================================

    private void setUpModeSwitch() {
        if (modeToggle == null) {
            return; // wide screen: both parts are always visible
        }
        modeToggle.check(mode == MODE_CREATE ? R.id.btn_mode_create : R.id.btn_mode_scan);
        applyPanelVisibility();
        modeToggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) {
                return;
            }
            int newMode = checkedId == R.id.btn_mode_create ? MODE_CREATE : MODE_SCAN;
            if (newMode != mode) {
                mode = newMode;
                applyPanelVisibility();
                if (mode == MODE_SCAN) {
                    hideKeyboard();
                }
                updateCameraState();
            }
        });
    }

    private void applyPanelVisibility() {
        if (twoPane) {
            return;
        }
        panelScan.setVisibility(mode == MODE_SCAN ? View.VISIBLE : View.GONE);
        panelCreate.setVisibility(mode == MODE_CREATE ? View.VISIBLE : View.GONE);
    }

    private boolean isScanPartVisible() {
        return twoPane || mode == MODE_SCAN;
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

        // The frame in the middle of the camera: 60 % of the shorter side.
        findViewById(R.id.camera_container).addOnLayoutChangeListener(
                (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                        resizeSquare(scanFrame, Math.round(Math.min(right - left, bottom - top) * 0.6f)));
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
            String text = decode(lumaSourceFrom(image), cameraReader);
            if (text != null && !scanPaused) {
                scanPaused = true;
                mainHandler.post(() -> showScanResult(text, true));
            }
        } finally {
            image.close(); // must always be closed, otherwise the camera stops sending frames
        }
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

    /** Returns the text of the QR code, or null when there is none. QR codes are found at any rotation. */
    @Nullable
    private static String decode(@NonNull LuminanceSource source, @NonNull MultiFormatReader reader) {
        try {
            return reader.decodeWithState(new BinaryBitmap(new HybridBinarizer(source))).getText();
        } catch (NotFoundException e) {
            return null;
        } finally {
            reader.reset();
        }
    }

    /** Decodes a QR code from a picture chosen in the photo picker. */
    private void scanPicture(@NonNull Uri uri) {
        decodeExecutor.execute(() -> {
            String text = null;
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
                    text = decode(new RGBLuminanceSource(w, h, pixels), pictureReader);
                }
            } catch (IOException | SecurityException | OutOfMemoryError e) {
                // handled below: loaded stays false or text stays null
            }
            final String result = text;
            final boolean wasLoaded = loaded;
            mainHandler.post(() -> {
                if (isDestroyed()) {
                    return;
                }
                if (result != null) {
                    scanPaused = true;
                    showScanResult(result, true);
                } else {
                    toast(wasLoaded ? R.string.error_no_qr_in_image : R.string.error_image_load);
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

    private void showScanResult(@NonNull String text, boolean vibrate) {
        if (isDestroyed()) {
            return;
        }
        lastResult = text;
        scanPaused = true;
        resultText.setText(text);
        resultText.scrollTo(0, 0);
        openButton.setVisibility(buildOpenIntent(text) != null ? View.VISIBLE : View.GONE);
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
        resultCard.setVisibility(View.GONE);
        if (permissionView.getVisibility() != View.VISIBLE) {
            scanHint.setVisibility(View.VISIBLE);
        }
        scanPaused = false;
    }

    private void copyResult() {
        if (lastResult == null) {
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), lastResult));
            // Android 13+ shows its own "Copied" confirmation.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                toast(R.string.toast_copied);
            }
        }
    }

    private void openResult() {
        Intent intent = lastResult == null ? null : buildOpenIntent(lastResult);
        if (intent == null) {
            return;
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
        inputText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                // Redraw shortly after the user stops typing, not on every key press.
                mainHandler.removeCallbacks(generateQrRunnable);
                mainHandler.postDelayed(generateQrRunnable, GENERATE_DELAY_MS);
            }
        });

        saveQrButton.setOnClickListener(v -> saveQrLauncher.launch(getString(R.string.qr_file_name)));
        shareQrButton.setOnClickListener(v -> shareQrImage());

        // Keep the QR card square: as wide as the space allows, but at most MAX_QR_CARD_DP.
        int maxCardPx = Math.round(MAX_QR_CARD_DP * getResources().getDisplayMetrics().density);
        findViewById(R.id.qr_frame).addOnLayoutChangeListener(
                (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                        resizeSquare(qrCard, Math.min(right - left, maxCardPx)));

        showQr(null);
    }

    private void generateQr() {
        CharSequence chars = inputText.getText();
        String text = chars == null ? "" : chars.toString();
        inputLayout.setError(null);
        if (text.trim().isEmpty()) {
            showQr(null);
            return;
        }
        try {
            showQr(encodeQr(text));
        } catch (WriterException | IllegalArgumentException e) {
            showQr(null);
            inputLayout.setError(getString(R.string.error_too_long));
        }
    }

    /**
     * Encodes the text as a QR code (1 element of the matrix = 1 module of the code).
     * Plain ASCII text (most links) is encoded without a character-set marker, which every scanner reads.
     * Text with other characters (for example Czech letters) is encoded as UTF-8 and marked as such.
     */
    private static BitMatrix encodeQr(@NonNull String text) throws WriterException {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M); // survives ~15 % damage
        hints.put(EncodeHintType.MARGIN, 4); // the white border the QR standard asks for, in modules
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

    private void showQr(@Nullable BitMatrix matrix) {
        currentQr = matrix;
        boolean hasQr = matrix != null;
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
    private void saveQrTo(@NonNull Uri uri) {
        if (currentQr == null) {
            return;
        }
        try (OutputStream out = getContentResolver().openOutputStream(uri)) {
            if (out == null) {
                throw new IOException("No output stream for " + uri);
            }
            renderQrForExport(currentQr).compress(Bitmap.CompressFormat.PNG, 100, out);
            toast(R.string.toast_saved);
        } catch (IOException | SecurityException e) {
            toast(R.string.error_save);
        }
    }

    /** Saves the PNG into the app's cache and shares it through FileProvider (see AndroidManifest.xml). */
    private void shareQrImage() {
        if (currentQr == null) {
            return;
        }
        try {
            File folder = new File(getCacheDir(), "shared");
            if (!folder.isDirectory() && !folder.mkdirs()) {
                throw new IOException("Cannot create " + folder);
            }
            File file = new File(folder, getString(R.string.qr_file_name));
            try (OutputStream out = new FileOutputStream(file)) {
                renderQrForExport(currentQr).compress(Bitmap.CompressFormat.PNG, 100, out);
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
    // Small helpers
    // =====================================================================================

    /** Makes the view a square of the given size (only when the size really changes). */
    private static void resizeSquare(@NonNull View view, int side) {
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (side <= 0 || (params.width == side && params.height == side)) {
            return;
        }
        params.width = side;
        params.height = side;
        // Not allowed in the middle of a layout pass, so do it right after.
        view.post(view::requestLayout);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(inputText.getWindowToken(), 0);
        }
    }

    private void toast(@StringRes int message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
