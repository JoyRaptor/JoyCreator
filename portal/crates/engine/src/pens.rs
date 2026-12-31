//! What a pen really sends, and what its ends and buttons do. One small record for each kind of pen seen here, kept
//! on the device that has the pen. PEN.md says what a page shows of it. No link and no Windows here.
//!
//! A button counts only when it was seen up and then down while the pen was near. A pen that claims its button from
//! the moment it comes near or touches, and never lets go of it, so draws like any other.

use std::{fs, path::{Path, PathBuf}, time::{Duration, Instant}};

use joyportal_contract::pen::{BUTTON, BUTTON_2, ERASER, TOUCHING};
use serde_json::{Map, Value, json};

const FILE: &str = "pens.json";
/// The most pens remembered; the one longest unused goes first.
const MOST: usize = 24;
/// "Press the button you mean" waits this long.
const LEARN: Duration = Duration::from_secs(60);
/// Two more buttons, in what a shell hands over only: the contract's points have no room for them.
pub(crate) const BUTTON_3: u32 = 64;
pub(crate) const BUTTON_4: u32 = 128;

/// The four buttons a pen can have here, in order.
const BUTTONS: [(&str, u32); 4] =
    [("side", BUTTON as u32), ("second", BUTTON_2 as u32), ("third", BUTTON_3), ("fourth", BUTTON_4)];

/// What a button does.
#[derive(Clone, Debug, PartialEq, Eq)]
pub(crate) enum Act {
    None,
    Right,
    Middle,
    Erase,
    /// Held as long as the button is.
    Keys(String, Vec<u16>),
}

impl Act {
    fn read(s: &str) -> Option<Act> {
        Some(match s {
            "none" => Act::None,
            "right" => Act::Right,
            "middle" => Act::Middle,
            "erase" => Act::Erase,
            _ => {
                let keys = s.strip_prefix("keys:")?;
                Act::Keys(keys.to_owned(), crate::pads::chord(keys)?)
            }
        })
    }

    fn text(&self) -> String {
        match self {
            Act::None => "none".into(),
            Act::Right => "right".into(),
            Act::Middle => "middle".into(),
            Act::Erase => "erase".into(),
            Act::Keys(keys, _) => format!("keys:{keys}"),
        }
    }
}

/// One kind of pen.
#[derive(Clone, Debug, PartialEq)]
pub(crate) struct Pen {
    pub id: String,
    name: String,
    /// What it was seen to do.
    tilt: bool,
    pressure: bool,
    pub hover: bool,
    eraser_seen: bool,
    /// Which buttons, as places in [`BUTTONS`].
    pressed: u8,
    /// What he chose.
    acts: [Act; 4],
    /// Whether the tip, and the other end, rub out.
    tip_erases: bool,
    end_erases: bool,
    /// Left and right change places.
    swap: bool,
    /// Buttons this pen says the wrong way round: down when they are up.
    invert: u8,
    /// A button already down when the pen comes near counts too.
    early: bool,
    /// Pressure below `from` is nothing, from `full` on it is all; `bend` above 1 is softer at first.
    from: f64,
    full: f64,
    bend: f64,
}

impl Pen {
    fn new(id: &str) -> Pen {
        Pen {
            id: id.to_owned(),
            name: String::new(),
            tilt: false,
            pressure: false,
            hover: false,
            eraser_seen: false,
            pressed: 0,
            acts: [Act::Right, Act::Middle, Act::None, Act::None],
            tip_erases: false,
            end_erases: true,
            swap: false,
            invert: 0,
            early: false,
            from: 0.0,
            full: 1.0,
            bend: 1.0,
        }
    }

    /// A pen the shell says nothing about.
    fn unnamed() -> Pen {
        Pen { hover: true, ..Pen::new("") }
    }

    fn json(&self) -> Value {
        let names = |bits: u8| -> Vec<&str> {
            BUTTONS.iter().enumerate().filter(|(i, _)| bits & 1 << i != 0).map(|(_, b)| b.0).collect()
        };
        let end = |erases: bool| if erases { "erase" } else { "draw" };
        let mut v = json!({
            "id": self.id, "name": self.name,
            "seen": {"tilt": self.tilt, "pressure": self.pressure, "hover": self.hover, "eraser": self.eraser_seen,
                     "buttons": names(self.pressed)},
            "tip": end(self.tip_erases), "eraser": end(self.end_erases),
            "swap": self.swap, "invert": names(self.invert), "early": self.early,
            "from": self.from, "full": self.full, "bend": self.bend,
        });
        for (i, (name, _)) in BUTTONS.iter().enumerate() {
            v[*name] = self.acts[i].text().into();
        }
        v
    }

    /// Take over the choices in `v`. All or nothing: `None` when one cannot be done.
    fn choose(&self, v: &Map<String, Value>) -> Option<Pen> {
        let mut p = self.clone();
        let end = |v: &Value| match v.as_str()? {
            "erase" => Some(true),
            "draw" => Some(false),
            _ => None,
        };
        let number = |v: &Value, low: f64, high: f64| v.as_f64().filter(|n| (low..=high).contains(n));
        for (key, v) in v {
            if let Some(i) = BUTTONS.iter().position(|b| b.0 == key) {
                p.acts[i] = Act::read(v.as_str()?)?;
                continue;
            }
            match key.as_str() {
                "tip" => p.tip_erases = end(v)?,
                "eraser" => p.end_erases = end(v)?,
                "swap" => p.swap = v.as_bool()?,
                "early" => p.early = v.as_bool()?,
                "invert" => p.invert = bits(v)?,
                "from" => p.from = number(v, 0.0, 0.9)?,
                "full" => p.full = number(v, 0.05, 1.0)?,
                "bend" => p.bend = number(v, 0.2, 5.0)?,
                _ => {}
            }
        }
        (p.full - p.from >= 0.05).then_some(p)
    }

    fn read(v: &Value) -> Option<Pen> {
        let mut p = Pen::new(v["id"].as_str()?).choose(v.as_object()?)?;
        let seen = &v["seen"];
        p.name = v["name"].as_str().unwrap_or_default().to_owned();
        p.tilt = seen["tilt"] == true;
        p.pressure = seen["pressure"] == true;
        p.hover = seen["hover"] == true;
        p.eraser_seen = seen["eraser"] == true;
        p.pressed = bits(&seen["buttons"]).unwrap_or(0);
        Some(p)
    }

    pub(crate) fn press(&self, p: f64) -> f64 {
        ((p - self.from) / (self.full - self.from)).clamp(0.0, 1.0).powf(self.bend)
    }
}

fn bits(v: &Value) -> Option<u8> {
    v.as_array()?.iter().try_fold(0, |all, name| {
        let i = BUTTONS.iter().position(|b| Some(b.0) == name.as_str())?;
        Some(all | 1 << i)
    })
}

/// The buttons in what a shell says, as places in [`BUTTONS`].
fn buttons(raw: u32) -> u8 {
    BUTTONS.iter().enumerate().filter(|(_, b)| raw & b.1 != 0).fold(0, |all, (i, _)| all | 1 << i)
}

/// One pen in someone's hand: what of its buttons counts.
#[derive(Clone, Default)]
pub(crate) struct Hand {
    near: bool,
    touching: bool,
    last: u8,
    /// Down, but not by a person as far as we can tell.
    ignored: u8,
    /// Came near, or touched where the pen never hovers, without these: so they are not stuck.
    clean: u8,
    /// Keys held for a button.
    pub keys: Vec<u16>,
    /// The middle button is held, so for now the pen is a mouse.
    pub middle: bool,
    /// The middle button came up while the pen touches: it draws nothing until it is lifted.
    pub quiet: bool,
}

/// What one moment of the pen means.
#[derive(Debug, PartialEq, Eq)]
pub(crate) struct Meaning {
    /// The contract's flags for buttons and ends.
    pub flags: u8,
    pub middle: bool,
    pub keys: Vec<u16>,
}

impl Hand {
    /// The next moment, with the shell's flags.
    pub fn feel(&mut self, pen: &Pen, raw: u32) -> Meaning {
        let touching = raw & u32::from(TOUCHING) != 0;
        let now = buttons(raw) ^ pen.invert;
        let comes = !self.near || (!pen.hover && touching && !self.touching);
        if comes {
            // Where a pen never hovers, its button can only be pressed before it touches: then one that has also
            // touched without it is believed.
            let real = if pen.hover { 0 } else { self.clean };
            self.ignored = now & !real;
            self.clean |= !now;
        } else if touching && !self.touching {
            self.ignored |= now & !self.last;
        }
        if pen.early {
            self.ignored = 0;
        }
        self.ignored &= now;
        self.quiet &= touching;
        (self.near, self.touching, self.last) = (true, touching, now);

        let mut m = Meaning { flags: 0, middle: false, keys: Vec::new() };
        let mut right = pen.swap;
        let mut erase = if raw & u32::from(ERASER) != 0 { pen.end_erases } else { pen.tip_erases };
        for (i, act) in pen.acts.iter().enumerate() {
            if now & !self.ignored & 1 << i == 0 {
                continue;
            }
            match act {
                Act::None => {}
                Act::Right => right = !pen.swap,
                Act::Middle => m.middle = true,
                Act::Erase => erase = true,
                Act::Keys(_, keys) => m.keys.extend(keys.iter().filter(|k| !m.keys.contains(k)).collect::<Vec<_>>()),
            }
        }
        m.flags = if right { BUTTON } else { 0 } | if erase { ERASER } else { 0 };
        m
    }

    /// The pen left. What it held is the caller's to let go.
    pub fn leave(&mut self) {
        *self = Hand { clean: self.clean, ..Hand::default() };
    }
}

/// "Press the button you mean."
struct Learn {
    since: Instant,
    /// The buttons and touch at rest.
    rest: Option<(u8, bool)>,
}

impl Learn {
    /// The button or end he meant, and whether the pen says it the wrong way round.
    fn feel(&mut self, raw: u32) -> Option<(&'static str, bool)> {
        if raw & u32::from(ERASER) != 0 {
            return Some(("eraser", false));
        }
        let (now, touching) = (buttons(raw), raw & u32::from(TOUCHING) != 0);
        let (rest, touched) = *self.rest.get_or_insert((now, touching));
        if touched != touching {
            // What changes with the touch itself was not pressed.
            self.rest = Some((now, touching));
            return None;
        }
        let i = (now ^ rest).trailing_zeros() as usize;
        BUTTONS.get(i).map(|b| (b.0, rest & 1 << i != 0))
    }
}

/// The pens seen on this device.
pub(crate) struct Known {
    file: PathBuf,
    /// The last used first.
    list: Vec<Pen>,
    learn: Option<Learn>,
}

/// Something a page wants to know.
pub(crate) type News = Vec<(&'static str, Value)>;

impl Known {
    pub fn load(dir: &Path) -> Known {
        let file = dir.join(FILE);
        let all: Vec<Value> = fs::read(&file).ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or_default();
        Known { file, list: all.iter().filter_map(Pen::read).take(MOST).collect(), learn: None }
    }

    fn save(&self) -> Result<(), String> {
        let all: Vec<Value> = self.list.iter().map(Pen::json).collect();
        let next = self.file.with_extension("new");
        fs::write(&next, Value::Array(all).to_string())
            .and_then(|()| fs::rename(&next, &self.file))
            .map_err(|_| "The choice for the pen could not be saved.".to_owned())
    }

    pub fn json(&self) -> Value {
        json!({"pens": self.list.iter().map(Pen::json).collect::<Vec<_>>(), "learning": self.learn.is_some()})
    }

    /// The pen the shell says it is (`{id, name, tilt, pressure}`), and what these moments show of it.
    pub fn meet(&mut self, said: &Value, raws: &[u32], news: &mut News) -> Pen {
        let Some(id) = said["id"].as_str().filter(|id| !id.is_empty() && id.len() <= 200) else {
            return Pen::unnamed();
        };
        let at = self.list.iter().position(|p| p.id == id);
        let mut p = at.map_or_else(|| Pen::new(id), |i| self.list.remove(i));
        let before = at.map(|_| p.clone());
        if let Some(name) = said["name"].as_str() {
            p.name = name.chars().filter(|c| !c.is_control()).take(80).collect();
        }
        p.tilt |= said["tilt"] == true;
        p.pressure |= said["pressure"] == true;
        p.hover |= said["hover"] == true;
        for raw in raws {
            p.eraser_seen |= raw & u32::from(ERASER) != 0;
            p.pressed |= buttons(*raw);
        }
        self.list.insert(0, p.clone());
        self.list.truncate(MOST);
        if before.as_ref() != Some(&p) {
            let _ = self.save(); // It is learned again next time.
            news.push(("pens", self.json()));
        }
        p
    }

    /// While he is asked to press a button the pen draws nothing. True: that is so now.
    pub fn learned(&mut self, pen: &Pen, raws: &[u32], news: &mut News) -> bool {
        self.learn.take_if(|l| l.since.elapsed() > LEARN);
        let Some(learn) = &mut self.learn else { return false };
        if let Some((what, invert)) = raws.iter().find_map(|r| learn.feel(*r)) {
            self.learn = None;
            news.push(("pen_heard", json!({"id": pen.id, "what": what, "invert": invert})));
        }
        true
    }

    /// `pens`, `pen_set`, `pen_forget` and `pen_learn`.
    pub fn command(&mut self, cmd: &str, args: &Value) -> Result<Value, String> {
        let find = |list: &[Pen]| {
            let id = args["id"].as_str().unwrap_or_default();
            list.iter().position(|p| p.id == id).ok_or_else(|| "That pen is not known here.".to_owned())
        };
        match cmd {
            "pen_set" => {
                let i = find(&self.list)?;
                let new = args.as_object().and_then(|v| self.list[i].choose(v));
                let old = std::mem::replace(&mut self.list[i], new.ok_or("A pen cannot do that.")?);
                if let Err(why) = self.save() {
                    self.list[i] = old;
                    return Err(why);
                }
            }
            "pen_forget" => {
                let i = find(&self.list)?;
                self.list.remove(i);
                self.save()?;
            }
            "pen_learn" => {
                let on = args["stop"] != true;
                self.learn = on.then(|| Learn { since: Instant::now(), rest: None });
            }
            _ => {}
        }
        Ok(self.json())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const T: u32 = TOUCHING as u32;
    const S: u32 = BUTTON as u32;
    const S2: u32 = BUTTON_2 as u32;
    const E: u32 = ERASER as u32;

    fn hovering() -> Pen {
        Pen { hover: true, ..Pen::new("p") }
    }

    fn with(pen: &Pen, v: Value) -> Pen {
        pen.choose(v.as_object().unwrap()).unwrap()
    }

    /// The flags of each moment.
    fn feel(pen: &Pen, hand: &mut Hand, raws: &[u32]) -> Vec<u8> {
        raws.iter().map(|r| hand.feel(pen, *r).flags).collect()
    }

    #[test]
    fn a_button_pressed_near_the_glass_is_right_click() {
        let got = feel(&hovering(), &mut Hand::default(), &[0, S, S | T, S | T, S, 0, T]);
        assert_eq!(got, [0, BUTTON, BUTTON, BUTTON, BUTTON, 0, 0]);
    }

    #[test]
    fn a_pen_that_always_claims_its_button_draws() {
        // From the moment it comes near.
        assert_eq!(feel(&hovering(), &mut Hand::default(), &[S, S, S | T, S | T, S, S | T]), [0; 6]);
        // Only while it touches, stroke after stroke.
        assert_eq!(feel(&hovering(), &mut Hand::default(), &[0, S | T, S | T, 0, S | T, 0]), [0; 6]);
        // Where a pen is not seen before it touches, each touch is a first one.
        let mut hand = Hand::default();
        assert_eq!(feel(&Pen::new("p"), &mut hand, &[S | T, S | T, S, S | T]), [0; 4]);
    }

    #[test]
    fn a_pen_never_seen_hovering_has_its_button_once_it_touched_without() {
        let mut hand = Hand::default();
        assert_eq!(feel(&Pen::new("p"), &mut hand, &[T, 0, S | T, S | T, 0, T]), [0, 0, BUTTON, BUTTON, 0, 0]);
    }

    #[test]
    fn held_before_it_came_counts_when_he_says_so_and_after_a_new_press() {
        assert_eq!(feel(&hovering(), &mut Hand::default(), &[S, 0, S | T]), [0; 3]);
        assert_eq!(feel(&hovering(), &mut Hand::default(), &[S, 0, S, S | T]), [0, 0, BUTTON, BUTTON]);
        let early = with(&hovering(), json!({"early": true}));
        assert_eq!(feel(&early, &mut Hand::default(), &[S, S | T]), [BUTTON; 2]);
    }

    #[test]
    fn the_second_button_is_its_own() {
        let mut hand = Hand::default();
        hand.feel(&hovering(), 0);
        let m = hand.feel(&hovering(), S2);
        assert_eq!((m.flags, m.middle), (0, true));
        let keys = with(&hovering(), json!({"second": "keys:ctrl+z"}));
        let m = hand.feel(&keys, S2);
        assert_eq!((m.flags, m.middle, m.keys), (0, false, vec![0xE0, 0x1D]));
    }

    #[test]
    fn swapped_roles_ends_and_buttons_said_the_wrong_way_round() {
        let swap = with(&hovering(), json!({"swap": true}));
        assert_eq!(feel(&swap, &mut Hand::default(), &[0, T, 0, S, S | T]), [BUTTON, BUTTON, BUTTON, 0, 0]);
        let tip = with(&hovering(), json!({"eraser": "draw"}));
        assert_eq!(feel(&tip, &mut Hand::default(), &[E, E | T]), [0, 0]);
        assert_eq!(feel(&hovering(), &mut Hand::default(), &[E, E | T]), [ERASER; 2]);
        let wrong = with(&hovering(), json!({"invert": ["side"]}));
        assert_eq!(feel(&wrong, &mut Hand::default(), &[S, S | T, S, 0, T]), [0, 0, 0, BUTTON, BUTTON]);
    }

    #[test]
    fn pressure_keeps_its_range_or_the_one_he_chose() {
        assert_eq!(hovering().press(0.37), 0.37);
        assert_eq!(hovering().press(1.4), 1.0);
        let p = with(&hovering(), json!({"from": 0.1, "full": 0.6, "bend": 2.0}));
        assert_eq!((p.press(0.05), p.press(0.6)), (0.0, 1.0));
        assert!((p.press(0.35) - 0.25).abs() < 1e-9);
    }

    #[test]
    fn learning_hears_the_button_and_which_way_round_it_is() {
        let hear = |raws: &[u32]| {
            let mut l = Learn { since: Instant::now(), rest: None };
            raws.iter().find_map(|r| l.feel(*r))
        };
        assert_eq!(hear(&[0, 0, S2]), Some(("second", false)));
        assert_eq!(hear(&[S, S, 0]), Some(("side", true)));
        assert_eq!(hear(&[0, BUTTON_3]), Some(("third", false)));
        assert_eq!(hear(&[E]), Some(("eraser", false)));
        // It claims the button with each touch: nobody pressed it.
        assert_eq!(hear(&[0, S | T, S | T, 0, S | T]), None);
    }

    #[test]
    fn a_pen_is_met_once_and_what_he_chose_is_kept() {
        let dir = tempfile::tempdir().unwrap();
        let mut known = Known::load(dir.path());
        let said = json!({"id": "1:2:x", "name": "Pen", "tilt": true});
        let mut news = News::new();
        known.meet(&said, &[0, S], &mut news);
        known.meet(&said, &[0, S], &mut news);
        assert_eq!(news.len(), 1, "told once");
        known.command("pen_set", &json!({"id": "1:2:x", "side": "keys:ctrl+z", "swap": true})).unwrap();
        for bad in [json!({"side": "keys:nokey"}), json!({"from": 0.9, "full": 0.1}), json!({"tip": "sing"})] {
            let mut bad = bad;
            bad["id"] = "1:2:x".into();
            assert!(known.command("pen_set", &bad).is_err());
        }
        let again = Known::load(dir.path()).json();
        assert_eq!(again["pens"], known.json()["pens"]);
        assert_eq!(again["pens"][0]["side"], "keys:ctrl+z");
        assert_eq!(again["pens"][0]["seen"]["buttons"], json!(["side"]));
        assert_eq!(again["pens"][0]["seen"]["hover"], false);
    }
}
