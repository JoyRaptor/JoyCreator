//! The service itself, and its helper's way in. Building this installs nothing and starts nothing: only
//! Windows can start it as a service, after an administrator has put it there.
//!
//! It does four things and nothing else: keeps its own key, keeps the list of devices the signed-in
//! person's Portal brings, starts its helper on the lock screen of whoever is at the computer's own
//! screen, and answers the carrier's few messages on its pipe. No network, no files, no commands.

use crate::carry::Carry;
use crate::guard::{Desktop, Guard, Showing};
use crate::helper::{self, Remote, WhileLocked};
use crate::noise::{Secret, Service};
use crate::pipe::{self, Server};
use crate::press::Press;
use crate::store;
use crate::win::{EventLog, RealDesk, Registry, Started, session_locked, start_helper};
use joyportal_contract::wire::DeviceId;
use std::ffi::c_void;
use std::fs::File;
use std::io;
use std::ptr::{null, null_mut};
use std::sync::atomic::{AtomicBool, AtomicPtr, Ordering};
use std::time::{Duration, Instant};
use windows_sys::Win32::Foundation::{ERROR_CALL_NOT_IMPLEMENTED, NO_ERROR};
use windows_sys::Win32::System::Services::{
    RegisterServiceCtrlHandlerExW, SERVICE_ACCEPT_SESSIONCHANGE, SERVICE_ACCEPT_STOP,
    SERVICE_CONTROL_INTERROGATE, SERVICE_CONTROL_SESSIONCHANGE, SERVICE_CONTROL_STOP,
    SERVICE_RUNNING, SERVICE_STATUS, SERVICE_STOPPED, SERVICE_TABLE_ENTRYW,
    SERVICE_WIN32_OWN_PROCESS, SetServiceStatus, StartServiceCtrlDispatcherW,
};

/// The service's name in Windows.
pub const NAME: &str = "JoyPortalLock";
/// The pipe's short name.
pub const PIPE: &str = "joyportal-lock";

/// How often the guard looks while a carrier is connected.
const LOOK: Duration = Duration::from_millis(250);
/// How long before trying again when nobody is signed in or something failed.
const AGAIN: Duration = Duration::from_secs(2);

/// Windows said who is at the screen may have changed.
static CHANGED: AtomicBool = AtomicBool::new(false);
static STATUS: AtomicPtr<c_void> = AtomicPtr::new(null_mut());

fn wide(text: &str) -> Vec<u16> {
    text.encode_utf16().chain([0]).collect()
}

fn report(state: u32) {
    let status = SERVICE_STATUS {
        dwServiceType: SERVICE_WIN32_OWN_PROCESS,
        dwCurrentState: state,
        dwControlsAccepted: if state == SERVICE_RUNNING {
            SERVICE_ACCEPT_STOP | SERVICE_ACCEPT_SESSIONCHANGE
        } else {
            0
        },
        dwWin32ExitCode: NO_ERROR,
        dwServiceSpecificExitCode: 0,
        dwCheckPoint: 0,
        dwWaitHint: 0,
    };
    unsafe {
        SetServiceStatus(STATUS.load(Ordering::SeqCst), &status);
    }
}

unsafe extern "system" fn control(
    control: u32,
    event: u32,
    _data: *mut c_void,
    _context: *mut c_void,
) -> u32 {
    // The screen being locked (7) changes nothing yet: the helper is started when a carrier asks.
    // Everything else, also unlocking, ends whatever is going on, the helper with it.
    const LOCKED: u32 = 7;
    match control {
        SERVICE_CONTROL_STOP => {
            // The helper's pipes close with this program; it takes its sign down and ends.
            report(SERVICE_STOPPED);
            std::process::exit(0);
        }
        SERVICE_CONTROL_SESSIONCHANGE => {
            if event != LOCKED {
                CHANGED.store(true, Ordering::SeqCst);
                // Wakes a wait for a carrier, so that the change is seen.
                drop(
                    std::fs::OpenOptions::new()
                        .read(true)
                        .write(true)
                        .open(pipe::path(PIPE)),
                );
            }
            NO_ERROR
        }
        SERVICE_CONTROL_INTERROGATE => NO_ERROR,
        _ => ERROR_CALL_NOT_IMPLEMENTED,
    }
}

unsafe extern "system" fn main(_count: u32, _words: *mut *mut u16) {
    let status =
        unsafe { RegisterServiceCtrlHandlerExW(wide(NAME).as_ptr(), Some(control), null()) };
    if status.is_null() {
        return;
    }
    STATUS.store(status, Ordering::SeqCst);
    report(SERVICE_RUNNING);
    serve();
    report(SERVICE_STOPPED);
}

/// Runs until Windows stops the service. Returns at once when there is no key to be had: then nobody
/// is served.
fn serve() {
    let Some((key, public)) = store::service_key(&Registry::key()) else {
        return;
    };
    loop {
        CHANGED.store(false, Ordering::SeqCst);
        room(&key, public);
        std::thread::sleep(AGAIN);
    }
}

/// A helper that runs, and the service's end of it.
struct Live {
    // Before `_process`: closing these two is what lets the helper end by itself.
    remote: Remote<File, File>,
    _process: Started,
}

impl Live {
    fn start(session: u32) -> Option<Live> {
        let (from, to, process) = start_helper(session).ok()?;
        Some(Live {
            remote: Remote::new(from, to),
            _process: process,
        })
    }
}

impl Desktop for Live {
    fn showing(&self) -> Showing {
        self.remote.showing()
    }
    fn press(&self, press: &Press) -> bool {
        self.remote.press(press)
    }
    fn sign(&self, device: Option<&str>) -> bool {
        self.remote.sign(device)
    }
    fn picture(&self) -> Option<Vec<u8>> {
        self.remote.picture()
    }
    fn probe(&self) -> u8 {
        self.remote.probe()
    }
}

/// Serves whoever is at the computer's own screen, until that changes or something fails. Nothing
/// when nobody is signed in there.
fn room(key: &Secret, public: DeviceId) -> Option<()> {
    let session = pipe::screen_session()?;
    let account = pipe::session_account(session).ok()?;
    let desk = WhileLocked::new(
        Box::new(move || session_locked(session)),
        Box::new(move || Live::start(session)),
        AGAIN,
    );
    let guard = Guard::new(
        desk,
        store::ticked(&Registry::key()),
        Box::new(Service::new(Secret::from_bytes(*key.bytes()))),
        Box::new(EventLog),
    );
    let mut carry = Carry::new(guard, Box::new(Registry::key()), public);
    let server = Server::make(PIPE, &account).ok()?;
    let began = Instant::now();
    let now = || began.elapsed().as_millis() as u64;
    loop {
        server.wait().ok()?;
        let heard = !CHANGED.load(Ordering::SeqCst)
            && pipe::screen_session() == Some(session)
            && pipe::at_the_screen(server.client_session().unwrap_or(0), Some(session));
        if heard {
            talk(&server, &mut carry, &now, |carry| {
                // Asked also when nobody sits, so that the helper goes the moment the screen is his.
                carry.guard().showing();
                !CHANGED.load(Ordering::SeqCst)
            });
        }
        carry.gone();
        server.hang_up();
        if CHANGED.load(Ordering::SeqCst) {
            return Some(());
        }
    }
}

/// Answers one carrier until it hangs up, something fails, or `go_on` says no. The guard looks a few
/// times a second also when nothing comes, so a sitting ends by itself; `go_on` is asked each time.
pub fn talk<D: Desktop>(
    server: &Server,
    carry: &mut Carry<D>,
    now: &dyn Fn() -> u64,
    mut go_on: impl FnMut(&mut Carry<D>) -> bool,
) {
    let mut looked = Instant::now();
    loop {
        match server.waiting() {
            Ok(true) => {
                let Ok(message) = server.read() else { break };
                if server.write(&carry.handle(&message, now())).is_err() {
                    break;
                }
            }
            Ok(false) => std::thread::sleep(Duration::from_millis(10)),
            Err(_) => break,
        }
        if looked.elapsed() >= LOOK {
            looked = Instant::now();
            carry.guard().look(now());
            if !go_on(carry) {
                break;
            }
        }
    }
}

/// Hands this program to Windows as the service. Fails at once when it was not Windows that started
/// it; then nothing was done.
pub fn run() -> io::Result<()> {
    let mut name = wide(NAME);
    let table = [
        SERVICE_TABLE_ENTRYW {
            lpServiceName: name.as_mut_ptr(),
            lpServiceProc: Some(main),
        },
        SERVICE_TABLE_ENTRYW {
            lpServiceName: null_mut(),
            lpServiceProc: None,
        },
    ];
    if unsafe { StartServiceCtrlDispatcherW(table.as_ptr()) } == 0 {
        return Err(io::Error::last_os_error());
    }
    Ok(())
}

/// The helper: answers the service on its own input and output until the service hangs up.
pub fn helper() -> io::Result<()> {
    helper::run(&RealDesk::new(), io::stdin().lock(), io::stdout().lock())
}

/// One message to the service and its answer, as a carrier that comes anew each time.
fn ask(pipe: &str, message: &[u8]) -> io::Result<Vec<u8>> {
    use std::io::{Read, Write};
    // "Busy" (231) for the moment in which the service is not yet waiting again: come again.
    let mut tries = 0;
    let mut pipe = loop {
        let opened = std::fs::OpenOptions::new()
            .read(true)
            .write(true)
            .open(pipe::path(pipe));
        tries += 1;
        match opened {
            Err(why) if why.raw_os_error() == Some(231) && tries < 50 => {
                std::thread::sleep(Duration::from_millis(10));
            }
            opened => break opened?,
        }
    };
    pipe.write_all(message)?;
    let mut answer = [0u8; 64];
    let got = pipe.read(&mut answer)?;
    Ok(answer[..got].to_vec())
}

/// For the first try on a real PC, run by the signed-in person, not as administrator: asks the service
/// once a second what is showing and writes each change down, for `seconds`. It asks nothing else: no
/// device, no press, no picture. Lock the screen while it runs and read it after unlocking.
///
/// `Ok(false)` when there is no service to ask.
pub fn watch(pipe: &str, seconds: u64, out: &mut dyn io::Write) -> io::Result<bool> {
    let began = Instant::now();
    let mut last = None;
    let mut reached = false;
    let mut probed = false;
    while began.elapsed() < Duration::from_secs(seconds) {
        // Opened anew each time: while the screen is locked the service may have hung up in between.
        let heard = ask(pipe, &[crate::carry::SHOWING]);
        let now = match heard.as_deref() {
            Ok([1]) => "the lock screen",
            Ok([2]) => "a permission box",
            Ok([3]) => "your own desktop",
            Ok([0]) => "Windows did not say",
            Ok(_) => "an answer that is not one",
            Err(why) if why.kind() == io::ErrorKind::NotFound => "no service",
            Err(why) if why.kind() == io::ErrorKind::PermissionDenied => "not let in",
            Err(_) => "no answer",
        };
        reached |= heard.is_ok();
        if !reached && now == "no service" {
            return Ok(false);
        }
        if last != Some(now) {
            writeln!(out, "{:>3} s: {now}", began.elapsed().as_secs())?;
            out.flush()?;
            last = Some(now);
        }
        // Once, the first time the lock screen is seen: can a picture be taken there? Answers only.
        if now == "the lock screen" && !probed {
            probed = true;
            let answer = ask(pipe, &[crate::carry::PROBE]);
            let words = match answer.as_deref() {
                Ok([crate::carry::OK, answers]) => crate::probe::words(*answers),
                _ => "no answer to the picture question",
            };
            writeln!(out, "{:>3} s: picture: {words}", began.elapsed().as_secs())?;
            out.flush()?;
        }
        std::thread::sleep(Duration::from_secs(1));
    }
    Ok(true)
}
