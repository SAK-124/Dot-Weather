package com.dotweather.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/** Main-thread lifecycle wrapper for independent city-scoped data lookups. */
final class CityDataLoader<T> {
    private static final long REUSE_FOR_MS = 15_000L;

    private final Context applicationContext;
    private final Executor executor;
    private final BiFunction<Context, WeatherData.City, T> request;
    private final Consumer<T> answer;
    private final Handler main = new Handler(Looper.getMainLooper());
    private long generation;
    private long inFlightCityId;
    private boolean inFlight;
    private long lastCityId;
    private long lastCompletedAt;
    private T lastResult;

    CityDataLoader(Context context, Executor executor,
                   BiFunction<Context, WeatherData.City, T> request, Consumer<T> answer) {
        Context app = Objects.requireNonNull(context, "context").getApplicationContext();
        if (app == null) throw new IllegalArgumentException("Application context is required");
        this.applicationContext = app;
        this.executor = Objects.requireNonNull(executor, "executor");
        this.request = Objects.requireNonNull(request, "request");
        this.answer = Objects.requireNonNull(answer, "answer");
    }

    void load(WeatherData.City city) {
        if (city == null) return;
        long cityId = city.id();
        if (inFlight && inFlightCityId == cityId) return;
        long token = ++generation;
        inFlight = false;
        if (lastCompletedAt > 0 && lastCityId == cityId
                && SystemClock.elapsedRealtime() - lastCompletedAt < REUSE_FOR_MS) {
            main.post(() -> { if (generation == token) answer.accept(lastResult); });
            return;
        }
        inFlight = true;
        inFlightCityId = cityId;
        try {
            executor.execute(() -> {
                T result = null;
                try { result = request.apply(applicationContext, city); }
                catch (RuntimeException ignored) { /* Treat a failed independent source as unavailable. */ }
                T loaded = result;
                main.post(() -> {
                    if (generation != token || !inFlight || inFlightCityId != cityId) return;
                    inFlight = false;
                    if (loaded != null) {
                        lastCityId = cityId;
                        lastResult = loaded;
                        lastCompletedAt = SystemClock.elapsedRealtime();
                    }
                    answer.accept(loaded);
                });
            });
        } catch (RuntimeException rejected) {
            if (generation == token) inFlight = false;
            throw rejected;
        }
    }

    void cancel() {
        generation++;
        inFlight = false;
    }
}
