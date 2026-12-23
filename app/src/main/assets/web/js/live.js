/**
 * The live picture (12-22): plays the phone's stream with the browser's own video support, so the page needs nothing
 * from the internet and works on a Wi-Fi that has none.
 *
 * The phone lists its newest short pieces at /live.m3u8. This reads that list, fetches what is new and hands it
 * to the browser. A new take on the phone (a new header in the list) starts the picture afresh. iPhones without
 * MediaSource play the list by themselves.
 *
 * A browser that was promised sound shows nothing until sound comes. A take whose microphone gives none (another app
 * holds it) is therefore opened as a silent film; when sound comes after all, the picture starts afresh with it.
 */
class LivePicture {
    /** @param {(state: string) => void} onState 'waiting', 'live' or 'unsupported' */
    constructor(url, video, onState) {
        this.url = url;
        this.video = video;
        this.onState = onState || (() => {});
        this.state = '';
        this.take = null;
        this.last = 0;
        this.running = false;
        this.hurryUntil = 0;
    }

    /** Record was pressed: what shows now is the take before, and the new one is looked for often. */
    hurry() {
        this.hurryUntil = Date.now() + LivePicture.HURRY_FOR_MS;
        this.say('waiting');
        if (this.running && !this.busy) { clearTimeout(this.timer); this.loop(); }
    }

    /** One answer that did not come is asked for again, and the picture plays on; the film itself going wrong is not. */
    static lost(e, missed) {
        return !(e instanceof TypeError) || missed >= LivePicture.MISSES;
    }

    /** How long until the next look: often while a picture is due, seldom while nothing is filmed. */
    static wait(state, hurried) {
        return state === 'live' ? LivePicture.LIVE_MS : hurried ? LivePicture.HURRY_MS : LivePicture.POLL_MS;
    }

    start() {
        if (this.running) return;
        this.running = true;
        this.native = !window.MediaSource && !!this.video.canPlayType('application/vnd.apple.mpegurl');
        this.loop();
    }

    stop() {
        this.running = false;
        clearTimeout(this.timer);
        this.drop();
    }

    say(state) {
        if (state !== this.state) { this.state = state; this.onState(state); }
    }

    async loop() {
        this.busy = true;
        try {
            await this.step();
            this.missed = 0;
        } catch (e) {
            this.missed = (this.missed || 0) + 1;
            if (LivePicture.lost(e, this.missed)) {
                this.drop(); // a broken piece or a lost connection: start again from the newest
                this.say('waiting');
            }
        }
        this.busy = false;
        if (this.running) this.timer = setTimeout(() => this.loop(), LivePicture.wait(this.state, Date.now() < this.hurryUntil));
    }

    async step() {
        const r = await fetch(this.url, { credentials: 'same-origin', cache: 'no-store' });
        if (!r.ok) { this.drop(); this.say('waiting'); return; }
        const list = LivePicture.readList(await r.text());
        if (!list.pieces.length) return;
        if (this.native) {
            if (this.take !== list.header) {
                this.take = list.header;
                this.video.src = this.url;
                this.video.play().catch(() => {});
            }
            this.say('live');
            return;
        }
        if (this.take !== list.header) {
            this.drop();
            const from = LivePicture.startAt(list.whole);
            if (from < 0) { this.say('waiting'); return; } // the phone has been asked for a whole picture
            const p = await fetch(list.pieces[from], { credentials: 'same-origin', cache: 'no-store' });
            if (!p.ok) return;
            const piece = new Uint8Array(await p.arrayBuffer());
            if (!await this.open(list.header, piece)) { this.say('unsupported'); return; }
            this.last = list.first + from - 1;
        }
        if (!this.buffer) return; // a format this browser cannot play
        for (let i = 0; i < list.pieces.length; i++) {
            const n = list.first + i;
            if (n <= this.last) continue;
            const p = await fetch(list.pieces[i], { credentials: 'same-origin', cache: 'no-store' });
            this.last = n;
            if (!p.ok) continue; // it left the list while we were asking; the next one follows
            const bytes = new Uint8Array(await p.arrayBuffer());
            if (this.changed(bytes)) { this.drop(); return; } // sound came or went: open again on the next look
            await this.append(LivePicture.without(bytes, this.deaf));
            this.follow();
            if (this.video.buffered.length) this.say('live');
        }
        await this.trim();
    }

    /** Open the browser's player for one take. False when this browser cannot play the phone's format. */
    async open(header, piece) {
        const r = await fetch(header, { credentials: 'same-origin', cache: 'no-store' });
        if (!r.ok) throw new Error('header');
        const whole = new Uint8Array(await r.arrayBuffer());
        this.tracks = LivePicture.soundTracks(whole);
        const sound = LivePicture.heard(piece, this.tracks);
        this.deaf = sound ? [] : this.tracks; // the sound tracks the browser is not told about
        this.odd = 0;
        const bytes = LivePicture.without(whole, this.deaf);
        const type = LivePicture.typeOf(whole, sound);
        this.take = header;
        if (!type || !MediaSource.isTypeSupported(type)) return false;
        const source = new MediaSource();
        this.source = source;
        this.rolling = false;
        this.video.autoplay = false; // follow() starts it
        this.objectUrl = URL.createObjectURL(source);
        this.video.src = this.objectUrl;
        await new Promise((ok) => source.addEventListener('sourceopen', ok, { once: true }));
        this.buffer = source.addSourceBuffer(type);
        await this.append(bytes);
        return true;
    }

    /** Some pieces in a row that do not fit how the film was opened: one alone may just be a late microphone. */
    changed(bytes) {
        if (!this.tracks.length) return false;
        const fits = LivePicture.heard(bytes, this.tracks) !== this.deaf.length > 0;
        this.odd = fits ? 0 : this.odd + 1;
        return this.odd >= LivePicture.ODD_PIECES;
    }

    append(bytes) {
        return this.whenDone((b) => b.appendBuffer(bytes));
    }

    whenDone(act) {
        const b = this.buffer;
        return new Promise((ok, no) => {
            if (!b) { no(new Error('closed')); return; }
            const done = () => { b.removeEventListener('updateend', done); b.removeEventListener('error', bad); ok(); };
            const bad = () => { b.removeEventListener('updateend', done); b.removeEventListener('error', bad); no(new Error('append')); };
            b.addEventListener('updateend', done);
            b.addEventListener('error', bad);
            try { act(b); } catch (e) { b.removeEventListener('updateend', done); b.removeEventListener('error', bad); no(e); }
        });
    }

    /** Keep the picture near now: begin at the first piece, step over a hole, and catch up after a long stall. */
    follow() {
        const v = this.video, b = v.buffered;
        const ranges = [];
        for (let i = 0; i < b.length; i++) ranges.push([b.start(i), b.end(i)]);
        const to = LivePicture.jumpTo(v.currentTime, ranges);
        if (to !== null) v.currentTime = to;
        // The first picture shows at once, and stands still until there is enough behind it to run without a stop.
        if (!this.rolling && ranges.length && ranges[ranges.length - 1][1] - v.currentTime < LivePicture.AHEAD_S) return;
        this.rolling = true;
        if (v.paused) v.play().catch(() => {});
    }

    /** Forget what was watched long ago, so an all-day stream does not fill the browser's memory. */
    async trim() {
        const b = this.buffer, keep = this.video.currentTime - LivePicture.KEEP_S;
        if (b && b.buffered.length && b.buffered.start(0) < keep - 10) await this.whenDone((x) => x.remove(0, keep));
    }

    drop() {
        if (this.take === null) return;
        this.take = null;
        this.last = 0;
        this.buffer = null;
        this.source = null;
        this.video.removeAttribute('src');
        this.video.load();
        if (this.objectUrl) { URL.revokeObjectURL(this.objectUrl); this.objectUrl = null; }
    }

    // ---- plain functions, tested without a browser ----

    /** The phone's list: the header's address, the first piece's number and the pieces' addresses. */
    static readList(text) {
        const out = { header: null, first: 0, pieces: [], whole: [] };
        let whole = false;
        text.split(/\r?\n/).forEach((line) => {
            let m;
            if ((m = /^#EXT-X-MEDIA-SEQUENCE:(\d+)/.exec(line))) out.first = Number(m[1]);
            else if ((m = /^#EXT-X-MAP:URI="([^"]+)"/.exec(line))) out.header = m[1];
            else if (line.startsWith('#EXT-X-JOY-WHOLE')) whole = true;
            else if (line && line[0] !== '#') { out.pieces.push(line.trim()); out.whole.push(whole); whole = false; }
        });
        return out;
    }

    /**
     * Which piece to begin with, or -1. A browser can only begin at a piece with a whole picture in it: the newest one
     * that leaves a little to play, else the newest there is.
     */
    static startAt(whole) {
        const enough = whole.lastIndexOf(true, whole.length - LivePicture.START_PIECES);
        return enough >= 0 && whole.length >= LivePicture.START_PIECES ? enough : whole.lastIndexOf(true);
    }

    /** Where to move the playhead, or null to leave it. `ranges` are the loaded stretches as [start, end]. */
    static jumpTo(now, ranges) {
        if (!ranges.length) return null;
        const end = ranges[ranges.length - 1][1];
        if (end - now > LivePicture.MAX_BEHIND_S) {
            const lastStart = ranges[ranges.length - 1][0];
            return Math.max(lastStart, end - LivePicture.BEHIND_S);
        }
        for (const [a, z] of ranges) {
            if (now < a) return a;           // before this stretch: a hole, or the very start
            if (now < z - 0.05) return null; // inside it with something left to play
        }
        return null;
    }

    static u32(b, i) {
        return ((b[i] << 24) | (b[i + 1] << 16) | (b[i + 2] << 8) | b[i + 3]) >>> 0;
    }

    /** Every box of one kind, also inside the boxes that hold others: {at, from, to}. */
    static boxes(b, kind, from = 0, to = b.length, out = []) {
        for (let at = from; at + 8 <= to;) {
            const size = LivePicture.u32(b, at), end = at + size;
            const name = String.fromCharCode(b[at + 4], b[at + 5], b[at + 6], b[at + 7]);
            if (size < 8 || end > to) break;
            if (name === kind) out.push({ at, from: at + 8, to: end });
            if (['moov', 'trak', 'mdia', 'mvex', 'moof', 'traf'].includes(name)) LivePicture.boxes(b, kind, at + 8, end, out);
            at = end;
        }
        return out;
    }

    /** The number of the track that a trak, traf or trex box is about. */
    static trackOf(b, kind, t) {
        if (kind === 'trex') return LivePicture.u32(b, t.from + 4);
        const h = LivePicture.boxes(b, kind === 'trak' ? 'tkhd' : 'tfhd', t.from, t.to)[0];
        if (!h) return 0;
        return LivePicture.u32(b, h.from + (kind === 'traf' ? 4 : b[h.from] ? 20 : 12));
    }

    /** The numbers of the sound tracks a header promises. */
    static soundTracks(b) {
        return LivePicture.boxes(b, 'trak').filter((t) => LivePicture.boxes(b, 'hdlr', t.from, t.to)
            .some((h) => String.fromCharCode(...b.slice(h.from + 8, h.from + 12)) === 'soun'))
            .map((t) => LivePicture.trackOf(b, 'trak', t));
    }

    /** Whether a piece really holds sound for one of these tracks. */
    static heard(b, tracks) {
        return LivePicture.boxes(b, 'traf').some((t) => tracks.includes(LivePicture.trackOf(b, 'traf', t))
            && LivePicture.boxes(b, 'trun', t.from, t.to).some((r) => LivePicture.u32(b, r.from + 4) > 0));
    }

    /** The same bytes without these tracks: their boxes are renamed "free", so nothing else has to move. */
    static without(b, tracks) {
        if (!tracks.length) return b;
        const out = b.slice();
        for (const kind of ['trak', 'traf', 'trex']) {
            for (const t of LivePicture.boxes(b, kind)) {
                if (tracks.includes(LivePicture.trackOf(b, kind, t))) out.set([0x66, 0x72, 0x65, 0x65], t.at + 4);
            }
        }
        return out;
    }

    /** The browser's name for the format in an MP4 header, or null when it is not one it knows. */
    static typeOf(b, sound = true) {
        const find = (word) => {
            for (let i = 0; i + 4 <= b.length; i++) {
                if (b[i] === word.charCodeAt(0) && b[i + 1] === word.charCodeAt(1)
                    && b[i + 2] === word.charCodeAt(2) && b[i + 3] === word.charCodeAt(3)) return i + 4;
            }
            return -1;
        };
        const hex = (n) => n.toString(16).toUpperCase().padStart(2, '0');
        const codecs = [];
        const avc = find('avcC'), hevc = find('hvcC');
        if (avc > 0) {
            codecs.push((find('avc3') > 0 ? 'avc3.' : 'avc1.') + hex(b[avc + 1]) + hex(b[avc + 2]) + hex(b[avc + 3]));
        } else if (hevc > 0) {
            const profile = b[hevc + 1];
            let flags = 0; // the 32 compatibility flags, written backwards
            for (let i = 0; i < 32; i++) if (b[hevc + 2 + (i >> 3)] & (0x80 >> (i & 7))) flags += 2 ** i;
            let more = [];
            for (let i = 0; i < 6; i++) more.push(b[hevc + 6 + i]);
            while (more.length && more[more.length - 1] === 0) more.pop();
            codecs.push([find('hev1') > 0 ? 'hev1' : 'hvc1',
                ['', 'A', 'B', 'C'][profile >> 6] + (profile & 31),
                flags.toString(16).toUpperCase(),
                (profile & 32 ? 'H' : 'L') + b[hevc + 12],
                ...more.map((x) => x.toString(16).toUpperCase())].join('.'));
        } else {
            return null;
        }
        if (sound && find('mp4a') > 0) codecs.push('mp4a.40.2');
        return 'video/mp4; codecs="' + codecs.join(', ') + '"';
    }
}
LivePicture.POLL_MS = 1000;
LivePicture.LIVE_MS = 250;
LivePicture.HURRY_MS = 200;
LivePicture.HURRY_FOR_MS = 20000;
LivePicture.MISSES = 4;
LivePicture.AHEAD_S = 1;
LivePicture.START_PIECES = 2;   // begin this many pieces behind now
LivePicture.ODD_PIECES = 6;     // about three seconds
LivePicture.BEHIND_S = 4;
LivePicture.MAX_BEHIND_S = 12;
LivePicture.KEEP_S = 20;
if (typeof module !== 'undefined') module.exports = LivePicture;
