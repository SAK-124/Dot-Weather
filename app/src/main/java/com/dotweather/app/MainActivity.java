package com.dotweather.app;

import android.app.Activity;
import android.app.Dialog;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int PAPER = 0xFFEFEEE8;
    private static final int SURFACE = 0xFFF9F8F3;
    private static final int INK = 0xFF252624;
    private static final int MUTED = 0xFF5D5F59;
    private static final int LINE = 0xFFC9CAC1;
    private static final int RUST = 0xFFC44814;
    private static final Typeface MONO = Typeface.create("monospace", Typeface.NORMAL);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
    private static final ExecutorService NETWORK = Executors.newFixedThreadPool(2);
    private static final String[] LAUNCHER_ALIASES = {
            ".LauncherLight", ".LauncherBlack", ".LauncherLightCircle", ".LauncherBlackCircle"
    };

    private static final int REQUEST_CLOCK_ALARMS = 301;

    private WeatherData data;
    private Runnable clockAlarmSettingsReturned;
    private SheetUi sheetUi;
    private WeatherDashboard dashboard;
    private ScrollView homeScroll;
    private ForecastPager pager;
    private ForecastDetails details;
    private CityDataLoader<AirQuality.Reading> airQuality;
    private java.time.LocalDate selectedDate;
    private android.window.OnBackInvokedCallback detailBack;

    private static final long STALE_AFTER = 60 * 60_000L;
    private final android.os.Handler screenClock = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable updateConditions = () -> {
        this.reading = this.data.reading(this.city);
        showReading();
        refresh(false);
    };
    private WeatherData.City city;
    private WeatherData.Reading reading;
    private int request;
    private boolean explorer, detailsDirty=true;
    private boolean updating;
    private boolean resumed;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        sheetUi = new SheetUi(this, INK, LINE);
        data = new WeatherData(this);
        applyLauncherIcon();
        if (state==null) selectFromIntent(getIntent());
        explorer=data.explorerMode();
        city = data.selectedCity();
        reading = data.reading(city);
        if (state != null && state.getLong("forecast_city", -1) == city.id() && state.containsKey("forecast_date")) {
            selectedDate = java.time.LocalDate.ofEpochDay(state.getLong("forecast_date"));
        }
        buildScreen();
        showReading();
        if (state != null && state.getBoolean("details")) {
            prepareDetails();
            if (state.getLong("forecast_city",-1)==city.id()) details.restoreHour(state.getInt("detail_hour",-1));
            pager.open(true, false);
        }
        refresh(false);
        openRequestedPicker();
    }

    private void openRequestedPicker() {
        if (WeatherWidget.PICK_LOCATION.equals(getIntent().getAction())) {
            getIntent().setAction(null);
            showPicker();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        selectFromIntent(intent);
        pager.open(false, false);
        switchCity(data.selectedCity());
        openRequestedPicker();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (data != null && !updating) {
            reading = data.reading(city);
            showReading();
            refresh(false);
        } else if (pager.detailsOpen()) {
            updateAirQuality(true);
        }
    }

    private void selectFromIntent(Intent intent) {
        long cityId = intent.getLongExtra(WeatherWidget.OPEN_CITY, -1);
        for (WeatherData.City saved : data.cities()) {
            if (saved.id() == cityId) {
                data.select(saved);
                intent.removeExtra(WeatherWidget.OPEN_CITY);
                break;
            }
        }
    }

    private void buildScreen() {
        Window window = getWindow();
        window.getDecorView();
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            window.getInsetsController().setSystemBarsAppearance(
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        } else {
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }

        homeScroll = new ScrollView(this);
        homeScroll.setFillViewport(true);
        homeScroll.setVerticalScrollBarEnabled(false);
        details = new ForecastDetails(this, () -> {TouchFeedback.tick(details); refresh(true);});
        airQuality = new CityDataLoader<>(this, NETWORK, AirQuality::load, details::showAirQuality);
        pager = new ForecastPager(this, homeScroll, details, new ForecastPager.Actions() {
            public void prepareDetails(){MainActivity.this.prepareDetails();}
            public void refresh() { MainActivity.this.refresh(true); }
            public boolean refreshing() { return updating; }
            public void pageChanged(boolean open) {
                registerDetailBack(open);
                updateAirQuality(open);
                WeatherPalette palette = open ? details.currentPalette() : dashboard.currentPalette();
                pager.theme(palette);
                applySystemBarPalette(palette);
            }
        });
        details.onPalette = palette -> {
            if (pager.detailsOpen()) {
                pager.theme(palette);
                applySystemBarPalette(palette);
            }
        };
        setContentView(pager);
        dashboard = new WeatherDashboard(this, this::showPicker, this::showDisplaySettings,
                this::pinWidget, () -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/"))),
                this::selectDay);
        dashboard.onPickerHold(this::scrubPicker);
        dashboard.onPalette = palette -> {
            if (!pager.detailsOpen()) pager.theme(palette);
            homeScroll.invalidate();
        };
        homeScroll.setBackground(dashboard.backdrop(homeScroll));
        homeScroll.addView(dashboard, new ScrollView.LayoutParams(-1,-2));
        pager.setOnApplyWindowInsetsListener((view, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets safe = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout());
                homeScroll.setPadding(safe.left,safe.top,safe.right,safe.bottom);
                details.setPadding(safe.left,safe.top,safe.right,safe.bottom);
            } else {
                homeScroll.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
                details.setPadding(homeScroll.getPaddingLeft(), homeScroll.getPaddingTop(),
                        homeScroll.getPaddingRight(), homeScroll.getPaddingBottom());
            }
            return insets;
        });

    }

    private void selectDay(int index) {
        WeatherData.Forecast forecast = shownReading().forecast();
        if (forecast == null || index < 0 || index >= forecast.days().size()) return;
        dashboard.expectWeatherSelection();
        WeatherData.Day day = forecast.days().get(index);
        selectedDate = day.equals(forecast.dayFor(null)) ? null : day.date();
        showReading();
    }

    private void registerDetailBack(boolean open) {
        if (android.os.Build.VERSION.SDK_INT < 33) return;
        if (open && detailBack == null) {
            detailBack = () -> pager.open(false, true);
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, detailBack);
        } else if (!open && detailBack != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(detailBack);
            detailBack = null;
        }
    }

    // API 33+ uses the platform dispatcher registered only while details are open.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() {
        if (pager.detailsOpen()) pager.open(false,true);
        else super.onBackPressed();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putLong("forecast_city", city.id());
        if (selectedDate != null) state.putLong("forecast_date", selectedDate.toEpochDay());
        state.putBoolean("details", pager.detailsOpen());
        state.putInt("detail_hour", details.selectedHour());
    }

    @Override protected void onPause() {
        super.onPause();
        pager.closePicker();
        updateAirQuality(false);
        dashboard.stopRefreshFeedback();
        resumed = false;
        screenClock.removeCallbacks(updateConditions);
    }

    private void scrubPicker() {
        if (!pager.pickerTouchActive()) { showPicker(); return; }
        java.util.ArrayList<String> labels = new java.util.ArrayList<>();
        if (explorer) {
            boolean day = data.previewDay();
            for (int index = 0; index < WeatherPreview.ALL.size(); index++)
                labels.add(WeatherPreview.at(index, day).name());
            pager.beginPicker(labels, data.previewIndex(), index -> showsMotion(WeatherPreview.at(index, day)),
                    index -> selectPreview(index, day));
        } else {
            List<WeatherData.City> saved = data.cities();
            int current = 0;
            for (int i=0; i<saved.size(); i++) {
                labels.add(saved.get(i).name());
                if (saved.get(i).id()==city.id()) current=i;
            }
            pager.beginPicker(labels, current, index -> false, i -> switchCity(saved.get(i)));
        }
    }

    private boolean showsMotion(WeatherPreview sky) {
        return data.liveWeatherAnimations() && android.animation.ValueAnimator.areAnimatorsEnabled() && sky.animated();
    }

    private void selectPreview(int index, boolean day) {
        if (data.previewIndex() == index && data.previewDay() == day) return;
        dashboard.expectWeatherSelection();
        data.selectPreview(index, day);
        selectedDate = null;
        showReading();
        WeatherWidget.updateAll(this, false);
    }

    @Override protected void onStop() {
        super.onStop();
        if (citySearch != null && citySearch.locator != null) {
            citySearch.invalidateLookup();
            citySearch.message("Tap Find my city to locate again.");
        }
    }

    private void showPicker() {
        if (!explorer) {
            showCities();
            return;
        }
        BottomSheet sheet = new BottomSheet(this, "Weather preview", PAPER, INK, LINE, MEDIUM);
        LinearLayout header = row();
        header.setPadding(0, 0, 0, dp(10));
        header.addView(label("Time of day", 15, INK, MEDIUM), weighted(1));
        DotChoices phase = new DotChoices(this, data.previewDay() ? 0 : 1, INK, 70, 40);
        for (boolean daytime : new boolean[]{true, false}) {
            String title = daytime ? "Day" : "Night";
            TextView option = label(title, 14, INK, MEDIUM);
            option.setGravity(Gravity.CENTER);
            option.setMinHeight(dp(48));
            phase.addOption(option, title, () -> {
                selectPreview(data.previewIndex(), daytime);
                fillWeatherPicker(sheet);
            });
        }
        header.addView(phase, new LinearLayout.LayoutParams(dp(158), -2));
        sheet.pinAboveScroll(header);
        fillWeatherPicker(sheet);
        sheet.open();
        sheet.scroll.post(() -> {
            View selected = sheet.body.getChildAt(data.previewIndex());
            sheet.scroll.scrollTo(0, selected.getTop() - sheet.scroll.getHeight() / 3);
        });
    }

    private void fillWeatherPicker(BottomSheet sheet) {
        boolean day = data.previewDay();
        sheet.body.removeAllViews();
        for (int i = 0; i < WeatherPreview.ALL.size(); i++) {
            int index = i;
            WeatherPreview sky = WeatherPreview.at(i, day);
            boolean selected = i == data.previewIndex();
            boolean animated = showsMotion(sky);
            LinearLayout option = row();
            option.setPadding(dp(8), dp(5), dp(12), dp(5));
            option.setMinimumHeight(dp(52));
            option.setBackground(touchSurface(selected ? INK : Color.TRANSPARENT, Color.TRANSPARENT, 9));
            LinearLayout.LayoutParams icon = new LinearLayout.LayoutParams(dp(36), dp(36));
            icon.rightMargin = dp(12);
            option.addView(new ForecastArt(this, sky.code(), day, false), icon);
            option.addView(label(sky.name(), 15, selected ? PAPER : INK, MEDIUM), weighted(1));
            if (animated) {
                TextView badge = label("Animated", 11, selected ? PAPER : MUTED, MEDIUM);
                badge.setPadding(dp(6), 0, 0, 0);
                option.addView(badge);
            }
            option.setSelected(selected);
            option.setFocusable(true);
            option.setContentDescription(sky.name() + (animated ? ", animated" : ""));
            TouchFeedback.onClick(option, v -> {
                sheet.dialog.dismiss();
                selectPreview(index, day);
            });
            sheet.body.addView(option, fillWrap());
        }
    }

    private void switchCity(WeatherData.City selected) {
        if (city.id()!=selected.id()) dashboard.expectWeatherSelection();
        ++request;
        selectedDate = null;
        data.select(selected);
        city = selected;
        reading = data.reading(city);
        updating = false;
        showReading();
        refresh(false);
    }

    private void refresh(boolean force) {
        if (explorer && force) {dashboard.startRefresh();showReading(true);return;}
        if (updating || explorer) return;
        int sequence = ++request;
        WeatherData.City selected = city;
        updating = true;
        showStatus();
        if (force) dashboard.startRefresh();
        NETWORK.execute(() -> {
            WeatherData.Reading result = data.refresh(selected, force);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (request != sequence || !selected.equals(city)) return;
                updating = false;
                boolean changed = !result.equals(reading);
                reading = result;
                showReading(force);
                if (changed) dashboard.post(() -> {
                    if (request == sequence && !isDestroyed()) WeatherWidget.updateAll(this, false);
                });
            });
        });
    }

    private void showReading() {
        showReading(false);
    }

    private WeatherData.Reading shownReading(){
        return data.presented(reading);
    }
    private void prepareDetails(){
        if(!detailsDirty)return;
        WeatherData.Forecast f=shownReading().forecast();
        WeatherData.Day day=f==null?null:f.dayFor(selectedDate);
        DotGlyph.Icon sky=f==null?DotGlyph.Icon.LOADING:selectedDate!=null && day!=null?DotGlyph.icon(day.code(),true):DotGlyph.icon(f.code(),f.day());
        details.update(city,f,day,data.display(),WeatherPalette.of(sky));
        detailsDirty=false;
        updateAirQuality(pager.detailsOpen());
    }
    private void updateAirQuality(boolean open) {
        boolean live = open && resumed && !explorer && selectedDate == null && reading.forecast() != null;
        if (live) airQuality.load(city);
        else airQuality.cancel();
    }

    private void showReading(boolean refreshed) {
        WeatherData.Display display = data.display();
        WeatherData.Reading shown=shownReading();
        WeatherData.Forecast forecast = shown.forecast();
        WeatherData.Day day = forecast == null ? null : forecast.dayFor(selectedDate);
        if (day == null || (forecast != null && day == forecast.dayFor(null))) selectedDate = null;
        WeatherPalette colors = dashboard.update(city, shown, display, refreshed,
                selectedDate == null ? null : day, data.liveWeatherAnimations());
        if(explorer) dashboard.previewName(data.preview().name());
        detailsDirty=true;
        if(details.getVisibility()==View.VISIBLE) prepareDetails();
        homeScroll.invalidate();
        if (!pager.detailsOpen()) applySystemBarPalette(colors);
        screenClock.removeCallbacks(updateConditions);
        if (resumed && !isFinishing() && !isDestroyed()) {
            long now = System.currentTimeMillis();
            WeatherData.Day today = forecast == null ? null : forecast.dayFor(null);
            long next = today == null || explorer ? Daylight.nextChange(city, now)
                    : Daylight.nextChange(city, now, forecast.zone(), today.sunrise(), today.sunset());
            if (forecast != null) {
                long midnight = java.time.LocalDate.now(forecast.zone()).plusDays(1).atStartOfDay(forecast.zone())
                        .toInstant().toEpochMilli();
                next = Math.min(next, midnight);
                long staleAt = sourceTime(forecast) + STALE_AFTER;
                if (!explorer && staleAt > now) next = Math.min(next, staleAt);
            }
            screenClock.postDelayed(updateConditions, next - now + 1000);
        }
        showStatus();
    }

    private void applySystemBarPalette(WeatherPalette colors) {
        View decor = getWindow().getDecorView();
        int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            getWindow().getInsetsController().setSystemBarsAppearance(colors.dark() ? 0 : mask, mask);
        } else {
            decor.setSystemUiVisibility(colors.dark() ? decor.getSystemUiVisibility() & ~flags
                    : decor.getSystemUiVisibility() | flags);
        }
    }

    private static long sourceTime(WeatherData.Forecast forecast) {
        return forecast.validAt() > 0 ? forecast.validAt() : forecast.fetchedAt();
    }

    private void showStatus() {
        WeatherData.Forecast f = reading.forecast();
        String title;
        if(explorer) title="EXPLORER MODE";
        else if(updating && f==null) title="Fetching "+city.name();
        else if (updating) title=getString(R.string.status_updating);
        else if (f==null) title=getString(R.string.status_unavailable);
        else {
            long time = sourceTime(f);
            boolean stale = System.currentTimeMillis() - time >= STALE_AFTER;
            int status = stale ? R.string.status_stale : reading.failed() || f.validAt() == 0
                    ? R.string.status_saved : R.string.status_updated;
            title = getString(status, Instant.ofEpochMilli(time).atZone(f.zone()).format(CLOCK));
        }
        dashboard.setStatus(title,updating && !explorer);
    }

    private void pinWidget() {
        new android.app.AlertDialog.Builder(this).setTitle("Add to home screen")
                .setItems(new String[]{"Sculpt clock", "Panel clock", "Legacy weather card"}, (dialog, which) -> {
                    if (which == 0) pin(WidgetStyle.SCULPT);
                    else if (which == 1) pin(WidgetStyle.PANEL);
                    else new android.app.AlertDialog.Builder(this)
                                .setTitle("Legacy weather card")
                                .setItems(legacyStyleNames(), (picker, index) -> pin(WidgetStyle.legacyStyles().get(index)))
                                .show();
                }).show();
    }

    private void pin(WidgetStyle style) {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        PendingIntent pinned = style.clock() ? null : WeatherWidget.legacyPinCallback(this, style);
        if (!manager.isRequestPinAppWidgetSupported()
                || !manager.requestPinAppWidget(new ComponentName(this, style.provider), null, pinned)) {
            if (pinned != null) pinned.cancel();
            Toast.makeText(this, "Long-press your home screen and choose Dot Weather from Widgets.", Toast.LENGTH_LONG).show();
        }
    }

    private void showDisplaySettings() {
        new SettingsView().open();
    }

    private final class SettingsView {
        final BottomSheet sheet = new BottomSheet(MainActivity.this, "Settings", PAPER, INK, LINE, MEDIUM);
        final LinearLayout tabs = row();
        final LinearLayout content = column();
        boolean widgets;
        boolean legacyExpanded;
        boolean experimentalExpanded;

        void open() {
            data.defaultLegacyStyle();
            sheet.fixedContentHeight(.51f);
            sheet.pinAboveScroll(tabs);
            sheet.body.addView(content, fillWrap());
            showTab(false);
            sheet.open();
        }

        private void showTab(boolean showWidgets) {
            widgets = showWidgets;
            tabs.removeAllViews();
            addTab("App", false);
            addTab("Widgets", true);
            refresh();
            sheet.scroll.scrollTo(0, 0);
        }

        private void addTab(String title, boolean widgetTab) {
            boolean selected = widgets == widgetTab;
            LinearLayout tab = column();
            TextView name = label(title, 15, selected ? INK : MUTED, selected ? MEDIUM : null);
            name.setGravity(Gravity.CENTER);
            tab.addView(name, new LinearLayout.LayoutParams(-1, dp(42)));
            View indicator = new View(MainActivity.this);
            indicator.setBackgroundColor(selected ? RUST : LINE);
            tab.addView(indicator, new LinearLayout.LayoutParams(-1, dp(selected ? 2 : 1)));
            tab.setSelected(selected);
            tab.setFocusable(true);
            TouchFeedback.onClick(tab, view -> showTab(widgetTab));
            tabs.addView(tab, weighted(1));
        }

        private void refresh() {
            content.removeAllViews();
            if (widgets) populateWidgets();
            else populateAppSettings(content, experimentalExpanded, () -> {
                experimentalExpanded = !experimentalExpanded;
                refresh();
            });
        }

        private void populateWidgets() {
            settingsHeading(content, "Clock widgets");
            LinearLayout clocks = row();
            clocks.setGravity(Gravity.TOP);
            for (WidgetStyle style : new WidgetStyle[]{WidgetStyle.SCULPT, WidgetStyle.PANEL}) {
                LinearLayout.LayoutParams slot = weighted(1);
                if (style == WidgetStyle.PANEL) slot.leftMargin = dp(10);
                clocks.addView(widgetCard(style, 99, () -> edit(style)), slot);
            }
            content.addView(clocks, fillWrap());
            rule(content, 17, 2);
            content.addView(disclosureRow("Legacy", legacyExpanded, () -> {
                legacyExpanded = !legacyExpanded;
                refresh();
            }), fillWrap());
            if (!legacyExpanded) return;

            TextView tribute = label("Dot Weather started with this widget.", 13, MUTED, null);
            tribute.setPadding(0, 0, 0, dp(12));
            content.addView(tribute, fillWrap());
            for (WidgetStyle style : WidgetStyle.legacyStyles()) {
                LinearLayout.LayoutParams card = fillWrap();
                card.bottomMargin = dp(12);
                content.addView(widgetCard(style, 118, () -> edit(style)), card);
            }
        }

        private void edit(WidgetStyle style) {
            int scrollY = sheet.scroll.getScrollY();
            showWidgetEditor(style).dialog
                    .setOnDismissListener(dialog -> {
                        refresh();
                        sheet.scroll.post(() -> sheet.scroll.scrollTo(0, scrollY));
                    });
        }
    }

    private void populateAppSettings(LinearLayout controls, boolean experimentalExpanded,
            Runnable toggleExperimental) {
        settingsHeading(controls, "Temperature");
        controls.addView(previewChoices(
                new View[]{unitPreview("°C"), unitPreview("°F")},
                new String[]{"Celsius", "Fahrenheit"}, data.display().fahrenheit() ? 1 : 0, index -> {
            data.setFahrenheit(index == 1);
            showReading();
            WeatherWidget.updateAll(this, false);
        }), fillWrap());

        rule(controls, 11, 0);
        settingsHeading(controls, "App icon");
        addAppIconOptions(controls);

        rule(controls, 12, 4);
        controls.addView(switchRow("Vibration", "Feedback when you tap.", data.haptics(), (button, enabled) -> {
            data.setHaptics(enabled);
            if (enabled) TouchFeedback.tick(button);
        }), fillWrap());

        rule(controls, 4, 0);
        controls.addView(disclosureRow("Experimental", experimentalExpanded, toggleExperimental), fillWrap());
        if (experimentalExpanded) populateAppExperiments(controls);

        TextView credit = label("Dot Weather " + versionName() + " · Forecasts by Open-Meteo", 12, MUTED, null);
        credit.setPadding(0, dp(28), 0, dp(4));
        controls.addView(credit, fillWrap());
    }

    private void addAppIconOptions(LinearLayout controls) {
        ImageView light = new ImageView(this);
        ImageView dark = new ImageView(this);
        light.setImageResource(R.drawable.launcher_icon_light);
        dark.setImageResource(R.drawable.launcher_icon_black);
        controls.addView(previewChoices(new View[]{light, dark},
                new String[]{"Light app icon", "Dark app icon"}, data.blackAppIcon() ? 1 : 0, index -> {
                    data.setBlackAppIcon(index == 1);
                    applyLauncherIcon();
                }), fillWrap());

    }

    private void populateAppExperiments(LinearLayout controls) {
        controls.addView(switchRow("Explorer mode", "Try any weather condition.", explorer,
                (button, enabled) -> {
                    TouchFeedback.tick(button);
                    explorer = enabled;
                    data.setExplorerMode(enabled);
                    selectedDate = null;
                    ++request;
                    updating = false;
                    showReading();
                    WeatherWidget.updateAll(this, false);
                    if (!enabled) {
                        refresh(false);
                        WeatherWidget.requestMissingReadings(this);
                    }
                }), fillWrap());
        controls.addView(switchRow("Live weather animations", "Only some weather art is animated for now.",
                data.liveWeatherAnimations(), (button, enabled) -> {
                    data.setLiveWeatherAnimations(enabled);
                    showReading();
                }), fillWrap());
    }

    private LinearLayout widgetCard(WidgetStyle style, int height, Runnable open) {
        LinearLayout item = column();
        item.setPadding(dp(7), dp(7), dp(7), dp(8));
        item.setBackground(touchSurface(SURFACE, Color.TRANSPARENT, 8));
        item.addView(previewImage(style, height));
        TextView title = label(style.title, 14, INK, MEDIUM);
        title.setPadding(dp(4), dp(6), dp(4), dp(1));
        item.addView(title, fillWrap());
        if (style.shape != null) {
            TextView shape = label(style.shape, 12, MUTED, null);
            shape.setPadding(dp(4), 0, dp(4), 0);
            item.addView(shape, fillWrap());
        }
        item.setContentDescription(style.title + (style.shape == null ? "" : ", " + style.shape));
        item.setFocusable(true);
        TouchFeedback.onClick(item, view -> open.run());
        return item;
    }

    private String[] legacyStyleNames() {
        return WidgetStyle.legacyStyles().stream().map(style -> style.title).toArray(String[]::new);
    }

    private BottomSheet showWidgetEditor(WidgetStyle style) {
        BottomSheet sheet = new BottomSheet(this, style.title, PAPER, INK, LINE, MEDIUM);
        sheet.fixedContentHeight(.39f);
        LinearLayout live = column();
        ImageView preview = previewImage(style, 124);
        live.addView(preview);
        TextView hint = label("Updates every widget of this style.", 12, MUTED, null);
        hint.setPadding(0, dp(7), 0, dp(7));
        live.addView(hint, fillWrap());
        sheet.pinAboveScroll(live);
        LinearLayout controls = column();
        sheet.body.addView(controls, fillWrap());
        populateWidgetSettings(style, controls, preview, false);
        sheet.open();
        return sheet;
    }

    private ImageView previewImage(WidgetStyle style, int height) {
        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackground(surface(PAPER, Color.TRANSPARENT, 6));
        image.setPadding(dp(4), dp(4), dp(4), dp(4));
        image.setImageBitmap(widgetPreview(style));
        image.setContentDescription(style.title + " preview");
        image.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(height)));
        return image;
    }

    private Bitmap widgetPreview(WidgetStyle style) {
        return new WidgetPreviewRenderer(this, data).bitmap(style.settingsId, style.clock(), style.sculpted());
    }

    private void populateWidgetSettings(WidgetStyle style, LinearLayout controls, ImageView preview,
            boolean experimentalExpanded) {
        controls.removeAllViews();
        int id = style.settingsId;
        Runnable apply = () -> {
            int[] widgetIds = AppWidgetManager.getInstance(this).getAppWidgetIds(new ComponentName(this, style.provider));
            data.updateWidgetStyle(style, widgetIds);
            WeatherWidget.updateAll(this, false);
            preview.setImageBitmap(widgetPreview(style));
        };
        Runnable changed = () -> {
            apply.run();
            populateWidgetSettings(style, controls, preview, experimentalExpanded);
        };
        if (style.clock()) populateClockWidgetSettings(style, controls, changed);
        else populateLegacyWidgetSettings(style, controls, apply, changed);

        rule(controls, 8, 0);
        controls.addView(disclosureRow("Experimental", experimentalExpanded,
                () -> populateWidgetSettings(style, controls, preview, !experimentalExpanded)), fillWrap());
        if (experimentalExpanded) populateWidgetExperiments(style, controls, apply);

        TextView reset = label("Reset style", 14, RUST, MEDIUM);
        reset.setGravity(Gravity.CENTER_VERTICAL);
        reset.setMinimumHeight(dp(46));
        TouchFeedback.onClick(reset, view -> {
            data.resetWidgetDisplay(id);
            if (style.clock()) data.resetClockSettings(id);
            changed.run();
        });
        controls.addView(reset, fillWrap());
    }

    private void populateWidgetExperiments(WidgetStyle style, LinearLayout controls, Runnable changed) {
        int id = style.settingsId;
        controls.addView(label("On tap", 14, INK, MEDIUM), fillWrap());
        WeatherData.Display display = data.display(id);
        controls.addView(actionChoices(explorer ? "Next weather" : "Next city", display.tapAction().ordinal(), index -> {
            data.setWidgetTapAction(id, WeatherData.TapAction.values()[index]);
            changed.run();
        }), fillWrap());
        if (!style.clock()) {
            controls.addView(switchRow("Idle animation", "Keep the weather art moving.", display.experimental(),
                    (button, value) -> {
                        data.setWidgetExperimental(id, value);
                        changed.run();
                    }), fillWrap());
        }
    }

    private void populateLegacyWidgetSettings(WidgetStyle style, LinearLayout controls, Runnable apply,
            Runnable changed) {
        int id = style.settingsId;
        WeatherData.Display display = data.display(id);
        settingsHeading(controls, "Temperature");
        controls.addView(previewChoices(
                new View[]{unitPreview("°C"), unitPreview("°F")},
                new String[]{"Celsius", "Fahrenheit"}, display.fahrenheit() ? 1 : 0, index -> {
            data.setWidgetFahrenheit(id, index == 1);
            apply.run();
        }), fillWrap());
        if (style == WidgetStyle.COMPACT) {
            controls.addView(switchRow("City and condition", "Show both below the temperature.",
                    display.compactDetails(), (button, value) -> {
                        data.setWidgetCompactDetails(id, value);
                        changed.run();
                    }), fillWrap());
        }
        settingsHeading(controls, "Colors");
        for (WeatherData.ColorPart part : WeatherData.ColorPart.values()) {
            if (part == WeatherData.ColorPart.TEMPERATURE && style != WidgetStyle.COMPACT) continue;
            controls.addView(widgetColorRow(part.label, display.color(part), part.defaultFor(style.face),
                    value -> data.setWidgetColor(id, part, value), changed), fillWrap());
            rule(controls, 0, 0);
        }
    }

    private void populateClockWidgetSettings(WidgetStyle style, LinearLayout controls, Runnable changed) {
        int id = style.settingsId;
        boolean sculpted = style.sculpted();
        settingsHeading(controls, "Clock digits");
        boolean angular = data.angularClock(id);
        controls.addView(segments(new String[]{"System", "Angular"}, angular ? 1 : 0, index -> {
            boolean wantsAngular = index == 1;
            data.setAngularClock(id, wantsAngular);
            changed.run();
            if (wantsAngular) requestClockAlarmAccess(changed);
        }), fillWrap());
        if (angular && !WeatherClock.canTick(this)) {
            TextView hint = label("Allow exact alarms to update Angular digits each minute.", 12, MUTED, null);
            hint.setPadding(0, dp(6), 0, 0);
            controls.addView(hint, fillWrap());
            TextView allow = button("Allow exact alarms", false);
            TouchFeedback.onClick(allow, view -> requestClockAlarmAccess(changed));
            controls.addView(allow, fillWrap());
        }
        controls.addView(switchRow("Humidity and wind", null, data.clockMetrics(id, sculpted),
                (button, value) -> {
                    data.setClockMetrics(id, value);
                    changed.run();
                }), fillWrap());

        rule(controls, 4, 0);
        settingsHeading(controls, "Colors");
        boolean matchWeather = data.autoClockColors(id, sculpted);
        controls.addView(switchRow("Match the weather", null, matchWeather, (button, value) -> {
            data.setAutoClockColors(id, value);
            changed.run();
        }), fillWrap());
        if (!matchWeather) {
            for (WeatherData.ClockInk part : WeatherData.ClockInk.values()) {
                controls.addView(widgetColorRow(part.label, data.clockColor(id, sculpted, part), part.base,
                        value -> data.setClockColor(id, part, value), changed), fillWrap());
                rule(controls, 0, 0);
            }
        }
    }

    private void requestClockAlarmAccess(Runnable returned) {
        if (android.os.Build.VERSION.SDK_INT < 31 || WeatherClock.canTick(this)) return;
        Intent alarms = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
        try {
            startActivityForResult(new Intent(alarms).setData(Uri.parse("package:" + getPackageName())),
                    REQUEST_CLOCK_ALARMS);
        } catch (ActivityNotFoundException missingAppPage) {
            try {
                startActivityForResult(alarms, REQUEST_CLOCK_ALARMS);
            } catch (ActivityNotFoundException missingSettings) {
                Toast.makeText(this, "Open Android Settings and look for Alarms & reminders.", Toast.LENGTH_LONG).show();
                return;
            }
        }
        clockAlarmSettingsReturned = returned;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent result) {
        super.onActivityResult(requestCode, resultCode, result);
        if (requestCode != REQUEST_CLOCK_ALARMS) return;
        Runnable returned = clockAlarmSettingsReturned;
        clockAlarmSettingsReturned = null;
        if (returned != null) returned.run();
        else WeatherClock.updateAll(this, false);
    }

    private void settingsHeading(LinearLayout controls, String title) {
        TextView heading = label(title, 17, INK, MEDIUM);
        heading.setPadding(0, dp(13), 0, dp(7));
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        controls.addView(heading, fillWrap());
    }

    private LinearLayout disclosureRow(String title, boolean expanded, Runnable toggle) {
        LinearLayout header = row();
        header.setMinimumHeight(dp(48));
        header.addView(label(title, 17, INK, MEDIUM), weighted(1));
        ImageView chevron = new ImageView(this);
        chevron.setImageResource(R.drawable.settings_chevron);
        chevron.setRotation(expanded ? 180 : 0);
        header.addView(chevron, new LinearLayout.LayoutParams(dp(26), dp(26)));
        header.setContentDescription((expanded ? "Collapse " : "Expand ") + title);
        header.setFocusable(true);
        TouchFeedback.onClick(header, view -> toggle.run());
        return header;
    }

    private LinearLayout widgetColorRow(String title, int value, int defaultColor,
            java.util.function.IntConsumer save, Runnable afterChange) {
        LinearLayout item = row();
        item.setMinimumHeight(dp(48));
        item.setPadding(0, 0, dp(3), 0);
        item.setBackground(touchSurface(Color.TRANSPARENT, Color.TRANSPARENT, 7));
        item.addView(label(title, 15, INK, null), weighted(1));
        View swatch = new View(this);
        swatch.setBackground(surface(value, LINE, 13));
        LinearLayout.LayoutParams swatchParams = new LinearLayout.LayoutParams(dp(23), dp(23));
        swatchParams.leftMargin = dp(10);
        item.addView(swatch, swatchParams);
        item.setContentDescription(title + " " + hex(value));
        TouchFeedback.onClick(item, view -> pickColor(title, value, defaultColor, color -> {
            save.accept(color);
            afterChange.run();
        }));
        return item;
    }

    private LinearLayout switchRow(String title, String caption, boolean checked,
            android.widget.CompoundButton.OnCheckedChangeListener changed) {
        LinearLayout item = row();
        item.setMinimumHeight(dp(56));
        item.setPadding(0, dp(3), 0, dp(3));
        item.setBackground(touchSurface(Color.TRANSPARENT, Color.TRANSPARENT, 7));
        LinearLayout text = column();
        text.addView(label(title, 15, INK, null));
        if (caption != null) {
            TextView hint = label(caption, 13, MUTED, null);
            hint.setPadding(0, dp(3), dp(10), 0);
            text.addView(hint);
        }
        item.addView(text, weighted(1));
        android.widget.Switch toggle = new android.widget.Switch(this);
        toggle.setChecked(checked);
        toggle.setContentDescription(title);
        toggle.setOnCheckedChangeListener(changed);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.leftMargin = dp(10);
        item.addView(toggle, params);
        item.setOnClickListener(v -> toggle.toggle());
        return item;
    }

    private String versionName() {
        try {
            String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return version == null ? "" : version;
        } catch (android.content.pm.PackageManager.NameNotFoundException missing) {
            return "";
        }
    }

    private void applyLauncherIcon() {
        int active = data.blackAppIcon() ? 1 : 0;
        // Also disable any circle alias enabled by a v0.3.2 installation.
        setLauncherAlias(active, PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
        for (int i = 0; i < LAUNCHER_ALIASES.length; i++) {
            if (i != active) setLauncherAlias(i, PackageManager.COMPONENT_ENABLED_STATE_DISABLED);
        }
    }

    private void setLauncherAlias(int index, int state) {
        PackageManager manager = getPackageManager();
        ComponentName component = new ComponentName(this, getPackageName() + LAUNCHER_ALIASES[index]);
        if (manager.getComponentEnabledSetting(component) != state) {
            manager.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP);
        }
    }

    private interface SelectOption {
        void select(int index);
    }

    private LinearLayout segments(String[] values, int selected, SelectOption listener) {
        LinearLayout group = row();
        for (int i = 0; i < values.length; i++) {
            int index = i;
            TextView option = button(values[i], i == selected);
            option.setSelected(i == selected);
            TouchFeedback.onClick(option, view -> listener.select(index));
            LinearLayout.LayoutParams params = weighted(1);
            if (i > 0) params.leftMargin = dp(7);
            group.addView(option, params);
        }
        return group;
    }

    private LinearLayout previewChoices(View[] previews, String[] labels, int selected, SelectOption listener) {
        DotChoices group = new DotChoices(this, selected, INK, 74, 74);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            LinearLayout tile = column();
            tile.setGravity(Gravity.CENTER);
            tile.setMinimumHeight(dp(82));
            previews[i].setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            tile.addView(previews[i], new LinearLayout.LayoutParams(dp(56), dp(56)));
            group.addOption(tile, labels[i], () -> listener.select(index));
        }
        return group;
    }

    private View unitPreview(String unit) {
        TextView preview = new TextView(this);
        preview.setText(unit);
        preview.setTextSize(25);
        preview.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        preview.setTextColor(INK);
        preview.setGravity(Gravity.CENTER);
        preview.setIncludeFontPadding(false);
        preview.setContentDescription(unit + " temperature unit preview");
        return preview;
    }

    private LinearLayout actionChoices(String nextLabel, int selected, SelectOption listener) {
        String[] glyphs = {"→", "↻"};
        String[] labels = {nextLabel, "Refresh"};
        DotChoices group = new DotChoices(this, selected, INK, 108, 52);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            LinearLayout choice = column();
            choice.setGravity(Gravity.CENTER);
            choice.setMinimumHeight(dp(60));
            TextView glyph = label(glyphs[i], 21, INK,
                    Typeface.create("sans-serif", Typeface.BOLD));
            glyph.setGravity(Gravity.CENTER);
            choice.addView(glyph, new LinearLayout.LayoutParams(-1, dp(25)));
            TextView caption = label(labels[i], 11.5f, INK, null);
            caption.setGravity(Gravity.CENTER);
            choice.addView(caption, new LinearLayout.LayoutParams(-1, dp(17)));
            group.addOption(choice, labels[i], () -> listener.select(index));
        }
        return group;
    }

    private void pickColor(String title,int initial,int defaultColor,java.util.function.IntConsumer accept) {
        LinearLayout body = column();
        body.setPadding(dp(23), dp(13), dp(23), dp(5));
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setSelectAllOnFocus(true);
        input.setText(hex(initial));
        input.setHint("#RRGGBB");
        input.setContentDescription("Hex color");
        input.setTypeface(MONO);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);

        boolean[] fromSwatch = {false};
        ColorSwatch swatch = new ColorSwatch(this);
        swatch.configure(initial, color -> {
            fromSwatch[0] = true;
            input.setText(hex(color));
            input.setError(null);
            fromSwatch[0] = false;
        });
        input.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void afterTextChanged(android.text.Editable s) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (fromSwatch[0]) return;
                String value = s.toString().trim();
                if (value.matches("#?[0-9a-fA-F]{6}")) {
                    swatch.setColor(Color.parseColor(value.startsWith("#") ? value : "#" + value));
                }
            }
        });
        body.setFocusableInTouchMode(true);
        body.addView(swatch, new LinearLayout.LayoutParams(-1, dp(198)));
        LinearLayout.LayoutParams fieldParams = fillWrap();
        fieldParams.topMargin = dp(9);
        body.addView(input, fieldParams);
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                .setTitle(title).setView(body).setNegativeButton("Cancel", null)
                .setNeutralButton("Default", null)
                .setPositiveButton("Save", null).create();
        dialog.setOnShowListener(d -> {
            TouchFeedback.onClick(dialog.getButton(Dialog.BUTTON_NEUTRAL), view ->
                    input.setText(hex(defaultColor)));
            TouchFeedback.onClick(dialog.getButton(Dialog.BUTTON_POSITIVE), view -> {
                String value = input.getText().toString().trim();
                if (value.startsWith("#")) value = value.substring(1);
                if (!value.matches("[0-9a-fA-F]{6}")) {
                    input.setError("Enter six hex digits, for example FF7722");
                    return;
                }
                accept.accept(0xFF000000 | Integer.parseInt(value, 16));
                dialog.dismiss();
            });
        });
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        dialog.show();
    }

    private static String hex(int color) {
        return String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF);
    }

    private CitySearch citySearch;
    private static final int FIND_CITY = 48;

    private void showCities() {
        citySearch = new CitySearch();
        citySearch.open();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code == FIND_CITY && citySearch != null && citySearch.permissionPending) {
            citySearch.permissionPending = false;
            if (grants.length > 0 && grants[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) citySearch.locate();
            else citySearch.message("Location access is off. Type a city to search.");
        }
    }

    private final class CitySearch {
        final BottomSheet sheet = new BottomSheet(MainActivity.this, "Cities", PAPER, INK, LINE, MEDIUM);
        final EditText query = new EditText(MainActivity.this);
        final LinearLayout results = column();
        final Runnable search = this::search;
        CityLocator locator;
        java.util.concurrent.Future<?> pending;
        int revision;
        boolean filling, permissionPending;

        void open() {
            LinearLayout bar = row();
            bar.setBackground(surface(SURFACE, LINE, 10));
            query.setSingleLine();
            query.setTextColor(INK);
            query.setHintTextColor(MUTED);
            query.setTextSize(16);
            query.setHint("Search for a city");
            query.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            query.setPadding(dp(13), 0, dp(5), 0);
            query.setBackgroundColor(Color.TRANSPARENT);
            bar.addView(query, new LinearLayout.LayoutParams(0, dp(48), 1));
            android.widget.ImageButton find = new android.widget.ImageButton(MainActivity.this);
            find.setImageResource(R.drawable.find_city);
            find.setContentDescription("Find my city");
            find.setBackground(touchSurface(Color.TRANSPARENT, Color.TRANSPARENT, 10));
            TouchFeedback.onClick(find, v -> {
                invalidateLookup();
                if (checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED) locate();
                else {
                    permissionPending = true;
                    requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION}, FIND_CITY);
                }
            });
            bar.addView(find, new LinearLayout.LayoutParams(dp(48), dp(48)));
            sheet.body.addView(bar, fillWrap());
            sheet.body.addView(results, fillWrap());
            showSavedCities(sheet, results);
            query.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (filling) return;
                    invalidateLookup();
                    results.removeAllViews();
                    if (s.toString().trim().length() < 2) showSavedCities(sheet, results);
                    else {
                        showLocalMatches();
                        query.postDelayed(search, 280);
                    }
                }
                public void afterTextChanged(android.text.Editable s) {}
            });
            query.setOnEditorActionListener((v, action, e) -> {
                if (action != EditorInfo.IME_ACTION_SEARCH) return false;
                query.removeCallbacks(search);
                if (query.length() >= 2) search();
                return true;
            });
            sheet.dialog.setOnDismissListener(d -> {
                invalidateLookup();
                if (citySearch == this) citySearch = null;
            });
            sheet.open();
        }

        void stopLocating() {
            if (locator != null) { locator.cancel(); locator = null; }
        }

        void invalidateLookup() {
            revision++;
            permissionPending = false;
            query.removeCallbacks(search);
            if (pending != null) pending.cancel(true);
            stopLocating();
        }

        boolean current(int ticket) { return revision == ticket && sheet.dialog.isShowing() && !isDestroyed(); }

        void suggest(WeatherData.City candidate) {
            addCityRow(results, candidate, false, () -> {
                sheet.dialog.dismiss();
                data.addCity(candidate);
                switchCity(candidate);
                WeatherWidget.updateAll(MainActivity.this, false);
            }, null);
        }

        java.util.Set<Long> showLocalMatches() {
            String prefix = query.getText().toString().trim().toLowerCase(Locale.ROOT);
            java.util.Set<Long> ids = new java.util.HashSet<>();
            for (WeatherData.City saved : data.cities()) {
                if (saved.name().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    suggest(saved);
                    ids.add(saved.id());
                }
            }
            return ids;
        }

        void search() {
            int ticket = ++revision;
            String term = query.getText().toString().trim();
            pending = NETWORK.submit(() -> {
                List<WeatherData.City> matches;
                try { matches = WeatherData.search(term); }
                catch (java.io.IOException | org.json.JSONException unavailable) { matches = null; }
                List<WeatherData.City> found = matches;
                runOnUiThread(() -> {
                    if (!current(ticket)) return;
                    results.removeAllViews();
                    java.util.Set<Long> ids = showLocalMatches();
                    if (found != null) for (WeatherData.City c : found) if (ids.add(c.id())) suggest(c);
                    if (ids.isEmpty()) message(found == null ? "City search is offline. Try again." : "No matching cities.");
                });
            });
        }

        void message(String text) {
            results.removeAllViews();
            results.addView(section(text), fillWrap());
        }

        void fill(WeatherData.City city) {
            filling = true;
            query.setText(city.name());
            query.setSelection(query.length());
            filling = false;
            results.removeAllViews();
            results.addView(section("NEAR YOU"), fillWrap());
            suggest(city);
        }

        void locate() {
            int ticket = ++revision;
            message("Finding your city…");
            locator = new CityLocator(MainActivity.this, fix -> {
                if (!current(ticket)) return;
                if (fix == null) { message("Couldn’t get a location. Check Location settings or type a city."); return; }
                fill(CityLocator.city(MainActivity.this, fix, false));
                pending = NETWORK.submit(() -> {
                    WeatherData.City named = CityLocator.city(MainActivity.this, fix, true);
                    runOnUiThread(() -> { if (current(ticket)) fill(named); });
                });
            });
            locator.start();
        }
    }

    private void showSavedCities(BottomSheet sheet, LinearLayout parent) {
        LinearLayout saved = column();
        parent.addView(saved, fillWrap());
        populateSavedCities(sheet, saved);
    }

    private void populateSavedCities(BottomSheet sheet, LinearLayout saved) {
        saved.removeAllViews();
        saved.addView(section("SAVED CITIES"), fillWrap());
        List<WeatherData.City> cities = data.cities();
        for (WeatherData.City entry : cities) {
            boolean selected = entry.id() == city.id();
            Runnable remove = cities.size() < 2 ? null : () -> {
                data.removeCity(entry);
                if (selected) switchCity(data.selectedCity());
                WeatherWidget.updateAll(this, true);
                populateSavedCities(sheet, saved);
            };
            addCityRow(saved, entry, selected, () -> {
                switchCity(entry);
                sheet.dialog.dismiss();
            }, remove);
        }
    }

    private void addCityRow(LinearLayout parent, WeatherData.City city, boolean selected, Runnable open, Runnable remove) {
        LinearLayout item = row();
        LinearLayout names = column();
        names.setPadding(dp(4), dp(8), dp(4), dp(8));
        names.setBackground(touchSurface(Color.TRANSPARENT, Color.TRANSPARENT, 7));
        names.addView(label(city.name(), 16, INK, MEDIUM));
        names.addView(label(city.region(), 12, MUTED, null));
        names.setSelected(selected);
        TouchFeedback.onClick(names, view -> open.run());
        item.addView(names, weighted(1));
        if (selected) {
            TextView active = label("✓", 17, RUST, MEDIUM);
            active.setPadding(dp(8), 0, dp(8), 0);
            active.setContentDescription("Selected");
            item.addView(active);
        }
        if (remove != null) {
            TextView delete = label("×", 22, MUTED, null);
            delete.setContentDescription("Remove " + city.name());
            delete.setGravity(Gravity.CENTER);
            delete.setBackground(touchSurface(Color.TRANSPARENT, Color.TRANSPARENT, 7));
            TouchFeedback.onClick(delete, view -> remove.run());
            item.addView(delete, new LinearLayout.LayoutParams(dp(45), dp(45)));
        }
        parent.addView(item, fillWrap());
        rule(parent, 0, 0);
    }

    private TextView section(String value) {
        TextView heading = label(value, 12, INK, Typeface.create("sans-serif", Typeface.BOLD));
        heading.setLetterSpacing(.045f);
        heading.setPadding(0, dp(11), 0, dp(4));
        return heading;
    }

    private TextView button(String title, boolean filled) {
        TextView button = label(title, 14, filled ? PAPER : INK, null);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(44));
        button.setPadding(dp(7), 0, dp(7), 0);
        button.setBackground(touchSurface(filled ? INK : Color.TRANSPARENT, filled ? Color.TRANSPARENT : LINE, 7));
        return button;
    }

    private TextView label(String value, float size, int color, Typeface typeface) {
        return sheetUi.label(value, size, color, typeface);
    }

    private void rule(LinearLayout parent, int top, int bottom) {
        sheetUi.rule(parent, top, bottom);
    }

    private GradientDrawable surface(int fill, int stroke, int radius) {
        return sheetUi.surface(fill, stroke, radius);
    }

    private RippleDrawable touchSurface(int fill, int stroke, int radius) {
        return sheetUi.touchSurface(fill, stroke, radius);
    }

    private LinearLayout row() {
        return sheetUi.row();
    }

    private LinearLayout column() {
        return sheetUi.column();
    }

    private static LinearLayout.LayoutParams fillWrap() {
        return SheetUi.fillWrap();
    }

    private static LinearLayout.LayoutParams weighted(float weight) {
        return SheetUi.weighted(weight);
    }

    private int dp(float dp) {
        return sheetUi.dp(dp);
    }
}
