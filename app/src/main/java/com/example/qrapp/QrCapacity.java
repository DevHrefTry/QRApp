package com.example.qrapp; // <- must be the same package line as in your MainActivity.java

import androidx.annotation.NonNull;

import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.google.zxing.qrcode.decoder.Mode;
import com.google.zxing.qrcode.decoder.Version;

import java.nio.charset.StandardCharsets;

/**
 * How much text fits into a QR code, computed the way ZXing encodes it (ISO/IEC 18004 bit counts),
 * for the largest QR code (version 40, 177 x 177 modules).
 *
 * ZXing uses one mode for the whole text:
 *  - only digits                                   -> numeric      (L 7089, M 5596, Q 3993, H 3057 digits)
 *  - only 0-9 A-Z space $ % * + - . / :            -> alphanumeric (L 4296, M 3391, Q 2420, H 1852 characters)
 *  - anything else                                 -> bytes        (L 2953, M 2331, Q 1663, H 1273 bytes)
 * Text with characters outside ASCII (for example Czech letters) is stored as UTF-8 (2 bytes for
 * "ř", 4 for most emoji) plus a 12-bit marker (ECI) that says "UTF-8", so 1 byte less fits.
 */
public final class QrCapacity {

    private QrCapacity() {
    }

    public enum Unit { DIGITS, CHARACTERS, BYTES }

    /** How full the code is: used and max are counted in unit. */
    public static final class Usage {
        public final Unit unit;
        public final int used;
        public final int max;

        Usage(Unit unit, int used, int max) {
            this.unit = unit;
            this.used = used;
            this.max = max;
        }

        public boolean fits() {
            return used <= max;
        }
    }

    private static final String ALPHANUMERIC = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:";

    @NonNull
    public static Usage measure(@NonNull String text, @NonNull ErrorCorrectionLevel level) {
        Mode mode = modeOf(text);
        if (mode == Mode.NUMERIC) {
            return new Usage(Unit.DIGITS, text.length(), maxUnits(mode, level, false));
        }
        if (mode == Mode.ALPHANUMERIC) {
            return new Usage(Unit.CHARACTERS, text.length(), maxUnits(mode, level, false));
        }
        boolean utf8 = !isAscii(text);
        int bytes = utf8 ? text.getBytes(StandardCharsets.UTF_8).length : text.length();
        return new Usage(Unit.BYTES, bytes, maxUnits(Mode.BYTE, level, utf8));
    }

    /** Most bytes of plain ASCII text at this level (the number shown in the level menu). */
    public static int maxBytes(@NonNull ErrorCorrectionLevel level) {
        return maxUnits(Mode.BYTE, level, false);
    }

    /** Same choice as ZXing's Encoder.chooseMode for text that is not Shift_JIS. */
    @NonNull
    static Mode modeOf(@NonNull String text) {
        if (text.isEmpty()) {
            return Mode.BYTE;
        }
        boolean onlyDigits = true;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                onlyDigits = false;
                if (ALPHANUMERIC.indexOf(c) < 0) {
                    return Mode.BYTE;
                }
            }
        }
        return onlyDigits ? Mode.NUMERIC : Mode.ALPHANUMERIC;
    }

    /** Largest amount of data units that fits into version 40 at this level. */
    static int maxUnits(@NonNull Mode mode, @NonNull ErrorCorrectionLevel level, boolean eci) {
        Version version = Version.getVersionForNumber(40);
        int dataCodewords = version.getTotalCodewords() - version.getECBlocksForLevel(level).getTotalECCodewords();
        int bits = dataCodewords * 8
                - 4                                         // mode indicator
                - mode.getCharacterCountBits(version)       // length of the text
                - (eci ? 4 + 8 : 0);                        // "this is UTF-8" marker
        if (mode == Mode.NUMERIC) {
            // 3 digits = 10 bits, a remaining 1 digit = 4 bits, 2 digits = 7 bits
            int digits = bits / 10 * 3;
            int rest = bits % 10;
            return digits + (rest >= 7 ? 2 : rest >= 4 ? 1 : 0);
        }
        if (mode == Mode.ALPHANUMERIC) {
            // 2 characters = 11 bits, a remaining 1 character = 6 bits
            return bits / 11 * 2 + (bits % 11 >= 6 ? 1 : 0);
        }
        return bits / 8;
    }

    static boolean isAscii(@NonNull String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) > 127) {
                return false;
            }
        }
        return true;
    }
}
