// ---------- the calm world: what must come out is known exactly ----------
/// Everybody who is connected hears of everything before the next person does something. `ok`: contents that must lie on every
/// device, except where they are asked about. A device may be away for a while: then nobody touches what somebody else has touched since.
/// All of it is done long after the question, so a name that is used again is a file of its own.
/// `give`: D1 only gives, the others keep a safe copy: they must hold all that D1 ever had, except what was written over there.
struct Calm { /** Getting back its own name must be nobody's doing. Not checked everywhere: if two gave their file the same name while apart, one of them is named. */ strict: bool, /** Who ever gave what which name. */ gave: BTreeSet<(u64, usize, String)>, /** What somebody deleted, was asked about, and kept. */ kept: BTreeSet<u64>, /** Who ever deleted what. */ rid: BTreeSet<(u64, usize)>, /** Somebody ruined something. */ ruined: bool, ok: BTreeSet<u64>, asked: Vec<BTreeSet<u64>>, dead: BTreeSet<u64>, /** It was changed by something odd, and a person said that this was meant. */ meant: BTreeSet<u64>, copy: Vec<BTreeSet<u64>>, called: BTreeMap<u64, String>, /** Made while the device was away from the others, and which of those got another name before anybody heard of them. */ born: BTreeSet<u64>, named: BTreeSet<u64>, mine: BTreeMap<u64, usize>, /** Who had it in hand since everybody last compared. */ did: BTreeSet<(u64, usize)>, ever: BTreeSet<(u64, usize)>, /** What a person is asked about because it was damaged, and what lies there now. */ odd: Vec<BTreeMap<u64, u64>>, /** Which contents ever had this name. */ homes: BTreeMap<String, BTreeSet<u64>>, /** Whose they were first. */ first: BTreeMap<u64, usize> }
impl Calm {
    /// It goes on as another version.
    fn next(&mut self, o: u64, t: u64) { let name = self.called.get(&o).cloned().unwrap_or_default(); self.called.insert(t, name); for s in [&mut self.born, &mut self.named] { if s.contains(&o) { s.insert(t); } } }
    /// It gets another name from a person.
    fn name(&mut self, w: u64, p: String) { self.called.insert(w, p); if self.born.contains(&w) { self.named.insert(w); } else { self.named.remove(&w); } }
    /// Whoever has something damaged in its place is still asked, or that would get past the question.
    fn forget(&mut self, w: u64, dead: bool) { self.ok.remove(&w); for (a, o) in self.asked.iter_mut().zip(&self.odd) { if !o.contains_key(&w) { a.remove(&w); } } if dead { self.dead.insert(w); } }
}
/// The worlds in which getting back its own name must be nobody's doing.
const STRICT: [u64; 1] = [4769153378962178188];
fn above(k: &str) -> Vec<String> { let mut all = vec![]; let mut u = up(k); while let Some(x) = u { u = up(&x); all.push(x); } all }
fn dirs_for(w: &mut World, p: &str) { for x in above(p).into_iter().rev() { w.fs.dirs.entry(key(&x)).or_insert(x); } }
/// Who shares with whom: all the same; one gives and the others keep a safe copy; or all the same but the last one, which only receives.
#[derive(Clone, Copy, Debug, PartialEq)]
enum Group { Same, Give, One }
fn calm_world(seed: u64, flaw: Flaw, group: Group, names_again: bool, ruin: bool, undo: bool) -> Result<[u64; 5], String> {
    let (give, one) = (group == Group::Give, group == Group::One);
    let rng = Rc::new(RefCell::new(Rng(seed)));
    let book = Rc::new(RefCell::new(Book::default()));
    let r = |n: usize| rng.borrow_mut().below(n);
    let mut c = Case { devs: vec![], rng: rng.clone(), book: book.clone(), flaw, lives: 0, backup: vec![], last: String::new(), whose: BTreeMap::new(), portion: [(usize::MAX, Duration::MAX), (1, Duration::ZERO), (3, Duration::ZERO)][r(3)], open: vec![] };
    let n = if one { 3 + r(2) } else { 2 + r(3) };
    let only_gets = |d: usize| give && d > 0 || one && d == n - 1;
    let crash = if r(2) == 0 { 0 } else { 25 };
    let names: BTreeMap<u64, String> = (1..9).map(|i| (i, format!("D{i}"))).collect();
    for d in 0..n {
        let core = Core { me: d as u64 + 1, names: names.clone(), flaw, gives: give && d == 0, keep: only_gets(d), kept: one && !only_gets(d), joining: only_gets(d), young: Some(BTreeSet::new()), ..Default::default() };
        let w = World { unsure: BTreeSet::new(), name: d + 1, fs: Fs::default(), undo: vec![], saved: (core.clone(), vec![]), durable: (core.clone(), vec![]), mirror: core, rng: rng.clone(), book: book.clone(), crash, race: 0, busy: 0, gap: r(2) == 0, numbers: r(4) != 0, reuse: r(3) == 0, coarse: r(5) == 0,
            drift: [0, 0, -1_000_000, 1_000_000][r(4)], inos: d as u64 * 1_000_000, vacated: BTreeMap::new(), tight: true, quiet: false, tally: 0, away: false, dark: None, late: vec![], late_saved: vec![], late_durable: vec![], pages: vec![], traces: vec![], looked: 0, low: 0, known: Noted::default() };
        c.devs.push(Dev { eng: None, w: Some(w) });
        c.start(d, false);
    }
    let fail = |c: &Case, why: String| -> String {
        let mut s = format!("seed {seed}: {why}\n  calm, devices {n}, crash {crash}, {group:?}, portion {:?}\n", c.portion.0);
        for l in &c.book.borrow().said { s += &format!("    {l}\n"); }
        for d in 0..n { s += &format!("  D{} has {:?}, asks about {:?}\n", d + 1, c.tree(d), c.questions(d)); }
        s
    };
    let lies = |c: &Case, d: usize| -> BTreeMap<u64, String> { c.devs[d].eng.as_ref().unwrap().disk.fs.files.values().map(|(p, x)| (x.what, p.clone())).collect() };
    let mut m = Calm { strict: STRICT.contains(&seed) || std::env::var_os("STRICT").is_some(), gave: BTreeSet::new(), kept: BTreeSet::new(), rid: BTreeSet::new(), homes: BTreeMap::new(), first: BTreeMap::new(), ruined: false, ok: BTreeSet::new(), asked: vec![BTreeSet::new(); n], dead: BTreeSet::new(), meant: BTreeSet::new(), copy: vec![BTreeSet::new(); n], called: BTreeMap::new(), born: BTreeSet::new(), named: BTreeSet::new(), mine: BTreeMap::new(), did: BTreeSet::new(), ever: BTreeSet::new(), odd: vec![BTreeMap::new(); n] };
    let mut old: Vec<BTreeSet<(String, Id)>> = vec![BTreeSet::new(); n]; // a list that somebody looked at earlier
    let mut off: Option<usize> = None;
    let mut waited: BTreeSet<String> = BTreeSet::new();
    let mut ids: Vec<BTreeMap<u64, Id>> = vec![BTreeMap::new(); n];
    let mut sums = [0u64; 5];
    let mut lay: Vec<Vec<(usize, BTreeMap<(String, u64), i32>)>> = vec![vec![]; n];
    let steps = 4 + r(26);
    let mut hist: Vec<Vec<Step>> = vec![vec![]; n];
    for step in 0..=steps {
        let last = step == steps;
        for (w, p) in &m.called { m.homes.entry(key(p)).or_default().insert(*w); }
        for (w, d) in &m.mine { m.first.entry(*w).or_insert(*d); }
        m.did.extend(m.mine.iter().map(|x| (*x.0, *x.1))); m.ever.extend(m.mine.iter().map(|x| (*x.0, *x.1)));
        if last { off = None; } else if n > 2 && r(6) == 0 {
            off = match off { Some(_) => None, None => Some(if give { 1 + r(n - 1) } else { r(n) }) };
            if off.is_none() && !rest(&mut c, &(0..n).collect::<Vec<_>>(), crash > 0) { return Err(fail(&c, "does not come to rest".into())); }
            if off.is_none() { m.mine.clear(); }
            m.born.clear();
            book.borrow_mut().said.push(off.map_or("  (all are connected)".into(), |o| format!("D{} is away from the others", o + 1)));
        }
        let d = if give { 0 } else { r(n - one as usize) };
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
                    let odd = m.odd[d].remove(w);
                    // one of two versions was moved out meanwhile, and is a file of its own by now: nobody can say exactly what must come out
                    let own = (0..n).any(|o| c.devs[o].eng.as_ref().unwrap().core.index.values().any(|e| what(&e.hash) == *w && e.id != k.1));
                    if odd.is_some() && !keep.contains(&k.0) && own { return Ok(sums); }
                    if keep.contains(&k.0) { sums[2] += 1; m.kept.insert(*w); } else { sums[1] += 1; m.rid.insert((*w, d)); m.forget(*w, true); if let Some(t) = odd { // it was meant
                        for x in &mut m.copy { x.remove(w); }
                        m.ok.insert(t); m.mine.insert(t, d);
                        m.meant.insert(*w);
                        m.next(*w, t);
                    } }
                }
                if last && !rest(&mut c, &(0..n).collect::<Vec<_>>(), crash > 0) { return Err(fail(&c, "does not come to rest".into())); }
            }
        } else if does == 3 { old[d] = c.questions(d).into_keys().collect(); continue; }
        else if does == 4 { let p = r(2) == 0; c.start(d, p); }
        else if undo && does > 7 && crash == 0 { // puts back some of what this device has in its list
            // an answer may still be on its way to the disk
            rest(&mut c, &[d], false);
            let here = lies(&c, d);
            let kept: BTreeSet<u64> = c.devs[d].eng.as_ref().unwrap().disk.fs.taken.values().map(|n| n.what).collect();
            let mut pick: Vec<Step> = vec![];
            for _ in 0..1 + r(4) {
                if hist[d].is_empty() { break; }
                let s = hist[d][r(hist[d].len())].clone();
                let (a, b) = (s.was.as_ref().map(|x| what(&x.hash)), s.now.as_ref().map(|x| what(&x.hash)));
                if a.into_iter().chain(b).any(|w| w & ODD != 0 || m.asked.iter().any(|q| q.contains(&w)) || off.is_some() && m.mine.get(&w).is_some_and(|o| *o != d)) { continue; }
                if a != b && a.is_some_and(|a| !kept.contains(&a) || m.ok.contains(&a)) { continue; }
                // somebody who is away is still asked about it, and has not heard that it was deleted and came back
                if off.is_some() && a.into_iter().chain(b).any(|w| (0..n).any(|o| c.questions(o).values().any(|q| *q == w))) { continue; }
                // what is still to come may get another name if something else has its own by now
                if b.is_some_and(|b| !here.contains_key(&b) && m.ok.contains(&b) && c.devs[d].eng.as_ref().unwrap().core.index.get(&key(&m.called[&b])).is_some_and(|e| what(&e.hash) != b)) { continue; }
                // nobody can say which of two files with the same contents is meant, nor how a folder is spelled that came anew
                if a.into_iter().chain(b).any(|w| c.devs.iter().any(|o| o.eng.as_ref().unwrap().core.index.values().filter(|e| what(&e.hash) == w).count() > 1)) { continue; }
                if a == b && s.was.as_ref().zip(s.now.as_ref()).is_some_and(|(p, q)| key(&p.path) == key(&q.path)) { continue; }
                if pick.iter().all(|p| p.id != s.id && p.was.as_ref().map(|x| x.hash) != s.was.as_ref().map(|x| x.hash)) { pick.push(s); }
            }
            if pick.is_empty() { continue; }
            let short = |x: &Option<joyportal_sync::diary::Side>| x.as_ref().map(|x| (x.path.clone(), what(&x.hash)));
            c.devs[d].eng.as_ref().unwrap().disk.say(format!("PUTS BACK, in the list: {:?}", pick.iter().map(|s| (short(&s.was), short(&s.now))).collect::<Vec<_>>()));
            // what was deleted comes back only if nothing else has become of that file since
            let known: BTreeSet<Id> = { let k = &c.devs[d].eng.as_ref().unwrap().core; k.index.values().chain(k.asked.files.values()).map(|e| e.id).collect() };
            let want: Vec<bool> = pick.iter().map(|s| short(&s.now).map_or(if s.left { !here.contains_key(&short(&s.was).unwrap().1) } else { !known.contains(&s.id) }, |(p, b)| here.get(&b).cloned().or_else(|| m.ok.contains(&b).then(|| m.called[&b].clone())).is_some_and(|q| c.devs[d].eng.as_ref().unwrap().core.index.get(&key(&q)).is_none_or(|e| e.id == s.id) && key(&q) == key(&p) && (q == p || !short(&s.was).is_some_and(|w| w.0 != p && key(&w.0) == key(&p)))))).collect();
            let mut ok = vec![];
            c.act(d, |e| { ok = e.put_back(&pick.iter().collect::<Vec<_>>(), 1 + step as u64)?; Ok(()) });
            // it is done at once, before anybody does anything else
            rest(&mut c, &[d], false);
            if ok != want { return Err(fail(&c, format!("PUT BACK {ok:?} and not {want:?}"))); }
            for (s, _) in pick.iter().zip(ok).filter(|x| x.1) {
                sums[3] += 1;
                let (a, b) = (short(&s.was), short(&s.now));
                if let Some((_, b)) = &b { m.mine.insert(*b, d); }
                match (a, b) {
                    (None, Some((_, b))) => m.forget(b, true),
                    (Some((p, a)), None) => { m.dead.remove(&a); m.ok.insert(a); m.mine.insert(a, d); m.named.remove(&a); m.called.insert(a, p); }
                    (Some((p, a)), Some((q, b))) => {
                        if a != b { book.borrow_mut().replaced.insert(b); m.forget(b, false); for x in &mut m.copy { x.remove(&b); } m.dead.remove(&a); m.ok.insert(a); m.mine.insert(a, d); }
                        let name = if p != q { p } else { m.called.get(&b).cloned().unwrap_or(q) };
                        m.named.remove(&a); m.called.insert(a, name);
                    }
                    _ => {}
                }
            }
        }
        else { // a person sits down there
            let ask = crash > 0 || r(3) > 0;
            let seen = lies(&c, d);
            let was: BTreeSet<String> = seen.values().map(|p| key(p)).collect();
            let mut used: BTreeSet<u64> = BTreeSet::new(); // between two looks nobody does two things to one file: the engine sees only the end
            for _ in 0..1 + r(4) {
                let before: BTreeMap<u64, String> = lies(&c, d);
                used.extend(before.iter().filter(|x| seen.get(x.0) != Some(x.1)).map(|x| *x.0));
                let free: BTreeSet<u64> = c.devs[d].eng.as_ref().unwrap().disk.fs.files.values().map(|f| f.1.what).chain(m.asked[d].iter().copied()).filter(|w| !used.contains(w) && !m.odd[d].contains_key(w) && w & ODD == 0 && (off.is_none() || m.mine.get(w).is_none_or(|o| *o == d))).collect();
                // where something damaged lies in the way, a file may have another name here than elsewhere, and this device has not seen that one
                let elsewhere: BTreeSet<u64> = if m.ruined { before.iter().filter(|x| (0..n).any(|o| lies(&c, o).get(x.0).is_some_and(|p| key(p) != key(x.1)))).map(|x| *x.0).collect() } else { BTreeSet::new() };
                let free: BTreeSet<u64> = free.difference(&elsewhere).copied().collect();
                let here: Vec<(String, u64)> = c.devs[d].eng.as_ref().unwrap().disk.fs.files.iter().map(|(k, f)| (k.clone(), f.1.what)).filter(|x| free.contains(&x.1)).collect();
                let mut hidden: BTreeSet<String> = c.questions(d).into_keys().map(|k| k.0).collect();
                for o in 0..n { for (w, p) in lies(&c, o) { if m.asked[d].contains(&w) { hidden.insert(key(&p)); } } } // also under the name it has got elsewhere
                // using the name of something that this device is asked about gives that one another name. Not if somebody else has done
                // something to it meanwhile
                let apart: BTreeSet<String> = if off.is_none() { BTreeSet::new() } else { c.questions(d).into_iter().filter(|q| m.mine.get(&q.1).is_some_and(|o| *o != d)).flat_map(|q| (0..n).filter_map(|o| lies(&c, o).get(&q.1).map(|p| key(p))).chain([q.0.0]).collect::<Vec<_>>()).collect() };
                // others have it too, so it can come back from there
                let there: BTreeSet<u64> = (0..n).filter(|o| *o != d && off != Some(*o)).flat_map(|o| lies(&c, o).into_keys()).collect();
                let all = ["a.md", "b.md", "A.md", "c", "x/a.md", "x/b.md", "y/a.md", "x/y/a.md", "x", "Z/q.md", "d.md", "e.md"];
                let p = all[r(all.len())].to_string();
                let clash = |p: &str| { let k = key(p); hidden.iter().any(|h| *h == k || h.starts_with(&format!("{k}/")) || k.starts_with(&format!("{h}/"))) };
                let can = |fs: &Fs, p: &str| { let k = key(p); !apart.iter().any(|h| *h == k || h.starts_with(&format!("{k}/")) || k.starts_with(&format!("{h}/"))) && !above(&k).iter().any(|x| fs.files.contains_key(x)) && !fs.files.contains_key(&k) && !fs.dirs.contains_key(&k) && !was.contains(&k) && !was.iter().any(|x| x.starts_with(&format!("{k}/")) || k.starts_with(&format!("{x}/"))) && (names_again || !clash(p)) };
                let moved_out: BTreeSet<u64> = m.odd[d].keys().filter(|w| (0..n).any(|x| c.devs[x].eng.as_ref().unwrap().core.index.values().any(|e| what(&e.hash) == **w && ids[d].get(*w).is_some_and(|i| *i != e.id)))).copied().collect();
                let w = &mut c.devs[d].eng.as_mut().unwrap().disk;
                w.undo.clear();
                if ruin && r(3) == 0 { // a program ruins something, or somebody does something to what is ruined
                    m.ruined = true;
                    let bad = |w: &mut World| loop { let t = w.fresh() | ODD; if t % 7 != 0 { return t; } };
                    if !m.odd[d].is_empty() && r(2) == 0 {
                        let (o, t) = { let i = r(m.odd[d].len()); m.odd[d].iter().nth(i).map(|x| (*x.0, *x.1)).unwrap() };
                        let Some(k) = w.fs.files.iter().find(|f| f.1.1.what == t).map(|f| f.0.clone()) else { return Err(fail(&c, format!("what is damaged is gone before the answer: {o}"))) };
                        // somebody else has decided about the good one while apart: then both may stay, and nobody can say exactly what must come out
                        match if off.is_some() && m.mine.get(&o).is_some_and(|x| *x != d) { 0 } else { r(3) } {
                            0 => { let t = bad(w); w.say(format!("RUINS {k} once more: {o}")); let now = w.now(); let time = w.time(now); let f = &mut w.fs.files.get_mut(&k).unwrap().1; (f.what, f.mtime) = (t, time); m.odd[d].insert(o, t); }
                            1 => {
                                if moved_out.contains(&o) { return Ok(sums); }
                                w.person_edits(&k, r(2) == 0);
                                while w.fs.files[&k].1.what % 7 == 0 { w.person_edits(&k, false); }
                                let t = w.fs.files[&k].1.what;
                                book.borrow_mut().replaced.insert(o);
                                m.odd[d].remove(&o); m.asked[d].remove(&o); m.forget(o, false); for x in &mut m.copy { x.remove(&o); }
                                m.ok.insert(t); m.mine.insert(t, d); m.mine.insert(o, d);
                                m.next(o, t);
                            }
                            _ => { w.fs.files.remove(&k); w.say(format!("deletes the damaged {k}: {o}")); waited.insert(k.clone()); m.rid.insert((o, d)); m.odd[d].remove(&o); m.mine.insert(o, d); if !m.ok.contains(&o) { m.asked[d].remove(&o); } }
                        }
                        continue;
                    }
                    let v: Vec<_> = here.iter().filter(|x| there.contains(&x.1) && m.ok.contains(&x.1) && !m.asked[d].contains(&x.1)).collect();
                    if v.is_empty() { continue; }
                    let (k, o) = v[r(v.len())].clone();
                    let t = bad(w);
                    let lock = format!("{}.lock", w.fs.files[&k].0);
                    if r(4) == 0 && can(&w.fs, &lock) { // as programs do that want money for it
                        w.say(format!("LOCKS {k}: {o}, now {t}"));
                        let mut x = w.fs.files.remove(&k).unwrap().1;
                        (x.what, x.mtime) = (t, { let now = w.now(); w.time(now) });
                        if r(2) == 0 { x.ino = w.ino(); }
                        w.fs.files.insert(key(&lock), (lock.clone(), x));
                        m.rid.insert((o, d));
                        m.mine.insert(o, d);
                        if ask { m.asked[d].insert(o); } else { m.forget(o, true); }
                        m.ok.insert(t); m.mine.insert(t, d); m.called.insert(t, lock); if off == Some(d) { m.born.insert(t); }
                        continue;
                    }
                    w.say(format!("RUINS {k}: {o}"));
                    let (now, i) = (w.now(), w.ino());
                    let time = w.time(now);
                    let f = &mut w.fs.files.get_mut(&k).unwrap().1;
                    (f.what, f.mtime) = (t, time);
                    if r(2) == 0 { f.ino = i; }
                    m.mine.insert(o, d);
                    if ask { m.asked[d].insert(o); m.odd[d].insert(o, t); continue; }
                    book.borrow_mut().replaced.insert(o);
                    m.forget(o, false); for x in &mut m.copy { x.remove(&o); }
                    m.ok.insert(t); m.mine.insert(t, d);
                    m.next(o, t);
                    continue;
                }
                match r(100) {
                    0..32 => if can(&w.fs, &p) {
                        let (mut t, now, i) = (w.fresh(), w.now(), w.ino());
                        while group != Group::Same && t % 7 == 0 { t = w.fresh(); }
                        let time = w.time(now);
                        w.say(format!("makes {p}: {t}"));
                        dirs_for(w, &p);
                        w.fs.files.insert(key(&p), (p.clone(), Node { ino: i, what: t, mtime: time }));
                        m.ok.insert(t); m.mine.insert(t, d); m.called.insert(t, p); if off == Some(d) { m.born.insert(t); }
                    },
                    32..47 => if !here.is_empty() {
                        let (k, o) = here[r(here.len())].clone();
                        w.person_edits(&k, r(2) == 0);
                        while group != Group::Same && w.fs.files[&k].1.what % 7 == 0 { w.person_edits(&k, false); }
                        let t = w.fs.files[&k].1.what;
                        m.forget(o, false); for x in &mut m.copy { x.remove(&o); }
                        m.ok.insert(t); m.mine.insert(t, d); m.mine.insert(o, d);
                        m.next(o, t);
                    },
                    47..66 => {
                        let v: Vec<_> = here.iter().filter(|x| !ask || there.contains(&x.1)).collect();
                        if v.is_empty() { continue; }
                        let (k, o) = v[r(v.len())].clone();
                        let p = w.fs.files.remove(&k).unwrap().0;
                        w.say(format!("deletes {p}: {o}"));
                        m.rid.insert((o, d));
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
                        w.fs.folk.insert(key(&p));
                        dirs_for(w, &p);
                        w.fs.files.insert(key(&p), (p.clone(), x));
                        m.mine.insert(o, d); m.name(o, p);
                        // it was deleted elsewhere, but could not go here yet because of something damaged: now it is a file of its own.
                        // Not if it was only changed there, and that was meant: then the new contents get the new name
                        if m.dead.contains(&o) && !m.meant.contains(&o) && !m.odd[d].is_empty() { m.dead.remove(&o); m.ok.insert(o); }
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
                        m.asked[d].remove(&o); m.mine.insert(o, d); m.name(o, to);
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
                        for (k, o) in inside { w.fs.files.remove(&k); m.rid.insert((o, d)); if ask && m.ok.contains(&o) { m.asked[d].insert(o); } else { m.forget(o, true); } m.mine.insert(o, d); }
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
                        for f in w.fs.files.keys().filter(|f| f.starts_with(&pre)).cloned().collect::<Vec<_>>() { let (p, y) = w.fs.files.remove(&f).unwrap(); let q = format!("{to}{}", &p[x.len()..]); m.mine.insert(y.what, d); m.name(y.what, q.clone()); w.fs.files.insert(key(&q), (q, y)); }
                        for y in w.fs.dirs.keys().filter(|y| **y == x || y.starts_with(&pre)).cloned().collect::<Vec<_>>() { let p = w.fs.dirs.remove(&y).unwrap(); let p = format!("{to}{}", &p[x.len()..]); w.fs.dirs.insert(key(&p), p); }
                    }
                }
            }
            sums[0] += 1;
            for (k, f) in &c.devs[d].eng.as_ref().unwrap().disk.fs.files { if m.mine.get(&f.1.what) == Some(&d) { m.gave.insert((f.1.what, d, k.clone())); } }
            // the look that asks, or the ordinary one
            c.devs[d].eng.as_ref().unwrap().disk.say(if ask { "LOOK, and asks".into() } else { "LOOK".into() });
            for _ in 0..60 { let mut done = false; let t = c.devs[d].eng.as_mut().unwrap().disk.now(); c.act(d, |e| { if ask { e.damage = Damage::Ask(t); } let mut l = if ask { e.ask(t)? } else { e.scan(usize::MAX)? }; if l.odd > 0 { e.damage = Damage::Let; l = e.scan(usize::MAX)?; } e.damage = Damage::Hold; if std::env::var("ONLY").is_ok() { e.disk.say(format!("   -> changes {} deleted {} asked {} held {} unread {} waiting {:?} plans {:?} index {:?} gone {:?}", l.changes, l.deleted, l.asked, l.held, l.unread, l.waiting, e.disk.saved.1, e.core.index.keys().collect::<Vec<_>>(), e.core.recs.values().filter(|r| !r.dir).flat_map(|r| r.place.live.iter().map(|p| p.1.clone())).collect::<Vec<_>>())); } done = true; Ok(()) }); if done { break; } }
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
        for o in 0..n { for ((_, id), w) in c.questions(o) { ids[o].insert(w, id); } }
        for o in 0..n {
            // the same contents can lie here as another file too, and somebody is asked only about this one
            let asks: BTreeSet<u64> = c.questions(o).into_values().collect();
            // what somebody has moved out of a file with two versions is a file of its own by now, and nobody is asked about that one
            for e in c.devs[o].eng.as_ref().unwrap().core.index.values() { let w = what(&e.hash); if m.asked[o].contains(&w) && !asks.contains(&w) && ids[o].get(&w).is_some_and(|i| *i != e.id) && !m.odd[o].contains_key(&w) { m.asked[o].remove(&w); } }
            // so too if it was given the name of a file that was deleted a moment ago, for then it is taken for that one
            let as_other: Vec<u64> = m.asked[o].iter().filter(|w| !asks.contains(*w) && !m.odd[o].contains_key(*w) && ids[o].get(*w).is_some_and(|i| { let k = &c.devs[o].eng.as_ref().unwrap().core; k.recs.get(i).is_none_or(|r| !k.is_somewhere(r)) && (0..n).any(|x| c.devs[x].eng.as_ref().unwrap().core.index.values().any(|e| what(&e.hash) == **w && e.id != *i)) })).copied().collect();
            for w in as_other { m.asked[o].remove(&w); }
            if !m.odd[o].is_empty() { let gone: Vec<u64> = m.asked[o].iter().filter(|w| !asks.contains(*w) && !m.odd[o].contains_key(*w) && ids[o].get(*w).is_some_and(|i| (0..n).any(|x| c.devs[x].eng.as_ref().unwrap().core.index.values().any(|e| what(&e.hash) == **w && e.id != *i)))).copied().collect(); for w in gone { m.asked[o].remove(&w); } }
            let is: BTreeSet<u64> = lies(&c, o).into_keys().filter(|w| !m.odd[o].values().any(|t| t == w)).collect();
            for (w, t) in &m.odd[o] {
                let at = c.devs[o].eng.as_ref().unwrap().disk.fs.files.iter().find(|f| f.1.1.what == *t).map(|f| f.0.clone());
                if !at.is_some_and(|k| c.questions(o).iter().any(|q| q.0.0 == k && q.1 == w)) { return Err(fail(&c, format!("DAMAGED one was taken away or is not asked about on D{}: {w}", o + 1))); }
            }
            if only_gets(o) { if let Some(w) = m.ok.iter().find(|w| !is.contains(w) && !(0..n).any(|x| m.asked[x].contains(w))) { return Err(fail(&c, format!("MISSING in the safe copy on D{}: {w}", o + 1))); }
                m.copy[o].extend(is.iter().filter(|w| !book.borrow().replaced.contains(w)));
                if let Some(w) = m.copy[o].difference(&is).next() { return Err(fail(&c, format!("LOST from the safe copy on D{}: {w}", o + 1))); } continue; }
            // the one that was moved out lies here as a file of its own, although the damaged one in its old place is still asked about
            let own = |w: &u64| (m.odd[o].contains_key(w) || asks.contains(w)) && c.devs[o].eng.as_ref().unwrap().core.index.values().any(|e| what(&e.hash) == *w && ids[o].get(w).is_some_and(|i| *i != e.id));
            let must: BTreeSet<u64> = m.ok.iter().filter(|w| !m.asked[o].contains(*w) || own(w)).copied().collect();
            // something new has to wait as long as something damaged lies in its place
            let odd: Vec<String> = c.devs[o].eng.as_ref().unwrap().disk.fs.files.iter().filter(|f| m.odd[o].values().any(|t| *t == f.1.1.what)).map(|f| f.0.clone()).collect();
            let direct = |w: &u64| (0..n).filter_map(|x| lies(&c, x).get(w).map(|p| key(p))).any(|p| odd.iter().any(|k| *k == p || p.starts_with(&format!("{k}/")) || k.starts_with(&format!("{p}/"))));
            // and what gets the name of a folder, as long as something that waits like that lies in there
            let stays: Vec<String> = if odd.is_empty() { vec![] } else { lies(&c, o).iter().filter(|x| direct(x.0)).map(|x| key(x.1)).collect() };
            // or the only good one is here, and the place it is to get is taken by something damaged: it waits in the history for the answer
            let mine: Vec<(u64, String)> = c.devs[o].eng.as_ref().unwrap().core.view().0.into_iter().map(|(k, i)| (what(&i.hash), k)).collect();
            let taken = |w: &u64| c.devs[o].eng.as_ref().unwrap().disk.fs.taken.values().any(|n| n.what == *w) && mine.iter().any(|(x, k)| x == w && odd.contains(k));
            let blocked = |w: &u64| direct(w) || taken(w) || !stays.is_empty() && (0..n).filter_map(|x| lies(&c, x).get(w).map(|p| key(p))).any(|p| stays.iter().any(|k| k.starts_with(&format!("{p}/"))));
            if let Some(w) = must.difference(&is).find(|w| !blocked(w)) { return Err(fail(&c, format!("LOST on D{}: {w}", o + 1))); }
            // and an older version stays until the newer one has a place
            let waits = must.difference(&is).any(|w| blocked(w));
            if let Some(w) = is.difference(&must).find(|w| !waits || m.asked[o].contains(w)) { return Err(fail(&c, format!("{} on D{}: {w}", if m.asked[o].contains(w) { "BACK though asked about" } else if m.dead.contains(w) { "BACK though deleted" } else { "TOO MUCH" }, o + 1))); }
            let q: BTreeSet<u64> = c.questions(o).into_values().collect();
            if q != m.asked[o] { return Err(fail(&c, format!("QUESTION on D{}: it is about {q:?} and should be about {:?}", o + 1, m.asked[o]))); }
        }
        if !give { for w in &m.ok {
            let there: Vec<(usize, String)> = (0..n).filter(|o| !only_gets(*o)).filter_map(|o| lies(&c, o).get(w).map(|p| (o, key(p)))).collect();
            // where something damaged lies in the way, it keeps its other name until the answer
            let in_way = |o: usize| c.devs[o].eng.as_ref().unwrap().disk.fs.files.iter().any(|f| m.odd[o].values().any(|t| *t == f.1.1.what) && there.iter().any(|x| x.1 == *f.0 || x.1.starts_with(&format!("{}/", f.0)) || f.0.starts_with(&format!("{}/", x.1))));
            let held = |o: usize| !m.odd[o].is_empty() && m.ok.iter().any(|w| !m.asked[o].contains(w) && !lies(&c, o).contains_key(w));
            let at: BTreeSet<String> = there.iter().filter(|x| !in_way(x.0) && !held(x.0)).map(|x| x.1.clone()).collect(); if at.len() > 1 { return Err(fail(&c, format!("PLACE differs: {w} lies at {at:?}"))); } if at.first().is_some_and(|p| *p != key(&m.called[w])) { sums[4] += 1; }
                // whoever gives a new file a name before anybody else hears of it, finds it under that name
                let leaf = |p: &str| p.rsplit('/').next().unwrap_or(p).to_string();
                let called = leaf(&key(&m.called[w]));
                let (stem, end) = called.rsplit_once('.').map_or((called.as_str(), String::new()), |x| (x.0, format!(".{}", x.1)));
                // unless somebody else had a file of that very name too, and has renamed it after others had it: then these are two versions of one
                let shared = m.homes.get(&key(&m.called[w])).is_some_and(|h| h.iter().any(|o| o != w && (m.first.get(o) != m.first.get(w) || m.kept.contains(o))));
                if !shared && m.named.contains(w) && at.first().is_some_and(|p| { let l = leaf(p); l != called && !(l.starts_with(&format!("{stem} (")) && l.ends_with(&end)) }) { return Err(fail(&c, format!("NAME: {w} was called {} and lies at {at:?}", m.called[w]))); } } }
        // folders of a person who changed nothing but that: as they left it
        if does > 4 && !last && crash == 0 && !give { let now = c.tree(d); let less = |l: &Vec<String>| l.iter().filter(|x| { let k = key(x); !going.contains(&k) && !k.match_indices('/').any(|i| going.contains(&k[..i.0])) }).cloned().collect::<Vec<_>>(); if less(&now.1) != less(&left.1) && now.0 == left.0 { return Err(fail(&c, format!("FOLDERS are not as left on D{}: {:?}", d + 1, left.1))); } }
        // and everybody's list says exactly this, and who did it
        m.did.extend(m.mine.iter().map(|x| (*x.0, *x.1))); m.ever.extend(m.mine.iter().map(|x| (*x.0, *x.1)));
        for (w, d) in &m.mine { m.first.entry(*w).or_insert(*d); }
        for o in 0..n { if let Some(e) = wrong_list(&mut c, o, &mut lay[o], &m, crash > 0, &mut hist[o]) { return Err(fail(&c, format!("LIST on D{}: {e}", o + 1))); } }
        for o in 0..n { if let Some(e) = wrong_record(c.devs[o].eng.as_ref().unwrap()) { return Err(fail(&c, format!("RECORD on D{}: {e}", o + 1))); } }
        m.mine.clear();
        // what somebody is still asked about shows in the list only after the answer
        m.did.retain(|x| (0..n).any(|o| c.questions(o).values().any(|w| *w == x.0)));
    }
    Ok(sums)
}
/// What lay here at any time as another version of the same file as these contents.
fn beside(pages: &[(u64, Vec<Step>, joyportal_sync::diary::Notes)], id: &Id, of: Option<u64>) -> BTreeSet<u64> {
    let (mut lies, mut out) = (BTreeSet::new(), BTreeSet::new());
    for s in pages.iter().flat_map(|p| &p.1).filter(|s| s.id == *id) {
        if let Some(x) = &s.was { lies.remove(&what(&x.hash)); }
        if let Some(x) = &s.now { lies.insert(what(&x.hash)); }
        if of.is_some_and(|w| lies.contains(&w)) { out.extend(lies.iter().copied()); }
    }
    out
}
/// What a device wrote down since the last rest must lead from what lay there to what lies there, and name who did it. `lay` is brought up
/// to date: what lay there at each rest, and how long the list was then. After a crash it goes on from an earlier one.
fn wrong_list(c: &mut Case, o: usize, lay: &mut Vec<(usize, BTreeMap<(String, u64), i32>)>, m: &Calm, crash: bool, hist: &mut Vec<Step>) -> Option<String> {
    let whose = c.whose.clone();
    let e = c.devs[o].eng.as_mut().unwrap();
    let (looked, low, len) = (e.disk.looked, e.disk.low, e.disk.pages.len());
    (e.disk.looked, e.disk.low) = (len, len);
    lay.retain(|l| l.0 <= low);
    let mut now: BTreeMap<(String, u64), i32> = BTreeMap::new();
    for x in e.core.index.values().chain(e.core.asked.files.values()) { *now.entry((x.path.clone(), what(&x.hash))).or_default() += 1; }
    // what waits for a place, or has to come once more, is no news either
    for x in e.disk.known.away.values().flatten() { *now.entry((x.0.path.clone(), what(&x.0.hash))).or_default() += 1; }
    // until it knew the folder, nothing was news
    let Some((from, mut is)) = lay.last().cloned() else { if e.disk.known.known.is_some() { lay.push((len, now)); } return None };
    lay.push((len, now.clone()));
    let notes: Vec<Step> = e.disk.pages[from..].iter().flat_map(|p| p.1.clone()).collect();
    // what was seen once already
    let old: Vec<Step> = e.disk.pages[from..looked.clamp(from, len)].iter().flat_map(|p| p.1.clone()).collect();
    let mut all = Diary::default();
    for (i, n) in notes.iter().enumerate() { all.add(1 + i as i64, std::slice::from_ref(n), &|s| if s.by != 0 { s.by } else { whose.get(&s.life).map_or(0, |d| *d as u64 + 1) }); }
    hist.extend(all.0.values().flat_map(|s| s.steps.values().flatten()).cloned());
    for s in all.0.values() { for t in s.steps.values().flatten() {
        let w = (t.was.as_ref().map(|x| what(&x.hash)), t.now.as_ref().map(|x| what(&x.hash)));
        if let Some(x) = &t.was { *is.entry((x.path.clone(), what(&x.hash))).or_default() -= 1; }
        if let Some(x) = &t.now { *is.entry((x.path.clone(), what(&x.hash))).or_default() += 1; }
        if crash || old.contains(t) { continue; }
        // two versions of one file have one name: whoever renames one renames both
        let kin: BTreeSet<u64> = if t.what() == What::Renamed { e.core.recs.get(&t.id).into_iter().flat_map(|r| r.body.live.iter().map(|b| what(&b.1.hash)).chain(r.dead.iter().map(|b| what(&b.hash))).chain(r.past.iter().map(|p| u64::from_be_bytes(*p))).chain(r.place.live.iter().flat_map(|p| if let joyportal_sync::core::Place::Gone { over, .. } = &p.1 { over.iter().map(what).collect() } else { vec![] }))).collect() } else { BTreeSet::new() };
        // also if they are two files by now
        let kin: BTreeSet<u64> = if t.what() == What::Renamed { kin.into_iter().chain(beside(&e.disk.pages, &t.id, w.0)).collect() } else { kin };
        let who: Vec<usize> = m.did.iter().filter(|x| Some(x.0) == w.0 || Some(x.0) == w.1 || kin.contains(&x.0)).map(|x| x.1 + 1).collect();
        let own = |x: &Option<joyportal_sync::diary::Side>| x.as_ref().is_some_and(|x| x.path.contains(" ("));
        // it gets its own name back, and this one did nothing to it since: that is nobody's doing
        if m.strict && s.mark != 0 && t.what() == What::Renamed && own(&t.was) && !own(&t.now) && !who.contains(&(s.mark as usize)) {
            return Some(format!("D{} is said to have renamed {:?}, and it only got its name back", s.mark, t.now.as_ref().map(|x| (&x.path, what(&x.hash))))); }
        // two files of one name become one, and take the capitals of either
        if t.what() == What::Renamed && t.was.as_ref().zip(t.now.as_ref()).is_some_and(|(a, b)| key(&a.path) == key(&b.path)) { continue; }
        // which of the others deleted one of two versions is not written down, nor who deleted what became of an older one, as long as the
        // other version is there; whoever did it here is known
        if s.mark == 0 && t.what() == What::Deleted && who.iter().any(|w| *w != o + 1) && e.core.recs.get(&t.id).is_some_and(|r| e.core.is_somewhere(r) || w.0.is_some_and(|w| r.dead.iter().any(|b| what(&b.hash) == w)) || t.was.as_ref().is_some_and(|w| r.past.contains(&w.hash[..8].try_into().unwrap())) || !t.was.as_ref().is_some_and(|w| r.place.live.iter().any(|p| matches!(&p.1, joyportal_sync::core::Place::Gone { over, .. } if over.contains(&w.hash))))) { continue; }
        // nor that it was replaced here, if another version of it got another name or stayed: that one is still what the file was
        if s.mark == 0 && t.what() == What::Deleted && who.contains(&(o + 1)) && t.was.as_ref().is_some_and(|x| m.homes.get(&key(&x.path)).is_some_and(|h| h.iter().any(|v| Some(*v) != w.0 && (m.ok.contains(v) || m.did.iter().any(|d| d.0 == *v)) && m.called.get(v).is_some_and(|p| key(p) != key(&x.path))))
            || e.core.recs.get(&t.id).is_some_and(|r| r.body.live.len() > 1)) { continue; }
        // the same if it was replaced elsewhere while this device waited for an answer about the other version
        if s.mark == 0 && m.ruined && t.what() == What::Deleted && own(&t.was) && e.core.recs.get(&t.id).is_some_and(|r| e.core.is_somewhere(r)) { continue; }
        // nor if two files were to have that name lately
        if s.mark == 0 && t.what() == What::Renamed && t.was.iter().chain(&t.now).any(|x| m.homes.get(&key(&x.path)).is_some_and(|h| h.iter().filter(|w| m.ok.contains(w) || m.did.iter().any(|x| x.0 == **w)).count() > 1)) { continue; }
        // whoever renamed it is not known any more once it had to make room for another file
        if s.mark == 0 && t.what() == What::Renamed && e.core.recs.get(&t.id).is_some_and(|r| format!("{:?}", r.place).contains("with: []")) { continue; }
        // nobody knows it, neither the list nor these notes
        if s.mark == 0 && who.is_empty() { continue; }
        if s.mark == 0 && std::env::var_os("ONLY").is_some() { println!("      D{} has nobody for {t:?}\n        its record {:?}", o + 1, e.core.recs.get(&t.id)); }
        if s.mark == 0 && !(t.what() == What::Renamed && (own(&t.was) || own(&t.now))) { return Some(format!("nobody is said to have done {:?} -> {:?}, and it was {who:?}", t.was.as_ref().map(|x| (&x.path, what(&x.hash))), t.now.as_ref().map(|x| (&x.path, what(&x.hash))))); }
        // it had to wait, because something damaged lay in its place
        if std::env::var_os("ONLY").is_some() { println!("      D{} notes {t:?}\n        its record {:?}", o + 1, e.core.recs.get(&t.id)); }
        if m.ruined && t.now.as_ref().is_some_and(|x| m.ever.contains(&(what(&x.hash), (s.mark as usize).wrapping_sub(1)))) { continue; }
        if m.ruined && t.what() == What::Renamed && (own(&t.was) || own(&t.now)) { continue; }
        // it was damaged here and waited for an answer, while somebody gave the file another name: now it gets that name here too
        if m.ruined && t.what() == What::Renamed && kin.iter().any(|w| m.ever.contains(&(*w, (s.mark as usize).wrapping_sub(1)))) { continue; }
        // or another version of it had that name then, and is a file of its own by now
        if t.what() == What::Renamed && t.now.as_ref().is_some_and(|x| m.homes.get(&key(&x.path)).is_some_and(|h| h.iter().any(|w| m.gave.contains(&(*w, (s.mark as usize).wrapping_sub(1), key(&x.path)))))) { continue; }
        // it gets back a name that somebody gave it long ago
        if s.mark != 0 && t.what() == What::Renamed && (own(&t.was) || own(&t.now)) && m.gave.iter().any(|x| (Some(x.0) == w.0 || Some(x.0) == w.1 || kin.contains(&x.0)) && x.1 + 1 == s.mark as usize && t.now.as_ref().is_some_and(|n| key(&n.path) == x.2)) { continue; }
        // two made a file of one name while apart, and the name of one of them counts for both: they gave it that name
        if s.mark != 0 && t.what() == What::Renamed && e.core.recs.get(&t.id).is_some_and(|r| r.place.live.len() > 1 && r.place.live.iter().any(|p| matches!(&p.1, joyportal_sync::core::Place::At { with, .. } if !with.is_empty()) && whose.get(&p.0.life).is_some_and(|d| *d as u64 + 1 == s.mark))) { continue; }
        // it comes back here after an answer: then whoever made it is named
        if t.was.is_none() && w.1.is_some_and(|x| m.first.get(&x).is_some_and(|d| *d + 1 == s.mark as usize) || m.ever.contains(&(x, (s.mark as usize).wrapping_sub(1)))) { continue; }
        // several deleted it, one after the other or while apart, and one of them is named
        if t.what() == What::Deleted && w.0.is_some_and(|w| m.rid.contains(&(w, (s.mark as usize).wrapping_sub(1)))) { continue; }
        // it was asked about here as damaged, while somebody changed it and somebody else deleted that
        if m.ruined && t.what() == What::Deleted && t.was.as_ref().is_some_and(|x| m.rid.iter().any(|y| y.1 + 1 == s.mark as usize && m.homes.get(&key(&x.path)).is_some_and(|h| h.contains(&y.0)))) { continue; }
        // whoever deleted what had become of it
        if t.what() == What::Deleted && e.core.recs.get(&t.id).is_some_and(|r| t.was.as_ref().is_some_and(|w| r.past.contains(&w.hash[..8].try_into().unwrap())) && r.place.live.iter().any(|p| matches!(p.1, joyportal_sync::core::Place::Gone { .. }) && whose.get(&p.0.life).is_some_and(|d| *d as u64 + 1 == s.mark))) { continue; }
        if s.mark != 0 && !who.contains(&(s.mark as usize)) { return Some(format!("D{} is said to have done {:?} -> {:?}, and it was {who:?}", s.mark, t.was.as_ref().map(|x| (&x.path, what(&x.hash))), t.now.as_ref().map(|x| (&x.path, what(&x.hash))))); }
    } }
    is.retain(|_, n| *n != 0);
    if is != now { return Some(format!("leads to {:?} and not to {:?}; it says {:?}", is.iter().filter(|k| now.get(k.0) != Some(k.1)).collect::<Vec<_>>(), now.iter().filter(|k| is.get(k.0) != Some(k.1)).collect::<Vec<_>>(), notes.iter().map(|t| (whose.get(&t.life), t.was.as_ref().map(|x| (&x.path, what(&x.hash))), t.now.as_ref().map(|x| (&x.path, what(&x.hash))))).collect::<Vec<_>>())); }
    None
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
            c.act(d, |e| { let l = if ask { e.ask(t)? } else { e.scan(usize::MAX)? }; let mut a = e.apply()?; let mut round = 0; while a.more { still = false; a = e.apply()?; round += 1; assert!(round < 3000, "goes round in a circle"); } still &= l.changes == 0 && a.done == 0 && a.waiting.is_empty() && !a.look && !a.more; if !still && std::env::var_os("ONLY").is_some() { println!("      not at rest on D{}: changes {} done {} waiting {:?} look {}", e.disk.name, l.changes, a.done, a.waiting.iter().map(what).collect::<Vec<_>>(), a.look); } waiting = a.waiting; fine = true; Ok(()) });
            still &= fine;
            let tells = !c.devs[d].eng.as_ref().unwrap().core.keep;
            for &o in on { if o != d { c.give(o, d, &waiting); if tells { still &= c.tell(d, o, 1000); } } }
        }
        let g: BTreeSet<_> = on.iter().filter(|d| !c.devs[**d].eng.as_ref().unwrap().core.keep).map(|d| c.devs[*d].eng.as_ref().unwrap().core.digest()).collect();
        if still && g.len() <= 1 { calm += 1; } else { calm = 0; }
        if calm == 2 { return true; } // the first ones have heard now what the last one said
    }
    false
}
#[test]
fn calm_same() { calm_many(Group::Same, false, false) }
#[test]
fn calm_damage() { calm_many(Group::Same, true, false) }
#[test]
fn calm_damage_copies() { calm_many(Group::Give, true, false) }
#[test]
fn calm_copies() { calm_many(Group::Give, false, false) }
/// The same, and now and then somebody puts back some of what the list of a device names.
#[test]
fn calm_undo() { calm_many(Group::Same, false, true) }
#[test]
fn calm_undo_copies() { calm_many(Group::Give, false, true) }
/// Some share a folder, and one device more only receives and never deletes.
#[test]
fn calm_one() { calm_many(Group::One, false, false) }
#[test]
fn calm_one_damage() { calm_many(Group::One, true, false) }
#[test]
fn calm_one_undo() { calm_many(Group::One, false, true) }
fn calm_many(group: Group, ruin: bool, undo: bool) {
    let get = |k: &str, d: u64| std::env::var(k).ok().and_then(|x| x.parse().ok()).unwrap_or(d);
    let (cases, seed, flaw, again) = (get("CASES", 3000), get("SEED", 1), Flaw(get("FLAW", 0) as u32), true);
    if let Ok(s) = std::env::var("ONLY") { match calm_world(s.parse().unwrap(), flaw, group, again, ruin, undo) { Ok(_) => println!("fine"), Err(e) => panic!("{e}") } return; }
    let bad = std::sync::Mutex::new(BTreeMap::<String, (u64, usize, String)>::new());
    let sums = std::sync::Mutex::new([0u64; 5]);
    let t = std::time::Instant::now();
    std::panic::set_hook(Box::new(|_| {}));
    let threads = std::thread::available_parallelism().map_or(4, |n| n.get()).min(14) as u64;
    std::thread::scope(|s| for i in 0..threads { let (bad, sums) = (&bad, &sums); s.spawn(move || for c in (i..cases).step_by(threads as usize) {
        let sd = apart(seed.wrapping_mul(1_000_000_007).wrapping_add(c));
        let r = std::panic::catch_unwind(|| calm_world(sd, flaw, group, again, ruin, undo)).unwrap_or_else(|e| Err(format!("seed {sd}: PANIC {:?}", e.downcast_ref::<String>().map(|s| s.as_str()).or(e.downcast_ref::<&str>().copied()))));
        match r { Ok(x) => { let mut s = sums.lock().unwrap(); for k in 0..5 { s[k] += x[k]; } }, Err(e) => {
            println!("failing: {}", e.lines().next().unwrap_or(""));
            let first = e.lines().next().unwrap_or("").split_once(": ").map_or("", |x| x.1).to_string();
            let kind = first.split(" on D").next().unwrap_or("").split(": ").next().unwrap_or("").chars().take(60).collect::<String>();
            let mut b = bad.lock().unwrap(); let l = e.lines().count(); let x = b.entry(kind).or_insert((0, usize::MAX, String::new())); x.0 += 1; if l < x.1 { x.1 = l; x.2 = e; } } }
    }); });
    let _ = std::panic::take_hook();
    let s = sums.into_inner().unwrap();
    println!("{cases} calm worlds, {group:?}, {:.1} s: {} visits, {} files deleted by an answer, {} kept, {} put back, {} not under the last name", t.elapsed().as_secs_f64(), s[0], s[1], s[2], s[3], s[4]);
    let b = bad.into_inner().unwrap();
    for (k, (n, _, e)) in &b { println!("### {k}: {n} times, the shortest:\n{e}"); }
    assert!(b.is_empty());
}
