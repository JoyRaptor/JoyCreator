//! The service itself, and its helper's way in. Building this installs nothing and starts nothing: only
//! Windows can start it as a service, after an administrator has put it there.
//!
//! It does four things and nothing else: keeps its own key, reads the ticked list, starts its helper on
//! the lock screen of whoever is at the computer's own screen, and answers the carrier's few messages on
//! its pipe. No network, no files, no commands.

use crate::carry::Carry;
use crate::guard::{Desktop, Guard};
use crate::helper::{self, Remote};
use crate::noise::{Secret, Service};
use crate::pipe::{self, Server};
use crate::store;
use crate::win::{EventLog, RealDesk, Registry, start_helper};
use std::ffi::c_void;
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
    // The screen being locked (7) or unlocked (8) changes nothing about who is there; the helper reads
    // that afresh every time it is asked.
    const LOCKED: u32 = 7;
    const UNLOCKED: u32 = 8;
    match control {
        SERVICE_CONTROL_STOP => {
            // The helper's pipes close with this program; it takes its sign down and ends.
            report(SERVICE_STOPPED);
            std::process::exit(0);
        }
        SERVICE_CONTROL_SESSIONCHANGE => {
            if event != LOCKED && event != UNLOCKED {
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
    let Some(key) = store::service_key(&Registry::key()) else {
        return;
    };
    loop {
        CHANGED.store(false, Ordering::SeqCst);
        room(&key);
        std::thread::sleep(AGAIN);
    }
}

/// Serves whoever is at the computer's own screen, until that changes or something fails. Nothing
/// when nobody is signed in there.
fn room(key: &Secret) -> Option<()> {
    let session = pipe::screen_session()?;
    let account = pipe::session_account(session).ok()?;
    let (from_helper, to_helper, _helper) = start_helper(session).ok()?;
    let guard = Guard::new(
        Remote::new(from_helper, to_helper),
        store::ticked(&Registry::list()),
        Box::new(Service::new(Secret::from_bytes(*key.bytes()))),
        Box::new(EventLog),
    );
    // Dropped before `_helper`: that closes the helper's pipes, and it ends by itself.
    let mut carry = Carry::new(guard);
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
                carry.guard().relist(store::ticked(&Registry::list()));
                !CHANGED.load(Ordering::SeqCst) && carry.guard().desktop().alive()
            });
        }
        carry.gone();
        server.hang_up();
        if CHANGED.load(Ordering::SeqCst) || !carry.guard().desktop().alive() {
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
