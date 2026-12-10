/**
 * Joybot's warnings: is storage filling fast, is the battery dropping fast. Pure functions (no page access) so
 * tools/remote-page-tests can run them in node. A sample is {t: milliseconds, v: number}.
 */
(function (root) {
    'use strict';

    /** Parse "42% (21.0/50.0 GB)" into {percent, usedGb, totalGb}, or null. */
    function parseUsage(text) {
        const m = /(\d+)%\s*\(\s*([\d.]+)\s*\/\s*([\d.]+)\s*GB\)/.exec(String(text || ''));
        return m ? { percent: +m[1], usedGb: +m[2], totalGb: +m[3] } : null;
    }

    /**
     * Minutes until {@code limit} is reached when the samples keep going at their average rate, or null when
     * there is too little to say (under 3 samples or 60 s), the value is not moving toward the limit, or it
     * would take longer than {@code horizonMin}.
     */
    function minutesToLimit(samples, limit, horizonMin) {
        if (!samples || samples.length < 3) return null;
        const a = samples[0], b = samples[samples.length - 1];
        const dtMin = (b.t - a.t) / 60000;
        if (dtMin < 1) return null;
        const rate = (b.v - a.v) / dtMin; // per minute
        const toGo = limit - b.v;
        if (rate === 0 || (toGo > 0) !== (rate > 0) || toGo === 0) return toGo === 0 ? 0 : null;
        const minutes = toGo / rate;
        return minutes <= horizonMin ? Math.max(0, Math.round(minutes)) : null;
    }

    /** Storage used in GB heading for the total: warn under 30 minutes. */
    function storageMinutes(samples, totalGb) {
        return minutesToLimit(samples, totalGb, 30);
    }

    /** Battery percent heading for 0 while not charging: warn under 45 minutes. */
    function batteryMinutes(samples) {
        return minutesToLimit(samples, 0, 45);
    }

    const api = { parseUsage, minutesToLimit, storageMinutes, batteryMinutes };
    if (typeof module !== 'undefined' && module.exports) module.exports = api;
    else root.Trend = api;
})(typeof window !== 'undefined' ? window : this);
