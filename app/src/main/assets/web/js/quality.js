/**
 * When the page may change the phone's picture quality by itself (Auto), and what a page that has just opened asks for.
 *
 * The browser and the recording share one picture, and a change counts from the next take, so Low also makes the saved
 * films small. Auto therefore counts only a picture that ran well and then stopped, never one that is still starting
 * (12-23: a few short takes in a row on a Note 9 turned it Low, and nothing turned it back).
 */
class AutoQuality {
    constructor(mode) {
        this.choose(['LOW', 'HIGH'].includes(mode) ? mode : 'auto');
        this.agreed = false;
        this.since = 0;     // the picture runs without a break since then; 0 while it does not
    }

    choose(mode) {
        this.mode = mode;
        this.lowered = false;
        this.stalls = [];
        this.last = 0;
        this.agreed = true; // the tap itself tells the phone
    }

    /** What the phone should be set to for what is chosen here. */
    wanted() {
        return this.mode === 'auto' ? (this.lowered ? 'LOW' : 'HIGH') : this.mode;
    }

    /** Whether a take is showing now. */
    running(on, now) {
        this.since = on ? this.since || now : 0;
    }

    /** The picture stopped to wait for more. */
    stalled(now) {
        if (!this.since || now - this.since < AutoQuality.SETTLE_MS) return;
        this.stalls.push(now);
        this.last = now;
    }

    /** What to tell the phone now, or null. A page that has just opened puts right what an earlier one left behind. */
    step(now, phone) {
        if (!this.agreed && !phone.isRecording && !(phone.activeConnections > 1)) {
            this.agreed = true;
            if (phone.quality && phone.quality !== this.wanted()) return this.wanted();
        }
        if (this.mode !== 'auto') return null;
        this.stalls = this.stalls.filter((t) => now - t < AutoQuality.WITHIN_MS);
        if (!this.lowered && this.stalls.length >= AutoQuality.STALLS) { this.lowered = true; return 'LOW'; }
        if (this.lowered && now - this.last > AutoQuality.CALM_MS) { this.lowered = false; return 'HIGH'; }
        return null;
    }
}
AutoQuality.SETTLE_MS = 8000;
AutoQuality.WITHIN_MS = 60000;
AutoQuality.STALLS = 3;
AutoQuality.CALM_MS = 120000;
if (typeof module !== 'undefined') module.exports = AutoQuality;
