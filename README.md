# Dot Weather

Dot Weather is an Android weather app with a forecast dashboard, city search, and home screen weather and clock widgets.

Dot Weather was created by [SAK-124](https://github.com/SAK-124), who decides what gets merged into this repository. Pull requests are welcome.

Current release: [v0.3](https://github.com/SAK-124/Dot-Weather/releases/tag/v0.3).

This release contains source code. Build the app locally using the steps below.

## Code overview

- `MainActivity` and `BottomSheet` handle the app screen and its sheets.
- `OpenMeteoApi` requests forecasts and city search results; `WeatherData` stores and manages weather data.
- `WeatherWidget`, `WeatherClock`, and `TileClock` provide the home screen weather and clock widgets.

## Build

Use JDK 17 and Android SDK 36, then run:

```sh
./gradlew assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Weather data

We use [Open-Meteo's free API](https://open-meteo.com/) for non-commercial use to keep Dot Weather free. The app sends the selected city's coordinates to its forecast API. City searches are sent to its geocoding API. If you choose “Find my city,” the app uses your approximate location to select coordinates for the forecast.

The API has usage limits. See Open-Meteo's [terms](https://open-meteo.com/en/terms). Weather data attribution is provided in the app; Open-Meteo describes the data license and attribution requirements on its [license page](https://open-meteo.com/en/license).

## License

The Apache License 2.0 applies to Dot Weather's original code and artwork in this repository, including the source released as v0.3. See [LICENSE](LICENSE) for the license text and [NOTICE](NOTICE) for the project and design credit.

When distributing Dot Weather or a modified version, include a copy of LICENSE, mark modified files, retain applicable copyright and attribution notices, and carry forward applicable credit from NOTICE. See Section 4 of the Apache License for the full redistribution requirements.

The project license does not cover third-party materials included in the repository, such as the Gradle wrapper, or weather data obtained from Open-Meteo. Those materials remain subject to their own licenses and terms.
