package app.hotcorners;

import android.content.Context;

public enum CornerAction {
    DISABLED(R.string.common_off, R.string.action_disabled_description),
    RECENTS(R.string.action_recents, R.string.action_recents_description),
    HOME(R.string.action_home, R.string.action_home_description),
    BACK(R.string.action_back, R.string.action_back_description),
    NOTIFICATIONS(R.string.action_notifications, R.string.action_notifications_description),
    QUICK_SETTINGS(R.string.action_quick_settings, R.string.action_quick_settings_description),
    SCREENSHOT(R.string.action_screenshot, R.string.action_screenshot_description),
    LOCK_SCREEN(R.string.action_lock_screen, R.string.action_lock_screen_description),
    POWER_DIALOG(R.string.action_power_menu, R.string.action_power_menu_description),
    OPEN_APP(R.string.action_open_app, R.string.action_open_app_description);

    public final int labelRes;
    public final int descriptionRes;
    CornerAction(int labelRes, int descriptionRes) {
        this.labelRes = labelRes;
        this.descriptionRes = descriptionRes;
    }
    public String label(Context context) { return AppLocale.getString(context, labelRes); }
    public String description(Context context) { return AppLocale.getString(context, descriptionRes); }
}
