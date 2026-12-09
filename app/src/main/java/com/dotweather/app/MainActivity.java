package com.dotweather.app;

import android.app.Activity;
import android.app.Dialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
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

    private WeatherData data;
    private SheetUi sheetUi;
    private WeatherDashboard dashboard;
    private ScrollView homeScroll;
    private ForecastPager pager;
    private ForecastDetails details;
    private java.time.LocalDate selectedDate;
    private android.window.OnBackInvokedCallback detailBack;

    private int settingsTab;
    private final android.os.Handler solarClock = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable sunriseOrSunset = () -> {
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
        applyLauncherIcon(data.blackAppIcon());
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
        openRequestedWidgetSettings();
    }

    private void openRequestedPicker() {
        if (WeatherWidget.PICK_LOCATION.equals(getIntent().getAction())) {
            getIntent().setAction(null);
            showPicker();
        }
    }

    private void openRequestedWidgetSettings() {
        Intent intent = getIntent();
        if (!AppWidgetManager.ACTION_APPWIDGET_CONFIGURE.equals(intent.getAction())) return;
        int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        intent.setAction(null);
        if (WeatherWidget.isActive(this, id)) showWidgetSettings(id, true);
        else {
            setResult(RESULT_CANCELED);
            finish();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (AppWidgetManager.ACTION_APPWIDGET_CONFIGURE.equals(intent.getAction())) {
            pager.open(false, false);
            openRequestedWidgetSettings();
            return;
        }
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
        details = new ForecastDetails(this, () -> pager.open(false,true), () -> {TouchFeedback.tick(details); refresh(true);});
        pager = new ForecastPager(this, homeScroll, details, new ForecastPager.Actions() {
            public void prepareDetails(){MainActivity.this.prepareDetails();}
            public void refresh() { MainActivity.this.refresh(true); }
            public boolean refreshing() { return updating; }
            public void pageChanged(boolean open) {
                registerDetailBack(open);
                if (!open && dashboard != null) {
                    WeatherPalette palette = dashboard.currentPalette();
                    pager.theme(palette);
                    applySystemBarPalette(palette);
                }
            }
        });
        details.onPalette = palette -> {
            pager.theme(palette);
            applySystemBarPalette(palette);
        };
        setContentView(pager);
        dashboard = new WeatherDashboard(this, this::showPicker, this::showDisplaySettings,
                this::pinWidget, () -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/"))),
                () -> pager.open(true,true), this::selectDay);
        dashboard.onPickerHold(this::scrubPicker);
        dashboard.onPalette=p->{pager.theme(p);homeScroll.invalidate();};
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
        dashboard.stopRefreshFeedback();
        resumed = false;
        solarClock.removeCallbacks(sunriseOrSunset);
    }

    private void scrubPicker() {
        if (!pager.pickerTouchActive()) { showPicker(); return; }
        java.util.ArrayList<String> labels = new java.util.ArrayList<>();
        if (explorer) {
            for (WeatherPreview sky : WeatherPreview.ALL) labels.add(sky.name());
            pager.beginPicker(labels, data.previewIndex(), this::selectPreview);
        } else {
            List<WeatherData.City> saved = data.cities();
            int current = 0;
            for (int i=0; i<saved.size(); i++) {
                labels.add(saved.get(i).name());
                if (saved.get(i).id()==city.id()) current=i;
            }
            pager.beginPicker(labels, current, i -> switchCity(saved.get(i)));
        }
    }

    private void selectPreview(int index) {
        if (data.previewIndex() == index) return;
        dashboard.expectWeatherSelection();
        data.selectPreview(index);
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

    private void showPicker(){
        if(!explorer){showCities();return;}
        BottomSheet sheet=new BottomSheet(this, "Weather preview", PAPER, INK, LINE, MEDIUM);
        for(int i=0;i<WeatherPreview.ALL.size();i++){
            int index=i;
            TextView option=button(WeatherPreview.ALL.get(i).name(),i==data.previewIndex());
            TouchFeedback.onClick(option, v -> {
                sheet.dialog.dismiss();
                selectPreview(index);
            });
            sheet.body.addView(option,fillWrap());
        }
        sheet.open();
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
                reading = result;
                showReading(force);
                dashboard.post(()->{if(request==sequence && !isDestroyed()) WeatherWidget.updateAll(this,false);});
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
    }
    private void showReading(boolean refreshed) {
        WeatherData.Display display = data.display();
        WeatherData.Reading shown=shownReading();
        WeatherData.Forecast forecast = shown.forecast();
        WeatherData.Day day = forecast == null ? null : forecast.dayFor(selectedDate);
        if (day == null || (forecast != null && day == forecast.dayFor(null))) selectedDate = null;
        WeatherPalette colors = dashboard.update(city, shown, display, refreshed, selectedDate == null ? null : day);
        if(explorer) dashboard.previewName(data.preview().name());
        detailsDirty=true;
        if(details.getVisibility()==View.VISIBLE) prepareDetails();
        homeScroll.invalidate();
        applySystemBarPalette(colors);
        solarClock.removeCallbacks(sunriseOrSunset);
        if (resumed && !isFinishing() && !isDestroyed()) {
            long now = System.currentTimeMillis();
            long next = Daylight.nextChange(city,now);
            if (forecast != null) {
                long midnight = java.time.LocalDate.now(forecast.zone()).plusDays(1).atStartOfDay(forecast.zone())
                        .toInstant().toEpochMilli();
                next = Math.min(next, midnight);
            }
            solarClock.postDelayed(sunriseOrSunset, next - now + 1000);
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

    private void showStatus() {
        WeatherData.Forecast f = reading.forecast();
        String title;
        if(explorer) title="EXPLORER MODE";
        else if(updating && f==null) title="Fetching "+city.name();
        else if (updating) title=getString(R.string.status_updating);
        else if (f==null) title=getString(R.string.status_unavailable);
        else if (reading.failed()) title=getString(R.string.status_saved);
        else title=getString(R.string.status_updated,Instant.ofEpochMilli(f.fetchedAt()).atZone(f.zone()).format(CLOCK));
        dashboard.setStatus(title,updating && !explorer);
    }

    private void pinWidget() {
        new android.app.AlertDialog.Builder(this).setTitle("Add to home screen")
                .setItems(new String[]{"Sculpt clock · abstract","Panel clock · rectangle","Weather display · glass"},(dialog,which)->
                        pin(which==0?TileClock.class:which==1?WeatherClock.class:WeatherWidget.class)).show();
    }
    private void pin(Class<?> provider) {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        if (!manager.isRequestPinAppWidgetSupported()
                || !manager.requestPinAppWidget(new ComponentName(this, provider), null, null)) {
            Toast.makeText(this, "Long-press your home screen and choose Dot Weather from Widgets.", Toast.LENGTH_LONG).show();
        }
    }

    private void showDisplaySettings() {
        BottomSheet sheet = new BottomSheet(this, "Settings", PAPER, INK, LINE, MEDIUM);
        settingsTab = 0;
        sheet.fixedContentHeight(.54f);
        LinearLayout controls = column();
        sheet.body.addView(controls, fillWrap());
        populateSettings(controls);
        sheet.open();
    }

    private void populateSettings(LinearLayout controls) {
        controls.removeAllViews();
        controls.addView(segments(new String[]{"Weather app", "Widgets"}, settingsTab, index -> {
            settingsTab = index;
            populateSettings(controls);
        }), fillWrap());
        controls.addView(section(settingsTab == 0 ? "APP PREFERENCES" : "HOME SCREEN WIDGETS"), fillWrap());
        if (settingsTab == 0) populateAppSettings(controls);
        else populateWidgetList(controls);
    }

    private void populateAppSettings(LinearLayout controls) {
        WeatherData.Display display = data.display();
        controls.addView(label("Temperature units", 14, INK, null), fillWrap());
        TextView unitHint = label("Default units for the app and new widgets.", 11.5f, MUTED, null);
        unitHint.setPadding(0, dp(3), 0, dp(9));
        controls.addView(unitHint, fillWrap());
        controls.addView(previewChoices(
                new View[]{unitPreview("°C"), unitPreview("°F")},
                new String[]{"Celsius", "Fahrenheit"}, display.fahrenheit() ? 1 : 0, index -> {
            data.setFahrenheit(index == 1);
            showReading();
            WeatherWidget.updateAll(this, false);
            populateSettings(controls);
        }), fillWrap());
        controls.addView(section("APP ICON"), fillWrap());
        controls.addView(label("Choose a light or dark launcher icon.", 11.5f, MUTED, null), fillWrap());
        controls.addView(previewChoices(
                new View[]{launcherPreview(R.drawable.launcher_light, Color.WHITE, "Light app icon preview"),
                        launcherPreview(R.drawable.launcher_black, Color.BLACK, "Dark app icon preview")},
                new String[]{"Light", "Dark"}, data.blackAppIcon() ? 1 : 0, index -> {
            boolean black = index == 1;
            data.setBlackAppIcon(black);
            applyLauncherIcon(black);
            populateSettings(controls);
        }), fillWrap());
        controls.addView(section("EXPLORER MODE"), fillWrap());
        controls.addView(switchRow("Explore weather", "Preview every condition in the weather app.", explorer,
                (button, enabled) -> {
                    TouchFeedback.tick(button);
                    explorer = enabled;
                    data.setExplorerMode(enabled);
                    selectedDate = null;
                    ++request;
                    updating = false;
                    showReading();
                    WeatherWidget.updateAll(this, false);
                    populateSettings(controls);
                    if (!enabled) {
                        refresh(false);
                        WeatherWidget.requestMissingReadings(this);
                    }
                }), fillWrap());
        controls.addView(section("FEEDBACK"), fillWrap());
        controls.addView(switchRow("Vibration", "Haptic feedback for controls and weather changes.", data.haptics(),
                (button, enabled) -> {
                    data.setHaptics(enabled);
                    if (enabled) TouchFeedback.tick(button);
                    populateSettings(controls);
                }), fillWrap());
        controls.addView(section("ABOUT"), fillWrap());
        controls.addView(label("Dot Weather  " + versionName(), 13, INK, null), fillWrap());
        TextView credit = label("Forecast data by Open-Meteo", 11, MUTED, null);
        credit.setPadding(0, dp(4), 0, dp(4));
        controls.addView(credit, fillWrap());
        controls.addView(section("EXPERIMENTAL"), fillWrap());
        TextView experimentalHint = label(
                "Widget defaults; each widget can override these.", 11.5f, MUTED, null);
        experimentalHint.setPadding(0, 0, 0, dp(3));
        controls.addView(experimentalHint, fillWrap());
        controls.addView(label("When a widget is tapped", 13, INK, null), fillWrap());
        controls.addView(actionChoices(explorer ? "Next weather" : "Next city", display.tapAction().ordinal(), index -> {
            data.setTapAction(WeatherData.TapAction.values()[index]);
            WeatherWidget.updateAll(this, false);
            populateSettings(controls);
        }), fillWrap());
        controls.addView(switchRow("Idle animation", "Let animated weather art move while it rests.",
                display.experimental(), (button, enabled) -> {
                    data.setExperimental(enabled);
                    WeatherWidget.updateAll(this, false);
                    populateSettings(controls);
                }), fillWrap());
    }

    private void populateWidgetList(LinearLayout controls) {
        TextView hint = label("Choose a style and set its starting look before adding it. New widgets inherit these choices.",
                11.5f, MUTED, null);
        hint.setPadding(0, 0, 0, dp(9));
        controls.addView(hint, fillWrap());
        addWidgetTemplate(controls, "Sculpt clock", "Abstract shape", WeatherData.TEMPLATE_SCULPT, true, true);
        addWidgetTemplate(controls, "Panel clock", "Rectangle", WeatherData.TEMPLATE_PANEL, true, false);
        addWidgetTemplate(controls, "Weather display", "Glassy weather card", WeatherData.TEMPLATE_WEATHER, false, false);
        rule(controls, dp(9), dp(5));
        controls.addView(section("ON YOUR HOME SCREEN"), fillWrap());
        int count = 0;
        count += addWidgetSection(controls, "Sculpt clock", TileClock.class, true);
        count += addWidgetSection(controls, "Panel clock", WeatherClock.class, true);
        count += addWidgetSection(controls, "Weather display", WeatherWidget.class, false);
        if (count == 0) {
            TextView empty = label("No widgets are on your Home screen yet. Customize a style above, then add it from the Home screen.", 12.5f, MUTED, null);
            empty.setPadding(0, dp(5), 0, 0);
            controls.addView(empty, fillWrap());
        }
        if (count > 0) {
            TextView activeHint = label("Tap a preview to edit that widget. You can also use its Home screen menu.", 11.5f, MUTED, null);
            activeHint.setPadding(0, dp(10), 0, 0);
            controls.addView(activeHint, fillWrap());
        }
    }

    private void addWidgetTemplate(LinearLayout controls, String title, String subtitle, int templateId,
            boolean clock, boolean sculpted) {
        LinearLayout item = column();
        item.setPadding(dp(10), dp(8), dp(10), dp(9));
        item.setBackground(touchSurface(SURFACE, LINE, 10));
        ImageView preview = previewImage(templateId, clock, sculpted, dp(128));
        item.addView(preview, fillWrap());
        TextView name = label(title, 14, INK, null);
        name.setPadding(0, dp(7), 0, dp(1));
        item.addView(name, fillWrap());
        item.addView(label(subtitle + " · customize before adding", 11.5f, MUTED, null), fillWrap());
        item.setContentDescription("Customize default " + title.toLowerCase(Locale.ROOT));
        TouchFeedback.onClick(item, view -> showWidgetTemplateSettings(templateId, clock, sculpted, title));
        LinearLayout.LayoutParams card = fillWrap();
        card.bottomMargin = dp(8);
        controls.addView(item, card);
    }

    private int addWidgetSection(LinearLayout controls, String title, Class<?> provider, boolean clock) {
        int[] ids = AppWidgetManager.getInstance(this).getAppWidgetIds(new ComponentName(this, provider));
        if (ids.length == 0) return 0;
        for (int id : ids) {
            LinearLayout item = column();
            item.setPadding(dp(10), dp(8), dp(10), dp(9));
            item.setBackground(touchSurface(SURFACE, LINE, 10));
            WeatherData.City widgetCity = clock ? data.clockCity(id) : data.widgetCity(id);
            ImageView preview = previewImage(id, clock, provider == TileClock.class, dp(128));
            item.addView(preview, fillWrap());
            TextView name = label(title, 14, INK, null);
            name.setPadding(0, dp(7), 0, dp(2));
            item.addView(name, fillWrap());
            item.addView(label(widgetCity.name(), 11.5f, MUTED, null), fillWrap());
            item.setContentDescription("Customize " + title.toLowerCase(Locale.ROOT) + " for " + widgetCity.name());
            TouchFeedback.onClick(item, view -> showWidgetSettings(id));
            LinearLayout.LayoutParams card = fillWrap();
            card.bottomMargin = dp(9);
            controls.addView(item, card);
        }
        return ids.length;
    }

    private void showWidgetSettings(int id) {
        showWidgetSettings(id, false);
    }

    private void showWidgetSettings(int id, boolean configurationFlow) {
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        android.appwidget.AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
        if (info == null) return;
        boolean clock = !info.provider.getClassName().equals(WeatherWidget.class.getName());
        boolean sculpted = info.provider.getClassName().equals(TileClock.class.getName());
        showWidgetEditor(id, clock, sculpted, clock ? sculpted ? "Sculpt clock" : "Panel clock" : "Weather display",
                configurationFlow, false);
    }

    private void showWidgetTemplateSettings(int templateId, boolean clock, boolean sculpted, String title) {
        showWidgetEditor(templateId, clock, sculpted, title, false, true);
    }

    private void showWidgetEditor(int id, boolean clock, boolean sculpted, String title,
            boolean configurationFlow, boolean template) {
        BottomSheet sheet = new BottomSheet(this, template ? title + " defaults" : clock ? "Clock widget" : "Weather widget", PAPER, INK, LINE, MEDIUM);
        sheet.fixedContentHeight(.54f);
        LinearLayout content = column();
        sheet.body.addView(content, fillWrap());
        if (template) {
            TextView defaultsHint = label("Live preview · saved as the starting style for new widgets", 11.5f, MUTED, null);
            defaultsHint.setPadding(0, 0, 0, dp(5));
            content.addView(defaultsHint, fillWrap());
        }
        ImageView preview = previewImage(id, clock, sculpted, dp(154));
        TextView previewLabel = section("LIVE PREVIEW");
        previewLabel.setPadding(0, dp(2), 0, dp(5));
        content.addView(previewLabel, fillWrap());
        content.addView(preview, fillWrap());
        LinearLayout controls = column();
        content.addView(controls, fillWrap());
        if (configurationFlow) {
            sheet.doneAction = () -> {
                if (clock) WeatherClock.updateAll(this, false);
                else WeatherWidget.render(this, id);
                setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
                finish();
            };
            sheet.cancelAction = () -> {
                setResult(RESULT_CANCELED);
                finish();
            };
        }
        populateWidgetSettings(id, clock, sculpted, controls, preview, template);
        sheet.open();
    }

    private ImageView previewImage(int id, boolean clock, boolean sculpted, int height) {
        ImageView image = new ImageView(this);
        image.setAdjustViewBounds(false);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackground(surface(0xFFF4F2EC, Color.TRANSPARENT, 7));
        image.setPadding(dp(4), dp(4), dp(4), dp(4));
        image.setImageBitmap(widgetPreview(id, clock, sculpted));
        image.setContentDescription((clock ? sculpted ? "Sculpt clock" : "Panel clock" : "Weather display") + " preview");
        image.setLayoutParams(new LinearLayout.LayoutParams(-1, height));
        return image;
    }

    private Bitmap widgetPreview(int id, boolean clock, boolean sculpted) {
        return new WidgetPreviewRenderer(this, data).bitmap(id, clock, sculpted);
    }

    private void populateWidgetSettings(int id, boolean clock, boolean sculpted, LinearLayout controls,
            ImageView preview, boolean template) {
        controls.removeAllViews();
        preview.setImageBitmap(widgetPreview(id, clock, sculpted));
        Runnable changed = () -> {
            if (!template) {
                if (clock) WeatherClock.updateAll(this, false);
                else WeatherWidget.render(this, id);
            }
            populateWidgetSettings(id, clock, sculpted, controls, preview, template);
        };
        if (clock) {
            populateClockWidgetSettings(id, sculpted, controls, changed);
            return;
        }
        WeatherData.Display display = data.display(id);
        controls.addView(section("APPEARANCE"), fillWrap());
        WeatherData.Face[] faces = WeatherData.Face.values();
        String[] faceNames = new String[faces.length];
        for (int i = 0; i < faces.length; i++) faceNames[i] = faces[i].label;
        controls.addView(segments(faceNames, display.face().ordinal(), index -> {
            data.setWidgetFace(id, faces[index]);
            changed.run();
        }), fillWrap());
        if (display.face() == WeatherData.Face.COMPACT) {
            controls.addView(switchRow("Show city and condition", "Add a short location line below the temperature.",
                    display.compactDetails(), (button, value) -> {
                        data.setWidgetCompactDetails(id, value);
                        changed.run();
                    }), fillWrap());
        }
        controls.addView(section("COLORS"), fillWrap());
        for (WeatherData.ColorPart part : WeatherData.ColorPart.values()) {
            if (part == WeatherData.ColorPart.TEMPERATURE && display.face() != WeatherData.Face.COMPACT) continue;
            controls.addView(widgetColorRow(part.label, display.color(part), part.defaultFor(display.face()),
                    value -> data.setWidgetColor(id, part, value), changed), fillWrap());
            rule(controls, 0, 0);
        }
        controls.addView(section("TEMPERATURE"), fillWrap());
        controls.addView(previewChoices(
                new View[]{unitPreview("°C"), unitPreview("°F")},
                new String[]{"Celsius", "Fahrenheit"}, display.fahrenheit() ? 1 : 0, index -> {
            data.setWidgetFahrenheit(id, index == 1);
            changed.run();
        }), fillWrap());
        controls.addView(section("RESET"), fillWrap());
        TextView reset = label("Use app defaults", 14, INK, null);
        reset.setGravity(Gravity.CENTER_VERTICAL);
        reset.setMinimumHeight(dp(44));
        TouchFeedback.onClick(reset, view -> {
            data.resetWidgetDisplay(id);
            changed.run();
        });
        controls.addView(reset, fillWrap());
        controls.addView(section("EXPERIMENTAL"), fillWrap());
        controls.addView(label("Tap action", 13, INK, null), fillWrap());
        controls.addView(actionChoices(explorer ? "Next weather" : "Next city", display.tapAction().ordinal(), index -> {
            data.setWidgetTapAction(id, WeatherData.TapAction.values()[index]);
            changed.run();
        }), fillWrap());
        controls.addView(switchRow("Idle animation", "Let the display move while it rests.", display.experimental(),
                (button, value) -> {
                    data.setWidgetExperimental(id, value);
                    changed.run();
                }), fillWrap());
    }

    private void populateClockWidgetSettings(int id, boolean sculpted, LinearLayout controls, Runnable changed) {
        controls.addView(section("STYLE"), fillWrap());
        controls.addView(label(sculpted ? "Sculpt clock" : "Panel clock", 14, INK, null), fillWrap());
        TextView styleHint = label("The shape comes from the widget you added.", 11.5f, MUTED, null);
        styleHint.setPadding(0, dp(3), 0, dp(7));
        controls.addView(styleHint, fillWrap());
        controls.addView(section("COLORS"), fillWrap());
        controls.addView(switchRow("Match weather colors", "Adapt the clock palette to current conditions.",
                data.autoClockColors(id, sculpted), (button, value) -> {
                    data.setAutoClockColors(id, value);
                    changed.run();
                }), fillWrap());
        if (!data.autoClockColors(id, sculpted)) {
            for (WeatherData.ClockInk part : WeatherData.ClockInk.values()) {
                controls.addView(widgetColorRow(part.label, data.clockColor(id, sculpted, part), part.base,
                        value -> data.setClockColor(id, part, value), changed), fillWrap());
                rule(controls, 0, 0);
            }
        }
        controls.addView(section("DETAILS"), fillWrap());
        controls.addView(switchRow("Humidity and wind", "Show current conditions under the clock.",
                data.clockMetrics(id, sculpted), (button, value) -> {
                    data.setClockMetrics(id, value);
                    changed.run();
                }), fillWrap());
        controls.addView(section("DIGITS"), fillWrap());
        controls.addView(segments(new String[]{"System", "Angular"}, data.angularClock(id) ? 1 : 0, index -> {
            data.setAngularClock(id, index == 1);
            changed.run();
        }), fillWrap());
        controls.addView(section("RESET"), fillWrap());
        TextView reset = label("Use app defaults", 14, INK, null);
        reset.setGravity(Gravity.CENTER_VERTICAL);
        reset.setMinimumHeight(dp(44));
        TouchFeedback.onClick(reset, view -> {
            data.resetClockSettings(id);
            data.resetWidgetDisplay(id);
            changed.run();
        });
        controls.addView(reset, fillWrap());
        controls.addView(section("EXPERIMENTAL"), fillWrap());
        controls.addView(label("Tap action", 13, INK, null), fillWrap());
        controls.addView(actionChoices(explorer ? "Next weather" : "Next city",
                data.display(id).tapAction().ordinal(), index -> {
                    data.setWidgetTapAction(id, WeatherData.TapAction.values()[index]);
                    changed.run();
                }), fillWrap());
    }

    private LinearLayout widgetColorRow(String title, int value, int defaultColor,
            java.util.function.IntConsumer save, Runnable afterChange) {
        LinearLayout item = row();
        item.setMinimumHeight(dp(48));
        item.setPadding(0, 0, dp(3), 0);
        item.setBackground(touchSurface(Color.TRANSPARENT, Color.TRANSPARENT, 7));
        item.addView(label(title, 14, INK, null), weighted(1));
        item.addView(label(hex(value), 11, MUTED, MONO));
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
        text.addView(label(title, 14, INK, null));
        TextView hint = label(caption, 11.5f, MUTED, null);
        hint.setPadding(0, dp(3), dp(10), 0);
        text.addView(hint);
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

    private void applyLauncherIcon(boolean black) {
        android.content.pm.PackageManager manager = getPackageManager();
        ComponentName light = new ComponentName(this, getPackageName() + ".LauncherLight");
        ComponentName dark = new ComponentName(this, getPackageName() + ".LauncherBlack");
        ComponentName enable = black ? dark : light;
        ComponentName disable = black ? light : dark;
        if (manager.getComponentEnabledSetting(enable)
                != android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
            manager.setComponentEnabledSetting(enable,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    android.content.pm.PackageManager.DONT_KILL_APP);
        }
        if (manager.getComponentEnabledSetting(disable)
                != android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
            manager.setComponentEnabledSetting(disable,
                    android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    android.content.pm.PackageManager.DONT_KILL_APP);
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
        LinearLayout group = row();
        group.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            LinearLayout tile = column();
            tile.setGravity(Gravity.CENTER);
            tile.setMinimumHeight(dp(78));
            View preview = previews[i];
            preview.setAlpha(1f);
            float restingScale = i == selected ? 1.18f : 1f;
            preview.setScaleX(restingScale);
            preview.setScaleY(restingScale);
            if (preview instanceof TextView symbol)
                symbol.setTextColor(i == selected ? dashboard.currentPalette().accent() : INK);
            LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(dp(62), dp(62));
            tile.addView(preview, previewParams);
            tile.setSelected(i == selected);
            tile.setFocusable(true);
            tile.setContentDescription(labels[i] + (i == selected ? ", selected" : ""));
            TouchFeedback.onClick(tile, view -> {
                preview.animate().cancel();
                preview.setScaleX(restingScale);
                preview.setScaleY(restingScale);
                preview.animate().scaleX(1.25f).scaleY(1.25f).setDuration(110)
                        .withEndAction(() -> listener.select(index)).start();
            });
            LinearLayout.LayoutParams tileParams = weighted(1);
            if (i > 0) tileParams.leftMargin = dp(8);
            group.addView(tile, tileParams);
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

    private View launcherPreview(int icon, int background, String description) {
        ImageView preview = new ImageView(this);
        preview.setImageResource(icon);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackground(surface(background, Color.TRANSPARENT, 17));
        preview.setClipToOutline(true);
        preview.setPadding(dp(2), dp(2), dp(2), dp(2));
        preview.setContentDescription(description);
        return preview;
    }

    private LinearLayout actionChoices(String nextLabel, int selected, SelectOption listener) {
        String[] glyphs = {"→", "↻"};
        String[] labels = {nextLabel, "Refresh"};
        LinearLayout group = row();
        group.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            LinearLayout choice = column();
            choice.setGravity(Gravity.CENTER);
            choice.setMinimumHeight(dp(48));
            int color = i == selected ? INK : MUTED;
            TextView glyph = label(glyphs[i], 21, i == selected ? RUST : MUTED,
                    Typeface.create("sans-serif", Typeface.BOLD));
            glyph.setGravity(Gravity.CENTER);
            choice.addView(glyph, new LinearLayout.LayoutParams(-1, dp(25)));
            TextView caption = label(labels[i], 11.5f, color, null);
            caption.setGravity(Gravity.CENTER);
            choice.addView(caption, new LinearLayout.LayoutParams(-1, dp(17)));
            choice.setFocusable(true);
            choice.setContentDescription(labels[i] + (i == selected ? ", selected" : ""));
            TouchFeedback.onClick(choice, view -> listener.select(index));
            LinearLayout.LayoutParams params = weighted(1);
            if (i > 0) params.leftMargin = dp(8);
            group.addView(choice, params);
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
