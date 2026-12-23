/**
 * A real browser on this PC (Edge, no window, muted) against the Remote page of a real phone, reached through adb forward.
 * It uses the page as a person does: types the pairing code, taps Record, watches, turns the sound on, taps Stop.
 *
 *   REMOTE_CODE=<the six digits on the card> node remote_browser.js http://127.0.0.1:18080 <out folder> <seconds to film> [front]
 *
 * With "front" it first picks the front camera on the page, and puts the old one back at the end.
 *
 * Prints PASS / FAIL / INFO lines and writes numbers.json. It keeps no picture of the room: only numbers. The code is
 * taken from the environment and never printed.
 */
'use strict';
const { spawn } = require('child_process');
const fs = require('fs'), os = require('os'), path = require('path');

const [base, out, seconds] = [process.argv[2], process.argv[3], Number(process.argv[4] || 25)];
const front = process.argv[5] === 'front';
const code = process.env.REMOTE_CODE || '';
const EDGE = 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe';
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const say = (ok, name, why) => console.log((ok ? 'PASS ' : 'FAIL ') + name + (why ? ' (' + why + ')' : ''));
const numbers = {};

async function until(what, ms) {
    const end = Date.now() + ms;
    for (;;) {
        const v = await what();
        if (v) return v;
        if (Date.now() > end) return null;
        await wait(300);
    }
}

async function main() {
    // The door is shut before the code is typed.
    for (const p of ['/live.m3u8', '/init.mp4', '/status']) {
        const r = await fetch(base + p);
        say(r.status === 401, 'without the code ' + p + ' is refused', 'answer ' + r.status);
    }

    const home = fs.mkdtempSync(path.join(os.tmpdir(), 'jc-remote-edge-'));
    const edge = spawn(EDGE, ['--headless=new', '--mute-audio', '--no-first-run', '--remote-debugging-port=0',
        '--user-data-dir=' + home, '--window-size=900,700', 'about:blank'], { stdio: 'ignore' });
    let ws, restore = null;
    try {
        const file = path.join(home, 'DevToolsActivePort');
        const port = await until(() => fs.existsSync(file) && fs.readFileSync(file, 'utf8').split('\n')[0], 20000);
        if (!port) throw new Error('the browser did not start');
        const tab = (await (await fetch('http://127.0.0.1:' + port + '/json')).json()).find((t) => t.type === 'page');
        ws = new WebSocket(tab.webSocketDebuggerUrl);
        await new Promise((ok, no) => { ws.onopen = ok; ws.onerror = no; });
        let id = 0;
        const open = new Map();
        ws.onmessage = (m) => {
            const d = JSON.parse(m.data);
            if (open.has(d.id)) { open.get(d.id)(d); open.delete(d.id); }
        };
        const send = (method, params = {}) => new Promise((ok, no) => {
            const n = ++id;
            open.set(n, (d) => (d.error ? no(new Error(method + ': ' + d.error.message)) : ok(d.result)));
            ws.send(JSON.stringify({ id: n, method, params }));
        });
        const js = async (text) => {
            const r = await send('Runtime.evaluate', { expression: text, awaitPromise: true, returnByValue: true });
            if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception.description || r.exceptionDetails.text);
            return r.result.value;
        };
        // A real mouse press, so the browser treats it as a person's.
        const tap = async (sel) => {
            const at = await until(() => js(`(() => { const e = document.querySelector('${sel}'); if (!e) return null;
                const b = e.getBoundingClientRect(); return b.width ? [b.x + b.width / 2, b.y + b.height / 2] : null; })()`), 5000);
            if (!at) throw new Error('nothing to tap at ' + sel);
            for (const type of ['mousePressed', 'mouseReleased']) {
                await send('Input.dispatchMouseEvent', { type, x: at[0], y: at[1], button: 'left', clickCount: 1 });
            }
        };
        const status = () => js("fetch('/status', { cache: 'no-store' }).then((r) => r.json())");

        await send('Page.navigate', { url: base + '/' });
        const asked = await until(() => js("!!document.querySelector('#login') && !document.querySelector('#login').hidden"), 15000);
        say(!!asked, 'the page asks for the code');
        await tap('#logininput');
        await send('Input.insertText', { text: code });
        await js("document.querySelector('#loginform').requestSubmit()");
        const inside = await until(() => js("document.querySelector('#login').hidden && document.querySelector('#band').textContent.length > 0"), 15000);
        say(!!inside, 'the code from the phone signs the browser in', inside ? '' : await js(`fetch('/auth/check').then((r) => r.text()).then((t) =>
            'code box ' + (document.querySelector('#login').hidden ? 'gone' : 'still there') + ', it says "' + document.querySelector('#loginmsg').textContent
            + '", the page is at ' + location.pathname + location.search + ', the phone says ' + t)`));
        if (!inside) return;
        if ((await status()).isRecording) { say(false, 'setup: a recording was already running, nothing pressed'); return; }

        // Which lens the page shows as the one in use, and a tap on another.
        const lit = () => js("(() => { const b = document.querySelector('#lenses .lens[aria-pressed=true]'); return b ? b.title : null; })()");
        const pick = async (name) => {
            await tap('#lenses .lens[title="' + name + '"]');
            return until(async () => (await lit()) === name, 8000);
        };
        const before = await until(lit, 8000);
        if (front && before && before !== 'Front camera') {
            restore = async () => { restore = null; say(!!await pick(before), 'and changes it back', 'now ' + await lit()); };
            say(!!await pick('Front camera'), 'a tap on the page changes the camera', 'was ' + before + ', now ' + await lit());
        }

        const t0 = Date.now();
        await tap('#rec');
        // What the page says while there is no picture yet, and that it stops saying it.
        const words = () => js("(() => { const w = document.querySelector('#wait'); return w && !w.hidden ? w.textContent : ''; })()");
        const told = await until(words, 1500);
        say(told === 'Starting the camera', 'the page says what it is waiting for', JSON.stringify(told || ''));
        const on = await until(async () => (await status()).isRecording, 25000);
        say(!!on, 'Record in the browser starts the phone', on ? ((Date.now() - t0) / 1000).toFixed(1) + ' s after the tap' : 'not recording 25 s after the tap');
        if (!on) return;
        const began = Date.now();

        // The picture: it plays, it moves on, it changes.
        const seen = await until(() => js("(() => { const v = document.querySelector('#video'); return v.readyState >= 2 && v.videoWidth > 0; })()"), 30000);
        numbers.pictureAfterS = seen ? (Date.now() - t0) / 1000 : null;
        say(!!seen, 'the live picture shows', seen ? numbers.pictureAfterS.toFixed(1) + ' s after the tap'
            : 'the page says: ' + await js("document.querySelector('#band').textContent"));
        const runs = seen && await until(() => js("document.querySelector('#video').currentTime > 0.1"), 15000);
        numbers.movesAfterS = runs ? (Date.now() - t0) / 1000 : null;
        say(!!runs, 'and it runs', runs ? numbers.movesAfterS.toFixed(1) + ' s after the tap' : '');
        say(await words() === '', 'the words are gone once it shows');
        if (seen) {
            const look = () => js(`(() => { const v = document.querySelector('#video'), c = document.createElement('canvas');
                c.width = 160; c.height = 90; const g = c.getContext('2d', { willReadFrequently: true }); g.drawImage(v, 0, 0, 160, 90);
                const d = g.getImageData(0, 0, 160, 90).data, l = [];
                for (let i = 0; i < d.length; i += 4) l.push(0.299 * d[i] + 0.587 * d[i + 1] + 0.114 * d[i + 2]);
                const mean = l.reduce((a, b) => a + b, 0) / l.length;
                const q = v.getVideoPlaybackQuality();
                return { t: v.currentTime, w: v.videoWidth, h: v.videoHeight, mean, spread: Math.sqrt(l.reduce((a, b) => a + (b - mean) ** 2, 0) / l.length),
                    frames: q.totalVideoFrames, dropped: q.droppedVideoFrames, sound: v.webkitAudioDecodedByteCount || 0, l }; })()`);
            const a = await look(), at = Date.now();
            await wait(8000);
            const b = await look(), real = (Date.now() - at) / 1000;
            const change = a.l.reduce((s, x, i) => s + Math.abs(x - b.l[i]), 0) / a.l.length;
            delete a.l; delete b.l;
            Object.assign(numbers, { first: a, second: b, realS: real, change });
            say(b.t - a.t > real * 0.6, 'the live picture keeps moving on', (b.t - a.t).toFixed(1) + ' s of film in ' + real.toFixed(1) + ' s');
            say(b.frames - a.frames > real * 10, 'new pictures keep coming', ((b.frames - a.frames) / real).toFixed(0) + ' a second, ' + b.w + 'x' + b.h);
            // In the dark a black picture is right, and proves nothing either way.
            if (b.mean < 3 && b.spread < 1) console.log('VOID what the picture shows: it is black, so this says nothing');
            else say(change > 0.05, 'the pictures differ from each other', 'change ' + change.toFixed(2) + ' of 255');
            console.log('INFO the live picture: brightness ' + b.mean.toFixed(0) + ' of 255, detail ' + b.spread.toFixed(1));

            // The sound, once a person asks for it. Edge itself is muted: this PC stays quiet.
            await tap('#sound');
            const loud = await js(`(async () => { const v = document.querySelector('#video');
                const c = new AudioContext(); await c.resume();
                const s = v.captureStream(); if (!s.getAudioTracks().length) return { tracks: 0, rms: 0 };
                const n = c.createAnalyser(); n.fftSize = 2048; c.createMediaStreamSource(new MediaStream(s.getAudioTracks())).connect(n);
                const d = new Float32Array(2048); let top = 0;
                for (let i = 0; i < 40; i++) { await new Promise((r) => setTimeout(r, 100)); n.getFloatTimeDomainData(d);
                    top = Math.max(top, Math.sqrt(d.reduce((a, x) => a + x * x, 0) / d.length)); }
                return { tracks: s.getAudioTracks().length, rms: top, muted: v.muted }; })()`);
            const got = await js("document.querySelector('#video').webkitAudioDecodedByteCount || 0");
            numbers.liveSound = Object.assign(loud, { decoded: got });
            say(loud.tracks > 0 && got > 0 && loud.rms > 0, 'the live picture has sound', 'loudest ' + (20 * Math.log10(loud.rms || 1e-9)).toFixed(0) + ' dB');
        }

        const left = seconds * 1000 - (Date.now() - began);
        if (left > 0) await wait(left);
        await tap('#rec');
        await tap('#stop');
        numbers.filmedS = (Date.now() - began) / 1000;
        const off = await until(async () => !(await status()).isRecording, 25000);
        say(!!off, 'Stop in the browser stops the phone', off ? 'filmed about ' + numbers.filmedS.toFixed(0) + ' s' : 'still recording 25 s later');
        await wait(2500);
        console.log('INFO the page says at the end: ' + await js("document.querySelector('#band').textContent"));

        if (restore) await restore();
        await js("fetch('/auth/logout', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: '{}' }).then((r) => r.status)");
        const shut = await js("fetch('/status', { cache: 'no-store' }).then((r) => r.status)");
        say(shut === 401, 'signed out, the browser is shut out again', 'answer ' + shut);
    } finally {
        if (restore) await restore().catch(() => say(false, 'the camera was not put back'));
        fs.writeFileSync(path.join(out, 'numbers.json'), JSON.stringify(numbers, null, 1));
        if (ws) ws.close();
        edge.kill();
        await wait(1500);
        try { fs.rmSync(home, { recursive: true, force: true }); } catch (e) { /* Edge lets go late: an empty profile in Temp */ }
    }
}

main().then(() => process.exit(0), (e) => { say(false, 'the browser part broke', e.message + (e.cause ? ': ' + (e.cause.code || e.cause.message) : '')); process.exit(1); });
