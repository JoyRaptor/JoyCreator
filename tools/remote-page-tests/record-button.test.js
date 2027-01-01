'use strict';
/* The Record button of Remote's page: remote.js itself, run with made-up page elements and a made-up phone that writes down what
   it is sent. It proves what a tap sends, not how the button looks or whether a finger hits it.
   node record-button.test.js [another remote.js] */
const fs = require('fs'), path = require('path'), vm = require('vm'), assert = require('assert');
const WEB = path.join(__dirname, '../../app/src/main/assets/web/js');
const page = process.argv[2] || path.join(WEB, 'remote.js');

function element() {
    const heard = {}, classes = new Set(), said = {};
    const e = {
        hidden: false, value: '', textContent: '', title: '', style: {}, dataset: {}, childElementCount: 0, children: [],
        classList: {
            toggle(n, on) { if (on === undefined ? !classes.has(n) : on) classes.add(n); else classes.delete(n); },
            add(n) { classes.add(n); }, remove(n) { classes.delete(n); }, contains: (n) => classes.has(n)
        },
        addEventListener(n, f) { (heard[n] = heard[n] || []).push(f); },
        async click() { for (const f of heard.click || []) await f({ preventDefault() { }, target: e }); },
        setAttribute(n, v) { said[n] = v; }, getAttribute: (n) => said[n],
        append() { }, appendChild() { }, querySelectorAll: () => [], querySelector: () => null, scrollIntoView() { }, focus() { }
    };
    Object.defineProperty(e, 'firstElementChild', { get() { return e.first || (e.first = element()); } });
    return e;
}
const settle = async () => { for (let i = 0; i < 20; i++) await new Promise((go) => setImmediate(go)); };

/** A page signed in to a phone in this state. */
async function open(state) {
    const all = {}, sent = [], started = [];
    const get = (id) => all[id] || (all[id] = element());
    get('recmenu').hidden = true;
    const answers = { '/auth/check': { authenticated: true }, '/status': state };
    const box = {
        console,
        document: { getElementById: get, querySelectorAll: () => [], createElement: element, addEventListener() { }, title: '', hidden: false },
        location: { host: 'phone', hash: '' }, navigator: {}, localStorage: { getItem: () => null, setItem() { } },
        setInterval: () => 0, clearInterval() { }, setTimeout: () => 0, clearTimeout() { },
        addEventListener(n, f) { if (n === 'load') started.push(f); },
        fetch: async (to, opt) => {
            if (to.startsWith('/recording')) sent.push(to + ' ' + (JSON.parse(opt.body).want || ''));
            return { ok: true, status: 200, json: async () => answers[to] || {} };
        },
        LivePicture: class { start() { } stop() { } hurry() { } }
    };
    box.window = box.self = box;
    vm.createContext(box);
    for (const f of ['strings.js', 'trend.js', 'quality.js']) vm.runInContext(fs.readFileSync(path.join(WEB, f), 'utf8'), box, f);
    vm.runInContext(fs.readFileSync(page, 'utf8'), box, 'remote.js');
    for (const f of started) await f();
    await settle();
    return { sent, menu: get('recmenu'), label: () => get('rec').title, tap: async (id) => { await get(id).click(); await settle(); } };
}

const cases = {
    async 'a press waits: the button says Stop, and one tap sends one Stop'() {
        const p = await open({ isRecording: false, startWaits: true });
        await p.tap('rec');
        assert.deepStrictEqual(p.sent, ['/recording/toggle stop']);
        assert.strictEqual(p.label(), 'Stop');
        assert.strictEqual(p.menu.hidden, true, 'the menu opened');
    },
    async 'none waits any more: as ever, one tap sends one Start'() {
        const state = { isRecording: false, startWaits: true }, p = await open(state);
        state.startWaits = false;
        await p.tap('stop');            // any answer makes the page look again
        p.sent.length = 0;
        assert.strictEqual(p.label(), 'Start recording');
        await p.tap('rec');
        assert.deepStrictEqual(p.sent, ['/recording/toggle start']);
    },
    async 'recording: a tap opens the menu and sends nothing; its Stop sends one Stop'() {
        const p = await open({ isRecording: true, startWaits: false });
        assert.strictEqual(p.label(), 'Recording: pause or stop');
        await p.tap('rec');
        assert.deepStrictEqual(p.sent, []);
        assert.strictEqual(p.menu.hidden, false, 'the menu stayed shut');
        await p.tap('stop');
        assert.deepStrictEqual(p.sent, ['/recording/toggle stop']);
    }
};

(async () => {
    let bad = 0;
    for (const [name, run] of Object.entries(cases)) {
        try {
            await run();
            console.log('PASS ' + name);
        } catch (e) {
            bad++;
            console.log('FAIL ' + name + ': ' + e.message.replace(/\s+/g, ' '));
        }
    }
    console.log('record button: ' + (Object.keys(cases).length - bad) + ' passed, ' + bad + ' failed');
    process.exit(bad ? 1 : 0);
})();
