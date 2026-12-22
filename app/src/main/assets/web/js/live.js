/**
 * The live picture (12-22): plays the phone's stream with the browser's own video support, so the page needs nothing
 * from the internet and works on a Wi-Fi that has none.
 *
 * The phone lists its newest two-second pieces at /live.m3u8. This reads that list, fetches what is new and hands it
 * to the browser. A new take on the phone (a new header in the list) starts the picture afresh. iPhones without
 * MediaSource play the list by themselves.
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
        try {
            await this.step();
        } catch (e) {
            this.drop(); // a broken piece or a lost connection: start again from the newest
            this.say('waiting');
        }
        if (this.running) this.timer = setTimeout(() => this.loop(), LivePicture.POLL_MS);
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
            if (!await this.open(list.header)) { this.say('unsupported'); return; }
            this.last = list.first + from - 1;
        }
        if (!this.buffer) return; // a format this browser cannot play
        for (let i = 0; i < list.pieces.length; i++) {
            const n = list.first + i;
            if (n <= this.last) continue;
            const p = await fetch(list.pieces[i], { credentials: 'same-origin', cache: 'no-store' });
            this.last = n;
            if (!p.ok) continue; // it left the list while we were asking; the next one follows
            await this.append(await p.arrayBuffer());
            this.follow();
            if (this.video.buffered.length) this.say('live');
        }
        await this.trim();
    }

    /** Open the browser's player for one take. False when this browser cannot play the phone's format. */
    async open(header) {
        const r = await fetch(header, { credentials: 'same-origin', cache: 'no-store' });
        if (!r.ok) throw new Error('header');
        const bytes = await r.arrayBuffer();
        const type = LivePicture.typeOf(new Uint8Array(bytes));
        this.take = header;
        if (!type || !MediaSource.isTypeSupported(type)) return false;
        const source = new MediaSource();
        this.source = source;
        this.objectUrl = URL.createObjectURL(source);
        this.video.src = this.objectUrl;
        await new Promise((ok) => source.addEventListener('sourceopen', ok, { once: true }));
        this.buffer = source.addSourceBuffer(type);
        await this.append(bytes);
        return true;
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

    /** The browser's name for the format in an MP4 header, or null when it is not one it knows. */
    static typeOf(b) {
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
        if (find('mp4a') > 0) codecs.push('mp4a.40.2');
        return 'video/mp4; codecs="' + codecs.join(', ') + '"';
    }
}
LivePicture.POLL_MS = 1000;
LivePicture.START_PIECES = 2;   // begin this many pieces behind now
LivePicture.BEHIND_S = 4;
LivePicture.MAX_BEHIND_S = 12;
LivePicture.KEEP_S = 20;
if (typeof module !== 'undefined') module.exports = LivePicture;
