# Changelog

## v0.3.4

- Air Quality now shows the current US AQI, PM2.5, PM10, and a 24-hour outlook. The particle animation responds to the reading.
- In Explorer Mode, tap the Air Quality key to preview each level. Weather previews also mark conditions with animated art.
- Updated the partly cloudy, overcast, and snow art. The forecast page follows the hour you select, and the dots shuffle when the weather changes.

## v0.3.3

### App and hourly forecast

- Fixed a Settings crash on Android 8.0 and 8.1.
- The hourly chart keeps tracking your finger while weather colors blend over 160 ms.
- The app icon picker offers Light and Dark. Existing Circle selections migrate to the corresponding default icon shape.

### Home-screen widgets

- Add Sculpt, Panel, or the legacy weather card directly from the launcher. Edit styles in **Settings → Widgets**.
- Sculpt and Panel keep the system clock inside the artwork when the launcher resizes the widget.
- Choosing **Angular** under **Clock digits** opens Android's **Alarms & reminders** settings when permission is required. Until access is granted, the widgets display the system clock.
- Widget rendering uses a shared bitmap budget and can fall back to a static face if Android rejects an animated update.

### Weather refresh

- Manual refreshes reuse the last complete forecast for 15 minutes. Automatic refreshes continue to use a 25-minute freshness window.
- Incomplete Open-Meteo responses preserve the last usable forecast.
