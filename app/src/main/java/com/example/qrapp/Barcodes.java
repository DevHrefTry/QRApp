package com.example.qrapp; // <- must be the same package line as in your MainActivity.java

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.datamatrix.encoder.SymbolShapeHint;
import com.google.zxing.oned.UPCEReader;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Barcodes other than QR: which formats can be scanned and created, checking what the user typed
 * (digits, length, check digit) and turning it into a BitMatrix with ZXing.
 * No Android classes except resource ids, so the logic can be tested on its own.
 */
public final class Barcodes {

    private Barcodes() {
    }

    /** Formats the barcode scanner looks for (everything ZXing reads except QR, which has its own page). */
    public static final List<BarcodeFormat> SCAN_FORMATS = Collections.unmodifiableList(Arrays.asList(
            BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.UPC_E,
            BarcodeFormat.CODE_128, BarcodeFormat.CODE_39, BarcodeFormat.CODE_93, BarcodeFormat.CODABAR,
            BarcodeFormat.ITF, BarcodeFormat.RSS_14, BarcodeFormat.RSS_EXPANDED,
            BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417));

    /** Name shown to the user (international names, the same in every language). */
    @NonNull
    public static String displayName(@NonNull BarcodeFormat format) {
        switch (format) {
            case EAN_13: return "EAN-13";
            case EAN_8: return "EAN-8";
            case UPC_A: return "UPC-A";
            case UPC_E: return "UPC-E";
            case CODE_128: return "Code 128";
            case CODE_39: return "Code 39";
            case CODE_93: return "Code 93";
            case CODABAR: return "Codabar";
            case ITF: return "ITF";
            case RSS_14: return "GS1 DataBar";
            case RSS_EXPANDED: return "GS1 DataBar Expanded";
            case DATA_MATRIX: return "Data Matrix";
            case AZTEC: return "Aztec";
            case PDF_417: return "PDF417";
            case QR_CODE: return "QR";
            default: return format.name();
        }
    }

    // =====================================================================================
    // Formats that can be created
    // =====================================================================================

    public static final class Spec {
        public final BarcodeFormat format;
        /** Explains what can be typed. */
        @StringRes
        public final int helper;
        public final boolean digitsOnly;
        /** Data Matrix, Aztec, PDF417: drawn as a 2D symbol, any text. */
        public final boolean twoD;
        /** Longest input the format accepts (0 = limited only by the symbol's capacity). */
        public final int maxLength;
        /** Code 39: only upper-case letters exist, so typing is turned into capitals. */
        public final boolean upperCase;

        Spec(BarcodeFormat format, @StringRes int helper, boolean digitsOnly, boolean twoD, int maxLength,
             boolean upperCase) {
            this.format = format;
            this.helper = helper;
            this.digitsOnly = digitsOnly;
            this.twoD = twoD;
            this.maxLength = maxLength;
            this.upperCase = upperCase;
        }

        @NonNull
        public String name() {
            return displayName(format);
        }
    }

    /** In the order of the menu. Code 128 comes first: it takes any normal text. */
    public static final List<Spec> CREATE = Collections.unmodifiableList(Arrays.asList(
            new Spec(BarcodeFormat.CODE_128, R.string.barcode_help_code128, false, false, 80, false),
            new Spec(BarcodeFormat.EAN_13, R.string.barcode_help_ean13, true, false, 13, false),
            new Spec(BarcodeFormat.EAN_8, R.string.barcode_help_ean8, true, false, 8, false),
            new Spec(BarcodeFormat.UPC_A, R.string.barcode_help_upca, true, false, 12, false),
            new Spec(BarcodeFormat.UPC_E, R.string.barcode_help_upce, true, false, 8, false),
            new Spec(BarcodeFormat.CODE_39, R.string.barcode_help_code39, false, false, 80, true),
            new Spec(BarcodeFormat.CODE_93, R.string.barcode_help_code93, false, false, 80, false),
            new Spec(BarcodeFormat.CODABAR, R.string.barcode_help_codabar, false, false, 80, false),
            new Spec(BarcodeFormat.ITF, R.string.barcode_help_itf, true, false, 80, false),
            new Spec(BarcodeFormat.DATA_MATRIX, R.string.barcode_help_2d, false, true, 0, false),
            new Spec(BarcodeFormat.AZTEC, R.string.barcode_help_2d, false, true, 0, false),
            new Spec(BarcodeFormat.PDF_417, R.string.barcode_help_2d, false, true, 0, false)));

    @NonNull
    public static Spec specFor(@Nullable String formatName) {
        for (Spec spec : CREATE) {
            if (spec.format.name().equals(formatName)) {
                return spec;
            }
        }
        return CREATE.get(0);
    }

    // =====================================================================================
    // Checking the input
    // =====================================================================================

    public static final String DIGITS_ONLY = "digits_only";
    public static final String LENGTH = "length";           // detail: allowed lengths, e.g. "12/13"
    public static final String MIN_LENGTH = "min_length";   // detail: the smallest allowed length
    public static final String CHECK_DIGIT = "check_digit"; // detail: the correct last digit
    public static final String NUMBER_SYSTEM = "number_system";
    public static final String EVEN_LENGTH = "even_length";
    public static final String CHARACTER = "character";     // detail: the character that is not allowed
    public static final String TOO_LONG = "too_long";

    /** The input can't become this barcode; reason is one of the constants above. */
    public static final class InputException extends Exception {
        public final String reason;
        public final String detail;

        InputException(String reason, String detail) {
            super(reason + ": " + detail);
            this.reason = reason;
            this.detail = detail;
        }
    }

    private static final String CODE39_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ-. $/+%";
    private static final String CODABAR_CHARS = "0123456789-$:/.+";
    private static final String CODABAR_START_STOP = "ABCD";

    /**
     * Checks the input and returns what will be encoded: for EAN/UPC with the check digit added
     * when it was left out. Throws InputException with a reason the user can understand.
     */
    @NonNull
    public static String prepare(@NonNull Spec spec, @NonNull String input) throws InputException {
        String text = spec.digitsOnly ? input.replace(" ", "") : input;
        if (spec.digitsOnly) {
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c < '0' || c > '9') {
                    throw new InputException(DIGITS_ONLY, String.valueOf(c));
                }
            }
        }
        switch (spec.format) {
            case EAN_13:
                return withCheckDigit(text, 12);
            case EAN_8:
                return withCheckDigit(text, 7);
            case UPC_A:
                return withCheckDigit(text, 11);
            case UPC_E:
                return upcE(text);
            case ITF:
                if (text.length() % 2 != 0) {
                    throw new InputException(EVEN_LENGTH, String.valueOf(text.length()));
                }
                if (text.length() < 6) {
                    throw new InputException(MIN_LENGTH, "6");
                }
                return text;
            case CODE_39:
                checkCharacters(text, CODE39_CHARS);
                return text;
            case CODE_93:
            case CODE_128:
                for (int i = 0; i < text.length(); i++) {
                    char c = text.charAt(i);
                    if (c < 32 || c > 126) { // printable ASCII: no accents, no line breaks
                        throw new InputException(CHARACTER, String.valueOf(c));
                    }
                }
                return text;
            case CODABAR:
                return codabar(text);
            default:
                return text; // 2D formats take any text; too long is found by the encoder
        }
    }

    /** EAN/UPC: dataLength digits (check digit is added) or dataLength + 1 digits (it is checked). */
    private static String withCheckDigit(String digits, int dataLength) throws InputException {
        if (digits.length() == dataLength) {
            return digits + checkDigit(digits);
        }
        if (digits.length() == dataLength + 1) {
            char expected = checkDigit(digits.substring(0, dataLength));
            if (digits.charAt(dataLength) != expected) {
                throw new InputException(CHECK_DIGIT, String.valueOf(expected));
            }
            return digits;
        }
        throw new InputException(LENGTH, dataLength + "/" + (dataLength + 1));
    }

    /** GS1 check digit: from the right, digits are weighted 3, 1, 3, 1, ...; the sum is rounded up to 10. */
    static char checkDigit(String digits) {
        int sum = 0;
        boolean three = true;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            sum += three ? d * 3 : d;
            three = !three;
        }
        return (char) ('0' + (10 - sum % 10) % 10);
    }

    /** UPC-E: number system 0 or 1, six digits, check digit (computed from the long UPC-A form). */
    private static String upcE(String digits) throws InputException {
        if (digits.length() != 7 && digits.length() != 8) {
            throw new InputException(LENGTH, "7/8");
        }
        if (digits.charAt(0) != '0' && digits.charAt(0) != '1') {
            throw new InputException(NUMBER_SYSTEM, String.valueOf(digits.charAt(0)));
        }
        String upcA = UPCEReader.convertUPCEtoUPCA(digits.substring(0, 7)); // 11 digits, no check digit
        char expected = checkDigit(upcA);
        if (digits.length() == 8 && digits.charAt(7) != expected) {
            throw new InputException(CHECK_DIGIT, String.valueOf(expected));
        }
        return digits.substring(0, 7) + expected;
    }

    /** Codabar: digits and - $ : / . +, optionally between start/stop letters A-D (A...A is added if missing). */
    private static String codabar(String text) throws InputException {
        String upper = text.toUpperCase(java.util.Locale.ROOT);
        String inner = upper;
        if (upper.length() >= 2 && CODABAR_START_STOP.indexOf(upper.charAt(0)) >= 0
                && CODABAR_START_STOP.indexOf(upper.charAt(upper.length() - 1)) >= 0) {
            inner = upper.substring(1, upper.length() - 1);
        }
        checkCharacters(inner, CODABAR_CHARS);
        return upper;
    }

    private static void checkCharacters(String text, String allowed) throws InputException {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (allowed.indexOf(c) < 0) {
                throw new InputException(CHARACTER, c == ' ' ? "␣" : String.valueOf(c));
            }
        }
    }

    // =====================================================================================
    // Encoding
    // =====================================================================================

    /** Bar height of linear barcodes, as a share of their width (EAN-13 is about this shape). */
    public static final float LINEAR_HEIGHT_RATIO = 0.4f;
    /**
     * Extra white space left and right of linear barcodes, in modules, on top of ZXing's own small
     * margin. Scanners need this "quiet zone" (EAN-13 asks for 11 modules on the left; ZXing could not
     * read its own UPC-E without the extra space in a test).
     */
    public static final int LINEAR_QUIET_ZONE = 10;
    /** White border around 2D symbols, in modules. */
    public static final int MATRIX_QUIET_ZONE = 4;

    /**
     * Encodes prepared content. Linear barcodes come back one module high (MainActivity draws the
     * bars as tall as it wants); 2D symbols come back with one element per module.
     */
    @NonNull
    public static BitMatrix encode(@NonNull Spec spec, @NonNull String content) throws WriterException {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        if (spec.format == BarcodeFormat.DATA_MATRIX) {
            hints.put(EncodeHintType.DATA_MATRIX_SHAPE, SymbolShapeHint.FORCE_SQUARE); // the usual square look
        }
        if (spec.twoD) {
            if (!isAscii(content)) {
                hints.put(EncodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name());
                if (spec.format == BarcodeFormat.DATA_MATRIX) {
                    hints.put(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE); // needed for UTF-8 (ECI)
                }
            }
            if (spec.format == BarcodeFormat.PDF_417) {
                hints.put(EncodeHintType.MARGIN, 0); // the quiet zone is added when drawing
            }
        }
        try {
            return new MultiFormatWriter().encode(content, spec.format, 0, 0, hints);
        } catch (IllegalArgumentException e) {
            // ZXing reports "too long" and similar problems this way
            throw new WriterException(e.getMessage());
        }
    }

    static boolean isAscii(@NonNull String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) > 127) {
                return false;
            }
        }
        return true;
    }

    // =====================================================================================
    // Pixels (used for drawing and for rotating camera frames)
    // =====================================================================================

    /**
     * Draws a matrix black on white into ARGB pixels: every module becomes scaleX x scaleY pixels,
     * with a white border of marginX/marginY modules.
     */
    @NonNull
    public static int[] toPixels(@NonNull BitMatrix matrix, int scaleX, int scaleY, int marginX, int marginY) {
        int width = (matrix.getWidth() + 2 * marginX) * scaleX;
        int height = (matrix.getHeight() + 2 * marginY) * scaleY;
        int[] pixels = new int[width * height];
        Arrays.fill(pixels, 0xFFFFFFFF);
        for (int my = 0; my < matrix.getHeight(); my++) {
            for (int mx = 0; mx < matrix.getWidth(); mx++) {
                if (!matrix.get(mx, my)) {
                    continue;
                }
                int x0 = (mx + marginX) * scaleX;
                int y0 = (my + marginY) * scaleY;
                for (int y = y0; y < y0 + scaleY; y++) {
                    Arrays.fill(pixels, y * width + x0, y * width + x0 + scaleX, 0xFF000000);
                }
            }
        }
        return pixels;
    }

    /**
     * Rotates a grayscale picture clockwise by 90, 180 or 270 degrees (camera frames come in the
     * sensor's orientation; linear barcodes are read along rows, so they must be upright).
     * rowStride can be wider than width (padded rows). Returns a picture without padding.
     */
    @NonNull
    public static byte[] rotate(@NonNull byte[] src, int rowStride, int width, int height, int degrees) {
        return rotate(src, rowStride, width, height, degrees, null);
    }

    /** Same, but writes into reuse when it has the right size (saves memory for every camera frame). */
    @NonNull
    public static byte[] rotate(@NonNull byte[] src, int rowStride, int width, int height, int degrees,
                                @Nullable byte[] reuse) {
        byte[] dst = reuse != null && reuse.length == width * height ? reuse : new byte[width * height];
        switch (degrees) {
            case 90: // new width = height
                for (int y = 0; y < height; y++) {
                    int row = y * rowStride;
                    int nx = height - 1 - y;
                    for (int x = 0; x < width; x++) {
                        dst[x * height + nx] = src[row + x];
                    }
                }
                break;
            case 180:
                for (int y = 0; y < height; y++) {
                    int row = y * rowStride;
                    int dstRow = (height - 1 - y) * width;
                    for (int x = 0; x < width; x++) {
                        dst[dstRow + width - 1 - x] = src[row + x];
                    }
                }
                break;
            case 270: // new width = height
                for (int y = 0; y < height; y++) {
                    int row = y * rowStride;
                    for (int x = 0; x < width; x++) {
                        dst[(width - 1 - x) * height + y] = src[row + x];
                    }
                }
                break;
            default:
                for (int y = 0; y < height; y++) {
                    System.arraycopy(src, y * rowStride, dst, y * width, width);
                }
                break;
        }
        return dst;
    }
}
