# Dot Weather

Dot Weather is an open-source Android weather app inspired by Nothing’s dot-matrix design. It pairs big type with weather art that changes with the sky.

**Dot Weather is still in beta.** Features and designs may change. Feedback and [bug reports](https://github.com/SAK-124/Dot-Weather/issues) are welcome.

**[Download Dot Weather for Android](https://github.com/SAK-124/Dot-Weather/releases/latest)** · Android 8.0 or newer

<p>
  <img src="docs/screenshots/weather.png" width="245" alt="Weather overview with a yellow theme, a dotted sun, and a five-day forecast">
  <img src="docs/screenshots/forecast.png" width="245" alt="Hourly forecast with a temperature graph, sunrise and sunset times, and partly cloudy art">
  <img src="docs/screenshots/air-quality.png" width="245" alt="Air quality panel with a sphere of particles, AQI, PM2.5, PM10, and the 24-hour chart">
</p>

## Forecast and air quality

- See the current weather, feels-like temperature, and five-day forecast at a glance.
- Swipe left for the hourly forecast. Pick an hour to see its weather art, temperature, and wind.
- Scroll to **Air Quality** for the current US AQI, particulate readings, and the next 24 hours. The sphere’s colored dots reflect the reading.

## Weather art

<p>
  <img src="docs/screenshots/art-night.png" width="177" alt="Partly cloudy night with a dotted crescent moon and cloud">
  <img src="docs/screenshots/art-drizzle.png" width="177" alt="A dotted drizzle cloud on a deep blue background">
  <img src="docs/screenshots/art-snow.png" width="177" alt="A cloud and three dotted snowflakes on a lavender background">
  <img src="docs/screenshots/art-storm.png" width="177" alt="A dotted thundercloud with a yellow lightning bolt on a purple background">
</p>

Turn on Explorer Mode under **Settings → App → Experimental** to try different weather conditions and see which ones have animated art. In the Air Quality panel, tap the key to preview the six AQI levels.

## Home-screen widgets

<p>
  <img src="docs/screenshots/home-widgets.png" width="285" alt="Sculpt and Panel clock widgets showing clear skies on an Android home screen">
  <img src="docs/screenshots/widgets.png" width="285" alt="Widget settings showing the Sculpt and Panel previews and the original Glass weather card">
</p>

**Sculpt** and **Panel** show the local time and weather in two shapes. Add either from the Android widget picker and customize it under **Settings → Widgets**. Changes apply to every widget using that style.

Dot Weather started with the original weather card. Its **Glass**, **Solid**, and **Compact** styles are under **Settings → Widgets → Legacy**.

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

[SAK-124](https://github.com/SAK-124) created and maintains Dot Weather. Pull requests are welcome. For a bug report, include your Android version, Dot Weather version, and the steps to reproduce it.

## License

The Apache License 2.0 applies to Dot Weather's original code and artwork in this repository, including the source released as v0.3. See [LICENSE](LICENSE) for the license text and [NOTICE](NOTICE) for the project and design credit.

When distributing Dot Weather or a modified version, include a copy of LICENSE, mark modified files, retain applicable copyright and attribution notices, and carry forward applicable credit from NOTICE. See Section 4 of the Apache License for the full redistribution requirements.

The project license does not cover third-party materials included in the repository, such as the Gradle wrapper, or weather data obtained from Open-Meteo. Those materials remain subject to their own licenses and terms.
