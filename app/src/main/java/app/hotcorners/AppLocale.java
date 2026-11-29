package app.hotcorners;

import android.app.LocaleManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;
import java.util.Arrays;
import java.util.Locale;

/** Native per-app locales on Android 13+, with an explicit local override on Android 8–12. */
public final class AppLocale {
    public static final String PREFERENCE = "language_tag";
    private static final String[] TAGS = {
        "en", "zh-Hans", "zh-Hant", "yue-Hant",
        "es", "hi", "ar", "fr", "bn", "pt", "ru", "ur", "id", "de", "ja",
        "mr", "te", "tr", "ta", "vi", "ko", "fa", "sw", "jv", "it", "pa",
        "gu", "th", "kn", "pl", "uk", "ml", "ro", "nl"
    };
    private static final String[] NAMES = {
        "English", "中文（简体）", "中文（繁體）", "粵語（繁體）",
        "Español", "हिन्दी", "العربية", "Français", "বাংলা", "Português", "Русский", "اردو", "Bahasa Indonesia", "Deutsch", "日本語",
        "मराठी", "తెలుగు", "Türkçe", "தமிழ்", "Tiếng Việt", "한국어", "فارسی", "Kiswahili", "Basa Jawa", "Italiano", "ਪੰਜਾਬੀ",
        "ગુજરાતી", "ไทย", "ಕನ್ನಡ", "Polski", "Українська", "മലയാളം", "Română", "Nederlands"
    };

    private AppLocale() { }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("hotcorners", Context.MODE_PRIVATE);
    }

    public static String[] supportedTags() { return TAGS.clone(); }

    public static String nativeName(String tag) {
        for (int i = 0; i < TAGS.length; i++) if (TAGS[i].equals(tag)) return NAMES[i];
        return Locale.forLanguageTag(tag).getDisplayName(Locale.forLanguageTag(tag));
    }

    /** Android may supply a regional variant of a language declared without a region. */
    public static String matchingTag(String tag) {
        if (tag == null || tag.isEmpty()) return "";
        for (String supported : TAGS) if (supported.equalsIgnoreCase(tag)) return supported;
        Locale value = Locale.forLanguageTag(tag);
        if ("zh".equals(value.getLanguage())) {
            boolean traditional = "Hant".equals(value.getScript())
                    || (value.getScript().isEmpty() && Arrays.asList("TW", "HK", "MO").contains(value.getCountry()));
            return traditional ? "zh-Hant" : "zh-Hans";
        }
        if ("yue".equals(value.getLanguage())) return "yue-Hant";
        for (String supported : TAGS) {
            if (Locale.forLanguageTag(supported).getLanguage().equals(value.getLanguage())) return supported;
        }
        return "";
    }

    /** Empty means follow Android, including any app-language choice made in Android Settings. */
    public static String currentTag(Context context) {
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleManager manager = context.getSystemService(LocaleManager.class);
            if (manager != null) {
                LocaleList locales = manager.getApplicationLocales();
                return locales.isEmpty() ? "" : locales.get(0).toLanguageTag();
            }
        }
        String stored = preferences(context).getString(PREFERENCE, "");
        return Arrays.asList(TAGS).contains(stored) ? stored : "";
    }

    public static boolean setLanguage(Context context, String requested) {
        String tag = requested == null ? "" : requested;
        if (!tag.isEmpty() && !Arrays.asList(TAGS).contains(tag)) {
            throw new IllegalArgumentException("Unsupported app language: " + tag);
        }
        if (tag.equals(currentTag(context))) return false;
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleManager manager = context.getSystemService(LocaleManager.class);
            if (manager != null) manager.setApplicationLocales(LocaleList.forLanguageTags(tag));
        }
        // Also notifies the running service so its overlay descriptions and feedback refresh.
        preferences(context).edit().putString(PREFERENCE, tag).apply();
        return true;
    }

    public static Context wrap(Context base) {
        String tag = currentTag(base);
        if (tag.isEmpty()) return base;
        Locale locale = Locale.forLanguageTag(tag);
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        configuration.setLocales(new LocaleList(locale));
        configuration.setLayoutDirection(locale);
        return base.createConfigurationContext(configuration);
    }

    public static Locale locale(Context context) {
        return wrap(context).getResources().getConfiguration().getLocales().get(0);
    }

    public static String getString(Context context, int resource, Object... arguments) {
        return wrap(context).getString(resource, arguments);
    }
}
