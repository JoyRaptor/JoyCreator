//! ZBrush's brushes: which there are, their own pictures, which one is in use, and taking another. ZBrush is spoken to
//! as it offers it: a small script handed to the program that runs. Nothing here starts ZBrush, and it is asked only
//! when somebody asks; nothing watches it.

use crate::{Error, Result};
use std::path::{Path, PathBuf};
use std::process::{Command, Stdio};
use std::sync::Mutex;
use std::time::{Duration, Instant};
use windows::Win32::Foundation::{HWND, LPARAM, WPARAM};
use windows::Win32::UI::Input::KeyboardAndMouse::IsWindowEnabled;
use windows::Win32::UI::WindowsAndMessaging::{SendMessageTimeoutW, SMTO_ABORTIFHUNG, WM_NULL};

const SIDE: usize = 96;
/// Four layers, one after the other: red, green, blue and what is seen through.
const RAW: usize = SIDE * SIDE * 4;
/// How a picture begins in a brush file: its size, four layers, packed.
const HEAD: [u8; 8] = [0x00, 0x90, 0x00, 0x00, 0x04, 0x00, 0x80, 0x01];
/// The most brushes that are told of, and the largest file that is read for its picture.
const MOST: usize = 1500;
const FILE_MAX: u64 = 64 << 20;
/// How long ZBrush gets to answer.
const PATIENCE: Duration = Duration::from_secs(8);

pub struct Brush {
    /// Where it lies, seen from ZBrush's own folder. Nothing personal.
    pub id: String,
    pub name: String,
}

/// One script at a time: ZBrush has one place for them.
static TURN: Mutex<()> = Mutex::new(());

fn no(why: &str) -> Error {
    Error::Invalid(why.into())
}

/// The running ZBrush's file.
fn running() -> Result<PathBuf> {
    let open = crate::taskbar::list().open;
    let w = open.into_iter().find(|w| w.app.eq_ignore_ascii_case("zbrush") && !w.path.is_empty());
    w.map(|w| PathBuf::from(w.path)).ok_or_else(|| no("ZBrush is not open."))
}

/// Folders with brushes: those that are ready when ZBrush starts, and those of its library.
const READY: &str = "ZData\\BrushPresets";
const FOLDERS: [&str; 2] = [READY, "ZBrushes"];

fn walk(dir: &Path, deep: usize, out: &mut Vec<PathBuf>) {
    let Ok(list) = std::fs::read_dir(dir) else { return };
    for e in list.flatten() {
        if out.len() >= MOST {
            return;
        }
        let Ok(kind) = e.file_type() else { continue };
        if kind.is_dir() && deep > 0 {
            walk(&e.path(), deep - 1, out);
        } else if kind.is_file() && e.path().extension().is_some_and(|x| x.eq_ignore_ascii_case("zbp")) {
            out.push(e.path());
        }
    }
}

fn name_of(p: &Path) -> String {
    p.file_stem().map(|n| n.to_string_lossy().into_owned()).unwrap_or_default()
}

fn list_in(root: &Path) -> Vec<Brush> {
    let mut out: Vec<Brush> = Vec::new();
    for folder in FOLDERS {
        let mut files = Vec::new();
        walk(&root.join(folder), 4, &mut files);
        files.sort_by_key(|p| name_of(p).to_lowercase());
        for p in files {
            // The library holds some that are ready anyway.
            let name = name_of(&p);
            if out.iter().any(|b| b.name.eq_ignore_ascii_case(&name)) {
                continue;
            }
            if let Ok(id) = p.strip_prefix(root) {
                out.push(Brush { id: id.to_string_lossy().into_owned(), name });
            }
        }
    }
    out
}

/// All of them, those that are ready first.
pub fn list() -> Result<Vec<Brush>> {
    Ok(list_in(running()?.parent().unwrap_or(Path::new(""))))
}

/// The file of this id: only a brush, and only inside those folders.
fn file_in(root: &Path, id: &str) -> Option<PathBuf> {
    let p = Path::new(id);
    let plain = p.components().all(|c| matches!(c, std::path::Component::Normal(_)));
    let brush = p.extension().is_some_and(|x| x.eq_ignore_ascii_case("zbp"));
    let inside = FOLDERS.iter().any(|f| p.starts_with(f));
    (plain && brush && inside).then(|| root.join(p)).filter(|p| p.is_file())
}

/// Packed: below 128 the next byte that many times, else 256 less that many bytes as they are.
fn unpack(from: &[u8]) -> Option<Vec<u8>> {
    let (mut out, mut at) = (Vec::with_capacity(RAW), 0);
    while out.len() < RAW {
        let n = usize::from(*from.get(at)?);
        if n == 0 {
            return None;
        }
        if n < 128 {
            out.resize(out.len() + n, *from.get(at + 1)?);
            at += 2;
        } else {
            let n = 256 - n;
            out.extend_from_slice(from.get(at + 1..at + 1 + n)?);
            at += 1 + n;
        }
    }
    (out.len() == RAW).then_some(out)
}

/// The picture inside a brush file, as rows of blue, green, red and what is seen through.
fn picture_in(file: &[u8]) -> Option<Vec<u8>> {
    let at = file.windows(HEAD.len()).position(|w| w == HEAD)?;
    // Newer files have one number more before it.
    let newer = file.get(at + 28..at + 32) == Some(&[1, 0, 0, 0]);
    let raw = if newer { [32, 28] } else { [28, 32] }.into_iter().find_map(|s| unpack(file.get(at + s..)?))?;
    let layer = SIDE * SIDE;
    let seen = raw[3 * layer..].iter().any(|a| *a != 0);
    Some((0..layer).flat_map(|i| [raw[2 * layer + i], raw[layer + i], raw[i], if seen { raw[3 * layer + i] } else { 255 }]).collect())
}

/// A brush's own picture as a PNG.
pub fn picture(id: &str) -> Result<Vec<u8>> {
    let exe = running()?;
    let file = file_in(exe.parent().unwrap_or(Path::new("")), id).ok_or(Error::Refused)?;
    if file.metadata()?.len() > FILE_MAX {
        return Err(no("That brush is too large to look into."));
    }
    let pixels = picture_in(&std::fs::read(file)?).ok_or_else(|| no("That brush has no picture."))?;
    crate::image::bgra_png(SIDE as u32, SIDE as u32, &pixels)
}

/// Text inside a script: nothing in it may end the text or begin something else.
fn plain(s: &str) -> Result<&str> {
    let fits = !s.is_empty() && s.len() < 400 && !s.chars().any(|c| c.is_control() || matches!(c, '"' | '[' | ']'));
    fits.then_some(s).ok_or_else(|| no("ZBrush cannot be told that name."))
}

/// What takes the brush in this file. One that is ready is taken by its name, any other is loaded as by hand.
fn taking(root: &Path, file: &Path) -> Result<String> {
    let name = name_of(file);
    let name = plain(&name)?;
    Ok(if file.starts_with(root.join(READY)) {
        format!("[If,[IsEnabled,\"Brush:{name}\"],[IPress,\"Brush:{name}\"]]\r\n")
    } else {
        let path = file.to_string_lossy();
        format!("[If,[IsEnabled,\"Brush:Load Brush\"],[FileNameSetNext,\"{}\"][IPress,\"Brush:Load Brush\"]]\r\n", plain(&path)?)
    })
}

/// What writes down which brush is in use, and whether brushes can be taken now.
fn asking(out: &Path) -> Result<String> {
    let path = out.to_string_lossy();
    Ok(format!(
        "[If,1,\r\n[VarDef,n,0]\r\n[MemCreate,joyportal,4000,32]\r\n[VarSet,n,[MemWriteString,joyportal,\
         [StrMerge,\"now=\",[IGetTitle,Brush:Current Brush,0],\"|on=\",[IsEnabled,Brush:Load Brush],\"|\"],0,0]]\r\n\
         [MemSaveToFile,joyportal,\"{}\",1]\r\n[MemDelete,joyportal]\r\n]\r\n",
        plain(&path)?
    ))
}

/// `now=C:\…\ClayBuildup|on=1|` with zeros after it.
fn answer(text: &str) -> Option<(String, bool)> {
    let now = text.split("now=").nth(1)?.split('|').next()?.trim().to_owned();
    let on = text.split("|on=").nth(1)?.trim_start().starts_with('1');
    Some((now, on))
}

/// Which of these is meant by what ZBrush says: a path without its ending, or only a name.
fn known(brushes: &[Brush], root: &Path, said: &str) -> Option<String> {
    let said = said.trim_end_matches(['.', ' ']);
    let stem = |id: &str| id.rsplit_once('.').map_or(id, |x| x.0).to_lowercase();
    let low = said.to_lowercase();
    let low = low.strip_suffix(".zbp").unwrap_or(&low);
    let inside = low.strip_prefix(&format!("{}\\", root.to_string_lossy().to_lowercase()));
    let name = low.rsplit('\\').next().unwrap_or(low);
    let by_path = inside.and_then(|p| brushes.iter().find(|b| stem(&b.id) == p));
    by_path.or_else(|| brushes.iter().find(|b| b.name.to_lowercase() == name)).map(|b| b.id.clone())
}

/// The running one's window takes part in things: it is not starting, working, or showing a question.
fn listens() -> Result<()> {
    let open = crate::taskbar::list().open;
    let w = open.into_iter().find(|w| w.app.eq_ignore_ascii_case("zbrush")).ok_or_else(|| no("ZBrush is not open."))?;
    let at = HWND(w.id as *mut _);
    // SAFETY: asks a window that may be gone, which is an answer too.
    let well = unsafe {
        IsWindowEnabled(at).as_bool()
            && SendMessageTimeoutW(at, WM_NULL, WPARAM(0), LPARAM(0), SMTO_ABORTIFHUNG, 1500, None).0 != 0
    };
    well.then_some(()).ok_or_else(|| no("ZBrush is busy. Look at its window."))
}

/// A place of our own for the scripts. They stay there: ZBrush may open one late, and would show an error for one that
/// is gone.
fn bench() -> Result<PathBuf> {
    // Not the system's temporary folder by its own name: that can be a short one with `~`.
    let base = std::env::var_os("LOCALAPPDATA").map_or_else(std::env::temp_dir, |d| PathBuf::from(d).join("Temp"));
    let dir = base.join("joy-portal-zbrush");
    std::fs::create_dir_all(&dir)?;
    Ok(dir)
}

/// Hand this script to the ZBrush that runs: its own program does that when one is open already, and ends.
fn hand(exe: &Path, bench: &Path, name: &str, script: &str) -> Result<()> {
    listens()?;
    let file = bench.join(name);
    std::fs::write(&file, script)?;
    let folder = exe.parent().unwrap_or(Path::new("."));
    let none = Stdio::null;
    let mut child =
        Command::new(exe).arg(&file).current_dir(folder).stdin(none()).stdout(none()).stderr(none()).spawn()?;
    let from = Instant::now();
    while from.elapsed() < PATIENCE {
        if child.try_wait()?.is_some() {
            return Ok(());
        }
        std::thread::sleep(Duration::from_millis(20));
    }
    // Never later, when he is in the middle of something else.
    let _ = child.kill();
    Err(no("ZBrush does not answer right now."))
}

fn read_now(exe: &Path, bench: &Path) -> Result<(String, bool)> {
    let out = bench.join("now.out");
    let _ = std::fs::remove_file(&out);
    hand(exe, bench, "now.txt", &asking(&out)?)?;
    let from = Instant::now();
    while from.elapsed() < PATIENCE {
        if let Some(said) = std::fs::read(&out).ok().and_then(|b| answer(&String::from_utf8_lossy(&b))) {
            return Ok(said);
        }
        std::thread::sleep(Duration::from_millis(25));
    }
    Err(no("ZBrush does not answer right now."))
}

/// The brush in use.
pub fn now() -> Result<Option<String>> {
    let exe = running()?;
    let _turn = TURN.lock().unwrap_or_else(|e| e.into_inner());
    let bench = bench()?;
    let root = exe.parent().unwrap_or(Path::new("")).to_owned();
    let said = read_now(&exe, &bench)?.0;
    Ok(known(&list_in(&root), &root, &said))
}

/// Take this brush; gives the one that is in use then.
pub fn pick(id: &str) -> Result<Option<String>> {
    let exe = running()?;
    let root = exe.parent().unwrap_or(Path::new("")).to_owned();
    let file = file_in(&root, id).ok_or_else(|| no("That brush is not there any more."))?;
    let _turn = TURN.lock().unwrap_or_else(|e| e.into_inner());
    let bench = bench()?;
    hand(&exe, &bench, "take.txt", &taking(&root, &file)?)?;
    // Asked in a script of its own: within the same one ZBrush still gives the name of before.
    let (said, on) = read_now(&exe, &bench)?;
    if !on {
        return Err(no("In ZBrush, put a 3D tool in Edit mode first."));
    }
    Ok(known(&list_in(&root), &root, &said))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_picture_is_unpacked_and_a_broken_one_is_none() {
        // 9216 of one value for each layer: 72 runs of 127 and one of 72.
        let layer = |v: u8| [[127, v].repeat(72), vec![72, v]].concat();
        let packed = [layer(10), layer(20), layer(30), layer(255)].concat();
        for (s, more) in [(32, [1u8, 0, 0, 0]), (28, [9, 9, 9, 9])] {
            let mut file = vec![7u8; 50];
            file.extend(HEAD);
            file.resize(50 + 28, 0);
            if s == 32 { file.extend(more); }
            file.extend(&packed);
            let p = picture_in(&file).unwrap();
            assert_eq!((p.len(), &p[..4]), (RAW, &[30, 20, 10, 255][..]));
            assert!(picture_in(&file[..file.len() - 3]).is_none());
        }
        assert!(picture_in(b"nothing").is_none() && unpack(&[0, 0]).is_none());
        // As it is: 256 less the number.
        let mixed: Vec<u8> = (0..RAW / 128).flat_map(|_| std::iter::once(128).chain(0..128)).collect();
        assert_eq!(unpack(&mixed).unwrap()[..3], [0, 1, 2]);
    }

    #[test]
    fn only_brushes_in_its_own_folders_are_taken() {
        let root = std::env::temp_dir().join(format!("joy-zb-{}", std::process::id()));
        for f in ["ZData\\BrushPresets\\Clay.ZBP", "ZBrushes\\Clay\\Clay Rough.zbp", "ZBrushes\\Clay\\Clay.zbp", "secret.zbp"] {
            std::fs::create_dir_all(root.join(f).parent().unwrap()).unwrap();
            std::fs::write(root.join(f), b"x").unwrap();
        }
        let all = list_in(&root);
        assert_eq!(all.iter().map(|b| b.id.as_str()).collect::<Vec<_>>(), ["ZData\\BrushPresets\\Clay.ZBP", "ZBrushes\\Clay\\Clay Rough.zbp"]);
        for bad in ["secret.zbp", "ZBrushes\\..\\secret.zbp", "C:\\x.zbp", "ZData\\BrushPresets\\Clay", ""] {
            assert!(file_in(&root, bad).is_none(), "{bad}");
        }
        assert!(taking(&root, &file_in(&root, &all[0].id).unwrap()).unwrap().contains("IPress,\"Brush:Clay\""));
        assert!(taking(&root, &file_in(&root, &all[1].id).unwrap()).unwrap().contains("FileNameSetNext"));
        let at = |p: &str| format!("{}\\{p}", root.to_string_lossy());
        assert_eq!(known(&all, &root, &at("zdata\\brushpresets\\clay")).as_ref(), Some(&all[0].id));
        assert_eq!(known(&all, &root, "Clay Rough").as_ref(), Some(&all[1].id));
        assert_eq!(known(&all, &root, "Own"), None);
        std::fs::remove_dir_all(root).unwrap();
    }

    #[test]
    fn nothing_in_a_name_becomes_a_command() {
        for bad in ["a]b", "a[b", "a\"b", "a\nb", ""] {
            assert!(plain(bad).is_err());
        }
        assert_eq!(answer("now=C:\\x\\Clay|on=1.0|\0\0"), Some(("C:\\x\\Clay".into(), true)));
        assert_eq!(answer("now=|on=0|"), Some((String::new(), false)));
        assert_eq!(answer("no"), None);
    }

    /// With ZBrush open: `ZB=read` or `ZB=<id>` with `cargo test zbrush_itself -- --ignored --nocapture`.
    #[test]
    #[ignore]
    fn zbrush_itself() {
        let all = list().unwrap();
        println!("{} brushes", all.len());
        let t = Instant::now();
        let bad: Vec<&str> = all.iter().filter(|b| picture(&b.id).is_err()).map(|b| b.name.as_str()).collect();
        println!("pictures in {:?}, without: {bad:?}", t.elapsed());
        for what in std::env::var("ZB").unwrap_or_default().split(';').filter(|w| !w.is_empty()) {
            let t = Instant::now();
            println!("{what}: {:?} {:?}", if what == "read" { now() } else { pick(what) }, t.elapsed());
        }
    }
}
