package app.hotcorners;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Build;
import android.view.accessibility.AccessibilityNodeInfo;

/** Performs only the user's selected system action or explicit launcher component. */
public final class ActionExecutor {
    private ActionExecutor() { }

    public static final class Result {
        public final boolean success;
        public final String message;

        private Result(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }

    public static Result execute(AccessibilityService service, SettingsStore settings, Corner corner) {
        CornerAction action = settings.getAction(corner);
        if (action == CornerAction.DISABLED) return new Result(false, AppLocale.getString(service, R.string.error_corner_disabled));
        try {
            if (action == CornerAction.OPEN_APP) {
                String stored = settings.getAppComponent(corner);
                ComponentName component = stored == null ? null : ComponentName.unflattenFromString(stored);
                if (component == null) return new Result(false, AppLocale.getString(service, R.string.error_choose_app, corner.label(service)));
                Intent intent = new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setComponent(component)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                service.startActivity(intent);
                return new Result(true, AppLocale.getString(service, R.string.result_app_opened));
            }
            int id;
            switch (action) {
                case RECENTS: id = AccessibilityService.GLOBAL_ACTION_RECENTS; break;
                case HOME: id = AccessibilityService.GLOBAL_ACTION_HOME; break;
                case BACK: id = AccessibilityService.GLOBAL_ACTION_BACK; break;
                case NOTIFICATIONS: id = AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS; break;
                case QUICK_SETTINGS: id = AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS; break;
                case POWER_DIALOG: id = AccessibilityService.GLOBAL_ACTION_POWER_DIALOG; break;
                case LOCK_SCREEN:
                    if (Build.VERSION.SDK_INT < 28) return new Result(false, AppLocale.getString(service, R.string.error_lock_requires_android));
                    id = AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN;
                    break;
                case SCREENSHOT:
                    if (Build.VERSION.SDK_INT < 28) return new Result(false, AppLocale.getString(service, R.string.error_screenshot_requires_android));
                    id = AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT;
                    break;
                default: return new Result(false, AppLocale.getString(service, R.string.error_action_unavailable));
            }
            if (Build.VERSION.SDK_INT >= 30) {
                boolean supported = false;
                for (AccessibilityNodeInfo.AccessibilityAction available : service.getSystemActions()) {
                    if (available.getId() == id) { supported = true; break; }
                }
                if (!supported) return new Result(false, AppLocale.getString(service, R.string.error_action_screen_unavailable, action.label(service)));
            }
            boolean success = service.performGlobalAction(id);
            return new Result(success, success ? action.label(service) : AppLocale.getString(service, R.string.error_action_failed, action.label(service)));
        } catch (RuntimeException error) {
            return new Result(false, action == CornerAction.OPEN_APP
                    ? AppLocale.getString(service, R.string.error_app_open_failed)
                    : AppLocale.getString(service, R.string.error_action_failed, action.label(service)));
        }
    }
}
