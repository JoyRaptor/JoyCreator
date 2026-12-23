/* Joy Creator Remote page: sign-in, live picture, record, lenses, zoom, Joybot's panel. Words live in strings.js. */
(function () {
    'use strict';
    const $ = (id) => document.getElementById(id);
    const POLL_MS = 2000;

    // ---- words: fill static text, hover labels and placeholders from strings.js ----
    function applyStrings() {
        document.querySelectorAll('[data-s]').forEach((e) => { e.textContent = T(e.dataset.s); });
        document.querySelectorAll('[data-s-label]').forEach((e) => {
            const w = T(e.dataset.sLabel);
            e.title = w;
            e.setAttribute('aria-label', w);
        });
        document.querySelectorAll('[data-s-ph]').forEach((e) => { e.placeholder = T(e.dataset.sPh); });
        document.title = T('login.title');
    }

    // ---- network ----
    async function api(path, body) {
        const opt = { credentials: 'same-origin', cache: 'no-store' };
        if (body !== undefined) {
            opt.method = 'POST';
            opt.headers = { 'Content-Type': 'application/json' };
            opt.body = JSON.stringify(body);
        }
        const r = await fetch(path, opt);
        let j = null;
        try { j = await r.json(); } catch (e) { /* no body */ }
        if (r.status === 401 && path !== '/auth/login') showLogin();
        return { ok: r.ok, status: r.status, json: j };
    }

    // ---- sign-in: the code by default, the password on request. The browser keeps its session cookie. ----
    let viaPassword = false;
    function showLogin() {
        $('login').hidden = false;
        setLoginMode(viaPassword);
        stopPolling();
        if (live) live.stop();
    }
    function setLoginMode(pw) {
        viaPassword = pw;
        $('loginhint').textContent = T(pw ? 'login.hint_password' : 'login.hint_code');
        const i = $('logininput');
        i.type = pw ? 'password' : 'text';
        i.inputMode = pw ? 'text' : 'numeric';
        const label = T(pw ? 'login.password' : 'login.code');
        i.title = label; i.setAttribute('aria-label', label);
        const s = $('loginswap');
        s.firstElementChild.textContent = T(pw ? 'login.use_code' : 'login.use_password');
        s.title = s.firstElementChild.textContent; s.setAttribute('aria-label', s.title);
        s.hidden = !pw && !hasPassword; // the link only when a password was set
    }
    let hasPassword = false;
    $('loginswap').addEventListener('click', () => setLoginMode(!viaPassword));
    $('loginform').addEventListener('submit', async (ev) => {
        ev.preventDefault();
        const msg = $('loginmsg');
        msg.textContent = '';
        try {
            const r = await api('/auth/login', { password: $('logininput').value, mode: viaPassword ? 'password' : 'code' });
            if (r.ok) { $('logininput').value = ''; $('login').hidden = true; start(); return; }
            if (r.status === 429) {
                msg.textContent = T('login.wait', { seconds: (r.json && r.json.waitSeconds) || 30 });
            } else {
                msg.textContent = T('login.wrong');
            }
        } catch (e) {
            msg.textContent = T('login.error');
        }
    });

    // ---- picture ----
    let live = null, picture = 'waiting';
    function startVideo() {
        if (!live) live = new LivePicture('/live.m3u8', $('video'), (s) => { picture = s; if (status) render(); });
        live.start();
    }
    // The browser only lets a page make sound after a tap, so the picture starts silent.
    $('sound').addEventListener('click', () => {
        const v = $('video');
        v.muted = !v.muted;
        $('sound').setAttribute('aria-pressed', String(!v.muted));
    });

    // ---- status: information only ----
    let status = null, samples = { storage: [], battery: [] };
    let pollTimer = null;
    let startAsked = 0;     // when Record was last pressed here, until the phone says it records
    function stopPolling() { clearInterval(pollTimer); pollTimer = null; }
    async function poll() {
        let r;
        try { r = await api('/status'); } catch (e) { return; }
        if (!r.ok || !r.json) return;
        status = r.json;
        render();
    }
    function render() {
        const s = status;
        const rec = !!s.isRecording, paused = !!s.isPaused;
        const bat = s.batteryDetails || {};
        const stor = Trend.parseUsage(s.storage);
        const parts = [];
        const since = startAsked ? Date.now() - startAsked : 0;
        if (rec || since > 30000) startAsked = 0;
        else if (since > 8000) parts.push(T('status.nostart'));
        parts.push(rec ? (paused ? T('status.paused') : '<span class="rec">' + T('status.rec') + '</span>') : T('status.idle'));
        renderWait(rec, since);
        if (bat.percent >= 0) parts.push(T('status.battery', { percent: bat.percent }));
        if (stor) parts.push(T('status.free', { gb: (stor.totalGb - stor.usedGb).toFixed(1) }));
        if (s.activeConnections != null) parts.push(T('status.watchers', { n: s.activeConnections }));
        $('band').innerHTML = parts.join(' &middot; ');
        const r = $('rec');
        r.classList.toggle('on', rec);
        r.classList.toggle('paused', rec && paused);
        const label = T(rec ? 'rec.stop_menu' : 'rec.start');
        r.title = label; r.setAttribute('aria-label', label);
        if (!rec) $('recmenu').hidden = true;
        $('lenses').style.opacity = rec ? '.4' : ''; // lenses cannot change mid-take
        const pb = $('pause');
        pb.firstElementChild.textContent = T(paused ? 'rec.resume' : 'rec.pause');
        pb.title = pb.firstElementChild.textContent; pb.setAttribute('aria-label', pb.title);
        $('torch').setAttribute('aria-pressed', String(!!s.torchState));
        zoomRatio = s.zoomRatio || zoomRatio;
        // trend samples for Joybot's warnings
        const now = Date.now();
        if (stor) pushSample(samples.storage, now, stor.usedGb);
        if (bat.percent >= 0) pushSample(samples.battery, now, bat.percent);
        renderDetails(s, stor);
        renderWarnings(s, bat, stor);
        trackQuality(s);
    }
    /** Says over the picture's place what it is waiting for, from the tap on Record until the camera shows. */
    let waitingSince = 0;
    function renderWait(rec, since) {
        const due = picture !== 'live' && (rec || (since > 0 && since <= 8000));
        waitingSince = due ? waitingSince || Date.now() : 0;
        $('wait').hidden = !due;
        if (due) $('wait').textContent = T(picture === 'unsupported' ? 'status.unsupported'
            : Date.now() - waitingSince > 10000 ? 'status.waiting' : 'status.starting');
    }
    function pushSample(list, t, v) {
        list.push({ t, v });
        const cutoff = t - 10 * 60000;
        while (list.length && list[0].t < cutoff) list.shift();
    }
    function renderDetails(s, stor) {
        const rows = [
            ['detail.uptime', s.uptime || '-'],
            ['detail.data', (s.totalDataTransferredMb != null ? s.totalDataTransferredMb : '-') + ' MB'],
            ['detail.watchers', s.activeConnections != null ? s.activeConnections : '-'],
            ['detail.network', s.networkType || '-'],
            ['detail.battery', s.batteryDetails && s.batteryDetails.percent >= 0 ? s.batteryDetails.percent + '% ' + (s.batteryDetails.status || '') : '-'],
            ['detail.storage', s.storage || '-'],
            ['detail.memory', s.memoryUsage || '-']
        ];
        const dl = $('details');
        dl.textContent = '';
        rows.forEach(([k, v]) => {
            const dt = document.createElement('dt'), dd = document.createElement('dd');
            dt.textContent = T(k); dd.textContent = String(v);
            dl.append(dt, dd);
        });
    }
    function renderWarnings(s, bat, stor) {
        const w = $('warnings');
        w.textContent = '';
        const add = (text) => { const d = document.createElement('div'); d.className = 'warn'; d.textContent = text; w.append(d); };
        if (stor) {
            const m = Trend.storageMinutes(samples.storage, stor.totalGb);
            if (m !== null) add(T('warn.storage', { minutes: m }));
        }
        const charging = /charg/i.test((bat && bat.status) || '') && !/dischar/i.test((bat && bat.status) || '');
        if (!charging) {
            const m = Trend.batteryMinutes(samples.battery);
            if (m !== null) add(T('warn.battery', { minutes: m }));
        }
        $('joybot').dataset.warn = w.childElementCount ? '1' : '';
    }

    // ---- record button: tap starts; while recording a tap opens Pause and Stop ----
    $('rec').addEventListener('click', async () => {
        if (status && status.isRecording) { $('recmenu').hidden = !$('recmenu').hidden; return; }
        startAsked = Date.now() - 1;
        if (live) live.hurry();
        if (status) render();
        await api('/recording/toggle', { want: 'start' });
        poll();
    });
    $('pause').addEventListener('click', async () => {
        await api(status && status.isPaused ? '/recording/resume' : '/recording/pause', {});
        $('recmenu').hidden = true;
        poll();
    });
    $('stop').addEventListener('click', async () => {
        startAsked = 0;
        await api('/recording/toggle', { want: 'stop' });
        $('recmenu').hidden = true;
        poll();
    });
    $('torch').addEventListener('click', async () => { await api('/torch/toggle', {}); poll(); });

    // ---- lenses: one small icon per lens, only the active one in colour ----
    const ICON = {
        front: '<rect x="7" y="2.5" width="10" height="19" rx="2.5"/><circle cx="12" cy="10" r="2.2"/><path d="M8.5 17c.6-2.2 6.4-2.2 7 0"/>',
        wide: '<circle cx="12" cy="12" r="8"/><circle cx="12" cy="12" r="3.2"/>',
        tele: '<rect x="3" y="8" width="12" height="8" rx="1.5"/><path d="M15 9.5h5v5h-5M6 8V6h5v2"/>',
        ultra: '<ellipse cx="12" cy="12" rx="10" ry="6.5"/><circle cx="12" cy="12" r="2.6"/><path d="M4 12h3M17 12h3"/>',
        unknown: '<rect x="3" y="7" width="18" height="12" rx="2.5"/><circle cx="12" cy="13" r="3"/><path d="M8 7l1.5-2h5L16 7"/>'
    };
    let lenses = [];
    async function loadLenses() {
        const r = await api('/camera/list');
        lenses = (r.ok && r.json && r.json.lenses) || [];
        const box = $('lenses');
        box.textContent = '';
        box.hidden = lenses.length < 1;
        lenses.forEach((l) => {
            const b = document.createElement('button');
            b.type = 'button';
            b.className = 'lens';
            const name = T('lens.' + (ICON[l.kind] ? l.kind : 'unknown'));
            const word = l.switchable ? name : T('lens.not_switchable', { name });
            b.title = word; b.setAttribute('aria-label', word);
            b.setAttribute('aria-pressed', String(!!l.active));
            if (!l.switchable) b.setAttribute('aria-disabled', 'true');
            b.innerHTML = '<svg viewBox="0 0 24 24" aria-hidden="true">' + (ICON[l.kind] || ICON.unknown) + '</svg>';
            b.addEventListener('click', async () => {
                if (!l.switchable || l.active || (status && status.isRecording)) return; // the recorder refuses mid-take
                await api('/camera/switch', { id: l.id });
                setTimeout(loadLenses, 800);
            });
            box.append(b);
        });
        const ul = $('cameralist');
        ul.textContent = '';
        lenses.forEach((l) => {
            const li = document.createElement('li');
            li.textContent = T('lens.' + (ICON[l.kind] ? l.kind : 'unknown')) + ' (' + l.id + ')' + (l.active ? ' *' : '');
            ul.append(li);
        });
    }

    // ---- zoom: pinch, or drag up and down, on the picture itself ----
    let zoomRatio = 1, zoomMax = 8, sendTimer = null;
    const pointers = new Map();
    let pinch0 = null, drag0 = null;
    function setZoom(r) {
        zoomRatio = Math.max(1, Math.min(status && status.zoomRatioMax ? status.zoomRatioMax : zoomMax, r));
        const n = $('zoomnote');
        n.hidden = false;
        n.textContent = T('zoom', { ratio: zoomRatio.toFixed(1) });
        clearTimeout(n._hide); n._hide = setTimeout(() => { n.hidden = true; }, 1200);
        if (!sendTimer) sendTimer = setTimeout(() => { sendTimer = null; api('/config/zoom', { ratio: zoomRatio }); }, 150);
    }
    const stage = $('stage');
    function dist() { const p = [...pointers.values()]; return Math.hypot(p[0].x - p[1].x, p[0].y - p[1].y); }
    stage.addEventListener('pointerdown', (e) => {
        pointers.set(e.pointerId, { x: e.clientX, y: e.clientY });
        stage.setPointerCapture(e.pointerId);
        if (pointers.size === 2) { pinch0 = { d: dist(), z: zoomRatio }; drag0 = null; }
        else if (pointers.size === 1) drag0 = { y: e.clientY, z: zoomRatio };
    });
    stage.addEventListener('pointermove', (e) => {
        if (!pointers.has(e.pointerId)) return;
        pointers.set(e.pointerId, { x: e.clientX, y: e.clientY });
        if (pointers.size === 2 && pinch0) setZoom(pinch0.z * dist() / pinch0.d);
        else if (pointers.size === 1 && drag0 && Math.abs(e.clientY - drag0.y) > 8) {
            setZoom(drag0.z * Math.pow(1.004, drag0.y - e.clientY)); // up = closer
        }
    });
    const up = (e) => { pointers.delete(e.pointerId); pinch0 = null; drag0 = null; };
    stage.addEventListener('pointerup', up);
    stage.addEventListener('pointercancel', up);
    stage.addEventListener('wheel', (e) => { e.preventDefault(); setZoom(zoomRatio * (e.deltaY < 0 ? 1.1 : 1 / 1.1)); }, { passive: false });

    // ---- Joybot's panel ----
    function openPanel(open) { $('panel').hidden = !open; if (open) { loadLenses(); loadAuth(); } }
    $('joybot').addEventListener('click', () => openPanel($('panel').hidden));
    $('panelclose').addEventListener('click', () => openPanel(false));
    $('signout').addEventListener('click', async () => { await api('/auth/logout', {}); location.reload(); });
    $('alarmring').addEventListener('click', () => api('/alarm/ring', {}));
    $('alarmstop').addEventListener('click', () => api('/alarm/stop', {}));

    // Quality: Auto by default (the page lowers it by itself when the picture keeps stalling), Low and High override.
    let qualityMode = localStorage.getItem('jc_quality') || 'auto', stalls = [], autoLow = false;
    function paintQuality() {
        document.querySelectorAll('[data-q]').forEach((b) => b.setAttribute('aria-pressed', String(b.dataset.q === qualityMode)));
    }
    function sendQuality(q) { api('/config/streamQuality', { quality: q }); }
    document.querySelectorAll('[data-q]').forEach((b) => b.addEventListener('click', () => {
        qualityMode = b.dataset.q;
        localStorage.setItem('jc_quality', qualityMode);
        autoLow = false; stalls = [];
        sendQuality(qualityMode === 'auto' ? 'HIGH' : qualityMode);
        paintQuality();
    }));
    $('video').addEventListener('waiting', () => { stalls.push(Date.now()); });
    function trackQuality() {
        if (qualityMode !== 'auto') return;
        const now = Date.now();
        stalls = stalls.filter((t) => now - t < 60000);
        if (!autoLow && stalls.length >= 3) { autoLow = true; sendQuality('LOW'); }
        else if (autoLow && stalls.length === 0 && now - (lastStall || 0) > 120000) { autoLow = false; sendQuality('HIGH'); }
        if (stalls.length) lastStall = stalls[stalls.length - 1];
    }
    let lastStall = 0;

    // Password and trust. A trusted Wi-Fi opens without a code, but setting a password still needs one.
    let needsCode = false;
    async function loadAuth() {
        const r = await api('/auth/check');
        if (!r.json) return;
        hasPassword = !!r.json.hasPassword;
        $('pwold').hidden = !hasPassword || !!r.json.passwordReset;
        if (r.json.passwordReset) $('pwnote').textContent = T('panel.password_reset');
        needsCode = !r.json.tokenValid;
        if (needsCode) $('pwnote').textContent = T('panel.password_needs_code');
        $('trustnote').textContent = T(r.json.trusted ? 'panel.trust_on' : 'panel.trust_off');
    }
    $('pwsave').addEventListener('click', async () => {
        const r = await api('/auth/changePassword', { oldPassword: $('pwold').value, newPassword: $('pwnew').value });
        $('pwnote').textContent = T(r.ok ? 'panel.password_saved' : 'panel.password_bad');
        if (r.ok) { $('pwnew').value = ''; $('pwold').value = ''; }
    });
    // Chat line: answers by pointing at the right setting (no AI, plain keywords)
    $('chat').addEventListener('submit', (ev) => {
        ev.preventDefault();
        const q = $('chatline').value.toLowerCase();
        const map = [['quality', 'quality', 's-quality'], ['alarm', 'alarm', 's-alarm'], ['status', 'status', 's-status'],
            ['camera', 'camera', 's-cameras'], ['lens', 'camera', 's-cameras'], ['password', 'password', 's-password'],
            ['trust', 'trust', 's-trust'], ['wi-fi', 'trust', 's-trust'], ['wifi', 'trust', 's-trust']];
        const hit = map.find((m) => q.includes(m[0]));
        $('botsay').textContent = hit ? T('chat.reply_' + hit[1]) : T('panel.chat_none');
        if (hit) $(hit[2]).scrollIntoView({ block: 'start' });
        $('chatline').value = '';
    });

    // ---- start ----
    function start() {
        $('address').textContent = location.host;
        startVideo();
        poll();
        loadLenses();
        paintQuality();
        stopPolling();
        pollTimer = setInterval(poll, POLL_MS);
        if (location.hash === '#panel') openPanel(true); // a link straight to Joybot's panel
    }
    async function boot() {
        applyStrings();
        $('login').hidden = true;
        try {
            const r = await api('/auth/check');
            hasPassword = !!(r.json && r.json.hasPassword);
            if (r.json && r.json.authenticated) start(); else showLogin();
        } catch (e) {
            showLogin();
            $('loginmsg').textContent = T('login.error');
        }
    }
    window.addEventListener('load', boot);
})();
