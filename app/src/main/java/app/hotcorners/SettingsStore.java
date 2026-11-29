package app.hotcorners;

import android.content.Context;
import android.content.SharedPreferences;

/** Local-only preferences. Reads validate values, including values restored by Android. */
public final class SettingsStore {
    private final SharedPreferences prefs;
    private final Context context;
    public SettingsStore(Context context) {
        this.context = context.getApplicationContext();
        prefs = context.getApplicationContext().getSharedPreferences("hotcorners", Context.MODE_PRIVATE);
    }
    public SharedPreferences getPrefs() { return prefs; }
    public boolean isEnabled() { return prefs.getBoolean("enabled", false); }
    public void setEnabled(boolean enabled) { prefs.edit().putBoolean("enabled", enabled).apply(); }
    public boolean hasDisclosureConsent() { return prefs.getBoolean("disclosure_consent", false); }
    public void setDisclosureConsent(boolean consent) { prefs.edit().putBoolean("disclosure_consent", consent).apply(); }
    public int getDwellMs() { return clamp(prefs.getInt("dwell_ms", 600), 200, 2000); }
    public void setDwellMs(int ms) { prefs.edit().putInt("dwell_ms", clamp(ms, 200, 2000)).apply(); }
    public int getCornerSizeDp() { return clamp(prefs.getInt("corner_size_dp", 20), 8, 48); }
    public void setCornerSizeDp(int dp) { prefs.edit().putInt("corner_size_dp", clamp(dp, 8, 48)).apply(); }
    public CornerAction getAction(Corner corner) {
        String fallback = corner == Corner.TOP_LEFT ? CornerAction.RECENTS.name() : CornerAction.DISABLED.name();
        try { return CornerAction.valueOf(prefs.getString("action_" + corner.name(), fallback)); }
        catch (IllegalArgumentException | NullPointerException ignored) { return CornerAction.DISABLED; }
    }
    public void setAction(Corner corner, CornerAction action) {
        prefs.edit().putString("action_" + corner.name(), action.name()).apply();
    }
    public String getAppComponent(Corner corner) { return prefs.getString("app_" + corner.name(), ""); }
    public String getAppLabel(Corner corner) { return prefs.getString("app_label_" + corner.name(), AppLocale.getString(context, R.string.choose_app_placeholder)); }
    public void setAppComponent(Corner corner, String component, String label) {
        prefs.edit().putString("app_" + corner.name(), component)
                .putString("app_label_" + corner.name(), label)
                .putString("action_" + corner.name(), CornerAction.OPEN_APP.name()).apply();
    }
    /** Reset mappings and timing while preserving the user's explicit accessibility consent. */
    public void reset() {
        boolean consent = hasDisclosureConsent();
        boolean enabled = isEnabled();
        String language = prefs.getString(AppLocale.PREFERENCE, "");
        prefs.edit().clear().putBoolean("disclosure_consent", consent).putBoolean("enabled", enabled)
                .putString(AppLocale.PREFERENCE, language).apply();
    }
    private static int clamp(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }
}
