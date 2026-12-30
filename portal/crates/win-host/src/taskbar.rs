//! The windows a person would see on the task bar, for the key bar of a phone: what they are, which is in front, and
//! bringing one there, starting a program and locking. Titles and paths are private: never logged.

use crate::{focus, programs, Error, Result};
use std::collections::{HashMap, HashSet};
use std::path::Path;
use std::sync::{Mutex, PoisonError};
use std::time::{Duration, Instant};
use windows::core::{BOOL, HSTRING, PCWSTR, PWSTR};
use windows::Win32::Foundation::{CloseHandle, ERROR_SUCCESS, FILETIME, HANDLE, HWND, LPARAM};
use windows::Win32::Storage::Packaging::Appx::GetApplicationUserModelId;
use windows::Win32::System::Com::{CoCreateInstance, CLSCTX_ALL};
use windows::Win32::System::Diagnostics::ToolHelp::{
    CreateToolhelp32Snapshot, Process32FirstW, Process32NextW, PROCESSENTRY32W, TH32CS_SNAPPROCESS,
};
use windows::Win32::System::Shutdown::LockWorkStation;
use windows::Win32::System::Threading::{GetProcessTimes, OpenProcess, PROCESS_QUERY_LIMITED_INFORMATION};
use windows::Win32::Storage::EnhancedStorage::PKEY_AppUserModel_ID;
use windows::Win32::UI::Shell::PropertiesSystem::{IPropertyStore, SHGetPropertyStoreForWindow};
use windows::Win32::UI::Shell::{
    ApplicationActivationManager, IApplicationActivationManager, ShellExecuteExW, AO_NONE, SEE_MASK_FLAG_NO_UI,
    SEE_MASK_NOASYNC, SHELLEXECUTEINFOW,
};
use windows::Win32::UI::WindowsAndMessaging::*;

#[derive(Clone, Default, PartialEq, Eq)]
pub struct Window {
    /// Windows' own number for it.
    pub id: u64,
    /// As in [`programs::Program::id`].
    pub app: String,
    pub name: String,
    pub path: String,
    pub class: String,
    pub title: String,
    /// When its program was started, as Windows counts.
    pub started: u64,
    /// A terminal in which Claude Code runs, and nothing else.
    pub claude: bool,
}

#[derive(Clone, Default)]
pub struct Windows {
    /// The one in front, or the desktop. `None`: something else, such as the window switcher.
    pub front: Option<Window>,
    /// The topmost first.
    pub open: Vec<Window>,
}

/// The desktop and the task bar; File Explorer's windows are of another class.
const DESKTOP: [&str; 4] = ["Progman", "WorkerW", "Shell_TrayWnd", "Shell_SecondaryTrayWnd"];

fn hwnd(id: u64) -> HWND {
    HWND(id as usize as *mut _)
}

fn id_of(window: HWND) -> u64 {
    window.0 as usize as u64
}

/// What `read` gives for a path, asked of Windows only once.
struct Cache<T>(Mutex<Option<HashMap<String, T>>>);

impl<T: Clone> Cache<T> {
    fn known(&self, path: &str) -> Option<T> {
        self.0.lock().unwrap_or_else(PoisonError::into_inner).as_ref()?.get(path).cloned()
    }

    fn get(&self, path: &str, read: impl FnOnce(&str) -> T) -> T {
        let mut map = self.0.lock().unwrap_or_else(PoisonError::into_inner);
        let map = map.get_or_insert_default();
        if let Some(known) = map.get(path) {
            return known.clone();
        }
        if map.len() >= 256 {
            map.clear();
        }
        let new = read(path);
        map.insert(path.to_owned(), new.clone());
        new
    }
}

/// The entry of Windows' own list each program's file belongs to, empty for most. Learned from its window, because the
/// file alone does not say it.
static LISTED: Cache<String> = Cache(Mutex::new(None));

/// The name a window gives its program on the task bar.
fn window_app_id(at: HWND) -> Option<String> {
    crate::com_init();
    // SAFETY: only asks; the value frees itself.
    unsafe {
        let store: IPropertyStore = SHGetPropertyStoreForWindow(at).ok()?;
        let id = store.GetValue(&PKEY_AppUserModel_ID).ok()?.to_string();
        Some(id).filter(|id| !id.is_empty())
    }
}

/// `shell:AppsFolder\…` for a program Windows starts by a name of its own, else empty.
fn listed(at: HWND, path: &str) -> String {
    LISTED.get(path, |_| {
        // Without the mark it is a name the program made up, such as a site in a window of its own.
        let own = |id: &String| id.contains('!');
        window_app_id(at)
            .filter(own)
            .or_else(|| store_id(id_of(at)).ok().filter(own))
            .map(|id| format!("{}{id}", programs::APPS))
            .unwrap_or_default()
    })
}

/// The program's picture as a PNG; empty when there is none. By its file, or by its entry in Windows' own list,
/// `shell:AppsFolder\…`.
pub fn icon(path: &str) -> Vec<u8> {
    static ICONS: Cache<Vec<u8>> = Cache(Mutex::new(None));
    ICONS.get(path, |p| {
        let entry = LISTED.known(p).filter(|e| !e.is_empty());
        entry
            .and_then(|e| programs::picture(&e))
            .or_else(|| programs::picture(p))
            .or_else(|| programs::icon(p))
            .unwrap_or_default()
    })
}

fn name(at: HWND, path: &str) -> String {
    static NAMES: Cache<String> = Cache(Mutex::new(None));
    let entry = listed(at, path);
    NAMES.get(path, |p| {
        let own = Some(entry).filter(|e| !e.is_empty()).and_then(|e| programs::listed_name(&e));
        own.unwrap_or_else(|| match programs::about(p).0 {
            name if name.is_empty() => programs::id_of(p),
            name => name,
        })
    })
}

/// A process, for as long as it is asked about.
struct Process(HANDLE);

impl Process {
    fn open(pid: u32) -> Option<Self> {
        // SAFETY: only asks; the handle is closed on drop.
        unsafe { OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, false, pid) }.ok().map(Process)
    }
}

impl Drop for Process {
    fn drop(&mut self) {
        // SAFETY: opened above, closed once.
        let _ = unsafe { CloseHandle(self.0) };
    }
}

fn started(pid: u32) -> u64 {
    let Some(process) = Process::open(pid) else { return 0 };
    let mut t = [FILETIME::default(); 4];
    let [made, ended, kernel, user] = &mut t;
    // SAFETY: four places of the right size.
    if unsafe { GetProcessTimes(process.0, made, ended, kernel, user) }.is_err() {
        return 0;
    }
    u64::from(made.dwHighDateTime) << 32 | u64::from(made.dwLowDateTime)
}

/// Process, parent, file name in small letters.
type Processes = Vec<(u32, u32, String)>;

fn processes() -> Processes {
    let mut out = Vec::new();
    // SAFETY: the entry says its own size, and the snapshot is closed.
    unsafe {
        let Ok(shot) = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0) else { return out };
        let mut e = PROCESSENTRY32W { dwSize: size_of::<PROCESSENTRY32W>() as u32, ..Default::default() };
        let mut more = Process32FirstW(shot, &mut e).is_ok();
        while more {
            let n = e.szExeFile.iter().position(|c| *c == 0).unwrap_or(e.szExeFile.len());
            let file = String::from_utf16_lossy(&e.szExeFile[..n]).to_lowercase();
            out.push((e.th32ProcessID, e.th32ParentProcessID, file));
            more = Process32NextW(shot, &mut e).is_ok();
        }
        let _ = CloseHandle(shot);
    }
    out
}

/// Whether `claude.exe` is this process or runs somewhere below it.
fn has_claude(all: &Processes, root: u32) -> bool {
    let (mut todo, mut seen) = (vec![root], HashSet::new());
    while let Some(pid) = todo.pop() {
        if !seen.insert(pid) {
            continue;
        }
        if all.iter().any(|p| p.0 == pid && p.2 == "claude.exe") {
            return true;
        }
        todo.extend(all.iter().filter(|p| p.1 == pid).map(|p| p.0));
    }
    false
}

/// Windows Terminal is one process for all its windows and tabs, and does not say which tab is shown: only when Claude
/// runs in every one of them is it certain.
fn only_claude(all: &Processes, terminal: u32) -> bool {
    let helper = |file: &str| matches!(file, "openconsole.exe" | "conhost.exe");
    let mut tabs = all.iter().filter(|p| p.1 == terminal && p.0 != terminal && !helper(&p.2)).peekable();
    tabs.peek().is_some() && tabs.all(|p| has_claude(all, p.0))
}

fn claude_in(class: &str, pid: u32) -> bool {
    let tabs = match class {
        "CASCADIA_HOSTING_WINDOW_CLASS" => true,
        "ConsoleWindowClass" => false,
        _ => return false,
    };
    // All processes are a lot to read four times a second.
    static SEEN: Mutex<Option<(Instant, Processes)>> = Mutex::new(None);
    let mut seen = SEEN.lock().unwrap_or_else(PoisonError::into_inner);
    if seen.as_ref().is_none_or(|(at, _)| at.elapsed() >= Duration::from_secs(1)) {
        *seen = Some((Instant::now(), processes()));
    }
    let all = seen.as_ref().map(|s| &s.1).expect("just filled");
    if tabs { only_claude(all, pid) } else { has_claude(all, pid) }
}

fn window(at: HWND) -> Option<Window> {
    let (path, title) = focus::program_of(at)?;
    let app = programs::id_of(&path);
    if app.is_empty() {
        return None;
    }
    let class = focus::class_of(at);
    let pid = focus::pid_of(at, &class);
    Some(Window {
        id: id_of(at),
        app,
        name: name(at, &path),
        started: started(pid),
        claude: claude_in(&class, pid),
        path,
        class,
        title,
    })
}

unsafe extern "system" fn each(at: HWND, data: LPARAM) -> BOOL {
    // SAFETY: `data` points at the list below, alive during the call.
    let found = unsafe { &mut *(data.0 as *mut Vec<Window>) };
    found.extend(window(at));
    true.into()
}

/// What is open now.
pub fn list() -> Windows {
    let mut open: Vec<Window> = Vec::new();
    // SAFETY: the callback only uses the list while the call lasts.
    unsafe {
        let _ = EnumWindows(Some(each), LPARAM(&mut open as *mut _ as isize));
    }
    let at = focus::foreground();
    if at.is_invalid() {
        return Windows { front: None, open };
    }
    let class = focus::class_of(at);
    let front = if DESKTOP.contains(&class.as_str()) {
        Some(Window { id: id_of(at), app: "explorer".into(), path: "explorer.exe".into(), class, ..Window::default() })
            .map(|w| Window { name: "Desktop".into(), ..w })
    } else {
        // A dialog stands for the window it belongs to.
        // SAFETY: only asks.
        let owner = id_of(unsafe { GetAncestor(at, GA_ROOTOWNER) });
        open.iter().find(|w| w.id == id_of(at)).or_else(|| open.iter().find(|w| w.id == owner)).cloned()
    };
    Windows { front, open }
}

fn is_front(window: HWND) -> bool {
    let at = focus::foreground();
    // SAFETY: only asks.
    at == window || (!at.is_invalid() && unsafe { GetAncestor(at, GA_ROOTOWNER) } == window)
}

/// Bring a window to the front, out of minimized too.
///
/// Windows lets only a process do this that received or sent the last input. `nudge` sends some that does nothing:
/// first told `false`, and `true` when that was not enough.
pub fn bring_front(id: u64, mut nudge: impl FnMut(bool)) -> Result<()> {
    let window = hwnd(id);
    // SAFETY: a window that is gone makes these fail and nothing else.
    unsafe {
        if !IsWindow(Some(window)).as_bool() {
            return Err(Error::Invalid("That window is not open any more.".into()));
        }
        if IsIconic(window).as_bool() {
            // Not waiting: its program may hang.
            let _ = ShowWindowAsync(window, SW_RESTORE);
        } else if is_front(window) {
            return Ok(());
        }
        // With a dialog open, that is what takes the keys.
        let popup = GetLastActivePopup(window);
        let to = if IsWindowVisible(popup).as_bool() { popup } else { window };
        for strong in [false, true] {
            nudge(strong);
            let _ = SetForegroundWindow(to);
            for _ in 0..10 {
                if is_front(window) || focus::foreground() == to {
                    return Ok(());
                }
                std::thread::sleep(Duration::from_millis(15));
            }
        }
    }
    Err(Error::Invalid("Windows did not let that window come to the front.".into()))
}

/// The name Windows starts this window's program by, when it is a packaged one, as from the Store; else empty.
pub fn store_id(id: u64) -> Result<String> {
    let window = hwnd(id);
    let class = focus::class_of(window);
    let pid = focus::pid_of(window, &class);
    let process = Process::open(pid).ok_or_else(|| Error::Invalid("That window is not open any more.".into()))?;
    let mut buf = [0u16; 256];
    let mut len = buf.len() as u32;
    // SAFETY: the length is the buffer's.
    if unsafe { GetApplicationUserModelId(process.0, &mut len, Some(PWSTR(buf.as_mut_ptr()))) } == ERROR_SUCCESS {
        let n = buf.iter().position(|c| *c == 0).unwrap_or(0);
        return Ok(String::from_utf16_lossy(&buf[..n]));
    }
    if focus::exe_path(pid).is_some_and(|p| p.to_lowercase().contains("\\windowsapps\\")) {
        return Err(Error::Invalid("Windows does not say how to start that program.".into()));
    }
    Ok(String::new())
}

/// Start a program: a packaged one by its name, any other by its file. Windows' own error windows stay away.
pub fn start(path: &str, store: &str) -> Result<()> {
    crate::com_init();
    if !store.is_empty() {
        // SAFETY: COM runs on this thread.
        unsafe {
            let manager: IApplicationActivationManager =
                CoCreateInstance(&ApplicationActivationManager, None, CLSCTX_ALL)?;
            manager.ActivateApplication(&HSTRING::from(store), PCWSTR::null(), AO_NONE)?;
        }
        return Ok(());
    }
    if !Path::new(path).is_file() {
        return Err(Error::Invalid(
            "That program is not where it was. Open it on the computer and add it again.".into(),
        ));
    }
    let file = HSTRING::from(path);
    let folder = HSTRING::from(Path::new(path).parent().unwrap_or(Path::new("")));
    let mut what = SHELLEXECUTEINFOW {
        cbSize: size_of::<SHELLEXECUTEINFOW>() as u32,
        fMask: SEE_MASK_FLAG_NO_UI | SEE_MASK_NOASYNC,
        lpFile: PCWSTR(file.as_ptr()),
        lpDirectory: PCWSTR(folder.as_ptr()),
        nShow: SW_SHOWNORMAL.0,
        ..Default::default()
    };
    // SAFETY: both texts live until the call is over.
    unsafe { ShellExecuteExW(&mut what) }?;
    Ok(())
}

/// Lock this computer, as Win+L does. Windows takes no made-up Win+L.
pub fn lock() -> Result<()> {
    // SAFETY: no arguments.
    unsafe { LockWorkStation() }?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn claude_counts_only_where_it_is_certain() {
        let p = |pid, parent, file: &str| (pid, parent, file.to_owned());
        // Two tabs, one with Claude.
        let mut all = vec![
            p(1, 0, "windowsterminal.exe"),
            p(2, 1, "openconsole.exe"),
            p(3, 1, "pwsh.exe"),
            p(4, 3, "node.exe"),
            p(5, 4, "claude.exe"),
            p(6, 1, "cmd.exe"),
        ];
        assert!(!only_claude(&all, 1));
        assert!(has_claude(&all, 3) && has_claude(&all, 5) && !has_claude(&all, 6));
        all.pop();
        assert!(only_claude(&all, 1));
        assert!(!only_claude(&all, 9), "nothing runs there");
        // Numbers are used again, so a circle is possible.
        assert!(!has_claude(&vec![p(1, 2, "a.exe"), p(2, 1, "b.exe")], 1));
    }

    #[test]
    fn the_real_list_is_read() {
        let now = list();
        for w in &now.open {
            assert!(w.id != 0 && !w.app.contains('\\') && !w.name.is_empty());
        }
        assert!(started(std::process::id()) > 0);
        assert!(processes().iter().any(|p| p.0 == std::process::id()));
    }

    #[test]
    #[ignore = "looks at the real windows, and writes their pictures where JOYPORTAL_PICTURES says"]
    fn real_pictures() {
        let out = std::path::PathBuf::from(std::env::var_os("JOYPORTAL_PICTURES").unwrap());
        for w in list().open {
            let png = icon(&w.path);
            println!("{} | {} | {} | {} bytes", w.app, w.name, !LISTED.known(&w.path).unwrap().is_empty(), png.len());
            std::fs::write(out.join(format!("{}.png", w.app)), png).unwrap();
        }
    }

    #[test]
    fn what_is_gone_is_said() {
        assert!(bring_front(0, |_| panic!("nothing to do")).is_err());
        assert!(start("C:\\no such folder\\none.exe", "").is_err());
    }

    #[test]
    #[ignore = "brings a real window to the front"]
    fn real_switch() {
        let now = list();
        let behind = now.open.iter().find(|w| Some(w.id) != now.front.as_ref().map(|f| f.id)).unwrap();
        let mut input = crate::input::Input::new();
        bring_front(behind.id, |strong| {
            let _ = input.nudge(strong);
        })
        .unwrap();
    }
}
