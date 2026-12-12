package com.example.qrapp; // <- must be the same package line as in your MainActivity.java

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Filter;
import android.widget.Filterable;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * All kinds of QR codes the Create part can make: what fields each one has and how its
 * fields are turned into the text of the QR code (see QrPayloads).
 *
 * To add a new type: add one entry to ALL (label, icon, search words, fields, builder)
 * and its texts to values/strings_qr.xml and values-cs/strings_qr.xml.
 */
public final class QrTypes {

    private QrTypes() {
    }

    /** What kind of input a field is; MainActivity picks the keyboard and the view from it. */
    public enum Kind {
        TEXT, TEXT_MULTI, NAME, URI, EMAIL, PHONE, NUMBER, DECIMAL, SIGNED_DECIMAL,
        PASSWORD, USERNAME, DATETIME, CHOICE, CHECK
    }

    // =====================================================================================
    // Field, values, type
    // =====================================================================================

    /** One input on the form. Fields with the same key keep their value when the type changes. */
    public static final class Field {
        public final String key;
        @StringRes
        public final int label;
        public final Kind kind;
        public boolean required;
        @StringRes
        public int helper;
        public int maxLength;
        public int[] choiceLabels = new int[0];
        public String[] choiceValues = new String[0];
        /** The counter shows how much of the QR code's real capacity is used (see QrCapacity). */
        public boolean qrCapacity;

        Field(String key, @StringRes int label, Kind kind) {
            this.key = key;
            this.label = label;
            this.kind = kind;
        }

        Field required() {
            required = true;
            return this;
        }

        Field helper(@StringRes int text) {
            helper = text;
            return this;
        }

        Field max(int length) {
            maxLength = length;
            return this;
        }

        Field choices(int[] labels, String[] values) {
            choiceLabels = labels;
            choiceValues = values;
            return this;
        }

        Field qrCapacity() {
            qrCapacity = true;
            return this;
        }
    }

    /** The values the user typed, by field key. A missing value is "". */
    public static final class Values {
        private final Map<String, String> map;

        public Values(@NonNull Map<String, String> map) {
            this.map = map;
        }

        @NonNull
        public String get(@NonNull String key) {
            String value = map.get(key);
            return value == null ? "" : value;
        }

        public boolean isChecked(@NonNull String key) {
            return "true".equals(map.get(key));
        }
    }

    /** Turns the values into the text of the QR code. */
    public interface Builder {
        @Nullable
        String build(@NonNull Values v) throws QrPayloads.FieldException;
    }

    public static final class Type {
        public final String id;
        @StringRes
        public final int label;
        @DrawableRes
        public final int icon;
        /** Extra words for the search, English and Czech (without diacritics is fine). */
        public final String keywords;
        public final List<Field> fields;
        private final Builder builder;
        /** "M" for payment codes, whose standards set the error correction level; null = user's choice. */
        @Nullable
        public String fixedEcLevel;

        Type(String id, @StringRes int label, @DrawableRes int icon, String keywords,
             List<Field> fields, Builder builder) {
            this.id = id;
            this.label = label;
            this.icon = icon;
            this.keywords = keywords;
            this.fields = Collections.unmodifiableList(fields);
            this.builder = builder;
        }

        Type fixedEcLevel(String level) {
            fixedEcLevel = level;
            return this;
        }

        /**
         * Returns the text for the QR code, or null while a required field is still empty.
         * Throws FieldException when a value has the wrong format.
         */
        @Nullable
        public String build(@NonNull Values values) throws QrPayloads.FieldException {
            for (Field field : fields) {
                if (field.required && values.get(field.key).trim().isEmpty()) {
                    return null;
                }
            }
            String payload = builder.build(values);
            return payload == null || payload.trim().isEmpty() ? null : payload;
        }
    }

    // =====================================================================================
    // Fields used by several types (same key = the value is kept when switching types)
    // =====================================================================================

    private static Field text(String key, @StringRes int label) {
        return new Field(key, label, Kind.TEXT);
    }

    private static Field phoneField() {
        return new Field("phone", R.string.field_phone, Kind.PHONE).required()
                .helper(R.string.helper_phone);
    }

    private static Field messageField(int max) {
        Field field = new Field("message", R.string.field_message, Kind.TEXT_MULTI);
        return max > 0 ? field.max(max) : field;
    }

    private static Field usernameField(@StringRes int helper) {
        return new Field("username", R.string.field_username, Kind.USERNAME).required().helper(helper);
    }

    private static List<Field> contactFields(boolean withCompany) {
        List<Field> list = new ArrayList<>();
        list.add(new Field("first_name", R.string.field_first_name, Kind.NAME));
        list.add(new Field("last_name", R.string.field_last_name, Kind.NAME));
        list.add(new Field("phone", R.string.field_phone, Kind.PHONE));
        list.add(new Field("email", R.string.field_email, Kind.EMAIL));
        if (withCompany) {
            list.add(text("org", R.string.field_org));
            list.add(text("job_title", R.string.field_job_title));
        }
        list.add(text("street", R.string.field_street));
        list.add(text("city", R.string.field_city));
        list.add(new Field("zip", R.string.field_zip, Kind.TEXT));
        list.add(text("country", R.string.field_country));
        list.add(new Field("website", R.string.field_website, Kind.URI));
        list.add(new Field("note", R.string.field_note, Kind.TEXT_MULTI));
        return list;
    }

    /** A profile link built from a user name, for example https://www.instagram.com/name/. */
    private static Type profileType(String id, @StringRes int label, @DrawableRes int icon,
                                    String keywords, String template) {
        return new Type(id, label, icon, keywords,
                Collections.singletonList(usernameField(R.string.helper_username)),
                v -> QrPayloads.profile("username", template, v.get("username")));
    }

    // =====================================================================================
    // All types, in the order of the menu
    // =====================================================================================

    public static final List<Type> ALL = Collections.unmodifiableList(Arrays.asList(

            new Type("text", R.string.type_text, R.drawable.ic_type_text,
                    "text plain note any poznamka libovolny",
                    Collections.singletonList(
                            new Field("text", R.string.create_input_hint, Kind.TEXT_MULTI).qrCapacity()),
                    v -> v.get("text").trim().isEmpty() ? null : v.get("text")),

            new Type("url", R.string.type_url, R.drawable.ic_type_url,
                    "url link web website www http https odkaz stranka adresa",
                    Collections.singletonList(
                            new Field("url", R.string.field_url, Kind.URI).required().helper(R.string.helper_url)),
                    v -> QrPayloads.url(v.get("url"))),

            new Type("wifi", R.string.type_wifi, R.drawable.ic_type_wifi,
                    "wifi wi-fi wlan wireless network password internet sit heslo bezdratova",
                    Arrays.asList(
                            new Field("ssid", R.string.field_ssid, Kind.TEXT).required().max(32),
                            new Field("security", R.string.field_security, Kind.CHOICE).choices(
                                    new int[]{R.string.wifi_security_wpa, R.string.wifi_security_wep,
                                            R.string.wifi_security_none},
                                    new String[]{QrPayloads.WIFI_WPA, QrPayloads.WIFI_WEP, QrPayloads.WIFI_OPEN}),
                            new Field("wifi_password", R.string.field_wifi_password, Kind.PASSWORD).max(63),
                            new Field("hidden", R.string.field_hidden, Kind.CHECK)),
                    v -> {
                        String security = v.get("security").isEmpty() ? QrPayloads.WIFI_WPA : v.get("security");
                        return QrPayloads.wifi(v.get("ssid").trim(), security, v.get("wifi_password"),
                                v.isChecked("hidden"));
                    }),

            new Type("vcard", R.string.type_vcard, R.drawable.ic_type_vcard,
                    "contact vcard business card person address book kontakt vizitka osoba adresar",
                    contactFields(true),
                    v -> QrPayloads.vCard(v.get("first_name"), v.get("last_name"), v.get("phone"),
                            v.get("email"), v.get("org"), v.get("job_title"), v.get("street"), v.get("city"),
                            v.get("zip"), v.get("country"), v.get("website"), v.get("note"))),

            new Type("mecard", R.string.type_mecard, R.drawable.ic_type_mecard,
                    "contact mecard short compact person kontakt kratky vizitka osoba",
                    contactFields(false),
                    v -> QrPayloads.meCard(v.get("first_name"), v.get("last_name"), v.get("phone"),
                            v.get("email"), v.get("street"), v.get("city"), v.get("zip"), v.get("country"),
                            v.get("website"), v.get("note"))),

            new Type("phone", R.string.type_phone, R.drawable.ic_type_phone,
                    "phone call telephone number tel mobile telefon hovor volat cislo mobil",
                    Collections.singletonList(phoneField()),
                    v -> QrPayloads.phone("phone", v.get("phone"))),

            new Type("sms", R.string.type_sms, R.drawable.ic_type_sms,
                    "sms text message zprava esemeska",
                    Arrays.asList(phoneField(), messageField(0)),
                    v -> QrPayloads.sms("phone", v.get("phone"), v.get("message"))),

            new Type("email", R.string.type_email, R.drawable.ic_type_email,
                    "email e-mail mail mailto posta",
                    Arrays.asList(
                            new Field("email", R.string.field_email, Kind.EMAIL).required(),
                            text("subject", R.string.field_subject),
                            messageField(0)),
                    v -> QrPayloads.email(v.get("email"), v.get("subject"), v.get("message"))),

            new Type("geo", R.string.type_geo, R.drawable.ic_type_geo,
                    "geo gps location map coordinates place poloha mapa souradnice misto",
                    Arrays.asList(
                            new Field("latitude", R.string.field_latitude, Kind.SIGNED_DECIMAL).required()
                                    .helper(R.string.helper_latitude),
                            new Field("longitude", R.string.field_longitude, Kind.SIGNED_DECIMAL).required()
                                    .helper(R.string.helper_longitude)),
                    v -> QrPayloads.geo("latitude", v.get("latitude"), "longitude", v.get("longitude"))),

            new Type("event", R.string.type_event, R.drawable.ic_type_event,
                    "event calendar meeting appointment ical vevent udalost kalendar schuzka termin",
                    Arrays.asList(
                            text("title", R.string.field_title).required(),
                            new Field("start", R.string.field_start, Kind.DATETIME).required(),
                            new Field("end", R.string.field_end, Kind.DATETIME),
                            text("location", R.string.field_location),
                            new Field("description", R.string.field_description, Kind.TEXT_MULTI)),
                    v -> QrPayloads.event("start", "end", v.get("title"), v.get("start"), v.get("end"),
                            v.get("location"), v.get("description"))),

            new Type("whatsapp", R.string.type_whatsapp, R.drawable.ic_type_whatsapp,
                    "whatsapp chat message zprava",
                    Arrays.asList(
                            new Field("phone", R.string.field_phone, Kind.PHONE).required()
                                    .helper(R.string.helper_phone_international),
                            messageField(0)),
                    v -> QrPayloads.whatsApp("phone", v.get("phone"), v.get("message"))),

            profileType("telegram", R.string.type_telegram, R.drawable.ic_type_telegram,
                    "telegram chat", "https://t.me/%s"),
            profileType("instagram", R.string.type_instagram, R.drawable.ic_type_instagram,
                    "instagram insta ig social profile profil", "https://www.instagram.com/%s/"),
            profileType("facebook", R.string.type_facebook, R.drawable.ic_type_facebook,
                    "facebook fb social page profile stranka profil", "https://www.facebook.com/%s"),
            profileType("x", R.string.type_x, R.drawable.ic_type_x,
                    "x twitter tweet social profile profil", "https://x.com/%s"),
            profileType("youtube", R.string.type_youtube, R.drawable.ic_type_youtube,
                    "youtube video channel kanal", "https://www.youtube.com/@%s"),
            profileType("tiktok", R.string.type_tiktok, R.drawable.ic_type_tiktok,
                    "tiktok video social profile profil", "https://www.tiktok.com/@%s"),
            profileType("linkedin", R.string.type_linkedin, R.drawable.ic_type_linkedin,
                    "linkedin work job career profile prace kariera profil", "https://www.linkedin.com/in/%s"),

            new Type("paypal", R.string.type_paypal, R.drawable.ic_type_paypal,
                    "paypal paypal.me payment pay money platba penize zaplatit",
                    Arrays.asList(
                            usernameField(R.string.helper_paypal),
                            new Field("amount", R.string.field_amount, Kind.DECIMAL).helper(R.string.helper_amount),
                            new Field("currency", R.string.field_currency, Kind.TEXT).max(3)
                                    .helper(R.string.helper_currency)),
                    v -> QrPayloads.payPal("username", v.get("username"), "amount", v.get("amount"),
                            "currency", v.get("currency"))),

            new Type("play", R.string.type_play, R.drawable.ic_type_play,
                    "google play store app android aplikace obchod",
                    Collections.singletonList(
                            new Field("package", R.string.field_package, Kind.URI).required()
                                    .helper(R.string.helper_package)),
                    v -> QrPayloads.googlePlay("package", v.get("package"))),

            new Type("spayd", R.string.type_spayd, R.drawable.ic_type_spayd,
                    "qr platba payment bank czk spayd ucet account prevod transfer zaplatit penize",
                    Arrays.asList(
                            new Field("account", R.string.field_account, Kind.URI).required()
                                    .helper(R.string.helper_account),
                            new Field("amount", R.string.field_amount_czk, Kind.DECIMAL).helper(R.string.helper_amount),
                            new Field("vs", R.string.field_vs, Kind.NUMBER).max(10),
                            new Field("payment_message", R.string.field_payment_message, Kind.TEXT).max(60),
                            new Field("recipient", R.string.field_recipient, Kind.NAME).max(35)),
                    v -> QrPayloads.spayd("account", v.get("account"), "amount", v.get("amount"),
                            "vs", v.get("vs"), v.get("payment_message"), v.get("recipient")))
                    .fixedEcLevel("M"),

            new Type("epc", R.string.type_epc, R.drawable.ic_type_epc,
                    "sepa epc girocode euro eur iban payment bank transfer platba prevod",
                    Arrays.asList(
                            new Field("recipient", R.string.field_recipient, Kind.NAME).required().max(70),
                            new Field("iban", R.string.field_iban, Kind.URI).required(),
                            new Field("bic", R.string.field_bic, Kind.URI).max(11),
                            new Field("amount", R.string.field_amount_eur, Kind.DECIMAL).helper(R.string.helper_amount),
                            new Field("payment_message", R.string.field_payment_message, Kind.TEXT).max(140)),
                    v -> QrPayloads.epc("recipient", v.get("recipient"), "iban", v.get("iban"), "bic",
                            v.get("bic"), "amount", v.get("amount"), "payment_message", v.get("payment_message")))
                    .fixedEcLevel("M"),

            new Type("bitcoin", R.string.type_bitcoin, R.drawable.ic_type_bitcoin,
                    "bitcoin btc crypto kryptomena payment platba",
                    Arrays.asList(
                            new Field("btc_address", R.string.field_btc_address, Kind.URI).required(),
                            new Field("btc_amount", R.string.field_btc_amount, Kind.DECIMAL),
                            text("label", R.string.field_label),
                            messageField(0)),
                    v -> QrPayloads.bitcoin("btc_address", v.get("btc_address"), "btc_amount",
                            v.get("btc_amount"), v.get("label"), v.get("message")))
    ));

    @NonNull
    public static Type byId(@Nullable String id) {
        for (Type type : ALL) {
            if (type.id.equals(id)) {
                return type;
            }
        }
        return ALL.get(0);
    }

    /** The type with this id, or null (used by the history, which also has ids like "product"). */
    @Nullable
    public static Type find(@Nullable String id) {
        for (Type type : ALL) {
            if (type.id.equals(id)) {
                return type;
            }
        }
        return null;
    }

    /** Lower case without diacritics, so "platba" finds "QR Platba" and "kontakt" finds "Kontakt". */
    static String normalize(@Nullable CharSequence text) {
        if (text == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(text.toString(), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).trim();
    }

    // =====================================================================================
    // Adapter for the type menu, with search
    // =====================================================================================

    /** Shows the types with their icons and filters them by what the user types. */
    public static final class TypeAdapter extends BaseAdapter implements Filterable {
        private final Context context;
        private final LayoutInflater inflater;
        private final String[] searchTexts;
        private List<Type> shown = ALL;

        public TypeAdapter(@NonNull Context context) {
            this.context = context;
            this.inflater = LayoutInflater.from(context);
            searchTexts = new String[ALL.size()];
            for (int i = 0; i < ALL.size(); i++) {
                Type type = ALL.get(i);
                searchTexts[i] = normalize(context.getString(type.label) + " " + type.keywords + " " + type.id);
            }
        }

        /** Shows the whole list again (right away, not in the background like the filter). */
        public void showAll() {
            if (shown != ALL) {
                shown = ALL;
                notifyDataSetChanged();
            }
        }

        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Type getItem(int position) {
            return shown.get(position);
        }

        @Override
        public long getItemId(int position) {
            return ALL.indexOf(shown.get(position));
        }

        @Override
        public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            View view = convertView != null
                    ? convertView
                    : inflater.inflate(R.layout.item_qr_type, parent, false);
            Type type = getItem(position);
            ((ImageView) view.findViewById(R.id.type_icon)).setImageResource(type.icon);
            ((TextView) view.findViewById(R.id.type_label)).setText(type.label);
            return view;
        }

        @NonNull
        @Override
        public Filter getFilter() {
            return new Filter() {
                @Override
                protected FilterResults performFiltering(@Nullable CharSequence constraint) {
                    String query = normalize(constraint);
                    List<Type> result = new ArrayList<>();
                    if (query.isEmpty()) {
                        result.addAll(ALL);
                    } else {
                        String[] words = query.split("\\s+");
                        for (int i = 0; i < ALL.size(); i++) {
                            if (containsAll(searchTexts[i], words)) {
                                result.add(ALL.get(i));
                            }
                        }
                    }
                    FilterResults results = new FilterResults();
                    results.values = result;
                    results.count = result.size();
                    return results;
                }

                @Override
                @SuppressWarnings("unchecked")
                protected void publishResults(CharSequence constraint, FilterResults results) {
                    shown = results.values != null ? (List<Type>) results.values : ALL;
                    notifyDataSetChanged();
                }

                @Override
                public CharSequence convertResultToString(Object resultValue) {
                    return context.getString(((Type) resultValue).label);
                }
            };
        }

        private static boolean containsAll(String text, String[] words) {
            for (String word : words) {
                if (!text.contains(word)) {
                    return false;
                }
            }
            return true;
        }
    }
}
