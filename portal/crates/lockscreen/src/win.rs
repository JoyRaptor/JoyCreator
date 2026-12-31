//! Windows' own answers and calls, for the helper that runs on the lock screen.
//!
//! What can be tried without installing anything is tried in `tests/win.rs`: reading what desktop takes
//! input and whether a session is locked (reading only), and making, not sending, the input for a press.
//! [`send`] is never called by a test: it would press on the real desktop.

use crate::guard::{Desktop, Event, Log, Showing};
use crate::press::Press;
use crate::store::{Unreadable, Vault};
use std::cell::{Cell, RefCell};
use std::ffi::c_void;
use std::fs::File;
use std::io;
use std::os::windows::io::FromRawHandle;
use std::ptr::{null, null_mut};
use std::sync::mpsc;
use std::thread::JoinHandle;
use windows_sys::Win32::Foundation::{
    CloseHandle, ERROR_FILE_NOT_FOUND, ERROR_PATH_NOT_FOUND, ERROR_SUCCESS, GENERIC_ALL, HANDLE,
    HANDLE_FLAG_INHERIT, LocalFree, SetHandleInformation,
};
use windows_sys::Win32::Security::Authorization::{
    ConvertStringSecurityDescriptorToSecurityDescriptorW, SDDL_REVISION_1,
};
use windows_sys::Win32::Security::{
    DuplicateTokenEx, SECURITY_ATTRIBUTES, SecurityImpersonation, SetTokenInformation,
    TOKEN_ALL_ACCESS, TokenPrimary, TokenSessionId,
};
use windows_sys::Win32::System::EventLog::{
    DeregisterEventSource, EVENTLOG_INFORMATION_TYPE, RegisterEventSourceW, ReportEventW,
};
use windows_sys::Win32::System::Pipes::CreatePipe;
use windows_sys::Win32::System::Registry::{
    HKEY, HKEY_CURRENT_USER, HKEY_LOCAL_MACHINE, KEY_QUERY_VALUE, KEY_SET_VALUE, REG_BINARY,
    REG_CREATED_NEW_KEY, RegCloseKey, RegCreateKeyExW, RegDeleteKeyW, RegDeleteTreeW,
    RegOpenKeyExW, RegQueryValueExW, RegSetValueExW,
};
use windows_sys::Win32::System::RemoteDesktop::{
    ProcessIdToSessionId, WTSFreeMemory, WTSINFOEXW, WTSQuerySessionInformationW, WTSSessionInfoEx,
};
use windows_sys::Win32::System::StationsAndDesktops::{
    CloseDesktop, DESKTOP_READOBJECTS, GetUserObjectInformationW, OpenInputDesktop, UOI_NAME,
};
use windows_sys::Win32::System::StationsAndDesktops::{HDESK, SetThreadDesktop};
use windows_sys::Win32::System::Threading::GetCurrentProcessId;
use windows_sys::Win32::System::Threading::{
    CREATE_NO_WINDOW, CreateProcessAsUserW, GetCurrentProcess, GetCurrentThreadId,
    OpenProcessToken, PROCESS_INFORMATION, STARTF_USESTDHANDLES, STARTUPINFOW, TerminateProcess,
    WaitForSingleObject,
};
use windows_sys::Win32::UI::Input::KeyboardAndMouse::{
    INPUT, INPUT_0, INPUT_KEYBOARD, INPUT_MOUSE, KEYBDINPUT, KEYEVENTF_KEYUP, KEYEVENTF_UNICODE,
    MOUSEEVENTF_ABSOLUTE, MOUSEEVENTF_LEFTDOWN, MOUSEEVENTF_LEFTUP, MOUSEEVENTF_MOVE,
    MOUSEEVENTF_WHEEL, MOUSEINPUT, SendInput,
};
use windows_sys::Win32::UI::WindowsAndMessaging::{
    CreateWindowExW, DestroyWindow, DispatchMessageW, GetMessageW, GetSystemMetrics, MSG,
    PostThreadMessageW, SM_CXSCREEN, WM_QUIT, WS_BORDER, WS_EX_NOACTIVATE, WS_EX_TOOLWINDOW,
    WS_EX_TOPMOST, WS_POPUP, WS_VISIBLE,
};

/// The desktop Windows shows the lock screen and the permission box on.
const SECURE: &str = "Winlogon";
/// The person's own desktop.
const OWN: &str = "Default";

/// What is showing, from two of Windows' own answers: the name of the desktop that takes input, and
/// whether the session is locked. Both must be known and must agree, or the answer is "Windows did not
/// say", which the guard treats as not locked.
///
/// The secure desktop while the session is locked is the lock screen. The secure desktop while it is
/// not locked is a permission box. The person's own desktop is his, whatever the lock says.
pub fn showing(desktop: Option<&str>, locked: Option<bool>) -> Showing {
    match (desktop, locked) {
        (Some(SECURE), Some(true)) => Showing::Lock,
        (Some(SECURE), Some(false)) => Showing::PermissionBox,
        (Some(OWN), Some(_)) => Showing::Person,
        _ => Showing::Unknown,
    }
}

/// The name of the desktop that takes input right now. Nothing when this program may not open it, which
/// is so for an ordinary program while the lock screen or a permission box shows.
pub fn input_desktop() -> Option<String> {
    unsafe {
        let desk = OpenInputDesktop(0, 0, DESKTOP_READOBJECTS);
        if desk.is_null() {
            return None;
        }
        let name = desktop_name(desk);
        CloseDesktop(desk);
        name
    }
}

/// The name of a desktop this program has open.
fn desktop_name(desk: HDESK) -> Option<String> {
    let mut name = [0u16; 128];
    let mut used = 0u32;
    let got = unsafe {
        GetUserObjectInformationW(
            desk,
            UOI_NAME,
            name.as_mut_ptr().cast::<c_void>(),
            std::mem::size_of_val(&name) as u32,
            &mut used,
        )
    };
    if got == 0 {
        return None;
    }
    let len = name.iter().position(|&c| c == 0)?;
    Some(String::from_utf16_lossy(&name[..len]))
}

/// Puts the calling thread on the desktop that takes input, if that is the secure one. Gives the
/// desktop back for closing later. Windows takes input only from a thread on the desktop that takes
/// input, so what such a thread sends cannot land on the person's own desktop.
fn onto_secure() -> Option<HDESK> {
    unsafe {
        let desk = OpenInputDesktop(0, 0, GENERIC_ALL);
        if desk.is_null() {
            return None;
        }
        if desktop_name(desk).as_deref() == Some(SECURE) && SetThreadDesktop(desk) != 0 {
            Some(desk)
        } else {
            CloseDesktop(desk);
            None
        }
    }
}

fn wide(text: &str) -> Vec<u16> {
    text.encode_utf16().chain([0]).collect()
}

/// The session this program runs in.
pub fn own_session() -> Option<u32> {
    let mut session = 0u32;
    (unsafe { ProcessIdToSessionId(GetCurrentProcessId(), &mut session) } != 0).then_some(session)
}

/// Whether Windows says this session is locked. Nothing when it does not say.
pub fn session_locked(session: u32) -> Option<bool> {
    // Windows' two answers; anything else is "unknown".
    const LOCKED: i32 = 0;
    const UNLOCKED: i32 = 1;
    unsafe {
        let mut info: *mut u16 = null_mut();
        let mut bytes = 0u32;
        if WTSQuerySessionInformationW(null_mut(), session, WTSSessionInfoEx, &mut info, &mut bytes)
            == 0
            || info.is_null()
        {
            return None;
        }
        let answer = if bytes as usize >= std::mem::size_of::<WTSINFOEXW>() {
            let info = &*info.cast::<WTSINFOEXW>();
            match (info.Level, info.Data.WTSInfoExLevel1.SessionFlags) {
                (1, LOCKED) => Some(true),
                (1, UNLOCKED) => Some(false),
                _ => None,
            }
        } else {
            None
        };
        WTSFreeMemory(info.cast::<c_void>());
        answer
    }
}

fn key(code: u16, scan: u16, flags: u32) -> INPUT {
    INPUT {
        r#type: INPUT_KEYBOARD,
        Anonymous: INPUT_0 {
            ki: KEYBDINPUT {
                wVk: code,
                wScan: scan,
                dwFlags: flags,
                time: 0,
                dwExtraInfo: 0,
            },
        },
    }
}

fn mouse(dx: i32, dy: i32, data: i32, flags: u32) -> INPUT {
    INPUT {
        r#type: INPUT_MOUSE,
        Anonymous: INPUT_0 {
            mi: MOUSEINPUT {
                dx,
                dy,
                mouseData: data as _,
                dwFlags: flags,
                time: 0,
                dwExtraInfo: 0,
            },
        },
    }
}

/// One press as Windows' own input records. Nothing is sent by this.
///
/// A place on the screen is on the main screen, where Windows shows the lock screen's sign-in box.
pub fn to_input(press: &Press) -> Vec<INPUT> {
    match *press {
        Press::Key { code, down } => vec![key(code, 0, if down { 0 } else { KEYEVENTF_KEYUP })],
        Press::Text(c) => {
            let mut units = [0u16; 2];
            let mut out = Vec::new();
            for &unit in c.encode_utf16(&mut units).iter() {
                out.push(key(0, unit, KEYEVENTF_UNICODE));
                out.push(key(0, unit, KEYEVENTF_UNICODE | KEYEVENTF_KEYUP));
            }
            out
        }
        Press::Point { x, y } => vec![mouse(
            i32::from(x),
            i32::from(y),
            0,
            MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE,
        )],
        Press::Button { down } => vec![mouse(
            0,
            0,
            0,
            if down {
                MOUSEEVENTF_LEFTDOWN
            } else {
                MOUSEEVENTF_LEFTUP
            },
        )],
        Press::Wheel(by) => vec![mouse(0, 0, i32::from(by), MOUSEEVENTF_WHEEL)],
    }
}

/// Puts input into the desktop this thread is on. `false` when Windows took none or only part of it;
/// Windows does not say why, also not when it blocked it.
///
/// Only the helper calls this, and only on the lock screen's desktop.
pub fn send(input: &[INPUT]) -> bool {
    if input.is_empty() {
        return true;
    }
    let sent = unsafe {
        SendInput(
            input.len() as u32,
            input.as_ptr(),
            std::mem::size_of::<INPUT>() as i32,
        )
    };
    sent as usize == input.len()
}

/// The sign on the computer's own screen: a small window at the top of the lock screen, on a thread of
/// its own because a thread with a window cannot change desktop.
struct Sign {
    thread: u32,
    done: JoinHandle<()>,
}

impl Sign {
    fn show(device: &str) -> Option<Sign> {
        let text = wide(&format!("Joy Portal: {device} is using this screen"));
        let (said, hear) = mpsc::channel();
        let done = std::thread::spawn(move || unsafe {
            let Some(desk) = onto_secure() else {
                let _ = said.send(None);
                return;
            };
            let (width, height) = (560, 40);
            let window = CreateWindowExW(
                WS_EX_TOPMOST | WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW,
                wide("STATIC").as_ptr(),
                text.as_ptr(),
                // 0x201: the words in the middle, across and down.
                WS_POPUP | WS_VISIBLE | WS_BORDER | 0x201,
                (GetSystemMetrics(SM_CXSCREEN) - width) / 2,
                16,
                width,
                height,
                null_mut(),
                null_mut(),
                null_mut(),
                null(),
            );
            if window.is_null() {
                let _ = said.send(None);
                CloseDesktop(desk);
                return;
            }
            let _ = said.send(Some(GetCurrentThreadId()));
            let mut message: MSG = std::mem::zeroed();
            while GetMessageW(&mut message, null_mut(), 0, 0) > 0 {
                DispatchMessageW(&message);
            }
            DestroyWindow(window);
            CloseDesktop(desk);
        });
        match hear.recv().ok().flatten() {
            Some(thread) => Some(Sign { thread, done }),
            None => {
                let _ = done.join();
                None
            }
        }
    }

    fn take_down(self) {
        unsafe {
            PostThreadMessageW(self.thread, WM_QUIT, 0, 0);
        }
        let _ = self.done.join();
    }
}

/// The real desktop, as the helper sees it. It presses and shows its sign on the secure desktop only.
pub struct RealDesk {
    session: Option<u32>,
    on: Cell<HDESK>,
    sign: RefCell<Option<Sign>>,
    picture: RefCell<Picture>,
    /// A device has just sat down: its first picture must be one decoding can start at.
    fresh: Cell<bool>,
}

impl RealDesk {
    /// For the session this program runs in.
    pub fn new() -> RealDesk {
        RealDesk {
            session: own_session(),
            on: Cell::new(null_mut()),
            sign: RefCell::new(None),
            picture: RefCell::new(Picture::new()),
            fresh: Cell::new(true),
        }
    }

    /// Puts this thread on the secure desktop if that is the one taking input. Presses, the picture and
    /// the picture question all go through here.
    fn onto(&self) -> bool {
        let Some(desk) = onto_secure() else {
            return false;
        };
        let before = self.on.replace(desk);
        if !before.is_null() {
            unsafe {
                CloseDesktop(before);
            }
        }
        true
    }
}

impl Default for RealDesk {
    fn default() -> RealDesk {
        RealDesk::new()
    }
}

impl Desktop for RealDesk {
    fn showing(&self) -> Showing {
        showing(
            input_desktop().as_deref(),
            self.session.and_then(session_locked),
        )
    }

    fn press(&self, press: &Press) -> bool {
        self.onto() && send(&to_input(press))
    }

    fn picture(&self) -> Option<Vec<u8>> {
        if !self.onto() {
            return None;
        }
        self.picture.borrow_mut().next(self.fresh.take())
    }

    fn probe(&self) -> u8 {
        // Duplication is given only to a thread on the desktop that takes input.
        if self.onto() { probe() } else { 0 }
    }

    fn sign(&self, device: Option<&str>) -> bool {
        if let Some(sign) = self.sign.borrow_mut().take() {
            sign.take_down();
        }
        match device {
            None => true,
            Some(device) => {
                self.fresh.set(true);
                let sign = Sign::show(device);
                let shown = sign.is_some();
                *self.sign.borrow_mut() = sign;
                shown
            }
        }
    }
}

/// The service's own place in Windows' registry.
const PLACE: &str = r"SYSTEM\CurrentControlSet\Services\JoyPortalLock";
/// Where made-up places for trying the calls go.
const SCRATCH: &str = r"Software\JoyPortalLockTry";

/// A place in Windows' registry where a few bytes are kept under a name.
pub struct Registry {
    root: HKEY,
    path: Vec<u16>,
    /// The service's own place, or a made-up one of the signed-in person's for trying the calls.
    real: bool,
    /// Whether the place may only come into being by the key being written (see [`Registry::key`]).
    strict: bool,
}

impl Registry {
    /// Where the service keeps its own key and its list. Only the system account can read or write it.
    /// The place is made by the first write of the key and by nothing else: if it is already there
    /// without a key in it, something else made it, and nothing is written; and nothing else is ever
    /// written into a place the key did not make.
    pub fn key() -> Registry {
        Registry {
            root: HKEY_LOCAL_MACHINE,
            path: wide(&format!(r"{PLACE}\Key")),
            real: true,
            strict: true,
        }
    }

    /// A made-up place under the signed-in person's own software settings, for trying the calls.
    pub fn scratch(name: &str) -> Option<Registry> {
        let plain =
            !name.is_empty() && name.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'-');
        plain.then(|| Registry {
            root: HKEY_CURRENT_USER,
            path: wide(&format!(r"{SCRATCH}\{name}")),
            real: false,
            strict: false,
        })
    }

    /// The same made-up place, held to the rule of the service's own: made by the key's first write only.
    pub fn strictly(self) -> Registry {
        Registry {
            strict: true,
            ..self
        }
    }

    /// Takes a made-up place away again. Does nothing to the service's real place.
    pub fn remove(&self) -> bool {
        !self.real
            && unsafe {
                let gone = RegDeleteTreeW(self.root, self.path.as_ptr()) == ERROR_SUCCESS;
                // The folder the made-up places are in goes too, once it is empty; Windows refuses
                // while another place is still in it.
                RegDeleteKeyW(self.root, wide(SCRATCH).as_ptr());
                gone
            }
    }
}

impl Vault for Registry {
    fn read(&self, name: &str) -> Result<Option<Vec<u8>>, Unreadable> {
        const MOST: u32 = 64 * 1024;
        unsafe {
            let mut key: HKEY = null_mut();
            match RegOpenKeyExW(self.root, self.path.as_ptr(), 0, KEY_QUERY_VALUE, &mut key) {
                ERROR_SUCCESS => {}
                ERROR_FILE_NOT_FOUND | ERROR_PATH_NOT_FOUND => return Ok(None),
                _ => return Err(Unreadable),
            }
            let name = wide(name);
            let (mut kind, mut len) = (0u32, 0u32);
            let asked =
                RegQueryValueExW(key, name.as_ptr(), null(), &mut kind, null_mut(), &mut len);
            let answer = match asked {
                ERROR_FILE_NOT_FOUND => Ok(None),
                ERROR_SUCCESS if kind == REG_BINARY && len <= MOST => {
                    let mut bytes = vec![0u8; len as usize];
                    let mut got = len;
                    let read = RegQueryValueExW(
                        key,
                        name.as_ptr(),
                        null(),
                        &mut kind,
                        bytes.as_mut_ptr(),
                        &mut got,
                    );
                    if read == ERROR_SUCCESS && kind == REG_BINARY && got == len {
                        Ok(Some(bytes))
                    } else {
                        Err(Unreadable)
                    }
                }
                _ => Err(Unreadable),
            };
            RegCloseKey(key);
            answer
        }
    }

    fn write(&self, name: &str, bytes: &[u8]) -> bool {
        let first = name == crate::store::KEY;
        unsafe {
            let mut key: HKEY = null_mut();
            if self.strict && !first {
                // Anything but the key goes only into the place the key made.
                if RegOpenKeyExW(self.root, self.path.as_ptr(), 0, KEY_SET_VALUE, &mut key)
                    != ERROR_SUCCESS
                {
                    return false;
                }
            } else {
                // Protected, so nothing is inherited: the system account has everything, nobody else
                // anything.
                let mut descriptor: *mut c_void = null_mut();
                if self.real
                    && ConvertStringSecurityDescriptorToSecurityDescriptorW(
                        wide("D:P(A;;KA;;;SY)").as_ptr(),
                        SDDL_REVISION_1,
                        &mut descriptor,
                        null_mut(),
                    ) == 0
                {
                    return false;
                }
                let rights = SECURITY_ATTRIBUTES {
                    nLength: std::mem::size_of::<SECURITY_ATTRIBUTES>() as u32,
                    lpSecurityDescriptor: descriptor,
                    bInheritHandle: 0,
                };
                let mut made = 0u32;
                let opened = RegCreateKeyExW(
                    self.root,
                    self.path.as_ptr(),
                    0,
                    null(),
                    0,
                    KEY_SET_VALUE,
                    if descriptor.is_null() {
                        null()
                    } else {
                        &rights
                    },
                    &mut key,
                    &mut made,
                );
                if !descriptor.is_null() {
                    LocalFree(descriptor);
                }
                if opened != ERROR_SUCCESS {
                    return false;
                }
                // The rights are only set when the place is made. One that was already there may be
                // readable by others, so the key is not put into it.
                if self.strict && made != REG_CREATED_NEW_KEY {
                    RegCloseKey(key);
                    return false;
                }
            }
            let kept = RegSetValueExW(
                key,
                wide(name).as_ptr(),
                0,
                REG_BINARY,
                bytes.as_ptr(),
                bytes.len() as u32,
            ) == ERROR_SUCCESS;
            RegCloseKey(key);
            kept
        }
    }
}

/// Windows' own event log: who sat down at the lock screen from afar, and when it ended. Never what
/// was pressed.
pub struct EventLog;

impl Log for EventLog {
    fn note(&self, event: Event) {
        let text = match event {
            Event::Began(device) => {
                format!("{device} sat down at the lock screen through Joy Portal.")
            }
            Event::Ended => "The device at the lock screen left.".to_owned(),
            Event::Pressed | Event::Refused(_) => return,
        };
        unsafe {
            let source = RegisterEventSourceW(null(), wide("JoyPortalLock").as_ptr());
            if source.is_null() {
                return;
            }
            let text = wide(&text);
            let lines = [text.as_ptr()];
            ReportEventW(
                source,
                EVENTLOG_INFORMATION_TYPE,
                0,
                1,
                null_mut(),
                1,
                0,
                lines.as_ptr(),
                null(),
            );
            DeregisterEventSource(source);
        }
    }
}

/// The helper as the service started it.
pub struct Started {
    process: HANDLE,
}

impl Drop for Started {
    /// The helper ends by itself when the service's ends of its pipes close. One that does not within
    /// two seconds is ended.
    fn drop(&mut self) {
        unsafe {
            if WaitForSingleObject(self.process, 2000) != 0 {
                TerminateProcess(self.process, 1);
            }
            CloseHandle(self.process);
        }
    }
}

/// Starts this same program as the helper: as the system account, in `session`, on the secure desktop,
/// with its input and output held by the caller alone. Gives what to read its answers from, what to
/// write to it, and the helper itself. Only the system account can do this; for anyone else it fails.
pub fn start_helper(session: u32) -> io::Result<(File, File, Started)> {
    let program = std::env::current_exe()?;
    let program = program.to_str().ok_or(io::ErrorKind::InvalidInput)?;
    let mut line = wide(&format!("\"{program}\" helper"));
    let mut desktop = wide(r"winsta0\Winlogon");
    unsafe {
        let inherit = SECURITY_ATTRIBUTES {
            nLength: std::mem::size_of::<SECURITY_ATTRIBUTES>() as u32,
            lpSecurityDescriptor: null_mut(),
            bInheritHandle: 1,
        };
        let (mut its_in, mut to_it): (HANDLE, HANDLE) = (null_mut(), null_mut());
        let (mut from_it, mut its_out): (HANDLE, HANDLE) = (null_mut(), null_mut());
        if CreatePipe(&mut its_in, &mut to_it, &inherit, 0) == 0 {
            return Err(io::Error::last_os_error());
        }
        // From here on these two close themselves.
        let to_it = File::from_raw_handle(to_it);
        if CreatePipe(&mut from_it, &mut its_out, &inherit, 0) == 0 {
            let failed = io::Error::last_os_error();
            CloseHandle(its_in);
            return Err(failed);
        }
        let from_it = File::from_raw_handle(from_it);
        let close = |a: HANDLE, b: HANDLE| {
            CloseHandle(a);
            CloseHandle(b);
        };
        // Our own ends do not go to the helper.
        SetHandleInformation(
            std::os::windows::io::AsRawHandle::as_raw_handle(&to_it),
            HANDLE_FLAG_INHERIT,
            0,
        );
        SetHandleInformation(
            std::os::windows::io::AsRawHandle::as_raw_handle(&from_it),
            HANDLE_FLAG_INHERIT,
            0,
        );

        let (mut own, mut token): (HANDLE, HANDLE) = (null_mut(), null_mut());
        if OpenProcessToken(GetCurrentProcess(), TOKEN_ALL_ACCESS, &mut own) == 0 {
            let failed = io::Error::last_os_error();
            close(its_in, its_out);
            return Err(failed);
        }
        let copied = DuplicateTokenEx(
            own,
            TOKEN_ALL_ACCESS,
            null(),
            SecurityImpersonation,
            TokenPrimary,
            &mut token,
        );
        let failed = io::Error::last_os_error();
        CloseHandle(own);
        if copied == 0 {
            close(its_in, its_out);
            return Err(failed);
        }
        if SetTokenInformation(
            token,
            TokenSessionId,
            (&raw const session).cast::<c_void>(),
            std::mem::size_of::<u32>() as u32,
        ) == 0
        {
            let failed = io::Error::last_os_error();
            close(its_in, its_out);
            CloseHandle(token);
            return Err(failed);
        }
        let mut start: STARTUPINFOW = std::mem::zeroed();
        start.cb = std::mem::size_of::<STARTUPINFOW>() as u32;
        start.lpDesktop = desktop.as_mut_ptr();
        start.dwFlags = STARTF_USESTDHANDLES;
        start.hStdInput = its_in;
        start.hStdOutput = its_out;
        let mut made: PROCESS_INFORMATION = std::mem::zeroed();
        let started = CreateProcessAsUserW(
            token,
            wide(program).as_ptr(),
            line.as_mut_ptr(),
            null(),
            null(),
            1,
            CREATE_NO_WINDOW,
            null(),
            null(),
            &start,
            &mut made,
        );
        let failed = io::Error::last_os_error();
        close(its_in, its_out);
        CloseHandle(token);
        if started == 0 {
            return Err(failed);
        }
        CloseHandle(made.hThread);
        Ok((
            from_it,
            to_it,
            Started {
                process: made.hProcess,
            },
        ))
    }
}

/// Tries, on the desktop the calling thread is on, whether a picture can be taken: the screen crate's
/// own way (graphics chip, hardware encoder, desktop duplication, one encoded picture) and a plain copy.
/// Gives yes-or-no answers only (see [`crate::probe`]); whatever was captured is dropped here.
pub fn probe() -> u8 {
    use crate::probe::{CHIP, DUPLICATION, ENCODER, PICTURE, PLAIN};
    use joyportal_screen::win as screen;
    const FPS: u32 = 10;
    const BITRATE: u32 = 2_000_000;
    let mut answers = 0;
    if screen::start().is_ok() {
        if let Ok(chip) = screen::open_screen(0) {
            answers |= CHIP;
            let settings = screen::EncodeSettings {
                size: (chip.size.0 & !1, chip.size.1 & !1),
                fps: FPS,
                bitrate: BITRATE,
            };
            if screen::Encoder::new(&chip, settings).is_ok() {
                answers |= ENCODER;
            }
        }
        // Duplication by itself, through the one all watchers of the screen share.
        if screen::can_duplicate(0) {
            answers |= DUPLICATION;
        }
        if let Ok(mut live) = screen::LiveScreen::new(0, screen::Target::Native, FPS, BITRATE) {
            answers |= DUPLICATION;
            live.request_key();
            for _ in 0..10 {
                match live.step(200) {
                    Ok(step) if !step.frames.is_empty() => {
                        answers |= PICTURE;
                        break;
                    }
                    Ok(_) => {}
                    Err(_) => break,
                }
            }
        }
    }
    if plain_copy() {
        answers |= PLAIN;
    }
    answers
}

/// Whether Windows lets a small piece of the screen's picture be copied the plain way. The piece is
/// dropped at once.
fn plain_copy() -> bool {
    use windows_sys::Win32::Graphics::Gdi::{
        BitBlt, CreateCompatibleBitmap, CreateCompatibleDC, DeleteDC, DeleteObject, GetDC,
        ReleaseDC, SRCCOPY, SelectObject,
    };
    const SIDE: i32 = 64;
    unsafe {
        let screen = GetDC(null_mut());
        if screen.is_null() {
            return false;
        }
        let memory = CreateCompatibleDC(screen);
        let piece = CreateCompatibleBitmap(screen, SIDE, SIDE);
        let copied = !memory.is_null() && !piece.is_null() && {
            let before = SelectObject(memory, piece);
            let copied = BitBlt(memory, 0, 0, SIDE, SIDE, screen, 0, 0, SRCCOPY) != 0;
            SelectObject(memory, before);
            copied
        };
        if !piece.is_null() {
            DeleteObject(piece);
        }
        if !memory.is_null() {
            DeleteDC(memory);
        }
        ReleaseDC(null_mut(), screen);
        copied
    }
}

/// The picture of the screen the calling thread's desktop shows, through the screen crate: captured by
/// duplication, fitted to a width a phone can take, encoded by the graphics chip. Nothing is encoded
/// while nothing changes.
pub struct Picture {
    live: Option<joyportal_screen::win::LiveScreen>,
    size: (u16, u16),
    failed: Option<std::time::Instant>,
}

impl Picture {
    /// The widest picture sent.
    pub const WIDTH: u32 = 1280;
    const FPS: u32 = 15;
    const BITRATE: u32 = 3_000_000;
    /// How long before trying again after it could not be opened or broke.
    const PAUSE: std::time::Duration = std::time::Duration::from_secs(1);

    /// Nothing is opened until the first picture is asked for.
    pub fn new() -> Picture {
        Picture {
            live: None,
            size: (0, 0),
            failed: None,
        }
    }

    /// The frames since the last ask, as [`crate::frame::pack`] writes them; nothing when the screen
    /// did not change or no picture can be taken. With `key`, the next one is a frame decoding can
    /// start at, also when nothing changed.
    pub fn next(&mut self, key: bool) -> Option<Vec<u8>> {
        use joyportal_screen::win as screen;
        if self.live.is_none() {
            if self.failed.is_some_and(|at| at.elapsed() < Self::PAUSE) {
                return None;
            }
            self.failed = Some(std::time::Instant::now());
            screen::start().ok()?;
            let size =
                joyportal_screen::source::fit_size(screen::open_screen(0).ok()?.size, Self::WIDTH);
            let mut live = screen::LiveScreen::new(
                0,
                screen::Target::Size(size.0, size.1),
                Self::FPS,
                Self::BITRATE,
            )
            .ok()?;
            live.request_key();
            self.size = (u16::try_from(size.0).ok()?, u16::try_from(size.1).ok()?);
            self.live = Some(live);
            self.failed = None;
        }
        let live = self.live.as_mut()?;
        if key {
            live.request_key();
        }
        match live.step(30) {
            Ok(step) if !step.frames.is_empty() => {
                Some(crate::frame::pack(self.size, &step.frames))
            }
            Ok(_) => None,
            Err(_) => {
                self.live = None;
                self.failed = Some(std::time::Instant::now());
                None
            }
        }
    }
}

impl Default for Picture {
    fn default() -> Picture {
        Picture::new()
    }
}
