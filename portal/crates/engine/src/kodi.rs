//! The Kodi that runs on this computer, spoken to over its own JSON-RPC (TCP, on without a setting). Only ever on this
//! computer itself: the address is written here and nothing that comes from a device can change it. Kodi is never
//! started and nothing in it is set. What it says is never logged.

use std::{
    io::{self, Read, Write},
    net::{Ipv4Addr, SocketAddr, TcpStream},
    path::{Path, PathBuf},
    time::{Duration, Instant},
};

use serde_json::{Value, json};

/// Where Kodi listens, unless its own hidden settings file says otherwise.
pub const PORT: u16 = 9090;

/// What a shell knows of the Kodi here.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Kodi {
    /// Its port on this computer.
    pub port: u16,
    /// The folders it may keep its pictures in ("Thumbnails"). They are only read.
    pub pictures: Vec<PathBuf>,
}

const NOT_OPEN: &str = "Kodi is not open on that computer.";
const NO_ANSWER: &str = "Kodi did not answer.";
const CANNOT: &str = "Kodi could not do that.";

/// The most films and shows told at once.
pub(crate) const ITEMS_MAX: usize = 60;
/// The longest thing Kodi may say, and how long it may take.
const SAID_MAX: usize = 8 << 20;
const PATIENCE: Duration = Duration::from_secs(8);
/// A kept picture is far smaller than this.
const PICTURE_MAX: u64 = 24 << 20;
const EPISODES_MAX: usize = 5000;
const NAME_MAX: usize = 200;

/// Cuts a stream of JSON objects apart, as they come.
#[derive(Default)]
struct Cutter {
    buf: Vec<u8>,
    seen: usize,
    depth: usize,
    text: bool,
    escaped: bool,
}

impl Cutter {
    /// The next whole one, if it is there.
    fn next(&mut self) -> Option<Vec<u8>> {
        while let Some(&b) = self.buf.get(self.seen) {
            self.seen += 1;
            if self.text {
                match b {
                    _ if self.escaped => self.escaped = false,
                    b'\\' => self.escaped = true,
                    b'"' => self.text = false,
                    _ => {}
                }
                continue;
            }
            match b {
                b'"' => self.text = true,
                b'{' | b'[' => self.depth += 1,
                b'}' | b']' => {
                    self.depth = self.depth.saturating_sub(1);
                    if self.depth == 0 {
                        let rest = self.buf.split_off(self.seen);
                        self.seen = 0;
                        return Some(std::mem::replace(&mut self.buf, rest));
                    }
                }
                _ => {}
            }
        }
        None
    }
}

/// A connection to it.
pub(crate) struct Line {
    stream: TcpStream,
    cutter: Cutter,
    last: u64,
    /// It said something about its player since this was last taken.
    stirred: bool,
}

/// A film or show of its library.
pub(crate) struct Found {
    pub id: String,
    pub name: String,
    pub sub: String,
    /// Kodi's name for its poster; may be empty.
    pub art: String,
}

/// What runs now.
#[derive(Clone, Default, PartialEq, Eq)]
pub(crate) struct Film {
    pub title: String,
    pub sub: String,
    pub at: u64,
    pub length: u64,
    pub playing: bool,
    /// Kodi's names for its pictures; may be empty.
    pub wide: String,
    pub logo: String,
}

fn short(s: &str) -> String {
    let s: String = s.chars().filter(|c| !c.is_control()).collect();
    let end = s.char_indices().map(|(i, c)| i + c.len_utf8()).take_while(|e| *e <= NAME_MAX).last().unwrap_or(0);
    s[..end].trim().to_owned()
}

fn text(v: &Value) -> &str {
    v.as_str().unwrap_or("")
}

/// The first of these that it has. Its stand-ins for a missing picture and frames of the film itself are none.
fn art(item: &Value, names: &[&str]) -> String {
    let none = |a: &str| a.is_empty() || a.len() > 4000 || a.starts_with("image://Default") || a.starts_with("image://video@");
    let found = names.iter().map(|n| text(&item["art"][*n])).find(|a| !none(a));
    found.unwrap_or("").to_owned()
}

fn ms(t: &Value) -> u64 {
    let n = |k: &str| t[k].as_u64().unwrap_or(0).min(100_000);
    ((n("hours") * 60 + n("minutes")) * 60 + n("seconds")) * 1000 + n("milliseconds")
}

fn year(v: &Value) -> Option<u64> {
    v["year"].as_u64().filter(|y| *y > 1800)
}

/// Title and the line below it.
fn called(item: &Value) -> (String, String) {
    let title = Some(text(&item["title"])).filter(|t| !t.is_empty()).unwrap_or(text(&item["label"]));
    let show = text(&item["showtitle"]);
    if show.is_empty() {
        return (short(title), year(item).map(|y| y.to_string()).unwrap_or_default());
    }
    let place = match (item["season"].as_i64(), item["episode"].as_i64()) {
        (Some(s), Some(e)) if s >= 0 && e > 0 => format!("S{s} E{e}"),
        _ => String::new(),
    };
    let sub = [place.as_str(), title].into_iter().filter(|p| !p.is_empty()).collect::<Vec<_>>().join(" · ");
    (short(show), short(&sub))
}

impl Line {
    pub(crate) fn open(port: u16) -> Result<Line, String> {
        let at = SocketAddr::from((Ipv4Addr::LOCALHOST, port));
        let stream = TcpStream::connect_timeout(&at, Duration::from_millis(700)).map_err(|_| NOT_OPEN)?;
        let set = stream.set_write_timeout(Some(Duration::from_secs(2))).and_then(|()| stream.set_nodelay(true));
        set.map_err(|_| NOT_OPEN)?;
        let mut line = Line { stream, cutter: Cutter::default(), last: 0, stirred: false };
        // Another program may have this port: it is asked nothing more then.
        if line.ask("JSONRPC.Ping", json!({})).is_ok_and(|v| v == "pong") { Ok(line) } else { Err(NOT_OPEN.into()) }
    }

    /// The next thing it says; `None` when nothing came until then.
    fn hear(&mut self, until: Instant) -> Result<Option<Value>, String> {
        let mut piece = [0u8; 16 * 1024];
        loop {
            if let Some(whole) = self.cutter.next() {
                let said: Value = serde_json::from_slice(&whole).map_err(|_| NO_ANSWER)?;
                self.stirred |= text(&said["method"]).starts_with("Player.");
                return Ok(Some(said));
            }
            let left = until.saturating_duration_since(Instant::now());
            if left.is_zero() {
                return Ok(None);
            }
            self.stream.set_read_timeout(Some(left)).map_err(|_| NO_ANSWER)?;
            match self.stream.read(&mut piece) {
                Ok(0) => return Err(NOT_OPEN.into()),
                Ok(n) if self.cutter.buf.len() + n > SAID_MAX => return Err(NO_ANSWER.into()),
                Ok(n) => self.cutter.buf.extend_from_slice(&piece[..n]),
                Err(e) if matches!(e.kind(), io::ErrorKind::WouldBlock | io::ErrorKind::TimedOut) => return Ok(None),
                Err(e) if e.kind() == io::ErrorKind::Interrupted => {}
                Err(_) => return Err(NOT_OPEN.into()),
            }
        }
    }

    fn ask(&mut self, method: &str, params: Value) -> Result<Value, String> {
        self.last += 1;
        let id = self.last;
        let ask = json!({"jsonrpc": "2.0", "id": id, "method": method, "params": params}).to_string();
        self.stream.write_all(ask.as_bytes()).map_err(|_| NOT_OPEN)?;
        let until = Instant::now() + PATIENCE;
        loop {
            let Some(mut said) = self.hear(until)? else { return Err(NO_ANSWER.into()) };
            if said["id"] == id {
                return if said["error"].is_null() { Ok(said["result"].take()) } else { Err(CANNOT.into()) };
            }
        }
    }

    /// Waits this long, or until it says something of its player. An error: it is gone.
    pub(crate) fn wait(&mut self, long: Duration) -> Result<bool, String> {
        let until = Instant::now() + long;
        while !self.stirred {
            if self.hear(until)?.is_none() {
                return Ok(false);
            }
        }
        Ok(std::mem::take(&mut self.stirred))
    }

    fn player(&mut self) -> Result<Option<Value>, String> {
        let all = self.ask("Player.GetActivePlayers", json!({}))?;
        Ok(all.as_array().into_iter().flatten().find(|p| p["type"] == "video").map(|p| p["playerid"].clone()))
    }

    /// What runs. `known` is what was told before: its name and pictures are asked again only when they may be others.
    pub(crate) fn film(&mut self, known: Option<&Film>) -> Result<Option<Film>, String> {
        let Some(id) = self.player()? else { return Ok(None) };
        let p = self.ask("Player.GetProperties", json!({"playerid": id, "properties": ["time", "totaltime", "speed"]}))?;
        let (at, length) = (ms(&p["time"]), ms(&p["totaltime"]));
        let playing = p["speed"].as_i64().unwrap_or(0) != 0;
        if let Some(k) = known.filter(|k| k.length == length) {
            return Ok(Some(Film { at, length, playing, ..k.clone() }));
        }
        let wish = json!({"playerid": id, "properties": ["title", "showtitle", "season", "episode", "year", "art"]});
        let item = self.ask("Player.GetItem", wish)?["item"].take();
        let (title, sub) = called(&item);
        Ok(Some(Film {
            title: if title.is_empty() { "A film".into() } else { title },
            sub,
            at,
            length,
            playing,
            wide: art(&item, &["fanart", "tvshow.fanart", "season.fanart", "set.fanart", "thumb"]),
            logo: art(&item, &["clearlogo", "tvshow.clearlogo", "set.clearlogo"]),
        }))
    }

    pub(crate) fn seek(&mut self, at: u32) -> Result<(), String> {
        let id = self.player()?.ok_or("No film runs there.")?;
        let s = at / 1000;
        let time = json!({"hours": s / 3600, "minutes": s / 60 % 60, "seconds": s % 60, "milliseconds": at % 1000});
        self.ask("Player.Seek", json!({"playerid": id, "value": {"time": time}})).map(drop)
    }

    /// `m12` is a film, `s5` a show: of that, the first episode not seen.
    pub(crate) fn play(&mut self, id: &str) -> Result<(), String> {
        let (kind, number) = named(id).ok_or("That is not a film.")?;
        let item = if kind == 'm' { json!({"movieid": number}) } else { json!({"episodeid": self.episode(number)?}) };
        self.ask("Player.Open", json!({"item": item, "options": {"resume": true}})).map(drop)
    }

    fn episode(&mut self, show: u32) -> Result<u64, String> {
        let wish = json!({"tvshowid": show, "properties": ["season", "episode", "playcount"],
            "limits": {"start": 0, "end": EPISODES_MAX}});
        let said = self.ask("VideoLibrary.GetEpisodes", wish)?;
        let first = said["episodes"].as_array().into_iter().flatten().filter_map(|e| {
            let (season, number) = (e["season"].as_i64()?, e["episode"].as_i64()?);
            // Seen ones after all others, specials after the seasons.
            Some((e["playcount"].as_u64().unwrap_or(0) > 0, season < 1, season, number, e["episodeid"].as_u64()?))
        });
        first.min().map(|e| e.4).ok_or_else(|| "There is no episode of it there.".into())
    }

    /// Films and shows with these words in their name; without words those added last.
    pub(crate) fn find(&mut self, words: &str) -> Result<Vec<Found>, String> {
        let mut all = Vec::new();
        for (method, list, kind, key) in [
            ("VideoLibrary.GetMovies", "movies", 'm', "movieid"),
            ("VideoLibrary.GetTVShows", "tvshows", 's', "tvshowid"),
        ] {
            let mut wish = json!({"properties": ["title", "year", "art", "dateadded"],
                "limits": {"start": 0, "end": ITEMS_MAX}});
            if words.is_empty() {
                wish["sort"] = json!({"method": "dateadded", "order": "descending"});
            } else {
                wish["sort"] = json!({"method": "title", "order": "ascending"});
                wish["filter"] = json!({"field": "title", "operator": "contains", "value": words});
            }
            let said = self.ask(method, wish)?;
            for item in said[list].as_array().into_iter().flatten().take(ITEMS_MAX) {
                let (Some(id), (name, _)) = (item[key].as_u64(), called(item)) else { continue };
                if name.is_empty() {
                    continue;
                }
                let sub = match (kind, year(item)) {
                    ('m', y) => y.map(|y| y.to_string()).unwrap_or_default(),
                    (_, Some(y)) => format!("Show · {y}"),
                    (_, None) => "Show".into(),
                };
                let found = Found { id: format!("{kind}{id}"), name, sub, art: art(item, &["poster", "thumb"]) };
                all.push((text(&item["dateadded"]).to_owned(), found));
            }
        }
        if words.is_empty() {
            all.sort_by(|a, b| b.0.cmp(&a.0));
        } else {
            // What begins with the words comes first.
            let words = words.to_lowercase();
            all.sort_by_cached_key(|(_, f)| {
                let name = f.name.to_lowercase();
                (!name.starts_with(&words), name)
            });
        }
        all.truncate(ITEMS_MAX);
        Ok(all.into_iter().map(|(_, f)| f).collect())
    }

    /// The picture Kodi means by this name of its own: its copy, or before it made one the file on a drive here. One
    /// that only lies elsewhere is not fetched. Its `PrepareDownload` answers only through its web server, which is off.
    pub(crate) fn picture(&mut self, art: &str, folders: &[PathBuf]) -> Option<Vec<u8>> {
        self.copy(art, folders).or_else(|| read(&beside(art)?))
    }

    fn copy(&mut self, art: &str, folders: &[PathBuf]) -> Option<Vec<u8>> {
        let wish = json!({"properties": ["url", "cachedurl"],
            "filter": {"field": "url", "operator": "is", "value": art}});
        let said = self.ask("Textures.GetTextures", wish).ok()?;
        let all = said["textures"].as_array()?;
        // Its "is" takes some signs for any sign, so that others may be among them.
        let one = all.iter().find(|t| t["url"] == art).or(if all.len() == 1 { all.first() } else { None })?;
        let file = kept(text(&one["cachedurl"]))?;
        folders.iter().find_map(|f| read(&f.join(&file)))
    }
}

/// An id as it was told: a film or a show, and its number.
pub(crate) fn named(id: &str) -> Option<(char, u32)> {
    let kind = id.chars().next().filter(|c| matches!(c, 'm' | 's'))?;
    let number = &id[1..];
    let digits = !number.is_empty() && number.len() <= 9 && number.bytes().all(|b| b.is_ascii_digit());
    digits.then(|| number.parse().ok()).flatten().map(|n| (kind, n))
}

/// The place of a kept picture inside that folder: `a/a1b2c3d4.jpg` and nothing else.
fn kept(name: &str) -> Option<PathBuf> {
    let (dir, file) = name.split_once('/')?;
    let (stem, ending) = file.split_once('.')?;
    let hex = |s: &str, n: usize| s.len() == n && s.bytes().all(|b| b.is_ascii_hexdigit());
    (hex(dir, 1) && hex(stem, 8) && matches!(ending, "jpg" | "png")).then(|| Path::new(dir).join(file))
}

/// The file `image://` names, when it is a picture on a drive of this computer.
fn beside(art: &str) -> Option<PathBuf> {
    let inside = art.strip_prefix("image://")?.trim_end_matches('/');
    let mut bytes = Vec::new();
    let mut rest = inside.bytes();
    while let Some(b) = rest.next() {
        bytes.push(if b != b'%' {
            b
        } else {
            let digit = |b: Option<u8>| (b? as char).to_digit(16);
            (digit(rest.next())? * 16 + digit(rest.next())?) as u8
        });
    }
    let path = String::from_utf8(bytes).ok()?;
    let b = path.as_bytes();
    let drive = b.len() > 3 && b[0].is_ascii_alphabetic() && b[1] == b':' && matches!(b[2], b'\\' | b'/');
    let ending = path.rsplit_once('.')?.1.to_ascii_lowercase();
    // A second colon would name a hidden stream of a file.
    (drive && !path[2..].contains(':') && matches!(ending.as_str(), "jpg" | "jpeg" | "png")).then(|| path.into())
}

fn read(path: &Path) -> Option<Vec<u8>> {
    let about = std::fs::symlink_metadata(path).ok()?;
    if !about.is_file() || about.len() > PICTURE_MAX {
        return None;
    }
    std::fs::read(path).ok()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_stream_is_cut_apart_wherever_it_breaks() {
        let whole = br#"{"a":"}\"{","b":[{}]}{"c":1}"#;
        for size in 1..whole.len() {
            let (mut cutter, mut out) = (Cutter::default(), Vec::new());
            for piece in whole.chunks(size) {
                cutter.buf.extend_from_slice(piece);
                while let Some(one) = cutter.next() {
                    out.push(serde_json::from_slice::<Value>(&one).unwrap());
                }
            }
            assert_eq!(out, [json!({"a": "}\"{", "b": [{}]}), json!({"c": 1})]);
        }
    }

    #[test]
    fn only_a_kept_picture_is_one() {
        assert_eq!(kept("a/a1b2c3d4.jpg"), Some(Path::new("a").join("a1b2c3d4.jpg")));
        for no in ["", "a1b2c3d4.jpg", "../a1b2c3d4.jpg", "a/../../x.jpg", "a/a1b2c3d4.exe", "a/b/a1b2c3d4.jpg", "a\\a1b2c3d4.jpg"] {
            assert_eq!(kept(no), None, "{no}");
        }
    }

    #[test]
    fn a_picture_beside_a_film_lies_on_a_drive_here() {
        let d = |a: &str| beside(a).map(|p| p.to_string_lossy().into_owned());
        assert_eq!(d("image://D%3a%5cFilms%5cK%c3%a9%5cposter.jpg/").as_deref(), Some("D:\\Films\\K\u{e9}\\poster.jpg"));
        for no in ["image://https%3a%2f%2fa.invalid%2fx.jpg/", "image://%5c%5cserver%5cx.jpg/", "image://D%3a%5cx.txt/", "image://D%3a%5cx.txt%3ay.jpg/",
            "image://smb%3a%2f%2fa%2fx.jpg/", "image://D%3", "D:\\x.jpg", "image://x.jpg/"] {
            assert_eq!(d(no), None, "{no}");
        }
    }

    #[test]
    fn a_stand_in_is_no_art() {
        let item = json!({"art": {"fanart": "image://DefaultVideo.png/", "thumb": "image://video@D%3a%5cx.mkv/", "poster": "image://a/"}});
        assert_eq!((art(&item, &["fanart", "thumb"]), art(&item, &["fanart", "poster"])), (String::new(), "image://a/".into()));
    }

    #[test]
    fn only_an_id_is_one() {
        assert_eq!((named("m12"), named("s0")), (Some(('m', 12)), Some(('s', 0))));
        for no in ["", "m", "x1", "m-1", "m1.5", "m1234567890", "é1", "mé"] {
            assert_eq!(named(no), None, "{no}");
        }
    }

    #[test]
    fn a_name_is_cut_between_letters() {
        assert_eq!(short(&"é".repeat(150)).len(), 200);
        assert_eq!(short(" a\nb "), "ab");
    }
}
