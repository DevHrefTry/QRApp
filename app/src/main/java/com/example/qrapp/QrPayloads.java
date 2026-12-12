package com.example.qrapp; // <- must be the same package line as in your MainActivity.java

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds the text that goes inside special QR codes (Wi-Fi, contact, payment, ...).
 * Plain Java without Android classes, so every format can be tested on its own.
 *
 * Formats used:
 *  - Wi-Fi:          WIFI:T:WPA;S:name;P:password;H:true;;   (ZXing format, also read by Android and iPhone cameras)
 *  - Contact:        vCard 3.0 (RFC 2426) or MeCard
 *  - Event:          iCalendar VEVENT (RFC 5545)
 *  - Phone / SMS:    tel: (RFC 3966) / SMSTO:number:message
 *  - E-mail:         mailto: (RFC 6068)
 *  - Location:       geo: (RFC 5870)
 *  - WhatsApp:       https://wa.me/number?text=... (WhatsApp click to chat)
 *  - QR Platba:      SPD*1.0*... (Czech Banking Association standard, version 1.2)
 *  - SEPA payment:   EPC QR code, BCD version 002 (European Payments Council EPC069-12)
 *  - Bitcoin:        bitcoin:address?amount=... (BIP 21)
 */
public final class QrPayloads {

    private QrPayloads() {
    }

    // Reasons for FieldException (MainActivity turns them into error texts)
    public static final String INVALID = "invalid";
    public static final String INVALID_NUMBER = "number";
    public static final String INVALID_IBAN = "iban";
    public static final String INVALID_ACCOUNT = "account";
    public static final String INVALID_AMOUNT = "amount";
    public static final String INVALID_LATITUDE = "latitude";
    public static final String INVALID_LONGITUDE = "longitude";
    public static final String INVALID_DATE = "date";
    public static final String END_BEFORE_START = "end_before_start";
    public static final String TOO_LONG = "too_long";

    /** A field has a value in the wrong format. */
    public static final class FieldException extends Exception {
        public final String field;
        public final String reason;

        public FieldException(String field, String reason) {
            super(field + ": " + reason);
            this.field = field;
            this.reason = reason;
        }
    }

    // =====================================================================================
    // Simple types
    // =====================================================================================

    /** Adds https:// when the address has no scheme (example.com -> https://example.com). */
    public static String url(String input) {
        String url = input.trim();
        if (url.matches("(?i)^[a-z][a-z0-9+.-]*://.*")
                || url.matches("(?i)^(mailto|tel|sms|smsto|geo|market):.*")) {
            return url;
        }
        return "https://" + url;
    }

    public static String phone(String field, String number) throws FieldException {
        return "tel:" + normalizePhone(field, number);
    }

    /** SMSTO:number:message, understood by Android, ZXing and the iPhone camera. */
    public static String sms(String field, String number, String message) {
        String clean;
        try {
            clean = normalizePhone(field, number);
        } catch (FieldException e) {
            clean = number.trim();
        }
        return "SMSTO:" + clean + ":" + message;
    }

    public static String email(String to, String subject, String body) {
        StringBuilder sb = new StringBuilder("mailto:").append(to.trim());
        String separator = "?";
        if (!subject.trim().isEmpty()) {
            sb.append(separator).append("subject=").append(percentEncode(subject.trim()));
            separator = "&";
        }
        if (!body.trim().isEmpty()) {
            // RFC 6068: line breaks in the body are CRLF
            String crlf = body.replace("\r\n", "\n").replace("\n", "\r\n");
            sb.append(separator).append("body=").append(percentEncode(crlf));
        }
        return sb.toString();
    }

    public static String geo(String latField, String latitude, String lonField, String longitude)
            throws FieldException {
        String lat = decimal(latitude);
        String lon = decimal(longitude);
        double latValue;
        double lonValue;
        try {
            latValue = Double.parseDouble(lat);
        } catch (NumberFormatException e) {
            throw new FieldException(latField, INVALID_LATITUDE);
        }
        try {
            lonValue = Double.parseDouble(lon);
        } catch (NumberFormatException e) {
            throw new FieldException(lonField, INVALID_LONGITUDE);
        }
        if (latValue < -90 || latValue > 90 || Double.isNaN(latValue)) {
            throw new FieldException(latField, INVALID_LATITUDE);
        }
        if (lonValue < -180 || lonValue > 180 || Double.isNaN(lonValue)) {
            throw new FieldException(lonField, INVALID_LONGITUDE);
        }
        return "geo:" + lat + "," + lon;
    }

    /** https://wa.me/420777123456?text=... (number in international format, digits only). */
    public static String whatsApp(String field, String number, String message) throws FieldException {
        String digits = number.replaceAll("[^0-9]", "");
        if (digits.startsWith("00")) {
            digits = digits.substring(2);
        }
        if (digits.length() < 7 || digits.length() > 15) {
            throw new FieldException(field, INVALID_NUMBER);
        }
        String url = "https://wa.me/" + digits;
        if (!message.trim().isEmpty()) {
            url += "?text=" + percentEncode(message.trim());
        }
        return url;
    }

    /**
     * Profile link from a user name, for example ("https://www.instagram.com/%s/", "@name").
     * A full link that the user pasted is kept as it is.
     */
    public static String profile(String field, String template, String input) throws FieldException {
        String value = input.trim();
        if (value.matches("(?i)^https?://.*")) {
            return value;
        }
        if (value.startsWith("@")) {
            value = value.substring(1);
        }
        if (value.isEmpty() || value.matches(".*\\s.*")) {
            throw new FieldException(field, INVALID);
        }
        return String.format(Locale.ROOT, template, percentEncode(value));
    }

    /**
     * PayPal.Me link: https://paypal.me/name, optionally with an amount and currency
     * (https://paypal.me/name/25EUR), as described in PayPal's PayPal.Me help.
     */
    public static String payPal(String nameField, String name, String amountField, String amount,
                                String currencyField, String currency) throws FieldException {
        String link = profile(nameField, "https://paypal.me/%s", name);
        if (amount.trim().isEmpty()) {
            return link;
        }
        String value = amount(amountField, amount, new BigDecimal("9999999.99"));
        if (value.endsWith(".00")) {
            value = value.substring(0, value.length() - 3); // 25.00 -> 25, like PayPal's example
        }
        String code = currency.trim().toUpperCase(Locale.ROOT);
        if (!code.isEmpty() && !code.matches("[A-Z]{3}")) {
            throw new FieldException(currencyField, INVALID);
        }
        return link.replaceAll("/+$", "") + "/" + value + code;
    }

    public static String googlePlay(String field, String packageName) throws FieldException {
        String pkg = packageName.trim();
        if (!pkg.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")) {
            throw new FieldException(field, INVALID);
        }
        return "https://play.google.com/store/apps/details?id=" + pkg;
    }

    // =====================================================================================
    // Wi-Fi
    // =====================================================================================

    public static final String WIFI_WPA = "WPA";     // WPA, WPA2 and WPA3-Personal
    public static final String WIFI_WEP = "WEP";
    public static final String WIFI_OPEN = "nopass";

    public static String wifi(String ssid, String security, String password, boolean hidden) {
        StringBuilder sb = new StringBuilder("WIFI:");
        sb.append("T:").append(security).append(';');
        sb.append("S:").append(escape(ssid, "\\;,\":")).append(';');
        if (!WIFI_OPEN.equals(security)) {
            sb.append("P:").append(escape(password, "\\;,\":")).append(';');
        }
        if (hidden) {
            sb.append("H:true;");
        }
        return sb.append(';').toString();
    }

    // =====================================================================================
    // Contacts
    // =====================================================================================

    /** vCard 3.0. Empty values are left out. Returns null when there is nothing to put in. */
    public static String vCard(String firstName, String lastName, String phone, String email,
                               String org, String jobTitle, String street, String city, String zip,
                               String country, String website, String note) {
        String first = firstName.trim();
        String last = lastName.trim();
        String fullName = (first + " " + last).trim();
        if (fullName.isEmpty() && org.trim().isEmpty() && phone.trim().isEmpty() && email.trim().isEmpty()) {
            return null;
        }
        if (fullName.isEmpty()) {
            fullName = !org.trim().isEmpty() ? org.trim() : (!phone.trim().isEmpty() ? phone.trim() : email.trim());
        }
        List<String> lines = new ArrayList<>();
        lines.add("BEGIN:VCARD");
        lines.add("VERSION:3.0");
        lines.add("N:" + vEsc(last) + ";" + vEsc(first) + ";;;");
        lines.add("FN:" + vEsc(fullName));
        addIfPresent(lines, "ORG:", vEsc(org.trim()));
        addIfPresent(lines, "TITLE:", vEsc(jobTitle.trim()));
        addIfPresent(lines, "TEL;TYPE=CELL:", phone.trim());
        addIfPresent(lines, "EMAIL:", email.trim());
        if (!(street.trim() + city.trim() + zip.trim() + country.trim()).isEmpty()) {
            // ADR: PO box; extended; street; city; region; postal code; country
            lines.add("ADR:;;" + vEsc(street.trim()) + ";" + vEsc(city.trim()) + ";;"
                    + vEsc(zip.trim()) + ";" + vEsc(country.trim()));
        }
        addIfPresent(lines, "URL:", website.trim().isEmpty() ? "" : url(website));
        addIfPresent(lines, "NOTE:", vEsc(note.trim()));
        lines.add("END:VCARD");
        return join("\r\n", lines);
    }

    /**
     * MeCard: shorter than vCard, so the QR code has fewer dots. Returns null when empty.
     * Written like ZXing's own MeCard encoder: \\ : ; are escaped with a backslash, line breaks
     * are removed, the address is one line of text. Name is "Last,First" as in the DoCoMo example.
     */
    public static String meCard(String firstName, String lastName, String phone, String email,
                                String street, String city, String zip, String country,
                                String website, String note) {
        String first = firstName.trim().replace(",", "");
        String last = lastName.trim().replace(",", "");
        if ((first + last + phone.trim() + email.trim()).isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("MECARD:");
        String name = last.isEmpty() ? first : (first.isEmpty() ? last : last + "," + first);
        if (!name.isEmpty()) {
            sb.append("N:").append(meEsc(name)).append(';');
        }
        if (!phone.trim().isEmpty()) {
            sb.append("TEL:").append(meEsc(phone.trim())).append(';');
        }
        if (!email.trim().isEmpty()) {
            sb.append("EMAIL:").append(meEsc(email.trim())).append(';');
        }
        // One line, for example "Hlavni 1, 110 00 Praha, Cesko"
        List<String> address = new ArrayList<>();
        addIfPresent(address, "", street.trim());
        addIfPresent(address, "", (zip.trim() + " " + city.trim()).trim());
        addIfPresent(address, "", country.trim());
        if (!address.isEmpty()) {
            sb.append("ADR:").append(meEsc(join(", ", address))).append(';');
        }
        if (!website.trim().isEmpty()) {
            sb.append("URL:").append(meEsc(url(website))).append(';');
        }
        if (!note.trim().isEmpty()) {
            sb.append("NOTE:").append(meEsc(note.trim())).append(';');
        }
        return sb.append(';').toString();
    }

    private static String meEsc(String value) {
        return escape(value, "\\:;").replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ');
    }

    // =====================================================================================
    // Calendar event
    // =====================================================================================

    private static final Pattern DATE_TIME = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2}) (\\d{2}):(\\d{2})");

    /** Dates come as "yyyy-MM-dd HH:mm" (local time, written into the code without a time zone). */
    public static String event(String startField, String endField, String title, String start, String end,
                               String location, String description) throws FieldException {
        String dtStart = iCalDate(startField, start);
        String dtEnd = end.trim().isEmpty() ? null : iCalDate(endField, end);
        if (dtEnd != null && dtEnd.compareTo(dtStart) < 0) {
            throw new FieldException(endField, END_BEFORE_START);
        }
        List<String> lines = new ArrayList<>();
        lines.add("BEGIN:VEVENT");
        lines.add("SUMMARY:" + vEsc(title.trim()));
        lines.add("DTSTART:" + dtStart);
        if (dtEnd != null) {
            lines.add("DTEND:" + dtEnd);
        }
        addIfPresent(lines, "LOCATION:", vEsc(location.trim()));
        addIfPresent(lines, "DESCRIPTION:", vEsc(description.trim()));
        lines.add("END:VEVENT");
        return join("\r\n", lines);
    }

    private static String iCalDate(String field, String value) throws FieldException {
        Matcher m = DATE_TIME.matcher(value.trim());
        if (!m.matches()) {
            throw new FieldException(field, INVALID_DATE);
        }
        int month = Integer.parseInt(m.group(2));
        int day = Integer.parseInt(m.group(3));
        int hour = Integer.parseInt(m.group(4));
        int minute = Integer.parseInt(m.group(5));
        if (month < 1 || month > 12 || day < 1 || day > 31 || hour > 23 || minute > 59) {
            throw new FieldException(field, INVALID_DATE);
        }
        return m.group(1) + m.group(2) + m.group(3) + "T" + m.group(4) + m.group(5) + "00";
    }

    // =====================================================================================
    // Payments
    // =====================================================================================

    /**
     * Czech "QR Platba" (Short Payment Descriptor). The account can be an IBAN or a Czech
     * account number like 123456789/0800 or 19-123457/0710; it is turned into an IBAN.
     */
    public static String spayd(String accountField, String account, String amountField, String amount,
                               String vsField, String variableSymbol, String message, String recipient)
            throws FieldException {
        String iban = czechAccountOrIban(accountField, account);
        StringBuilder sb = new StringBuilder("SPD*1.0*ACC:").append(iban);
        if (!amount.trim().isEmpty()) {
            sb.append("*AM:").append(amount(amountField, amount, new BigDecimal("9999999.99")));
        }
        sb.append("*CC:CZK");
        if (!recipient.trim().isEmpty()) {
            sb.append("*RN:").append(spaydValue(recipient, 35));
        }
        if (!message.trim().isEmpty()) {
            sb.append("*MSG:").append(spaydValue(message, 60));
        }
        String vs = variableSymbol.trim();
        if (!vs.isEmpty()) {
            if (!vs.matches("\\d{1,10}")) {
                throw new FieldException(vsField, INVALID_NUMBER);
            }
            sb.append("*X-VS:").append(vs);
        }
        return sb.toString();
    }

    /** EPC QR code for a SEPA credit transfer in euro ("GiroCode"), version 002, UTF-8. */
    public static String epc(String nameField, String name, String ibanField, String iban, String bicField,
                             String bic, String amountField, String amount, String textField, String text)
            throws FieldException {
        String cleanIban = normalizeIban(iban);
        if (!isValidIban(cleanIban)) {
            throw new FieldException(ibanField, INVALID_IBAN);
        }
        String cleanBic = bic.replace(" ", "").toUpperCase(Locale.ROOT);
        if (!cleanBic.isEmpty() && !cleanBic.matches("[A-Z0-9]{8}([A-Z0-9]{3})?")) {
            throw new FieldException(bicField, INVALID);
        }
        String amountLine = "";
        if (!amount.trim().isEmpty()) {
            amountLine = "EUR" + amount(amountField, amount, new BigDecimal("999999999.99"));
        }
        List<String> lines = new ArrayList<>();
        lines.add("BCD");
        lines.add("002");
        lines.add("1");            // character set: UTF-8
        lines.add("SCT");
        lines.add(cleanBic);       // optional inside the EEA in version 002
        lines.add(limit(name.trim(), 70));
        lines.add(cleanIban);
        lines.add(amountLine);
        lines.add("");             // purpose code
        lines.add("");             // structured reference
        lines.add(limit(text.trim(), 140));
        while (lines.get(lines.size() - 1).isEmpty()) {
            lines.remove(lines.size() - 1); // nothing after the last filled line
        }
        String payload = join("\n", lines);
        if (payload.getBytes(StandardCharsets.UTF_8).length > 331) {
            throw new FieldException(textField, TOO_LONG);
        }
        return payload;
    }

    /** bitcoin:address?amount=0.001&label=...&message=... */
    public static String bitcoin(String addressField, String address, String amountField, String amount,
                                 String label, String message) throws FieldException {
        String addr = address.trim();
        if (!addr.matches("[A-Za-z0-9]{14,90}")) {
            throw new FieldException(addressField, INVALID);
        }
        StringBuilder sb = new StringBuilder("bitcoin:").append(addr);
        String separator = "?";
        if (!amount.trim().isEmpty()) {
            BigDecimal value;
            try {
                value = new BigDecimal(decimal(amount));
            } catch (NumberFormatException e) {
                throw new FieldException(amountField, INVALID_AMOUNT);
            }
            if (value.signum() <= 0 || value.scale() > 8) {
                throw new FieldException(amountField, INVALID_AMOUNT);
            }
            sb.append(separator).append("amount=").append(value.stripTrailingZeros().toPlainString());
            separator = "&";
        }
        if (!label.trim().isEmpty()) {
            sb.append(separator).append("label=").append(percentEncode(label.trim()));
            separator = "&";
        }
        if (!message.trim().isEmpty()) {
            sb.append(separator).append("message=").append(percentEncode(message.trim()));
        }
        return sb.toString();
    }

    // ---- bank account helpers ----

    private static final Pattern CZ_ACCOUNT = Pattern.compile("(?:(\\d{1,6})-)?(\\d{2,10})/(\\d{4})");

    /** Accepts an IBAN or a Czech account number "[prefix-]number/bank" and returns an IBAN. */
    public static String czechAccountOrIban(String field, String input) throws FieldException {
        String value = input.trim().replace(" ", "");
        Matcher m = CZ_ACCOUNT.matcher(value);
        if (m.matches()) {
            String prefix = m.group(1) == null ? "" : m.group(1);
            String number = m.group(2);
            String bank = m.group(3);
            if (!czechChecksumOk(prefix, new int[]{10, 5, 8, 4, 2, 1})
                    || !czechChecksumOk(number, new int[]{6, 3, 7, 9, 10, 5, 8, 4, 2, 1})) {
                throw new FieldException(field, INVALID_ACCOUNT);
            }
            String bban = bank + pad(prefix, 6) + pad(number, 10);
            int check = 98 - mod97(bban + "123500"); // "CZ00" -> C=12, Z=35, 00
            return "CZ" + (check < 10 ? "0" : "") + check + bban;
        }
        String iban = normalizeIban(value);
        if (iban.matches("[A-Z]{2}[0-9]{2}.*")) {
            if (!isValidIban(iban)) {
                throw new FieldException(field, INVALID_IBAN);
            }
            return iban;
        }
        throw new FieldException(field, INVALID_ACCOUNT);
    }

    /** Czech account numbers have a check sum: digits x weights must be divisible by 11. */
    private static boolean czechChecksumOk(String digits, int[] weights) {
        String padded = pad(digits, weights.length);
        int sum = 0;
        for (int i = 0; i < weights.length; i++) {
            sum += (padded.charAt(i) - '0') * weights[i];
        }
        return sum % 11 == 0;
    }

    public static String normalizeIban(String iban) {
        return iban.replace(" ", "").toUpperCase(Locale.ROOT);
    }

    public static boolean isValidIban(String iban) {
        if (!iban.matches("[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}")) {
            return false;
        }
        String rearranged = iban.substring(4) + iban.substring(0, 4);
        StringBuilder digits = new StringBuilder();
        for (char c : rearranged.toCharArray()) {
            if (Character.isLetter(c)) {
                digits.append(c - 'A' + 10);
            } else {
                digits.append(c);
            }
        }
        return mod97(digits.toString()) == 1;
    }

    private static int mod97(String digits) {
        return new BigInteger(digits).mod(BigInteger.valueOf(97)).intValue();
    }

    // =====================================================================================
    // Small helpers
    // =====================================================================================

    /** "1 234,5" -> "1234.50"; throws when it isn't a positive amount with at most 2 decimals. */
    static String amount(String field, String raw, BigDecimal max) throws FieldException {
        BigDecimal value;
        try {
            value = new BigDecimal(decimal(raw));
        } catch (NumberFormatException e) {
            throw new FieldException(field, INVALID_AMOUNT);
        }
        if (value.scale() > 2 || value.compareTo(new BigDecimal("0.01")) < 0 || value.compareTo(max) > 0) {
            throw new FieldException(field, INVALID_AMOUNT);
        }
        return value.setScale(2).toPlainString();
    }

    /** Removes spaces and turns a decimal comma into a dot. */
    static String decimal(String raw) {
        return raw.trim().replace(" ", "").replace("\u00A0", "").replace(',', '.');
    }

    static String normalizePhone(String field, String number) throws FieldException {
        String trimmed = number.trim();
        String digits = trimmed.replaceAll("[^0-9]", "");
        if (digits.length() < 3) {
            throw new FieldException(field, INVALID_NUMBER);
        }
        return (trimmed.startsWith("+") ? "+" : "") + digits;
    }

    /** Percent-encoding (RFC 3986): everything except A-Z a-z 0-9 - . _ ~ becomes %XX of its UTF-8 bytes. */
    public static String percentEncode(String s) {
        StringBuilder sb = new StringBuilder();
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '.' || c == '_' || c == '~') {
                sb.append((char) c);
            } else {
                sb.append('%').append(String.format(Locale.ROOT, "%02X", c));
            }
        }
        return sb.toString();
    }

    /** Puts a backslash before every character listed in {@code special}. */
    static String escape(String value, String special) {
        StringBuilder sb = new StringBuilder();
        for (char c : value.toCharArray()) {
            if (special.indexOf(c) >= 0) {
                sb.append('\\');
            }
            sb.append(c);
        }
        return sb.toString();
    }

    /** Escaping for vCard and iCalendar text values. */
    static String vEsc(String value) {
        return escape(value, "\\;,").replace("\r\n", "\n").replace("\n", "\\n");
    }

    /** QR Platba values: no '*' (written as %2A), no spaces at the ends, cut to the maximum length. */
    static String spaydValue(String value, int max) {
        return limit(value.trim(), max).replace("*", "%2A").trim();
    }

    static String limit(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String pad(String digits, int length) {
        StringBuilder sb = new StringBuilder();
        for (int i = digits.length(); i < length; i++) {
            sb.append('0');
        }
        return sb.append(digits).toString();
    }

    /** Like String.join, which needs Android 8; this works on Android 7 too. */
    static String join(String separator, List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                sb.append(separator);
            }
            sb.append(parts.get(i));
        }
        return sb.toString();
    }

    private static void addIfPresent(List<String> lines, String prefix, String value) {
        if (!value.isEmpty()) {
            lines.add(prefix + value);
        }
    }
}
