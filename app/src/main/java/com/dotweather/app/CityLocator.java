package com.dotweather.app;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** One foreground, coarse fix. Listeners are removed on delivery, timeout or sheet dismissal. */
final class CityLocator implements LocationListener {
    private final LocationManager manager;
    private final Consumer<Location> answer;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout = () -> finish(null);
    private boolean active;

    CityLocator(Context context, Consumer<Location> answer) {
        manager = context.getSystemService(LocationManager.class);
        this.answer = answer;
    }

    @android.annotation.SuppressLint("MissingPermission") // The find button checks foreground coarse permission.
    void start() {
        active = true;
        Location best = null;
        boolean listening = false;
        if (manager != null) for (String provider : new String[]{"fused", LocationManager.NETWORK_PROVIDER}) {
            try {
                if (!manager.isProviderEnabled(provider)) continue;
                Location cached = manager.getLastKnownLocation(provider);
                if (cached != null && SystemClock.elapsedRealtimeNanos() - cached.getElapsedRealtimeNanos() < 300_000_000_000L
                        && (best == null || cached.getElapsedRealtimeNanos() > best.getElapsedRealtimeNanos())) best = cached;
                manager.requestLocationUpdates(provider, 0, 0, this, Looper.getMainLooper());
                listening = true;
            } catch (IllegalArgumentException | SecurityException unavailable) {
                // Older devices can expose just one provider to coarse-location clients.
            }
        }
        if (best != null || !listening) finish(best);
        else main.postDelayed(timeout, 12000);
    }

    @Override public void onLocationChanged(Location location) { finish(location); }
    @Override public void onStatusChanged(String p, int s, Bundle extras) {}
    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {}

    private void finish(Location location) {
        if (!active) return;
        cancel();
        answer.accept(location);
    }

    void cancel() {
        active = false;
        main.removeCallbacks(timeout);
        if (manager != null) manager.removeUpdates(this);
    }

    static WeatherData.City city(Context context, Location location, boolean resolveName) {
        long lat = Math.round(location.getLatitude() * 100), lon = Math.round(location.getLongitude() * 100);
        long id = -2 - ((lat + 9000) * 36001 + lon + 18000);
        String name = "Current location";
        String region = String.format(Locale.ROOT, "%.2f°, %.2f°", lat/100d, lon/100d);
        String countryCode = "";
        if (resolveName && Geocoder.isPresent()) {
            try {
                List<Address> found = new Geocoder(context).getFromLocation(lat/100d, lon/100d, 1);
                if (found != null && !found.isEmpty()) {
                    Address a = found.get(0);
                    String locality = a.getLocality() != null ? a.getLocality() : a.getSubAdminArea();
                    if (locality != null && !locality.trim().isEmpty()) name = locality;
                    if (a.getCountryName() != null) region = a.getCountryName();
                    if (a.getCountryCode() != null) countryCode = a.getCountryCode();
                }
            } catch (IOException | IllegalArgumentException unavailable) {
                // The coordinates can still be selected without a geocoder.
            }
        }
        return new WeatherData.City(id, name, region, lat/100d, lon/100d, countryCode);
    }
}
