# Changelog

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
