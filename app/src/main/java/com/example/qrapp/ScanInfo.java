package com.example.qrapp; // <- if your package is different, use your own package line here

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.Result;
import com.google.zxing.ResultMetadataType;
import com.google.zxing.client.result.ParsedResult;
import com.google.zxing.client.result.ParsedResultType;
import com.google.zxing.client.result.ResultParser;
import com.google.zxing.client.result.WifiParsedResult;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.google.zxing.qrcode.decoder.Version;

import java.util.Locale;
import java.util.Map;

/**
 * What a scanned code tells about itself. Everything here is read from the code: ZXing reports the
 * format, the QR error correction level (stored in the symbol's format information), the PDF417 and
 * Aztec error correction, and for EAN/UPC the country of the GS1 prefix. The QR version is worked out
 * from the number of data codewords, which is different for every version at a given level.
 * Plain Java (no Android classes), so it can be tested on a computer.
 */
final class ScanInfo {

    @NonNull
    final String text;
    /** ZXing BarcodeFormat name, e.g. QR_CODE or EAN_13. */
    @NonNull
    final String format;
    /** What the content is: an id from QrTypes ("wifi", "url"...) or "product", "isbn", "vin". */
    @NonNull
    final String contentType;
    /** QR: L, M, Q or H. PDF417: 0 to 8. Aztec: share of the symbol used for error correction, e.g. "33%". */
    @Nullable
    final String ecLevel;
    /** QR version 1 to 40 (the size: 4 x version + 17 modules), null for other formats. */
    @Nullable
    final Integer version;
    /** EAN/UPC: country code(s) of the GS1 prefix, e.g. "CZ" or "US/CA". */
    @Nullable
    final String country;

    ScanInfo(@NonNull String text, @NonNull String format, @NonNull String contentType,
             @Nullable String ecLevel, @Nullable Integer version, @Nullable String country) {
        this.text = text;
        this.format = format;
        this.contentType = contentType;
        this.ecLevel = ecLevel;
        this.version = version;
        this.country = country;
    }

    @NonNull
    static ScanInfo from(@NonNull Result result) {
        Map<ResultMetadataType, Object> meta = result.getResultMetadata();
        String ecLevel = null;
        String country = null;
        if (meta != null) {
            Object ec = meta.get(ResultMetadataType.ERROR_CORRECTION_LEVEL);
            if (ec != null) {
                ecLevel = ec.toString();
            }
            Object c = meta.get(ResultMetadataType.POSSIBLE_COUNTRY);
            if (c != null) {
                country = c.toString();
            }
        }
        Integer version = null;
        if (result.getBarcodeFormat() == BarcodeFormat.QR_CODE && ecLevel != null && result.getRawBytes() != null) {
            version = qrVersion(ecLevel, result.getRawBytes().length);
        }
        String text = result.getText() != null ? result.getText() : "";
        ParsedResultType parsed = ResultParser.parseResult(result).getType();
        return new ScanInfo(text, result.getBarcodeFormat().name(), contentTypeOf(text, parsed),
                ecLevel, version, country);
    }

    /** QR version from the level and the number of data codewords (ZXing gives them as raw bytes). */
    @Nullable
    static Integer qrVersion(@NonNull String ecLevel, int dataCodewords) {
        ErrorCorrectionLevel level;
        try {
            level = ErrorCorrectionLevel.valueOf(ecLevel);
        } catch (IllegalArgumentException e) {
            return null;
        }
        for (int number = 1; number <= 40; number++) {
            Version version = Version.getVersionForNumber(number);
            int data = version.getTotalCodewords() - version.getECBlocksForLevel(level).getTotalECCodewords();
            if (data == dataCodewords) {
                return number;
            }
        }
        return null;
    }

    /** The content type for the history: our own QR types first, then what ZXing recognises. */
    @NonNull
    static String contentTypeOf(@NonNull String text, @Nullable ParsedResultType parsed) {
        String lower = text.trim().toLowerCase(Locale.ROOT);
        if (text.startsWith("SPD*")) {
            return "spayd";
        }
        if (text.startsWith("BCD\n") || text.startsWith("BCD\r\n")) {
            return "epc";
        }
        if (lower.startsWith("bitcoin:")) {
            return "bitcoin";
        }
        if (lower.startsWith("mecard:")) {
            return "mecard";
        }
        String link = lower.replaceFirst("^https?://(www\\.|m\\.)?", "");
        if (!link.equals(lower)) {
            if (link.startsWith("wa.me/") || link.startsWith("api.whatsapp.com/")) return "whatsapp";
            if (link.startsWith("t.me/")) return "telegram";
            if (link.startsWith("instagram.com/")) return "instagram";
            if (link.startsWith("facebook.com/") || link.startsWith("fb.com/")) return "facebook";
            if (link.startsWith("x.com/") || link.startsWith("twitter.com/")) return "x";
            if (link.startsWith("youtube.com/@") || link.startsWith("youtube.com/channel/")
                    || link.startsWith("youtube.com/c/")) return "youtube";
            if (link.startsWith("tiktok.com/@")) return "tiktok";
            if (link.startsWith("linkedin.com/in/") || link.startsWith("linkedin.com/company/")) return "linkedin";
            if (link.startsWith("paypal.me/")) return "paypal";
            if (link.startsWith("play.google.com/store/apps/details")) return "play";
        }
        if (parsed == null) {
            return "text";
        }
        switch (parsed) {
            case URI: return "url";
            case WIFI: return "wifi";
            case ADDRESSBOOK: return "vcard";
            case EMAIL_ADDRESS: return "email";
            case TEL: return "phone";
            case SMS: return "sms";
            case GEO: return "geo";
            case CALENDAR: return "event";
            case PRODUCT: return "product";
            case ISBN: return "isbn";
            case VIN: return "vin";
            default: return "text";
        }
    }

    /** A short readable title for the history list, e.g. the network name of a Wi-Fi code. */
    @NonNull
    static String title(@NonNull String content, @NonNull String format) {
        BarcodeFormat barcodeFormat;
        try {
            barcodeFormat = BarcodeFormat.valueOf(format);
        } catch (IllegalArgumentException e) {
            barcodeFormat = BarcodeFormat.QR_CODE;
        }
        String display;
        try {
            ParsedResult parsed = ResultParser.parseResult(new Result(content, null, null, barcodeFormat));
            // Wi-Fi: only the network name (the password stays in the details)
            display = parsed instanceof WifiParsedResult
                    ? ((WifiParsedResult) parsed).getSsid() : parsed.getDisplayResult();
        } catch (RuntimeException e) {
            display = content;
        }
        if (display == null || display.trim().isEmpty()) {
            display = content;
        }
        return display.trim().replaceAll("\\s*[\\r\\n]+\\s*", " · ");
    }
}
