# Dot Weather

Dot Weather is a playful, bold Android weather app inspired by Nothing’s dot-matrix design. The dots move, the colors change with the weather, and the temperature is big enough to read at a glance.

**[Download Dot Weather for Android](https://github.com/SAK-124/Dot-Weather/releases/latest)** · Android 8.0 or newer

<p>
  <img src="docs/screenshots/weather.png" width="245" alt="Dot Weather dashboard with animated drizzle drawn in dots">
  <img src="docs/screenshots/forecast.png" width="245" alt="Forecast details with a temperature chart and hourly weather">
  <img src="docs/screenshots/widgets.png" width="245" alt="Widget settings with previews of the Sculpt and Panel clocks">
</p>

Swipe over for the hourly forecast, or turn on Explorer mode to try any weather condition. The Sculpt and Panel clocks bring the same style to your home screen. Edit a style once to update all widgets that use it.

The original Glass, Solid, and Compact cards live under **Settings → Widgets → Legacy**. Dot Weather started with that widget.

## Build from source

See the [changelog](CHANGELOG.md) for version highlights and [GitHub Releases](https://github.com/SAK-124/Dot-Weather/releases) for APKs and source archives.

Use JDK 17 and Android SDK 36, then run:

```sh
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Weather data

Weather forecasts, including hourly precipitation chances and daily precipitation totals, use [Open-Meteo's free API for non-commercial use](https://open-meteo.com/), which helps keep Dot Weather free. The app sends the selected city's coordinates to its forecast API. City searches are sent to its geocoding API. If you choose “Find my city,” the app uses your approximate location to select coordinates for the forecast.

The air quality forecast uses [CAMS ENSEMBLE](https://atmosphere.copernicus.eu/) data through [Open-Meteo's Air Quality API](https://open-meteo.com/en/docs/air-quality-api). The app requests air quality for the selected city and saves the response on the device for an hour.

See Open-Meteo's [API terms](https://open-meteo.com/en/terms) and [data license](https://open-meteo.com/en/license).

## Contributing

[SAK-124](https://github.com/SAK-124) created and maintains Dot Weather. Pull requests are welcome.

## License

The Apache License 2.0 applies to Dot Weather's original code and artwork in this repository, including the source released as v0.3. See [LICENSE](LICENSE) for the license text and [NOTICE](NOTICE) for the project and design credit.

When distributing Dot Weather or a modified version, include a copy of LICENSE, mark modified files, retain applicable copyright and attribution notices, and carry forward applicable credit from NOTICE. See Section 4 of the Apache License for the full redistribution requirements.

The project license does not cover third-party materials included in the repository, such as the Gradle wrapper, or weather data obtained from Open-Meteo. Those materials remain subject to their own licenses and terms.
