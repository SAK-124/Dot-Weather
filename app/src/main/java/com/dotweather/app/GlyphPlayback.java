package com.dotweather.app;

import android.os.SystemClock;

final class GlyphPlayback {
    static final long CHANGE_MS = 960;
    static final long LOOP_MS = 1920;
    final DotGlyph.Icon icon;
    final long started;
    final boolean experimental;
    final boolean poster;
    final boolean scattering;
    private final PixelShift shift;
    private final GlyphPlayback leadIn;
    private final PixelShift drift;

    private GlyphPlayback(DotGlyph.Icon icon, boolean experimental, boolean scattering, boolean poster,
            long started, PixelShift shift, GlyphPlayback leadIn) {
        this.icon = icon;
        this.experimental = experimental;
        this.scattering = scattering;
        this.poster = poster;
        this.started = started;
        this.shift = shift;
        drift = scattering ? PixelShift.drift(shift.at(1)) : null;
        this.leadIn = leadIn;
    }

    static GlyphPlayback idle(DotGlyph.Icon icon, boolean experimental) {
        return idle(icon, experimental, false);
    }

    static GlyphPlayback idle(DotGlyph.Icon icon, boolean experimental, boolean poster) {
        return new GlyphPlayback(icon, experimental, false, poster, SystemClock.uptimeMillis(), null, null);
    }

    GlyphPlayback scatter() {
        return scatterFrom(at(SystemClock.uptimeMillis()));
    }

    GlyphPlayback scatterFrom(MatrixFrame visible) {
        PixelShift spread = PixelShift.scatter(visible);
        return new GlyphPlayback(icon, experimental, true, poster, SystemClock.uptimeMillis(), spread, null);
    }

    GlyphPlayback change(DotGlyph.Icon target, boolean idleMotion) {
        return routeTo(target, idleMotion, false);
    }

    GlyphPlayback reform(DotGlyph.Icon target, boolean idleMotion) {
        return routeTo(target, idleMotion, true);
    }

    private GlyphPlayback routeTo(DotGlyph.Icon target, boolean idleMotion, boolean finishScatter) {
        long now = SystemClock.uptimeMillis();
        long start = finishScatter && scattering ? Math.max(now, started + CHANGE_MS) : now;
        MatrixFrame dest = idleFrame(target, 0, idleMotion);
        PixelShift move = finishScatter ? PixelShift.morph(at(start), dest) : PixelShift.shuffle(at(start), dest);
        return new GlyphPlayback(target, idleMotion, false, poster, start, move, start > now ? this : null);
    }

    GlyphPlayback fromVisible(MatrixFrame visible, DotGlyph.Icon target, boolean active) {
        PixelShift route=PixelShift.shuffle(visible,idleFrame(target,0,active));
        return new GlyphPlayback(target,active,false,poster,SystemClock.uptimeMillis(),route,null);
    }

    private GlyphPlayback(GlyphPlayback original, long time) {
        icon = original.icon;
        experimental = original.experimental;
        scattering = original.scattering;
        poster = original.poster;
        shift = original.shift;
        drift = original.drift;
        leadIn = original.leadIn;
        started = time;
    }

    GlyphPlayback startAt(long time) { return new GlyphPlayback(this, time); }

    boolean movingAt(long time) {
        return scattering || (shift != null && time < started + CHANGE_MS)
                || (!scattering && experimental && (poster ? PosterGlyph.animated(icon) : IdleMotion.animated(icon)));
    }

    MatrixFrame at(long time) {
        if (leadIn != null && time < started) return leadIn.at(time);
        long elapsed = Math.max(0, time - started);
        if (scattering && elapsed >= CHANGE_MS) return drift.at(((elapsed - CHANGE_MS) % LOOP_MS) / (float) LOOP_MS);
        if (shift != null && elapsed < CHANGE_MS)
            return shift.at(elapsed / (float) CHANGE_MS);
        return idleFrame(icon, shift == null ? elapsed : elapsed - CHANGE_MS, experimental);
    }

    private MatrixFrame idleFrame(DotGlyph.Icon sky, long elapsed, boolean active) {
        if (poster) return PosterGlyph.at(sky, elapsed, active);
        return active ? IdleMotion.at(sky, elapsed) : sky.rest;
    }
}
