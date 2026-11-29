package app.hotcorners;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** One friendly screen for setup, configuration, and safe practice. */
public final class MainActivity extends Activity {
    private SettingsStore settings;
    private boolean dark;
    private int bg, surface, text, muted;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView statusTitle, statusDetail, pointerStatus;
    private Button setupButton;
    private Switch enabledSwitch;
    private CornerMapView cornerMap;
    private boolean updatingSwitch;
    private Dialog practiceDialog;
    private final Runnable statusPoll = new Runnable() {
        @Override public void run() { refreshStatus(); handler.postDelayed(this, 1000); }
    };

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLocale.wrap(base));
    }

    @Override public void onCreate(Bundle state) {
        dark = true;
        setTheme(R.style.AppTheme);
        super.onCreate(state);
        settings = new SettingsStore(this);
        bg = themeColor(android.R.attr.colorBackground, Color.BLACK);
        surface = themeColor(android.R.attr.colorBackgroundFloating, bg);
        text = themeColor(android.R.attr.textColorPrimary, Color.WHITE);
        muted = themeColor(android.R.attr.textColorSecondary, Color.LTGRAY);
        Window window = getWindow();
        View decor = window.getDecorView();
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
        } else {
            decor.setSystemUiVisibility(dark ? 0
                    : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        buildScreen();
        if (Build.VERSION.SDK_INT >= 30) {
            decor.post(() -> {
                android.view.WindowInsetsController controller = decor.getWindowInsetsController();
                if (controller == null) return;
                int appearance = dark ? 0 : android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(appearance,
                        android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            });
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (cornerMap != null) cornerMap.refresh();
        handler.removeCallbacks(statusPoll);
        statusPoll.run();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) return;
        View decor = getWindow().getDecorView();
        int lightBars = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        int visibility = decor.getSystemUiVisibility();
        decor.setSystemUiVisibility(dark ? visibility & ~lightBars : visibility | lightBars);
        if (Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController controller = decor.getWindowInsetsController();
            if (controller != null) {
                int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(dark ? 0 : mask, mask);
            }
        }
    }

    @Override protected void onPause() {
        handler.removeCallbacks(statusPoll);
        super.onPause();
    }

    @Override protected void onStop() {
        if (practiceDialog != null) practiceDialog.dismiss();
        super.onStop();
    }

    private void buildScreen() {
        LinearLayout root = vertical();
        root.setBackgroundColor(bg);
        root.setLayoutDirection(getResources().getConfiguration().getLayoutDirection());
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            } else {
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        boolean tablet = getResources().getConfiguration().screenWidthDp >= 720;
        int side = tablet ? 32 : 24;
        LinearLayout header = horizontal();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(side), dp(4), dp(side), dp(4));
        TextView name = label(getString(R.string.app_name), 20, text, true);
        name.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        header.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        enabledSwitch = new Switch(this);
        enabledSwitch.setText(R.string.common_on);
        enabledSwitch.setSwitchPadding(dp(12));
        enabledSwitch.setTextSize(14);
        enabledSwitch.setTextColor(text);
        enabledSwitch.setMinHeight(dp(48));
        enabledSwitch.setContentDescription(getString(R.string.enabled_switch_a11y));
        enabledSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (updatingSwitch) return;
            settings.setEnabled(checked);
            refreshStatus();
        });
        header.addView(enabledSwitch);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout content = vertical();
        content.setPadding(dp(side), dp(8), dp(side), dp(32));
        LinearLayout columns = tablet ? horizontal() : vertical();
        LinearLayout mapColumn = vertical();
        TextView headline = label(getString(R.string.main_headline), 22, text, true);
        headline.setLineSpacing(dp(2), 1);
        mapColumn.addView(headline);
        TextView intro = body(getString(R.string.main_intro));
        intro.setPadding(0, dp(10), 0, dp(20));
        mapColumn.addView(intro);
        if (!tablet) {
            buildStatus(mapColumn);
            View setupGap = new View(this);
            mapColumn.addView(setupGap, new LinearLayout.LayoutParams(1, dp(20)));
        }
        cornerMap = new CornerMapView(this, settings, dark, this::chooseAction);
        mapColumn.addView(cornerMap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView mapHint = label(getString(R.string.map_hint), 14, muted, false);
        mapHint.setPadding(0, dp(12), 0, dp(12));
        mapColumn.addView(mapHint);
        Button practice = iconButton(getString(R.string.practice_button), "practice", false);
        practice.setContentDescription(getString(R.string.practice_button_a11y));
        practice.setOnClickListener(v -> showPractice());
        mapColumn.addView(practice, compact());

        LinearLayout controls = vertical();
        if (tablet) {
            LinearLayout.LayoutParams mapParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.12f);
            mapParams.setMarginEnd(dp(36));
            columns.addView(mapColumn, mapParams);
            columns.addView(controls, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        } else {
            columns.addView(mapColumn);
            View gap = new View(this);
            columns.addView(gap, new LinearLayout.LayoutParams(1, dp(28)));
            columns.addView(controls);
        }
        if (tablet) buildStatus(controls);
        buildTiming(controls);
        buildHelp(controls);
        content.addView(columns);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        refreshStatus();
    }

    private void buildStatus(LinearLayout container) {
        LinearLayout panel = vertical();
        panel.setPadding(0, dp(8), 0, dp(16));
        statusTitle = label(getString(R.string.setup_initial_title), 20, text, true);
        panel.addView(statusTitle);
        statusDetail = body(getString(R.string.setup_initial_detail));
        statusDetail.setPadding(0, dp(8), 0, dp(12));
        panel.addView(statusDetail);
        setupButton = iconButton(getString(R.string.enable_button), "enable", true);
        setupButton.setContentDescription(getString(R.string.enable_button));
        setupButton.setOnClickListener(v -> enableService());
        panel.addView(setupButton, compact());
        pointerStatus = label(getString(R.string.pointer_checking), 14, muted, false);
        pointerStatus.setPadding(0, dp(12), 0, 0);
        panel.addView(pointerStatus);
        container.addView(panel, fullWidth());
    }

    private void buildTiming(LinearLayout container) {
        TextView heading = section(getString(R.string.timing_title));
        container.addView(heading);
        TextView dwellValue = label(getString(R.string.dwell_value, dwellLabel(settings.getDwellMs())), 16, text, true);
        container.addView(dwellValue);
        TextView dwellHelp = body(getString(R.string.dwell_help));
        dwellHelp.setPadding(0, dp(5), 0, dp(4));
        container.addView(dwellHelp);
        SeekBar dwell = new SeekBar(this);
        dwell.setMax(25);
        dwell.setProgress((settings.getDwellMs() - 250) / 50);
        dwell.setContentDescription(getString(R.string.dwell_a11y));
        dwell.setMinimumHeight(dp(48));
        dwell.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                int ms = 250 + value * 50;
                dwellValue.setText(getString(R.string.dwell_value, dwellLabel(ms)));
                if (fromUser) settings.setDwellMs(ms);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        container.addView(dwell, fullWidth());
        LinearLayout delayEnds = horizontal();
        TextView quick = label(getString(R.string.dwell_quick), 12, muted, false);
        delayEnds.addView(quick, new LinearLayout.LayoutParams(0, -2, 1));
        delayEnds.addView(label(getString(R.string.dwell_deliberate), 12, muted, false));
        delayEnds.setPadding(dp(16), 0, dp(16), dp(16));
        container.addView(delayEnds);

        TextView sizeValue = label(getString(R.string.corner_size_value, settings.getCornerSizeDp()), 16, text, true);
        container.addView(sizeValue);
        TextView sizeHelp = body(getString(R.string.corner_size_help));
        sizeHelp.setPadding(0, dp(5), 0, dp(4));
        container.addView(sizeHelp);
        SeekBar size = new SeekBar(this);
        size.setMax(16);
        size.setProgress((settings.getCornerSizeDp() - 8) / 2);
        size.setMinimumHeight(dp(48));
        size.setContentDescription(getString(R.string.corner_size_a11y));
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                int zone = 8 + value * 2;
                sizeValue.setText(getString(R.string.corner_size_value, zone));
                if (fromUser) settings.setCornerSizeDp(zone);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { }
        });
        container.addView(size, fullWidth());

        container.addView(body(getString(R.string.pointer_only_help)));
    }

    private void buildHelp(LinearLayout container) {
        container.addView(section(getString(R.string.help_title)));
        WrapActions actions = new WrapActions(this, dp(8));
        Button deviceHelp = iconButton(getString(R.string.device_setup_button), "device", false);
        deviceHelp.setContentDescription(getString(R.string.device_setup_a11y));
        deviceHelp.setOnClickListener(v -> showDeviceHelp());
        actions.addView(deviceHelp);
        Button privacy = iconButton(getString(R.string.privacy_button), "privacy", false);
        privacy.setContentDescription(getString(R.string.privacy_button_a11y));
        privacy.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(getString(R.string.privacy_title))
                .setMessage(getString(R.string.disclosure_message))
                .setPositiveButton(R.string.common_open_settings, (dialog, which) -> openAccessibilitySettings())
                .setNegativeButton(R.string.common_got_it, null).show());
        actions.addView(privacy);
        Button reset = iconButton(getString(R.string.common_reset), "reset", false);
        reset.setContentDescription(getString(R.string.reset_button_a11y));
        reset.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(getString(R.string.reset_title))
                .setMessage(getString(R.string.reset_message))
                .setNegativeButton(getString(R.string.reset_keep_settings), null)
                .setPositiveButton(getString(R.string.common_reset), (dialog, which) -> { settings.reset(); buildScreen(); }).show());
        actions.addView(reset);
        Button language = iconButton(getString(R.string.language_button), "language", false);
        language.setContentDescription(getString(R.string.language_button_a11y));
        String languageTag = AppLocale.currentTag(this);
        String languageName = languageTag.isEmpty() ? getString(R.string.language_device_default)
                : AppLocale.nativeName(languageTag);
        language.setTooltipText(getString(R.string.language_current, languageName));
        language.setOnClickListener(v -> chooseLanguage());
        actions.addView(language);
        container.addView(actions, fullWidth());
        TextView backgroundHelp = label(getString(R.string.background_summary), 12, muted, false);
        backgroundHelp.setLineSpacing(dp(3), 1);
        backgroundHelp.setPadding(0, dp(14), 0, 0);
        container.addView(backgroundHelp);
    }

    private void chooseLanguage() {
        String[] supported = AppLocale.supportedTags();
        String[] labels = new String[supported.length + 1];
        labels[0] = getString(R.string.language_device_default);
        String current = AppLocale.matchingTag(AppLocale.currentTag(this));
        int selected = 0;
        for (int i = 0; i < supported.length; i++) {
            labels[i + 1] = AppLocale.nativeName(supported[i]);
            if (supported[i].equals(current)) selected = i + 1;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.language_dialog_title)
                .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                    String tag = which == 0 ? "" : supported[which - 1];
                    dialog.dismiss();
                    if (AppLocale.setLanguage(this, tag) && Build.VERSION.SDK_INT < 33) recreate();
                })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    private void refreshStatus() {
        if (statusTitle == null) return;
        boolean running = HotCornersService.isRunning();
        boolean enabled = settings.isEnabled();
        boolean pointer = HotCornersService.isPointerConnected(this);
        boolean consent = settings.hasDisclosureConsent();
        String error = HotCornersService.getLastError();
        if (error == null) error = "";
        updatingSwitch = true;
        enabledSwitch.setChecked(running && consent && enabled);
        enabledSwitch.setEnabled(running && consent);
        enabledSwitch.setText(!running || !consent ? R.string.common_off
                : enabled ? R.string.common_on : R.string.common_paused);
        updatingSwitch = false;
        setupButton.setVisibility(running && consent && error.isEmpty() ? View.GONE : View.VISIBLE);
        setupButton.setText(!error.isEmpty() && consent ? getString(R.string.review_setup_button) : getString(R.string.enable_button));
        if (!consent) {
            statusTitle.setText(getString(R.string.status_get_started));
            statusDetail.setText(getString(R.string.status_review_consent));
        } else if (!running) {
            statusTitle.setText(getString(R.string.status_get_started));
            statusDetail.setText(getString(R.string.status_allow_accessibility));
        } else if (!enabled) {
            statusTitle.setText(getString(R.string.status_paused));
            statusDetail.setText(getString(R.string.status_paused_detail));
        } else if (!error.isEmpty()) {
            statusTitle.setText(getString(R.string.status_needs_help));
            statusDetail.setText(getString(R.string.status_error_detail, error));
        } else if (practiceDialog != null) {
            statusTitle.setText(getString(R.string.status_practice));
            statusDetail.setText(getString(R.string.status_practice_detail));
        } else if (!pointer) {
            statusTitle.setText(getString(R.string.status_waiting_pointer));
            statusDetail.setText(getString(R.string.status_waiting_pointer_detail));
        } else {
            boolean any = false;
            for (Corner corner : Corner.values()) if (settings.getAction(corner) != CornerAction.DISABLED) any = true;
            boolean monitoring = HotCornersService.isMonitoring()
                    && HotCornersService.getActiveCornerCount() > 0;
            statusTitle.setText(!any ? getString(R.string.status_choose_shortcut)
                    : monitoring ? getString(R.string.status_ready) : getString(R.string.status_getting_ready));
            statusDetail.setText(!any ? getString(R.string.status_choose_shortcut_detail)
                    : monitoring ? getString(R.string.status_ready_detail)
                    : getString(R.string.status_getting_ready_detail));
        }
        pointerStatus.setText(pointer ? getString(R.string.pointer_connected) : getString(R.string.pointer_not_connected));
    }

    private void enableService() {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.disclosure_title))
                .setMessage(getString(R.string.disclosure_message))
                .setNegativeButton(getString(R.string.common_not_now), null)
                .setPositiveButton(getString(R.string.common_open_settings), (dialog, which) -> {
                    settings.setDisclosureConsent(true);
                    settings.setEnabled(true);
                    openAccessibilitySettings();
                }).show();
    }

    private void openAccessibilitySettings() {
        Intent details = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS");
        details.putExtra(Intent.EXTRA_COMPONENT_NAME,
                new ComponentName(this, HotCornersService.class).flattenToString());
        if (!launch(details)) launch(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    private void chooseAction(Corner corner) {
        CornerAction[] actions = CornerAction.values();
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setPadding(0, dp(8), 0, dp(8));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(getString(R.string.corner_dialog_title, corner.label(MainActivity.this)))
                .setView(list)
                .setNegativeButton(getString(R.string.common_cancel), null).create();
        list.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return actions.length; }
            @Override public Object getItem(int position) { return actions[position]; }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                CornerAction action = actions[position];
                LinearLayout row = vertical();
                row.setPadding(dp(24), dp(12), dp(24), dp(12));
                row.setMinimumHeight(dp(64));
                boolean selected = settings.getAction(corner) == action;
                if (selected) row.setBackgroundColor(surface);
                String title = action == CornerAction.DISABLED ? getString(R.string.common_off) : action.label(MainActivity.this);
                TextView actionTitle = label(selected ? getString(R.string.selected_action, title) : title, 16, text, true);
                actionTitle.setCompoundDrawablesRelative(icon(action.name(), text, 22), null, null, null);
                actionTitle.setCompoundDrawablePadding(dp(12));
                row.addView(actionTitle);
                TextView description = label(action.description(MainActivity.this), 14, muted, false);
                description.setPaddingRelative(dp(34), dp(3), 0, 0);
                row.addView(description);
                return row;
            }
        });
        list.setOnItemClickListener((parent, view, position, id) -> {
            dialog.dismiss();
            CornerAction action = actions[position];
            if (action == CornerAction.OPEN_APP) { chooseApp(corner); return; }
            settings.setAction(corner, action);
            cornerMap.refresh();
            refreshStatus();
        });
        dialog.show();
    }

    private void chooseApp(Corner corner) {
        Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> all = new ArrayList<>(getPackageManager().queryIntentActivities(query, 0));
        java.text.Collator collator = java.text.Collator.getInstance(AppLocale.locale(this));
        all.sort(Comparator.comparing(info -> info.loadLabel(getPackageManager()).toString(), collator));
        List<ResolveInfo> visible = new ArrayList<>(all);
        LinearLayout content = vertical();
        content.setPadding(dp(20), dp(8), dp(20), 0);
        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setTextColor(text);
        search.setHintTextColor(muted);
        search.setHint(getString(R.string.app_search_hint));
        search.setContentDescription(getString(R.string.app_search_a11y));
        search.setMinHeight(dp(48));
        content.addView(search, fullWidth());
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setEmptyView(null);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, appLabels(visible)) {
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                TextView row = (TextView) super.getView(position, recycled, parent);
                row.setTextColor(text);
                row.setTextSize(16);
                row.setMinHeight(dp(56));
                return row;
            }
        };
        list.setAdapter(adapter);
        int listHeight = Math.min(360, Math.max(180,
                getResources().getConfiguration().screenHeightDp - 300));
        content.addView(list, new LinearLayout.LayoutParams(-1, dp(listHeight)));
        TextView empty = body(getString(R.string.app_search_empty));
        empty.setPadding(dp(16), dp(24), dp(16), dp(24));
        content.addView(empty, fullWidth());
        list.setEmptyView(empty);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(getString(R.string.action_open_app))
                .setView(content).setNegativeButton(getString(R.string.common_cancel), null).create();
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                String term = s.toString().toLowerCase(AppLocale.locale(MainActivity.this)).trim();
                visible.clear();
                for (ResolveInfo info : all) {
                    if (info.loadLabel(getPackageManager()).toString().toLowerCase(AppLocale.locale(MainActivity.this)).contains(term)) visible.add(info);
                }
                adapter.clear();
                adapter.addAll(appLabels(visible));
                adapter.notifyDataSetChanged();
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        list.setOnItemClickListener((parent, view, position, id) -> {
            ResolveInfo chosen = visible.get(position);
            String label = chosen.loadLabel(getPackageManager()).toString();
            settings.setAppComponent(corner, new ComponentName(chosen.activityInfo.packageName,
                    chosen.activityInfo.name).flattenToString(), label);
            settings.setAction(corner, CornerAction.OPEN_APP);
            cornerMap.refresh();
            refreshStatus();
            dialog.dismiss();
        });
        dialog.show();
    }

    private ArrayList<String> appLabels(List<ResolveInfo> apps) {
        ArrayList<String> result = new ArrayList<>();
        for (ResolveInfo info : apps) result.add(info.loadLabel(getPackageManager()).toString());
        return result;
    }

    private void showDeviceHelp() {
        LinearLayout content = vertical();
        content.setPadding(dp(24), dp(8), dp(24), dp(4));
        content.addView(body(getString(R.string.device_background_detail)));
        content.addView(body(getString(R.string.device_hyperos_intro)));
        content.addView(helpStep(getString(R.string.device_autostart_title), getString(R.string.device_autostart_detail)));
        content.addView(helpStep(getString(R.string.device_battery_title), getString(R.string.device_battery_detail)));
        content.addView(helpStep(getString(R.string.device_permission_title), getString(R.string.device_permission_detail)));
        TextView note = label(getString(R.string.device_settings_note), 14, muted, false);
        note.setPadding(0, dp(12), 0, dp(8));
        content.addView(note);
        Button appInfo = iconButton(getString(R.string.common_app_info), "device", false);
        appInfo.setOnClickListener(v -> launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()))));
        WrapActions settingsActions = new WrapActions(this, dp(8));
        settingsActions.addView(appInfo);
        Button accessibilitySettings = iconButton(getString(R.string.common_open_settings), "device", false);
        accessibilitySettings.setOnClickListener(v -> openAccessibilitySettings());
        settingsActions.addView(accessibilitySettings);
        content.addView(settingsActions, fullWidth());
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        new AlertDialog.Builder(this).setTitle(getString(R.string.device_help_title))
                .setView(scroll).setPositiveButton(getString(R.string.common_done), null).show();
    }

    private View helpStep(String title, String description) {
        LinearLayout step = vertical();
        step.setPadding(0, dp(16), 0, 0);
        step.addView(label(title, 16, text, true));
        TextView detail = body(description);
        detail.setPadding(0, dp(4), 0, 0);
        step.addView(detail);
        return step;
    }

    private void showPractice() {
        if (practiceDialog != null) return;
        HotCornersService.setPracticeMode(true);
        Dialog dialog = new Dialog(this);
        practiceDialog = dialog;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout page = vertical();
        page.setPadding(dp(24), dp(24), dp(24), dp(20));
        page.setBackgroundColor(bg);
        LinearLayout titleRow = horizontal();
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(label(getString(R.string.practice_title), 24, text, true), new LinearLayout.LayoutParams(0, -2, 1));
        Button done = textButton(getString(R.string.common_done));
        done.setOnClickListener(v -> dialog.dismiss());
        titleRow.addView(done);
        page.addView(titleRow);
        TextView intro = body(getString(R.string.practice_intro));
        intro.setPadding(0, dp(8), 0, dp(20));
        page.addView(intro);
        FrameLayout field = new FrameLayout(this);
        field.setBackgroundColor(surface);
        TextView result = label(getString(R.string.practice_move_pointer), 20, text, true);
        result.setGravity(Gravity.CENTER);
        result.setPadding(dp(80), dp(16), dp(80), dp(16));
        field.addView(result, new FrameLayout.LayoutParams(-1, -1));
        Handler practiceHandler = new Handler(Looper.getMainLooper());
        for (Corner corner : Corner.values()) {
            Button target = button(corner.label(MainActivity.this), false);
            target.setTextSize(14);
            target.setAllCaps(false);
            target.setContentDescription(getString(R.string.practice_corner_a11y, corner.label(MainActivity.this)));
            target.setMinHeight(dp(72));
            target.setMaxLines(3);
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(120),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            params.gravity = cornerGravity(corner);
            params.setMargins(dp(8), dp(8), dp(8), dp(8));
            field.addView(target, params);
            final long[] entered = {0};
            final boolean[] fired = {false};
            Runnable trigger = () -> {
                if (entered[0] == 0 || fired[0]) return;
                fired[0] = true;
                CornerAction action = settings.getAction(corner);
                String actionLabel = action == CornerAction.OPEN_APP ? settings.getAppLabel(corner) : action.label(MainActivity.this);
                result.setText(action == CornerAction.DISABLED
                        ? getString(R.string.practice_corner_off, corner.label(MainActivity.this))
                        : getString(R.string.practice_success, actionLabel));
                target.setSelected(true);
            };
            target.setOnHoverListener((view, event) -> {
                if (!event.isFromSource(InputDevice.SOURCE_MOUSE) && !event.isFromSource(InputDevice.SOURCE_TOUCHPAD)) return false;
                if (event.getActionMasked() == MotionEvent.ACTION_HOVER_ENTER) {
                    practiceHandler.removeCallbacks(trigger);
                    entered[0] = SystemClock.uptimeMillis();
                    fired[0] = false;
                    result.setText(getString(R.string.practice_hold, dwellLabel(settings.getDwellMs())));
                    practiceHandler.postDelayed(trigger, settings.getDwellMs());
                } else if (event.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT) {
                    practiceHandler.removeCallbacks(trigger);
                    entered[0] = 0;
                    target.setSelected(false);
                    if (!fired[0]) result.setText(getString(R.string.practice_move_pointer));
                }
                return true;
            });
            target.setOnClickListener(v -> {
                practiceHandler.removeCallbacks(trigger);
                entered[0] = 0;
                result.setText(getString(R.string.practice_no_click));
            });
        }
        boolean shortScreen = getResources().getConfiguration().screenHeightDp < 500;
        page.addView(field, shortScreen ? new LinearLayout.LayoutParams(-1, dp(280))
                : new LinearLayout.LayoutParams(-1, 0, 1));
        TextView footnote = label(getString(R.string.practice_footnote), 14, muted, false);
        footnote.setPadding(0, dp(16), 0, 0);
        page.addView(footnote);
        if (shortScreen) {
            ScrollView scroll = new ScrollView(this);
            scroll.setBackgroundColor(bg);
            scroll.addView(page);
            dialog.setContentView(scroll);
        } else {
            dialog.setContentView(page);
        }
        dialog.setOnDismissListener(v -> {
            practiceHandler.removeCallbacksAndMessages(null);
            HotCornersService.setPracticeMode(false);
            practiceDialog = null;
            refreshStatus();
        });
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
    }

    private int cornerGravity(Corner corner) {
        switch (corner) {
            case TOP_LEFT: return Gravity.TOP | Gravity.LEFT;
            case TOP_RIGHT: return Gravity.TOP | Gravity.RIGHT;
            case BOTTOM_LEFT: return Gravity.BOTTOM | Gravity.LEFT;
            default: return Gravity.BOTTOM | Gravity.RIGHT;
        }
    }

    private boolean launch(Intent intent) {
        try { startActivity(intent); return true; }
        catch (RuntimeException ignored) { return false; }
    }

    private String dwellLabel(int ms) {
        return getString(R.string.duration_seconds, ms / 1000.0);
    }

    private TextView section(String value) {
        TextView heading = label(value, 20, text, true);
        heading.setPadding(0, dp(28), 0, dp(14));
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        return heading;
    }

    private LinearLayout vertical() { LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private LinearLayout horizontal() { LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.HORIZONTAL); return v; }
    private TextView body(String value) { TextView v = label(value, 14, muted, false); v.setLineSpacing(dp(3), 1); return v; }
    private TextView label(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.START);
        view.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }
    private Button button(String value, boolean primary) {
        Button button = new Button(this);
        configureButton(button, value);
        return button;
    }
    private void configureButton(Button button, String value) {
        button.setText(value);
        button.setTextSize(14);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
    }
    private Button iconButton(String value, String iconName, boolean primary) {
        Button button = button(value, primary);
        button.setCompoundDrawablesRelative(icon(iconName, button.getCurrentTextColor(), 20), null, null, null);
        button.setCompoundDrawablePadding(dp(8));
        return button;
    }
    private Drawable icon(String name, int color, int sizeDp) {
        Drawable icon = new HotCornersIcons(name, color);
        icon.setBounds(0, 0, dp(sizeDp), dp(sizeDp));
        return icon;
    }
    private Button textButton(String value) {
        Button button = new Button(this, null, android.R.attr.borderlessButtonStyle);
        configureButton(button, value);
        return button;
    }
    private int themeColor(int attribute, int fallback) {
        android.content.res.TypedArray attributes = obtainStyledAttributes(new int[] {attribute});
        try {
            ColorStateList color = attributes.getColorStateList(0);
            return color == null ? fallback : color.getDefaultColor();
        } finally { attributes.recycle(); }
    }
    private LinearLayout.LayoutParams fullWidth() { return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); }
    private LinearLayout.LayoutParams compact() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.START;
        return params;
    }

    /** Natural-width actions wrap instead of stretching into full-width slabs. */
    private static final class WrapActions extends ViewGroup {
        private final int gap;
        WrapActions(Context context, int gap) { super(context); this.gap = gap; }
        @Override protected LayoutParams generateDefaultLayoutParams() {
            return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int available = Math.max(0, MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight());
            int rowWidth = 0, rowHeight = 0, usedWidth = 0, height = getPaddingTop();
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                measureChild(child, widthSpec, heightSpec);
                int width = child.getMeasuredWidth();
                if (rowWidth > 0 && rowWidth + gap + width > available) {
                    usedWidth = Math.max(usedWidth, rowWidth);
                    height += rowHeight + gap;
                    rowWidth = 0;
                    rowHeight = 0;
                }
                rowWidth += (rowWidth > 0 ? gap : 0) + width;
                rowHeight = Math.max(rowHeight, child.getMeasuredHeight());
            }
            usedWidth = Math.max(usedWidth, rowWidth);
            height += rowHeight + getPaddingBottom();
            setMeasuredDimension(resolveSize(usedWidth + getPaddingLeft() + getPaddingRight(), widthSpec),
                    resolveSize(height, heightSpec));
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int left = getPaddingLeft(), right = r - l - getPaddingRight();
            int x = rtl ? right : left, y = getPaddingTop(), rowHeight = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                int width = child.getMeasuredWidth(), height = child.getMeasuredHeight();
                boolean wrap = rtl ? x < right && x - width < left : x > left && x + width > right;
                if (wrap) { x = rtl ? right : left; y += rowHeight + gap; rowHeight = 0; }
                int childLeft = rtl ? x - width : x;
                child.layout(childLeft, y, childLeft + width, y + height);
                x += rtl ? -width - gap : width + gap;
                rowHeight = Math.max(rowHeight, height);
            }
        }
    }
    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
