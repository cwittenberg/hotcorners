package app.hotcorners;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.graphics.Rect;
import android.provider.Settings;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Dependency-free device tests. Run only on an explicitly selected disposable emulator. */
public final class HotCornersInstrumentation extends Instrumentation {
    private final List<String> results = new ArrayList<>();
    private UiAutomation automation;
    private Context target;
    private SettingsStore settings;
    private Bundle arguments;
    private int passed;
    private int skipped;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        arguments = args == null ? new Bundle() : args;
        start();
    }

    @Override public void onStart() {
        target = getTargetContext();
        settings = new SettingsStore(target);
        Map<String, ?> original = settings.getPrefs().getAll();
        String originalLanguage = AppLocale.currentTag(target);
        int resultCode = Activity.RESULT_OK;
        Bundle outcome = new Bundle();
        try {
            automation = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            AppLocale.setLanguage(target, "en");
            check("default corner assignments", this::defaults);
            check("configuration persists and corners are independent", this::persistence);
            check("settings screen and corner controls open", this::settingsScreen);
            checkDwellLogic();
            if (!"false".equals(arguments.getString("runtime"))) {
                // Starting instrumentation restarts the target process. Rebind the existing
                // service in this disposable-emulator harness after UiAutomation is attached.
                rebindAccessibilityService();
                check("accessibility service is connected", () -> await(
                        HotCornersService::isRunning, 10000, "HotCorners accessibility service did not reconnect"));
                if (HotCornersService.isPointerConnected(target)) {
                    check("cross-app hover dwell and input passthrough", this::crossAppHover);
                    check("all four physical corners work across apps", this::allPhysicalCorners);
                    check("bottom-right opens the chosen app", this::openChosenApp);
                    check("practice mode suppresses and resumes real corners", this::practiceSuspendsCorners);
                    if (normalMouseScroll()) check("normal mouse scrolling outside corners", () -> { });
                } else {
                    skip("cross-app hover", "No mouse/trackpad InputDevice is connected; no production override was used");
                }
            }
            check("all 34 locale variants resolve translations and formatted values", this::localizedResources);
            check("language changes and corner reset preserve language and settings", this::languagePersistence);
            check("language picker switches to Cantonese and survives activity restart", this::languagePicker);
            check("RTL layout keeps all corners in their physical positions", this::rtlCornerPositions);
            outcome.putString("stream", "\n" + String.join("\n", results)
                    + "\nHOTCORNERS_TESTS_PASSED=true passed=" + passed + " skipped=" + skipped + "\n");
            outcome.putInt("passed", passed);
            outcome.putInt("skipped", skipped);
        } catch (Throwable error) {
            StringWriter stack = new StringWriter();
            error.printStackTrace(new PrintWriter(stack));
            outcome.putString("stream", "\n" + String.join("\n", results)
                    + "\nHOTCORNERS_TESTS_PASSED=false\n" + stack);
            resultCode = Activity.RESULT_CANCELED;
        } finally {
            HotCornersService.setPracticeMode(false);
            restore(original);
            AppLocale.setLanguage(target, originalLanguage);
            // The delivered default is the user's chosen app switcher in the top-left corner.
            settings.setAction(Corner.TOP_LEFT, CornerAction.RECENTS);
            settings.setAction(Corner.TOP_RIGHT, CornerAction.DISABLED);
            settings.setAction(Corner.BOTTOM_LEFT, CornerAction.DISABLED);
            settings.setAction(Corner.BOTTOM_RIGHT, CornerAction.DISABLED);
        }
        finish(resultCode, outcome);
    }


    private Activity startFreshActivity() {
        return startActivitySync(new Intent().setClassName(target, "app.hotcorners.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }

    private void localizedResources() throws Exception {
        settings.setEnabled(false);
        equal("ar", AppLocale.matchingTag("ar-EG"), "Regional Arabic picker selection");
        equal("zh-Hant", AppLocale.matchingTag("zh-HK"), "Hong Kong Chinese picker selection");
        equal(34, AppLocale.supportedTags().length, "Expected English, Chinese scripts, Cantonese and thirty more languages");
        String chinese = null;
        String cantonese = null;
        for (String tag : AppLocale.supportedTags()) {
            AppLocale.setLanguage(target, tag);
            Context local = AppLocale.wrap(target);
            String headline = local.getString(R.string.main_headline);
            require(!headline.isEmpty(), "Empty headline for " + tag);
            if (!"en".equals(tag)) {
                require(!"Corner actions".equals(headline), "English fallback for " + tag);
                require(!"Off".equals(local.getString(R.string.common_off)), "Action labels fell back to English for " + tag);
            }
            String duration = local.getString(R.string.duration_seconds, .6f);
            String number = String.format(AppLocale.locale(local), "%1$.2f", .6f);
            require(duration.contains(number), "Wrong decimal or digit formatting for " + tag);
            String description = local.getString(R.string.corner_selector_a11y,
                    Corner.TOP_LEFT.label(local), CornerAction.RECENTS.label(local));
            require(description.contains(Corner.TOP_LEFT.label(local))
                    && description.contains(CornerAction.RECENTS.label(local)), "Broken reordered placeholders for " + tag);
            require(!local.getString(R.string.disclosure_message).isEmpty(), "Missing permission disclosure for " + tag);
            require(!local.getString(R.string.accessibility_description).isEmpty(), "Missing service description for " + tag);
            if ("zh-Hant".equals(tag)) chinese = headline;
            if ("yue-Hant".equals(tag)) cantonese = headline;
        }
        require(cantonese != null && !cantonese.equals(chinese), "Cantonese must be a distinct translation");
        AppLocale.setLanguage(target, "en");
    }

    private void languagePersistence() {
        settings.setEnabled(false);
        settings.setDisclosureConsent(true);
        settings.setAction(Corner.BOTTOM_LEFT, CornerAction.NOTIFICATIONS);
        settings.setDwellMs(850);
        AppLocale.setLanguage(target, "de");
        equal(CornerAction.NOTIFICATIONS, settings.getAction(Corner.BOTTOM_LEFT), "Changing language altered a corner");
        equal(850, settings.getDwellMs(), "Changing language altered dwell timing");
        require(!settings.isEnabled() && settings.hasDisclosureConsent(), "Changing language altered pause or consent");
        settings.reset();
        equal("de", AppLocale.currentTag(target), "Reset corner settings reset the app language");
        equal("de", settings.getPrefs().getString(AppLocale.PREFERENCE, ""), "Legacy language preference was not preserved by reset");
        AppLocale.setLanguage(target, "en");
    }

    private void languagePicker() throws Exception {
        AppLocale.setLanguage(target, "en");
        Activity activity = startFreshActivity();
        waitForIdleSync();
        final View[] languageButton = {null};
        runOnMainSync(() -> languageButton[0] = findDescriptionView(activity.getWindow().getDecorView(),
                activity.getString(R.string.language_button_a11y)));
        require(languageButton[0] != null, "The language control is missing");
        runOnMainSync(() -> languageButton[0].performClick());
        await(() -> rootContains(AppLocale.nativeName("yue-Hant")), 5000, "Cantonese is not offered by the picker");
        AccessibilityNodeInfo root = automation.getRootInActiveWindow();
        List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByText(AppLocale.nativeName("yue-Hant"));
        boolean clicked = false;
        for (AccessibilityNodeInfo match : matches) {
            if (match.isClickable()) clicked |= match.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            match.recycle();
        }
        root.recycle();
        require(clicked, "Could not select Cantonese in the real picker");
        await(() -> "yue-Hant".equals(AppLocale.currentTag(target)), 5000, "Picker did not change the app language");
        String headline = AppLocale.getString(target, R.string.main_headline);
        await(() -> rootContains(headline), 8000, "The screen did not switch to Cantonese");
        waitForIdleSync();
        SystemClock.sleep(500);
        saveScreenshot("locale-yue-Hant.png");
        Activity reopened = startFreshActivity();
        waitForIdleSync();
        equal("yue", reopened.getResources().getConfiguration().getLocales().get(0).getLanguage(),
                "Cantonese did not survive reopening the Activity");
        runOnMainSync(reopened::finish);
        AppLocale.setLanguage(target, "en");
    }

    private void rtlCornerPositions() throws Exception {
        settings.setEnabled(false);
        AppLocale.setLanguage(target, "ar");
        Activity activity = startFreshActivity();
        waitForIdleSync();
        runOnMainSync(() -> {
            CornerMapView map = findCornerMap(activity.getWindow().getDecorView());
            require(map != null, "Missing spatial corner map in Arabic");
            require(map.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL, "Arabic text must use RTL layout");
            View tl = map.getChildAt(Corner.TOP_LEFT.ordinal());
            View tr = map.getChildAt(Corner.TOP_RIGHT.ordinal());
            View bl = map.getChildAt(Corner.BOTTOM_LEFT.ordinal());
            View br = map.getChildAt(Corner.BOTTOM_RIGHT.ordinal());
            require(tl.getLeft() < tr.getLeft() && bl.getLeft() < br.getLeft(), "RTL mirrored physical left/right corners");
            require(tl.getTop() < bl.getTop() && tr.getTop() < br.getTop(), "RTL changed physical top/bottom corners");
            for (int i = 0; i < map.getChildCount(); i++) {
                View cell = map.getChildAt(i);
                require(cell.getMeasuredHeight() > 0 && cell.getBottom() <= map.getHeight(), "Translated corner cell is clipped");
            }
        });
        saveScreenshot("locale-ar.png");
        runOnMainSync(activity::finish);
        for (String tag : new String[]{"zh-Hans", "zh-Hant", "de"}) {
            AppLocale.setLanguage(target, tag);
            Activity translated = startFreshActivity();
            waitForIdleSync();
            SystemClock.sleep(250);
            saveScreenshot("locale-" + tag + ".png");
            runOnMainSync(translated::finish);
        }
        AppLocale.setLanguage(target, "en");
    }

    private View findDescriptionView(View view, String description) {
        if (description.contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findDescriptionView(group.getChildAt(i), description);
                if (found != null) return found;
            }
        }
        return null;
    }

    private CornerMapView findCornerMap(View view) {
        if (view instanceof CornerMapView) return (CornerMapView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                CornerMapView found = findCornerMap(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private void defaults() {
        settings.getPrefs().edit().clear().commit();
        equal(CornerAction.RECENTS, settings.getAction(Corner.TOP_LEFT), "Top-left should open the app switcher");
        for (Corner corner : Corner.values()) {
            if (corner != Corner.TOP_LEFT) equal(CornerAction.DISABLED, settings.getAction(corner), "Unexpected default action");
        }
        require(!settings.isEnabled(), "A new installation must wait for the user to enable it");
        require(!settings.hasDisclosureConsent(), "A new installation must not fabricate accessibility consent");
        equal(600, settings.getDwellMs(), "Friendly default dwell delay");
    }

    private void persistence() {
        settings.setEnabled(true);
        settings.setDisclosureConsent(true);
        settings.setAction(Corner.TOP_RIGHT, CornerAction.NOTIFICATIONS);
        settings.setAction(Corner.BOTTOM_LEFT, CornerAction.BACK);
        settings.setDwellMs(850);
        settings.setCornerSizeDp(28);
        settings.setAppComponent(Corner.BOTTOM_RIGHT, "com.android.settings/.Settings", "Settings");
        SettingsStore reopened = new SettingsStore(target);
        equal(CornerAction.RECENTS, reopened.getAction(Corner.TOP_LEFT), "Changing another corner altered top-left");
        equal(CornerAction.NOTIFICATIONS, reopened.getAction(Corner.TOP_RIGHT), "Top-right assignment was not persisted");
        equal(CornerAction.BACK, reopened.getAction(Corner.BOTTOM_LEFT), "Bottom-left assignment was not persisted");
        equal(CornerAction.OPEN_APP, reopened.getAction(Corner.BOTTOM_RIGHT), "App picker did not select an app action");
        equal("com.android.settings/.Settings", reopened.getAppComponent(Corner.BOTTOM_RIGHT), "App target was not persisted");
        equal("Settings", reopened.getAppLabel(Corner.BOTTOM_RIGHT), "App name was not persisted");
        equal(850, reopened.getDwellMs(), "Dwell delay was not persisted");
        equal(28, reopened.getCornerSizeDp(), "Corner size was not persisted");
        require(reopened.isEnabled() && reopened.hasDisclosureConsent(), "Enablement or consent was lost");
        settings.setDwellMs(-100);
        equal(200, settings.getDwellMs(), "Negative delays must be bounded");
        settings.setDwellMs(99999);
        equal(2000, settings.getDwellMs(), "Excessive delays must be bounded");
        settings.setCornerSizeDp(-5);
        equal(8, settings.getCornerSizeDp(), "Negative corner size must be bounded");
        settings.setCornerSizeDp(999);
        equal(48, settings.getCornerSizeDp(), "Excessive corner size must be bounded");
        settings.getPrefs().edit().putString("action_TOP_RIGHT", "old_removed_action").commit();
        equal(CornerAction.DISABLED, settings.getAction(Corner.TOP_RIGHT), "Unknown restored actions must fail safely");
        settings.reset();
        require(settings.isEnabled() && settings.hasDisclosureConsent(), "Reset must preserve enablement and consent");
        equal(CornerAction.RECENTS, settings.getAction(Corner.TOP_LEFT), "Reset did not restore top-left");
        settings.setEnabled(false);
    }

    private void settingsScreen() throws Exception {
        Activity activity = startFreshActivity();
        waitForIdleSync();
        require(activity != null && !activity.isFinishing(), "Settings activity did not open");
        final int[] actionable = {0};
        runOnMainSync(() -> countActions(activity.getWindow().getDecorView(), actionable));
        require(actionable[0] >= 4, "Settings screen must expose several actionable setup and corner controls");
        saveScreenshot("settings.png");
        runOnMainSync(activity::finish);
    }

    private void countActions(View view, int[] count) {
        if (view.isShown() && view.isClickable()) count[0]++;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) countActions(group.getChildAt(i), count);
        }
    }

    /** Kept separate so the exact production clock/state-machine interface can be tested. */
    private void checkDwellLogic() throws Exception {
        check("dwell deadline, cancellation and one action per entry", () -> {
            long[] now = {100};
            DwellTrigger dwell = new DwellTrigger(() -> now[0]);
            require(!dwell.shouldFire(600), "A timer outside a corner must not fire");
            dwell.enter();
            now[0] = 699;
            require(!dwell.shouldFire(600), "Dwell fired before the deadline");
            now[0] = 700;
            require(dwell.shouldFire(600), "Dwell did not fire at the deadline");
            now[0] = 1800;
            require(!dwell.shouldFire(600), "Remaining inside a corner repeated the action");
            dwell.exit();
            require(!dwell.isInside() && dwell.progress(600) == 0f, "Exit did not reset progress");
            dwell.enter();
            now[0] = 1900;
            dwell.exit();
            now[0] = 3000;
            require(!dwell.shouldFire(600), "An exited corner retained a pending action");
            dwell.enter();
            now[0] = 3500;
            dwell.enter();
            now[0] = 3600;
            require(dwell.shouldFire(600), "Repeated hover-enter events reset the deadline");
        });
    }

    private void crossAppHover() throws Exception {
        settings.setDisclosureConsent(true);
        settings.setEnabled(false);
        for (Corner corner : Corner.values()) settings.setAction(corner, CornerAction.DISABLED);
        settings.setAction(Corner.TOP_LEFT, CornerAction.HOME);
        settings.setDwellMs(600);
        settings.setCornerSizeDp(20);
        settings.setEnabled(true);
        await(HotCornersService::isMonitoring, 4000, "Connected pointer did not produce corner windows: "
                + HotCornersService.getLastError());

        try (Triggers triggers = new Triggers()) {

        target.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        await(() -> rootPackage().contains("settings"), 4000, "Could not open a different app for the hover test");
        int width = target.getResources().getDisplayMetrics().widthPixels;
        int height = target.getResources().getDisplayMetrics().heightPixels;
        mouse(MotionEvent.ACTION_HOVER_MOVE, width / 2f, height / 2f, 0);

        // Leaving before the deadline must cancel; waiting afterwards must never fire the old timer.
        mouse(MotionEvent.ACTION_HOVER_MOVE, 1, 1, 0);
        SystemClock.sleep(150);
        mouse(MotionEvent.ACTION_HOVER_MOVE, width / 2f, height / 2f, 0);
        SystemClock.sleep(750);
        require(rootPackage().contains("settings"), "Corner fired after the pointer left before dwell elapsed");
        require(triggers.events.isEmpty(), "An exited corner dispatched a pending action");

        // Normal clicks reach real controls outside the corner, including the action picker.
        normalMouseClick();
        target.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        await(() -> rootPackage().contains("settings"), 4000, "Settings did not return after testing normal clicks");

        mouse(MotionEvent.ACTION_HOVER_MOVE, 1, 1, 0);
        await(() -> !rootPackage().contains("settings") && !rootPackage().isEmpty(), 3000,
                "Dwelling at the top-left corner did not perform Home from another app");
        triggers.expect(CornerAction.HOME);
        saveScreenshot("cross-app-home.png");
        SystemClock.sleep(850);
        require(triggers.events.isEmpty(), "Staying in the corner dispatched the action repeatedly");
        mouse(MotionEvent.ACTION_HOVER_MOVE, width / 2f, height / 2f, 0);

        // Pausing must remove the input targets and prevent the same pointer gesture firing.
        settings.setEnabled(false);
        SystemClock.sleep(200);
        target.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        await(() -> rootPackage().contains("settings"), 4000, "Settings did not reopen");
        mouse(MotionEvent.ACTION_HOVER_MOVE, width / 2f, height / 2f, 0);
        mouse(MotionEvent.ACTION_HOVER_MOVE, 1, 1, 0);
        SystemClock.sleep(850);
        require(rootPackage().contains("settings"), "A disabled corner still triggered Home");
        require(triggers.events.isEmpty(), "A disabled corner dispatched an action");

        // Exercise the user's actual Super+Tab-equivalent default through the same cross-app route.
        settings.setAction(Corner.TOP_LEFT, CornerAction.RECENTS);
        settings.setEnabled(true);
        SystemClock.sleep(250);
        mouse(MotionEvent.ACTION_HOVER_MOVE, width / 2f, height / 2f, 0);
        mouse(MotionEvent.ACTION_HOVER_MOVE, 1, 1, 0);
        await(() -> !rootPackage().contains("settings") && !rootPackage().isEmpty(), 3000,
                "Recent-apps overview did not replace Settings after corner dwell");
        triggers.expect(CornerAction.RECENTS);
        saveScreenshot("cross-app-recents.png");
        mouse(MotionEvent.ACTION_HOVER_MOVE, width / 2f, height / 2f, 0);
        settings.setEnabled(false);
        }
    }

    private void normalMouseClick() throws Exception {
        Activity activity = startFreshActivity();
        waitForIdleSync();
        await(() -> rootPackage().equals(target.getPackageName()), 6000,
                "HotCorners did not become the foreground app for customization");
        await(() -> hasDescription("Top right corner"), 6000, "Corner controls have not appeared");
        AccessibilityNodeInfo root = automation.getRootInActiveWindow();
        require(root != null, "Could not inspect the settings controls");
        Rect corner;
        try { corner = descriptionBounds(root, "Top right corner"); }
        finally { root.recycle(); }
        require(corner != null, "Top-right corner control is missing from accessibility navigation");
        click(corner);
        await(() -> rootContains("Top right corner") && rootContains("Cancel"), 2500,
                "A mouse click outside the corner windows did not open the action picker");
        root = automation.getRootInActiveWindow();
        List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByText("Home");
        Rect action = null;
        for (AccessibilityNodeInfo match : matches) {
            if ("Home".contentEquals(match.getText() == null ? "" : match.getText())) {
                action = new Rect();
                match.getBoundsInScreen(action);
            }
            match.recycle();
        }
        root.recycle();
        require(action != null, "Home action is not visible in the corner picker");
        click(action);
        await(() -> settings.getAction(Corner.TOP_RIGHT) == CornerAction.HOME, 2000,
                "Selecting a custom action with the mouse did not save the mapping");
        saveScreenshot("corner-customization.png");
        settings.setAction(Corner.TOP_RIGHT, CornerAction.DISABLED);
        runOnMainSync(activity::finish);
    }

    private void allPhysicalCorners() throws Exception {
        configureCorners(CornerAction.HOME);
        Point display = displaySize();
        try (Triggers triggers = new Triggers()) {
            for (Corner corner : Corner.values()) {
                mouse(MotionEvent.ACTION_HOVER_MOVE, display.x / 2f, display.y / 2f, 0);
                launchSettings();
                hoverCorner(corner, display);
                triggers.expect(corner, CornerAction.HOME);
                await(() -> !rootPackage().contains("settings") && !rootPackage().isEmpty(), 6000,
                        corner.label(target) + " did not take Settings to the home screen");
                mouse(MotionEvent.ACTION_HOVER_MOVE, display.x / 2f, display.y / 2f, 0);
            }
        } finally {
            settings.setEnabled(false);
        }
    }

    private void openChosenApp() throws Exception {
        Intent settingsLauncher = target.getPackageManager().getLaunchIntentForPackage("com.android.settings");
        require(settingsLauncher != null && settingsLauncher.getComponent() != null,
                "Settings does not expose an explicit launcher component");
        settings.setEnabled(false);
        for (Corner corner : Corner.values()) settings.setAction(corner, CornerAction.DISABLED);
        settings.setDisclosureConsent(true);
        settings.setDwellMs(600);
        settings.setAppComponent(Corner.BOTTOM_RIGHT,
                settingsLauncher.getComponent().flattenToString(), "Settings");
        settings.setEnabled(true);
        await(() -> HotCornersService.getActiveCornerCount() == 1, 6000,
                "The configured app corner did not appear");

        // This behavior is entirely local; the shipped application has no network permission.
        PackageInfo installed = target.getPackageManager().getPackageInfo(target.getPackageName(), PackageManager.GET_PERMISSIONS);
        if (installed.requestedPermissions != null) {
            for (String permission : installed.requestedPermissions) {
                require(!"android.permission.INTERNET".equals(permission), "HotCorners unexpectedly requests network access");
            }
        }
        Point display = displaySize();
        mouse(MotionEvent.ACTION_HOVER_MOVE, display.x / 2f, display.y / 2f, 0);
        require(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME),
                "Could not open the home screen before testing the chosen app");
        await(() -> !rootPackage().contains("settings") && !rootPackage().isEmpty(), 6000,
                "Settings did not leave the foreground before app launch");
        try (Triggers triggers = new Triggers()) {
            hoverCorner(Corner.BOTTOM_RIGHT, display);
            triggers.expect(Corner.BOTTOM_RIGHT, CornerAction.OPEN_APP);
            await(() -> rootPackage().contains("settings"), 6000,
                    "The selected Settings app did not open from the bottom-right corner");
            saveScreenshot("chosen-app-settings.png");
        } finally {
            mouse(MotionEvent.ACTION_HOVER_MOVE, display.x / 2f, display.y / 2f, 0);
            settings.setEnabled(false);
        }
    }

    private void practiceSuspendsCorners() throws Exception {
        configureCorners(CornerAction.HOME);
        Point display = displaySize();
        try (Triggers triggers = new Triggers()) {
            HotCornersService.setPracticeMode(true);
            await(() -> HotCornersService.getActiveCornerCount() == 0, 6000,
                    "Real corner targets remained active in practice mode");
            launchSettings();
            mouse(MotionEvent.ACTION_HOVER_MOVE, display.x / 2f, display.y / 2f, 0);
            hoverCorner(Corner.TOP_RIGHT, display);
            SystemClock.sleep(settings.getDwellMs() + 300L);
            require(rootPackage().contains("settings") && triggers.events.isEmpty(),
                    "Practice mode allowed a real corner to execute an action");

            mouse(MotionEvent.ACTION_HOVER_MOVE, display.x / 2f, display.y / 2f, 0);
            HotCornersService.setPracticeMode(false);
            await(() -> HotCornersService.getActiveCornerCount() == 4, 6000,
                    "The four real corner targets did not resume after practice");
            // addView updates the service count before WindowManager publishes
            // the input windows. Let the traversal settle before a fresh entry.
            waitForIdleSync();
            SystemClock.sleep(200);
            mouse(MotionEvent.ACTION_HOVER_MOVE, display.x / 2f, display.y / 2f, 0);
            hoverCorner(Corner.TOP_RIGHT, display);
            triggers.expect(Corner.TOP_RIGHT, CornerAction.HOME);
            await(() -> !rootPackage().contains("settings") && !rootPackage().isEmpty(), 6000,
                    "A resumed corner did not perform its action");
        } finally {
            HotCornersService.setPracticeMode(false);
            mouse(MotionEvent.ACTION_HOVER_MOVE, display.x / 2f, display.y / 2f, 0);
            settings.setEnabled(false);
        }
    }

    private void configureCorners(CornerAction action) throws Exception {
        settings.setEnabled(false);
        HotCornersService.setPracticeMode(false);
        settings.setDisclosureConsent(true);
        settings.setDwellMs(600);
        settings.setCornerSizeDp(20);
        for (Corner corner : Corner.values()) settings.setAction(corner, action);
        settings.setEnabled(true);
        await(() -> HotCornersService.getActiveCornerCount() == 4, 6000,
                "All four configured corner targets did not appear: " + HotCornersService.getLastError());
    }

    private boolean normalMouseScroll() throws Exception {
        settings.setEnabled(false);
        HotCornersService.setPracticeMode(false);
        settings.setDisclosureConsent(true);
        for (Corner corner : Corner.values()) settings.setAction(corner, CornerAction.DISABLED);
        settings.setAction(Corner.TOP_LEFT, CornerAction.HOME);
        settings.setEnabled(true);
        await(() -> HotCornersService.getActiveCornerCount() == 1, 6000,
                "The left corner was not active while testing normal scrolling");
        try {
            launchSettings();
            // Wait for Settings to lay out its actual scrollable viewport before inspecting it.
            waitForIdleSync();
            automation.waitForIdle(300, 3000);
            AccessibilityNodeInfo root = automation.getRootInActiveWindow();
            ScrollViewport viewport;
            try { viewport = root == null ? null : findScrollableViewport(root); }
            finally { if (root != null) root.recycle(); }
            if (viewport == null) {
                skip("normal mouse scrolling outside corners",
                        "Settings exposes no visible scrollable viewport with an available scroll direction at this display size");
                return false;
            }
            mouse(MotionEvent.ACTION_HOVER_MOVE, viewport.bounds.centerX(), viewport.bounds.centerY(), 0);
            AccessibilityEvent scrolled = automation.executeAndWaitForEvent(
                    () -> mouseScroll(viewport.bounds.centerX(), viewport.bounds.centerY(), viewport.axis),
                    event -> event.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED
                            && "com.android.settings".contentEquals(event.getPackageName() == null ? "" : event.getPackageName())
                            && ((Build.VERSION.SDK_INT >= 28 && event.getScrollDeltaY() != 0)
                            || event.getScrollY() > 0 || event.getFromIndex() > 0),
                    6000);
            require(scrolled != null, "Settings did not report actual scrolling after mouse wheel input");
            scrolled.recycle();
            require(HotCornersService.getActiveCornerCount() == 1,
                    "The corner stopped monitoring during the mouse scroll test");
            saveScreenshot("normal-mouse-scroll.png");
            return true;
        } finally {
            settings.setEnabled(false);
        }
    }

    private ScrollViewport findScrollableViewport(AccessibilityNodeInfo node) {
        if (node.isVisibleToUser() && node.isScrollable()) {
            int actions = node.getActions();
            float direction = (actions & AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) != 0 ? -3f
                    : (actions & AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) != 0 ? 3f : 0f;
            if (direction != 0f) {
                Rect bounds = new Rect();
                node.getBoundsInScreen(bounds);
                Point display = displaySize();
                if (bounds.intersect(0, 0, display.x, display.y) && bounds.width() > 40 && bounds.height() > 40)
                    return new ScrollViewport(bounds, direction);
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            ScrollViewport result;
            try { result = findScrollableViewport(child); }
            finally { child.recycle(); }
            if (result != null) return result;
        }
        return null;
    }

    private static final class ScrollViewport {
        final Rect bounds;
        final float axis;
        ScrollViewport(Rect bounds, float axis) { this.bounds = bounds; this.axis = axis; }
    }

    private void mouseScroll(float x, float y, float axis) {
        long now = SystemClock.uptimeMillis();
        MotionEvent.PointerProperties pointer = new MotionEvent.PointerProperties();
        pointer.id = 0;
        pointer.toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords coordinates = new MotionEvent.PointerCoords();
        coordinates.x = x;
        coordinates.y = y;
        coordinates.setAxisValue(MotionEvent.AXIS_VSCROLL, axis);
        MotionEvent event = MotionEvent.obtain(now, now, MotionEvent.ACTION_SCROLL, 1,
                new MotionEvent.PointerProperties[]{pointer}, new MotionEvent.PointerCoords[]{coordinates},
                0, 0, 1, 1, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        try { require(automation.injectInputEvent(event, true), "Android rejected mouse-wheel input"); }
        finally { event.recycle(); }
    }

    private void launchSettings() throws Exception {
        target.startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        await(() -> rootPackage().contains("settings"), 6000, "Settings did not become the foreground app");
    }

    private Point displaySize() {
        WindowManager manager = target.getSystemService(WindowManager.class);
        if (Build.VERSION.SDK_INT >= 30) {
            Rect bounds = manager.getMaximumWindowMetrics().getBounds();
            return new Point(bounds.width(), bounds.height());
        }
        Point size = new Point();
        manager.getDefaultDisplay().getRealSize(size);
        return size;
    }

    private void rebindAccessibilityService() throws Exception {
        ComponentName hotCorners = new ComponentName(target, HotCornersService.class);
        String configured = shellOutput("settings get secure enabled_accessibility_services");
        List<String> others = new ArrayList<>();
        if (!configured.isEmpty() && !"null".equals(configured)) {
            for (String entry : configured.split(":")) {
                if (!entry.isEmpty() && !hotCorners.equals(ComponentName.unflattenFromString(entry))) others.add(entry);
            }
        }
        // UiAutomation executes this command directly; shell quotation marks would
        // become part of the stored component names. Android service components
        // from this trusted emulator setting are passed as one raw argument.
        if (others.isEmpty()) shellOutput("settings delete secure enabled_accessibility_services");
        else shellOutput("settings put secure enabled_accessibility_services " + String.join(":", others));
        SystemClock.sleep(350);
        others.add(hotCorners.flattenToString());
        shellOutput("settings put secure enabled_accessibility_services " + String.join(":", others));
        shellOutput("settings put secure accessibility_enabled 1");
    }

    private String shellOutput(String command) throws Exception {
        ParcelFileDescriptor descriptor = automation.executeShellCommand(command);
        try (ParcelFileDescriptor.AutoCloseInputStream input = new ParcelFileDescriptor.AutoCloseInputStream(descriptor);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            return output.toString("UTF-8").trim();
        }
    }

    private void hoverCorner(Corner corner, Point display) {
        boolean left = corner == Corner.TOP_LEFT || corner == Corner.BOTTOM_LEFT;
        boolean top = corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT;
        mouse(MotionEvent.ACTION_HOVER_MOVE, left ? 1 : display.x - 2, top ? 1 : display.y - 2, 0);
    }

    private boolean hasDescription(String prefix) {
        AccessibilityNodeInfo root = automation.getRootInActiveWindow();
        if (root == null) return false;
        try { return descriptionBounds(root, prefix) != null; }
        finally { root.recycle(); }
    }

    private Rect descriptionBounds(AccessibilityNodeInfo node, String prefix) {
        CharSequence description = node.getContentDescription();
        if (description != null && description.toString().startsWith(prefix)) {
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            return bounds;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            Rect result;
            try { result = descriptionBounds(child, prefix); }
            finally { child.recycle(); }
            if (result != null) return result;
        }
        return null;
    }

    private void click(Rect bounds) {
        mouse(MotionEvent.ACTION_HOVER_MOVE, bounds.centerX(), bounds.centerY(), 0);
        mouse(MotionEvent.ACTION_DOWN, bounds.centerX(), bounds.centerY(), MotionEvent.BUTTON_PRIMARY);
        mouse(MotionEvent.ACTION_UP, bounds.centerX(), bounds.centerY(), 0);
    }

    private final class Triggers implements AutoCloseable {
        final LinkedBlockingQueue<Intent> events = new LinkedBlockingQueue<>();
        final BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) { events.add(new Intent(intent)); }
        };

        Triggers() {
            IntentFilter filter = new IntentFilter(HotCornersService.ACTION_TRIGGERED);
            if (Build.VERSION.SDK_INT >= 33) target.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
            else target.registerReceiver(receiver, filter);
        }

        void expect(CornerAction action) throws Exception {
            expect(Corner.TOP_LEFT, action);
        }

        void expect(Corner corner, CornerAction action) throws Exception {
            Intent result = events.poll(6, TimeUnit.SECONDS);
            require(result != null, "No corner-action result was reported");
            equal(corner.name(), result.getStringExtra("corner"), "The wrong corner fired");
            equal(action.name(), result.getStringExtra("action"), "The wrong action fired");
            require(result.getBooleanExtra("success", false), "Android rejected the corner action: "
                    + result.getStringExtra("message"));
        }

        @Override public void close() { target.unregisterReceiver(receiver); }
    }

    private void mouse(int action, float x, float y, int buttons) {
        long now = SystemClock.uptimeMillis();
        MotionEvent.PointerProperties pointer = new MotionEvent.PointerProperties();
        pointer.id = 0;
        pointer.toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords coords = new MotionEvent.PointerCoords();
        coords.x = x;
        coords.y = y;
        coords.pressure = action == MotionEvent.ACTION_DOWN ? 1 : 0;
        coords.size = 1;
        MotionEvent event = MotionEvent.obtain(now, now, action, 1,
                new MotionEvent.PointerProperties[]{pointer}, new MotionEvent.PointerCoords[]{coords},
                0, buttons, 1, 1, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        try {
            require(automation.injectInputEvent(event, true), "Android rejected injected mouse input");
        } finally {
            event.recycle();
        }
    }

    private String rootPackage() {
        AccessibilityNodeInfo root = automation.getRootInActiveWindow();
        if (root == null) return "";
        try {
            CharSequence name = root.getPackageName();
            return name == null ? "" : name.toString();
        } finally {
            root.recycle();
        }
    }

    private boolean rootContains(String text) {
        AccessibilityNodeInfo root = automation.getRootInActiveWindow();
        if (root == null) return false;
        try {
            List<AccessibilityNodeInfo> matches = root.findAccessibilityNodeInfosByText(text);
            boolean found = !matches.isEmpty();
            for (AccessibilityNodeInfo match : matches) match.recycle();
            return found;
        } finally { root.recycle(); }
    }

    private void saveScreenshot(String filename) throws Exception {
        File directory = new File(target.getExternalFilesDir(null), "test-evidence");
        require(directory.isDirectory() || directory.mkdirs(), "Could not create screenshot directory");
        Bitmap screenshot = automation.takeScreenshot();
        require(screenshot != null, "UiAutomation screenshot failed");
        try (FileOutputStream out = new FileOutputStream(new File(directory, filename))) {
            require(screenshot.compress(Bitmap.CompressFormat.PNG, 100, out), "Could not write screenshot");
        } finally {
            screenshot.recycle();
        }
    }

    private void restore(Map<String, ?> original) {
        SharedPreferences.Editor editor = settings.getPrefs().edit().clear();
        for (Map.Entry<String, ?> entry : original.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value instanceof String) editor.putString(key, (String) value);
            else if (value instanceof Integer) editor.putInt(key, (Integer) value);
            else if (value instanceof Long) editor.putLong(key, (Long) value);
            else if (value instanceof Float) editor.putFloat(key, (Float) value);
            else if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
            else if (value instanceof java.util.Set<?>) {
                @SuppressWarnings("unchecked") java.util.Set<String> strings = (java.util.Set<String>) value;
                editor.putStringSet(key, strings);
            }
        }
        editor.commit();
    }

    private void check(String name, Check check) throws Exception {
        check.run();
        passed++;
        String result = "PASS: " + name;
        results.add(result);
        Bundle progress = new Bundle();
        progress.putString("stream", result + "\n");
        sendStatus(0, progress);
    }

    private void skip(String name, String reason) {
        skipped++;
        results.add("SKIP: " + name + " — " + reason);
    }

    private void await(Condition condition, long timeout, String message) throws Exception {
        long deadline = SystemClock.uptimeMillis() + timeout;
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition.get()) return;
            SystemClock.sleep(50);
        }
        throw new AssertionError(message + " (foreground: " + rootPackage() + ")");
    }

    private void equal(Object expected, Object actual, String message) {
        require(expected.equals(actual), message + ": expected " + expected + ", got " + actual);
    }

    private void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private interface Check { void run() throws Exception; }
    private interface Condition { boolean get() throws Exception; }
}
