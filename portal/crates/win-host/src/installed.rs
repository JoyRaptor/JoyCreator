//! Where an installed program lies that is not open: asked for by the name of its file, looked up where Windows lists
//! programs, and nothing else is told of what is installed.

use std::path::{Path, PathBuf};
use windows::core::{Interface, HSTRING, PCWSTR, PWSTR};
use windows::Win32::System::Com::{CoCreateInstance, IPersistFile, CLSCTX_INPROC_SERVER, STGM_READ};
use windows::Win32::System::Registry::{
    RegCloseKey, RegEnumKeyExW, RegGetValueW, RegOpenKeyExW, HKEY, HKEY_CURRENT_USER, HKEY_LOCAL_MACHINE, KEY_READ,
    RRF_RT_REG_SZ,
};
use windows::Win32::UI::Shell::{IShellLinkW, ShellLink};

/// An installed program: its file, and the name Windows starts it by when it is an app of its store.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Found {
    pub path: String,
    pub store: String,
    pub name: String,
}

/// The most shortcuts that are read.
const MOST: usize = 2000;

/// `photoshop`, or `media center 32` for `media center`: a number at the end is only the version.
pub fn same(asked: &str, id: &str) -> bool {
    let bare = |s: &str| s.trim_end_matches(|c: char| c.is_ascii_digit() || c == '.').trim_end().to_owned();
    let (asked, id) = (asked.to_lowercase(), id.to_lowercase());
    !asked.is_empty() && (asked == id || bare(&id) == asked && id.len() > asked.len() && id.as_bytes()[asked.len()] == b' ')
}

fn shortcuts(dir: &Path, deep: usize, out: &mut Vec<PathBuf>) {
    let Ok(list) = std::fs::read_dir(dir) else { return };
    for e in list.flatten() {
        if out.len() >= MOST {
            return;
        }
        let (path, Ok(kind)) = (e.path(), e.file_type()) else { continue };
        if kind.is_dir() && deep > 0 {
            shortcuts(&path, deep - 1, out);
        } else if kind.is_file() && path.extension().is_some_and(|x| x.eq_ignore_ascii_case("lnk")) {
            out.push(path);
        }
    }
}

/// The file a shortcut points at, without looking for it anywhere else.
fn target(link: &Path) -> Option<PathBuf> {
    crate::com_init();
    // SAFETY: plain calls; the text is ours.
    unsafe {
        let shell: IShellLinkW = CoCreateInstance(&ShellLink, None, CLSCTX_INPROC_SERVER).ok()?;
        let file: IPersistFile = shell.cast().ok()?;
        let name = HSTRING::from(link);
        file.Load(PCWSTR(name.as_ptr()), STGM_READ).ok()?;
        let mut path = [0u16; 1024];
        shell.GetPath(&mut path, std::ptr::null_mut(), 0).ok()?;
        let len = path.iter().position(|c| *c == 0)?;
        (len > 0).then(|| PathBuf::from(String::from_utf16_lossy(&path[..len])))
    }
}

/// `App Paths`, where many programs say where they are.
fn told(app: &str) -> Option<PathBuf> {
    if app.contains(['\\', '/', ':']) {
        return None;
    }
    let key = HSTRING::from(format!("Software\\Microsoft\\Windows\\CurrentVersion\\App Paths\\{app}.exe"));
    [HKEY_CURRENT_USER, HKEY_LOCAL_MACHINE].into_iter().find_map(|root| {
        let mut text = [0u16; 1024];
        let mut size = (text.len() * 2) as u32;
        // SAFETY: the size given is the buffer's.
        let done = unsafe {
            RegGetValueW(root, &key, PCWSTR::null(), RRF_RT_REG_SZ, None, Some(text.as_mut_ptr().cast()), Some(&mut size))
        };
        let len = text.iter().position(|c| *c == 0)?;
        let path = String::from_utf16_lossy(&text[..len]);
        (done.is_ok() && len > 0).then(|| PathBuf::from(path.trim_matches('"')))
    })
}

fn is_program(p: &Path) -> bool {
    p.extension().is_some_and(|x| x.eq_ignore_ascii_case("exe")) && p.is_file()
}

/// Whether this file is the asked program, or lies beside it: Blender's shortcut starts a small starter.
fn fits(app: &str, file: &Path) -> Option<PathBuf> {
    let id = crate::programs::id_of(&file.to_string_lossy());
    if same(app, &id) {
        return Some(file.to_owned());
    }
    let beside = file.with_file_name(format!("{app}.exe"));
    (id.starts_with(app) && is_program(&beside)).then_some(beside)
}

/// The apps of the store that are installed for this user: the names Windows starts them by, and their files. The
/// shell's own list of them takes seconds.
fn store_apps() -> Vec<(String, PathBuf)> {
    const KEPT: &str = "Software\\Classes\\Local Settings\\Software\\Microsoft\\Windows\\CurrentVersion\\AppModel\\\
                        Repository\\Packages";
    let mut families = std::collections::BTreeSet::new();
    let mut key = HKEY::default();
    // SAFETY: the key is closed below; the length given is the buffer's.
    unsafe {
        if RegOpenKeyExW(HKEY_CURRENT_USER, &HSTRING::from(KEPT), None, KEY_READ, &mut key).is_err() {
            return Vec::new();
        }
        for n in 0..MOST as u32 {
            let mut name = [0u16; 256];
            let mut len = name.len() as u32;
            if RegEnumKeyExW(key, n, Some(PWSTR(name.as_mut_ptr())), &mut len, None, None, None, None).is_err() {
                break;
            }
            // Name, version, kind, language and maker.
            let full = String::from_utf16_lossy(&name[..len as usize]);
            if let (Some((name, _)), Some((_, maker))) = (full.split_once('_'), full.rsplit_once('_')) {
                families.insert(format!("{name}_{maker}"));
            }
        }
        let _ = RegCloseKey(key);
    }
    families.iter().flat_map(|f| crate::programs::packaged_files(f)).collect()
}

/// The programs of these names that are installed, in the same order.
pub fn find(apps: &[String]) -> Vec<Option<Found>> {
    // Read once, and only when a name needs it.
    let mut linked: Option<Vec<PathBuf>> = None;
    let mut stored: Option<Vec<(String, PathBuf)>> = None;
    let packaged = |p: &Path| p.to_string_lossy().to_lowercase().contains("\\windowsapps\\");
    let mut one = |app: &str| -> Option<Found> {
        let app = app.trim().to_lowercase();
        if app.is_empty() || app.len() > 64 || app.contains(['\\', '/', ':', '"', '*', '?']) {
            return None;
        }
        let by_file = |p: PathBuf| {
            let path = p.to_string_lossy().into_owned();
            Found { name: crate::programs::about(&path).0, path, store: String::new() }
        };
        if let Some(p) = told(&app).filter(|p| is_program(p) && !packaged(p)) {
            return Some(by_file(p));
        }
        let links = linked.get_or_insert_with(|| {
            let mut links = Vec::new();
            for root in ["ProgramData", "APPDATA"] {
                if let Some(root) = std::env::var_os(root) {
                    shortcuts(&PathBuf::from(root).join("Microsoft\\Windows\\Start Menu"), 4, &mut links);
                }
            }
            links.iter().filter_map(|l| target(l)).filter(|p| is_program(p)).collect()
        });
        let mut found: Vec<PathBuf> = links.iter().filter_map(|p| fits(&app, p)).collect();
        // With several versions side by side, the newest.
        found.sort_by_key(|p| std::cmp::Reverse(p.metadata().and_then(|m| m.modified()).ok()));
        if let Some(p) = found.into_iter().next() {
            return Some(by_file(p));
        }
        let stored = stored.get_or_insert_with(store_apps);
        stored.iter().find_map(|(id, p)| {
            Some(Found { store: id.clone(), ..by_file(fits(&app, p)?) })
        })
    };
    apps.iter().map(|a| one(a)).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_version_at_the_end_does_not_matter() {
        assert!(same("vlc", "VLC") && same("media center", "Media Center 32") && same("photoshop", "photoshop"));
        for (a, b) in [("media", "media center 32"), ("vlc", "vlc-cache"), ("", ""), ("7z", "7zfm"), ("a", "a1")] {
            assert!(!same(a, b), "{a} {b}");
        }
    }

    #[test]
    fn nothing_but_a_name_is_looked_up() {
        for bad in ["", "..\\x", "C:\\Windows\\notepad", "a/b", "\"x"] {
            assert_eq!(find(&[bad.to_owned()]), [None], "{bad}");
        }
        assert_eq!(find(&["a program nobody has 4711".into()]), [None]);
    }

    /// `FIND=vlc,krita cargo test looks_up -- --ignored --nocapture`
    #[test]
    #[ignore]
    fn looks_up() {
        let apps: Vec<String> = std::env::var("FIND").unwrap_or_default().split(',').map(str::to_owned).collect();
        let t = std::time::Instant::now();
        let found = find(&apps);
        println!("{:?}", t.elapsed());
        apps.iter().zip(found).for_each(|(a, f)| println!("{a}: {f:?}"));
    }
}
