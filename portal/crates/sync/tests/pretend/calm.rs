// ---------- the calm world: what must come out is known exactly ----------
/// Everybody who is connected hears of everything before the next person does something. `ok`: contents that must lie on every
/// device, except where they are asked about. A device may be away for a while: then nobody touches what somebody else has touched since.
/// All of it is done long after the question, so a name that is used again is a file of its own.
/// `give`: D1 only gives, the others keep a safe copy: they must hold all that D1 ever had, except what was written over there.
struct Calm { ok: BTreeSet<u64>, asked: Vec<BTreeSet<u64>>, dead: BTreeSet<u64>, copy: Vec<BTreeSet<u64>>, called: BTreeMap<u64, String>, mine: BTreeMap<u64, usize> }
impl Calm {
    fn forget(&mut self, w: u64, dead: bool) { self.ok.remove(&w); for a in &mut self.asked { a.remove(&w); } if dead { self.dead.insert(w); } }
}
fn above(k: &str) -> Vec<String> { let mut all = vec![]; let mut u = up(k); while let Some(x) = u { u = up(&x); all.push(x); } all }
fn dirs_for(w: &mut World, p: &str) { for x in above(p).into_iter().rev() { w.fs.dirs.entry(key(&x)).or_insert(x); } }
fn calm_world(seed: u64, flaw: Flaw, give: bool, names_again: bool) -> Result<[u64; 5], String> {
    let rng = Rc::new(RefCell::new(Rng(seed)));
    let book = Rc::new(RefCell::new(Book::default()));
    let r = |n: usize| rng.borrow_mut().below(n);
    let mut c = Case { devs: vec![], rng: rng.clone(), book: book.clone(), flaw, lives: 0, backup: vec![], last: String::new(), portion: [(usize::MAX, Duration::MAX), (1, Duration::ZERO), (3, Duration::ZERO)][r(3)], open: vec![] };
    let n = 2 + r(3);
    let crash = if r(2) == 0 { 0 } else { 25 };
    let names: BTreeMap<u64, String> = (1..9).map(|i| (i, format!("D{i}"))).collect();
    for d in 0..n {
        let core = Core { me: d as u64 + 1, names: names.clone(), flaw, gives: give && d == 0, keep: give && d > 0, joining: give && d > 0, young: Some(BTreeSet::new()), ..Default::default() };
        let w = World { name: d + 1, fs: Fs::default(), undo: vec![], saved: (core.clone(), vec![]), durable: (core.clone(), vec![]), mirror: core, rng: rng.clone(), book: book.clone(), crash, race: 0, busy: 0, gap: r(2) == 0, numbers: r(4) != 0, reuse: r(3) == 0, coarse: r(5) == 0,
            drift: [0, 0, -1_000_000, 1_000_000][r(4)], inos: d as u64 * 1_000_000, vacated: BTreeMap::new(), tight: true, quiet: false, tally: 0, away: false, dark: None, late: vec![], late_saved: vec![], late_durable: vec![] };
        c.devs.push(Dev { eng: None, w: Some(w) });
        c.start(d, false);
    }
    let fail = |c: &Case, why: String| -> String {
        let mut s = format!("seed {seed}: {why}\n  calm, devices {n}, crash {crash}, give {give}, portion {:?}\n", c.portion.0);
        for l in &c.book.borrow().said { s += &format!("    {l}\n"); }
        for d in 0..n { s += &format!("  D{} has {:?}, asks about {:?}\n", d + 1, c.tree(d), c.questions(d)); }
        s
    };
    let lies = |c: &Case, d: usize| -> BTreeMap<u64, String> { c.devs[d].eng.as_ref().unwrap().disk.fs.files.values().map(|(p, x)| (x.what, p.clone())).collect() };
    let mut m = Calm { ok: BTreeSet::new(), asked: vec![BTreeSet::new(); n], dead: BTreeSet::new(), copy: vec![BTreeSet::new(); n], called: BTreeMap::new(), mine: BTreeMap::new() };
    let mut old: Vec<BTreeSet<(String, Id)>> = vec![BTreeSet::new(); n]; // a list that somebody looked at earlier
    let mut off: Option<usize> = None;
    let mut waited: BTreeSet<String> = BTreeSet::new();
    let mut ids: Vec<BTreeMap<u64, Id>> = vec![BTreeMap::new(); n];
    let mut sums = [0u64; 5];
    let steps = 4 + r(26);
    for step in 0..=steps {
        let last = step == steps;
        if last { off = None; } else if n > 2 && r(6) == 0 {
            off = match off { Some(_) => None, None => Some(if give { 1 + r(n - 1) } else { r(n) }) };
            if off.is_none() && !rest(&mut c, &(0..n).collect::<Vec<_>>(), crash > 0) { return Err(fail(&c, "does not come to rest".into())); }
            if off.is_none() { m.mine.clear(); }
            book.borrow_mut().said.push(off.map_or("  (all are connected)".into(), |o| format!("D{} is away from the others", o + 1)));
        }
        let d = if give { 0 } else { r(n) };
        let does = r(10);
        if last || does < 3 { // an answer
            if last && !rest(&mut c, &(0..n).collect::<Vec<_>>(), crash > 0) { return Err(fail(&c, "does not come to rest".into())); }
            for d in if last { (0..n).collect::<Vec<_>>() } else { vec![d] } {
                let q = c.questions(d);
                let how = r(3);
                let earlier = r(3) == 0 && !last;
                let list: BTreeMap<(String, Id), u64> = q.into_iter().filter(|x| (!earlier || old[d].contains(&x.0)) && (last || off.is_none() || m.mine.get(&x.1).is_none_or(|o| *o == d))).collect();
                if list.is_empty() { continue; }
                let keep: BTreeSet<String> = list.keys().filter(|_| how == 0 || how == 1 && r(2) == 0).map(|k| k.0.clone()).collect();
                c.devs[d].eng.as_ref().unwrap().disk.say(format!("ANSWERS: of {:?} these stay: {keep:?}", list.iter().map(|x| (&x.0.0, x.1)).collect::<Vec<_>>()));
                let shown: BTreeSet<(String, Id)> = list.keys().cloned().collect();
                for _ in 0..50 { let mut done = false; c.act(d, |e| { e.answer(&shown, &|k| keep.contains(k))?; done = true; Ok(()) }); if done { break; } }
                for (k, w) in &list {
                    m.asked[d].remove(w);
                    m.mine.insert(*w, d);
                    if keep.contains(&k.0) { sums[2] += 1; } else { sums[1] += 1; m.forget(*w, true); }
                }
                if last && !rest(&mut c, &(0..n).collect::<Vec<_>>(), crash > 0) { return Err(fail(&c, "does not come to rest".into())); }
            }
        } else if does == 3 { old[d] = c.questions(d).into_keys().collect(); continue; }
        else if does == 4 { let p = r(2) == 0; c.start(d, p); }
        else { // a person sits down there
            let ask = crash > 0 || r(3) > 0;
            let seen = lies(&c, d);
            let was: BTreeSet<String> = seen.values().map(|p| key(p)).collect();
            let mut used: BTreeSet<u64> = BTreeSet::new(); // between two looks nobody does two things to one file: the engine sees only the end
            for _ in 0..1 + r(4) {
                let before: BTreeMap<u64, String> = lies(&c, d);
                used.extend(before.iter().filter(|x| seen.get(x.0) != Some(x.1)).map(|x| *x.0));
                let free: BTreeSet<u64> = c.devs[d].eng.as_ref().unwrap().disk.fs.files.values().map(|f| f.1.what).chain(m.asked[d].iter().copied()).filter(|w| !used.contains(w) && (off.is_none() || m.mine.get(w).is_none_or(|o| *o == d))).collect();
                let here: Vec<(String, u64)> = c.devs[d].eng.as_ref().unwrap().disk.fs.files.iter().map(|(k, f)| (k.clone(), f.1.what)).filter(|x| free.contains(&x.1)).collect();
                let mut hidden: BTreeSet<String> = c.questions(d).into_keys().map(|k| k.0).collect();
                for o in 0..n { for (w, p) in lies(&c, o) { if m.asked[d].contains(&w) { hidden.insert(key(&p)); } } } // also under the name it has got elsewhere
                // others have it too, so it can come back from there
                let there: BTreeSet<u64> = (0..n).filter(|o| *o != d && off != Some(*o)).flat_map(|o| lies(&c, o).into_keys()).collect();
                let all = ["a.md", "b.md", "A.md", "c", "x/a.md", "x/b.md", "y/a.md", "x/y/a.md", "x", "Z/q.md", "d.md", "e.md"];
                let p = all[r(all.len())].to_string();
                let clash = |p: &str| { let k = key(p); hidden.iter().any(|h| *h == k || h.starts_with(&format!("{k}/")) || k.starts_with(&format!("{h}/"))) };
                let can = |fs: &Fs, p: &str| { let k = key(p); !above(&k).iter().any(|x| fs.files.contains_key(x)) && !fs.files.contains_key(&k) && !fs.dirs.contains_key(&k) && !was.contains(&k) && !was.iter().any(|x| x.starts_with(&format!("{k}/")) || k.starts_with(&format!("{x}/"))) && (names_again || !clash(p)) };
                let w = &mut c.devs[d].eng.as_mut().unwrap().disk;
                w.undo.clear();
                match r(100) {
                    0..32 => if can(&w.fs, &p) {
                        let (mut t, now, i) = (w.fresh(), w.now(), w.ino());
                        while give && t % 7 == 0 { t = w.fresh(); }
                        let time = w.time(now);
                        w.say(format!("makes {p}: {t}"));
                        dirs_for(w, &p);
                        w.fs.files.insert(key(&p), (p.clone(), Node { ino: i, what: t, mtime: time }));
                        m.ok.insert(t); m.mine.insert(t, d); m.called.insert(t, p);
                    },
                    32..47 => if !here.is_empty() {
                        let (k, o) = here[r(here.len())].clone();
                        w.person_edits(&k, r(2) == 0);
                        while give && w.fs.files[&k].1.what % 7 == 0 { w.person_edits(&k, false); }
                        let t = w.fs.files[&k].1.what;
                        m.forget(o, false); for x in &mut m.copy { x.remove(&o); }
                        m.ok.insert(t); m.mine.insert(t, d); m.mine.insert(o, d);
                        let name = m.called.get(&o).cloned().unwrap_or_default(); m.called.insert(t, name);
                    },
                    47..66 => {
                        let v: Vec<_> = here.iter().filter(|x| !ask || there.contains(&x.1)).collect();
                        if v.is_empty() { continue; }
                        let (k, o) = v[r(v.len())].clone();
                        let p = w.fs.files.remove(&k).unwrap().0;
                        w.say(format!("deletes {p}: {o}"));
                        if ask && m.ok.contains(&o) { m.asked[d].insert(o); } else { m.forget(o, true); }
                        m.mine.insert(o, d);
                    }
                    66..80 => if !here.is_empty() && can(&w.fs, &p) {
                        let (k, o) = here[r(here.len())].clone();
                        if key(&p).starts_with(&format!("{k}/")) { continue; }
                        let (from, mut x) = w.fs.files.remove(&k).unwrap();
                        let copied = r(3) == 0;
                        if copied { x.ino = w.ino(); }
                        w.say(format!("renames {from} to {p}: {o}{}", if copied { " (by copying)" } else { "" }));
                        dirs_for(w, &p);
                        w.fs.files.insert(key(&p), (p.clone(), x));
                        m.mine.insert(o, d); m.called.insert(o, p);
                    },
                    80..88 => { // puts back what is asked about, there or elsewhere
                        let q: Vec<(String, u64)> = w.saved.0.asked.files.values().map(|e| (e.path.clone(), what(&e.hash))).filter(|x| free.contains(&x.1) && x.1 % 7 != 0).collect();
                        if q.is_empty() { continue; }
                        let (at, o) = q[r(q.len())].clone();
                        let to = if r(2) == 0 { at.clone() } else { p };
                        let k = key(&to);
                        if was.contains(&k) || w.fs.files.contains_key(&k) || w.fs.dirs.contains_key(&k) || to != at && !can(&w.fs, &to) || w.fs.files.values().any(|f| f.1.what == o) || above(&k).iter().any(|x| w.fs.files.contains_key(x)) { continue; }
                        let (now, i) = (w.now(), w.ino());
                        let time = w.time(now);
                        w.say(format!("PUTS BACK {o} as {to}"));
                        dirs_for(w, &to);
                        w.fs.files.insert(k, (to.clone(), Node { ino: i, what: o, mtime: time }));
                        m.asked[d].remove(&o); m.mine.insert(o, d); m.called.insert(o, to);
                        sums[3] += 1;
                    }
                    88..92 => { // deletes a folder
                        let ds: Vec<String> = w.fs.dirs.keys().cloned().collect();
                        if ds.is_empty() { continue; }
                        let x = ds[r(ds.len())].clone();
                        let pre = format!("{x}/");
                        let inside: Vec<(String, u64)> = w.fs.files.iter().filter(|f| f.0.starts_with(&pre)).map(|(k, f)| (k.clone(), f.1.what)).collect();
                        if inside.iter().any(|f| !free.contains(&f.1) || ask && !there.contains(&f.1)) { continue; }
                        w.say(format!("deletes folder {x}"));
                        for (k, o) in inside { w.fs.files.remove(&k); if ask && m.ok.contains(&o) { m.asked[d].insert(o); } else { m.forget(o, true); } m.mine.insert(o, d); }
                        w.fs.dirs.retain(|y, _| *y != x && !y.starts_with(&pre));
                    }
                    _ => { // renames a folder
                        let ds: Vec<String> = w.fs.dirs.keys().cloned().collect();
                        let to = ["x", "y", "z", "x/w", "V"][r(5)];
                        if ds.is_empty() { continue; }
                        let x = ds[r(ds.len())].clone();
                        let pre = format!("{x}/");
                        if key(to).starts_with(&pre) || !can(&w.fs, to) || !names_again && hidden.iter().any(|h| h.starts_with(&pre) || h.starts_with(&format!("{}/", key(to)))) || w.fs.files.iter().any(|f| f.0.starts_with(&pre) && !free.contains(&f.1.1.what)) { continue; }
                        w.say(format!("renames folder {x} to {to}"));
                        dirs_for(w, to);
                        for f in w.fs.files.keys().filter(|f| f.starts_with(&pre)).cloned().collect::<Vec<_>>() { let (p, y) = w.fs.files.remove(&f).unwrap(); let q = format!("{to}{}", &p[x.len()..]); m.mine.insert(y.what, d); m.called.insert(y.what, q.clone()); w.fs.files.insert(key(&q), (q, y)); }
                        for y in w.fs.dirs.keys().filter(|y| **y == x || y.starts_with(&pre)).cloned().collect::<Vec<_>>() { let p = w.fs.dirs.remove(&y).unwrap(); let p = format!("{to}{}", &p[x.len()..]); w.fs.dirs.insert(key(&p), p); }
                    }
                }
            }
            sums[0] += 1;
            // the look that asks, or the ordinary one
            c.devs[d].eng.as_ref().unwrap().disk.say(if ask { "LOOK, and asks".into() } else { "LOOK".into() });
            for _ in 0..60 { let mut done = false; let t = c.devs[d].eng.as_mut().unwrap().disk.now(); c.act(d, |e| { let l = if ask { e.ask(t)? } else { e.scan(usize::MAX)? }; if std::env::var("ONLY").is_ok() { e.disk.say(format!("   -> changes {} deleted {} asked {} held {} unread {} waiting {:?} plans {:?} index {:?} gone {:?}", l.changes, l.deleted, l.asked, l.held, l.unread, l.waiting, e.disk.saved.1, e.core.index.keys().collect::<Vec<_>>(), e.core.recs.values().filter(|r| !r.dir).flat_map(|r| r.place.live.iter().map(|p| p.1.clone())).collect::<Vec<_>>())); } done = true; Ok(()) }); if done { break; } }
        }
        let left = c.tree(d);
        let before = std::mem::take(&mut waited);
        for o in 0..n { for ((_, id), w) in c.questions(o) { ids[o].insert(w, id); } }
        // folders that somebody else has deleted: they wait for the answer about their files, or are there only because something is in them
        let mut going: BTreeSet<String> = (0..n).flat_map(|o| c.devs[o].eng.as_ref().unwrap().core.asked.dirs.keys().cloned().collect::<Vec<_>>()).collect();
        waited = going.clone();
        going.extend(before);
        for o in 0..n {
            let recs = &c.devs[o].eng.as_ref().unwrap().core.recs;
            let named: BTreeSet<String> = recs.values().filter(|r| r.dir).flat_map(|r| r.place.live.iter()).filter_map(|p| if let Place::At { path, .. } = &p.1 { Some(key(path)) } else { None }).collect();
            going.extend(left.1.iter().map(|x| key(x)).filter(|x| !named.contains(x)));
        }
        let on: Vec<usize> = (0..n).filter(|o| Some(*o) != off).collect();
        if on.contains(&d) && !rest(&mut c, &on, crash > 0) && off.is_none() { // who is away may have what somebody waits for
            return Err(fail(&c, "does not come to rest".into())); }
        if off.is_some() { continue; }
        // now it must be exactly so
        for o in 0..n {
            // what somebody has moved out of a file with two versions is a file of its own by now, and nobody is asked about that one
            for e in c.devs[o].eng.as_ref().unwrap().core.index.values() { let w = what(&e.hash); if m.asked[o].contains(&w) && ids[o].get(&w).is_some_and(|i| *i != e.id) { m.asked[o].remove(&w); } }
            let is: BTreeSet<u64> = lies(&c, o).into_keys().collect();
            if give && o > 0 { if let Some(w) = m.ok.difference(&m.asked[0]).find(|w| !is.contains(w)) { return Err(fail(&c, format!("MISSING in the safe copy on D{}: {w}", o + 1))); }
                m.copy[o].extend(is.iter().filter(|w| !book.borrow().replaced.contains(w)));
                if let Some(w) = m.copy[o].difference(&is).next() { return Err(fail(&c, format!("LOST from the safe copy on D{}: {w}", o + 1))); } continue; }
            let must: BTreeSet<u64> = m.ok.difference(&m.asked[o]).copied().collect();
            if let Some(w) = must.difference(&is).next() { return Err(fail(&c, format!("LOST on D{}: {w}", o + 1))); }
            if let Some(w) = is.difference(&must).next() { return Err(fail(&c, format!("{} on D{}: {w}", if m.asked[o].contains(w) { "BACK though asked about" } else if m.dead.contains(w) { "BACK though deleted" } else { "TOO MUCH" }, o + 1))); }
            let q: BTreeSet<u64> = c.questions(o).into_values().collect();
            if q != m.asked[o] { return Err(fail(&c, format!("QUESTION on D{}: it is about {q:?} and should be about {:?}", o + 1, m.asked[o]))); }
        }
        if !give { for w in &m.ok { let at: BTreeSet<String> = (0..n).filter_map(|o| lies(&c, o).get(w).map(|p| key(p))).collect(); if at.len() > 1 { return Err(fail(&c, format!("PLACE differs: {w} lies at {at:?}"))); } if at.first().is_some_and(|p| *p != key(&m.called[w])) { sums[4] += 1; } } }
        // folders of a person who changed nothing but that: as they left it
        if does > 4 && !last && crash == 0 && !give { let now = c.tree(d); let less = |l: &Vec<String>| l.iter().filter(|x| { let k = key(x); !going.contains(&k) && !k.match_indices('/').any(|i| going.contains(&k[..i.0])) }).cloned().collect::<Vec<_>>(); if less(&now.1) != less(&left.1) && now.0 == left.0 { return Err(fail(&c, format!("FOLDERS are not as left on D{}: {:?}", d + 1, left.1))); } }
        m.mine.clear();
    }
    Ok(sums)
}
/// Those who are connected talk until nothing happens any more.
fn rest(c: &mut Case, on: &[usize], ask: bool) -> bool {
    let mut calm = 0;
    for _ in 0..80 {
        let mut still = true;
        for &d in on {
            let mut waiting = BTreeSet::new();
            let t = c.devs[d].eng.as_mut().unwrap().disk.now();
            let mut fine = false;
            c.act(d, |e| { let l = if ask { e.ask(t)? } else { e.scan(usize::MAX)? }; let mut a = e.apply()?; let mut round = 0; while a.more { still = false; a = e.apply()?; round += 1; assert!(round < 3000, "goes round in a circle"); } still &= l.changes == 0 && a.done == 0 && a.waiting.is_empty() && !a.look && !a.more; waiting = a.waiting; fine = true; Ok(()) });
            still &= fine;
            let gives = c.devs[0].eng.as_ref().unwrap().core.gives;
            for &o in on { if o != d { c.give(o, d, &waiting); if !gives || d == 0 { c.tell(d, o, 1000); } } }
        }
        let g: BTreeSet<_> = on.iter().map(|d| c.devs[*d].eng.as_ref().unwrap().core.digest()).collect();
        if still && (g.len() == 1 || c.devs[0].eng.as_ref().unwrap().core.gives) { calm += 1; } else { calm = 0; }
        if calm == 2 { return true; } // the first ones have heard now what the last one said
    }
    false
}
#[test]
fn calm_same() { calm_many(false) }
#[test]
fn calm_copies() { calm_many(true) }
fn calm_many(give: bool) {
    let get = |k: &str, d: u64| std::env::var(k).ok().and_then(|x| x.parse().ok()).unwrap_or(d);
    let (cases, seed, flaw, again) = (get("CASES", 3000), get("SEED", 1), Flaw(get("FLAW", 0) as u32), true);
    if let Ok(s) = std::env::var("ONLY") { match calm_world(s.parse().unwrap(), flaw, give, again) { Ok(_) => println!("fine"), Err(e) => panic!("{e}") } return; }
    let bad = std::sync::Mutex::new(BTreeMap::<String, (u64, usize, String)>::new());
    let sums = std::sync::Mutex::new([0u64; 5]);
    let t = std::time::Instant::now();
    std::panic::set_hook(Box::new(|_| {}));
    std::thread::scope(|s| for i in 0..6 { let (bad, sums) = (&bad, &sums); s.spawn(move || for c in (i..cases).step_by(6) {
        let sd = seed.wrapping_mul(1_000_000_007).wrapping_add(c).wrapping_mul(0x9E3779B97F4A7C15);
        let r = std::panic::catch_unwind(|| calm_world(sd, flaw, give, again)).unwrap_or_else(|e| Err(format!("seed {sd}: PANIC {:?}", e.downcast_ref::<String>().map(|s| s.as_str()).or(e.downcast_ref::<&str>().copied()))));
        match r { Ok(x) => { let mut s = sums.lock().unwrap(); for k in 0..5 { s[k] += x[k]; } }, Err(e) => {
            println!("failing: {}", e.lines().next().unwrap_or(""));
            let first = e.lines().next().unwrap_or("").split_once(": ").map_or("", |x| x.1).to_string();
            let kind = first.split(" on D").next().unwrap_or("").split(": ").next().unwrap_or("").chars().take(60).collect::<String>();
            let mut b = bad.lock().unwrap(); let l = e.lines().count(); let x = b.entry(kind).or_insert((0, usize::MAX, String::new())); x.0 += 1; if l < x.1 { x.1 = l; x.2 = e; } } }
    }); });
    let _ = std::panic::take_hook();
    let s = sums.into_inner().unwrap();
    println!("{cases} calm worlds, give {give}, {:.1} s: {} visits, {} files deleted by an answer, {} kept, {} put back, {} not under the last name", t.elapsed().as_secs_f64(), s[0], s[1], s[2], s[3], s[4]);
    let b = bad.into_inner().unwrap();
    for (k, (n, _, e)) in &b { println!("### {k}: {n} times, the shortest:\n{e}"); }
    assert!(b.is_empty());
}
/// Calm worlds in which something once went wrong, and the repair that each led to. See `once_failed`.
#[test]
fn calm_once_failed() {
    let mut blind = vec![];
    for (seed, flaw, give, what) in CALM_ONCE_FAILED {
        if let Err(e) = calm_world(*seed, Flaw(0), *give, true) { panic!("again: {what}\n{e}"); }
        if matches!(std::panic::catch_unwind(|| calm_world(*seed, Flaw(*flaw), *give, true)), Ok(Ok(_))) { blind.push((seed, what)); }
    }
    assert!(blind.is_empty(), "these worlds do not notice any more when a rule is missing: {blind:?}");
}
const CALM_ONCE_FAILED: &[(u64, u32, bool, &str)] = &[
    (6464619208830902745, 62, true, "one of two versions is deleted, and the safe copy keeps it"),
    (12333095806877893047, 89, true, "the folder of a safe copy that makes room takes no name under which a kept file lies"),
    (8745521597932464765, 47, false, "what is asked about does not come back before the answer"),
    (258919612478730969, 53, false, "a name that is used again long after the question is a file of its own"),
    (8472602708535021463, 53, true, "the same where the other one keeps a safe copy"),
    (10569178332409711717, 57, false, "a deleted folder does not come back when its files turn up elsewhere"),
    (8363191261136533048, 58, false, "that the old file steps aside saves it from nobody who deletes it at the same time"),
    (9887345323647374090, 59, false, "of one file two versions are asked about, each deleted when it had the plain name"),
    (1038023227498277463, 60, false, "what is put back may have become the second version meanwhile"),
];
