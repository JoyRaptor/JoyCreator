//! The local channel between Portal, which carries, and the service.
//!
//! This fence is thin, and that is meant: it keeps other accounts and other computers out, and stops
//! anyone standing in for the service. It does not tell Portal from another program of the same person,
//! and nothing depends on that. The lock is the device's key (see [`crate::guard`]).
//!
//! - Local only: connections from other computers are refused by Windows.
//! - First instance only: if the name is already taken, making the pipe fails, so nobody can pose as us.
//! - Only one account besides the system may open it, and it may read and write ([`CLIENT_RIGHTS`]) but
//!   not make further instances of the pipe.
//! - The service also asks which session the caller is in: only the one at the computer's own screen.

use std::ffi::c_void;
use std::io;
use std::ptr::null_mut;
use windows_sys::Win32::Foundation::{
    CloseHandle, ERROR_PIPE_CONNECTED, GetLastError, HANDLE, INVALID_HANDLE_VALUE, LocalFree,
};
use windows_sys::Win32::Security::Authorization::{
    ConvertSidToStringSidW, ConvertStringSecurityDescriptorToSecurityDescriptorW, SDDL_REVISION_1,
};
use windows_sys::Win32::Security::{
    GetTokenInformation, SECURITY_ATTRIBUTES, TOKEN_QUERY, TOKEN_USER, TokenUser,
};
use windows_sys::Win32::Storage::FileSystem::{FILE_FLAG_FIRST_PIPE_INSTANCE, PIPE_ACCESS_DUPLEX};
use windows_sys::Win32::Storage::FileSystem::{ReadFile, WriteFile};
use windows_sys::Win32::System::IO::CancelIoEx;
use windows_sys::Win32::System::Pipes::{ConnectNamedPipe, DisconnectNamedPipe, PeekNamedPipe};
use windows_sys::Win32::System::Pipes::{
    CreateNamedPipeW, GetNamedPipeClientSessionId, PIPE_READMODE_MESSAGE,
    PIPE_REJECT_REMOTE_CLIENTS, PIPE_TYPE_MESSAGE, PIPE_WAIT,
};
use windows_sys::Win32::System::RemoteDesktop::WTSGetActiveConsoleSessionId;
use windows_sys::Win32::System::RemoteDesktop::WTSQueryUserToken;
use windows_sys::Win32::System::Threading::{GetCurrentProcess, OpenProcessToken};

/// What a client asks for when it opens the pipe: reading, writing data and the pipe's settings, and
/// nothing that would let it make an instance of its own.
pub const CLIENT_RIGHTS: u32 = 0x0012_019b;

/// How many ends the pipe has: one in use and one listening.
pub const INSTANCES: u32 = 2;

/// The largest message either way.
pub const MESSAGE_MAX: u32 = 64 * 1024;

fn wide(text: &str) -> Vec<u16> {
    text.encode_utf16().chain([0]).collect()
}

/// The pipe's full name for a short one.
pub fn path(name: &str) -> String {
    format!(r"\\.\pipe\{name}")
}

/// The account this program runs as, the way Windows writes one (S-1-5-...).
pub fn own_account() -> io::Result<String> {
    unsafe {
        let mut token: HANDLE = null_mut();
        if OpenProcessToken(GetCurrentProcess(), TOKEN_QUERY, &mut token) == 0 {
            return Err(io::Error::last_os_error());
        }
        account_of(token)
    }
}

/// The account of the person signed in to `session`. Only the system account may ask; nothing when
/// nobody is signed in there.
pub fn session_account(session: u32) -> io::Result<String> {
    unsafe {
        let mut token: HANDLE = null_mut();
        if WTSQueryUserToken(session, &mut token) == 0 {
            return Err(io::Error::last_os_error());
        }
        account_of(token)
    }
}

/// The account a token stands for. Closes the token.
fn account_of(token: HANDLE) -> io::Result<String> {
    unsafe {
        // Eight-byte words, so that what Windows writes into it lies as it must.
        let mut room = [0u64; 32];
        let mut used = 0u32;
        let got = GetTokenInformation(
            token,
            TokenUser,
            room.as_mut_ptr().cast::<c_void>(),
            std::mem::size_of_val(&room) as u32,
            &mut used,
        );
        let failed = io::Error::last_os_error();
        CloseHandle(token);
        if got == 0 {
            return Err(failed);
        }
        let user = &*room.as_ptr().cast::<TOKEN_USER>();
        let mut text: *mut u16 = null_mut();
        if ConvertSidToStringSidW(user.User.Sid, &mut text) == 0 {
            return Err(io::Error::last_os_error());
        }
        let len = (0..).take_while(|&i| *text.add(i) != 0).count();
        let account = String::from_utf16_lossy(std::slice::from_raw_parts(text, len));
        LocalFree(text.cast());
        Ok(account)
    }
}

/// Whether text is an account the way Windows writes one, and nothing more: it goes into the pipe's rights.
fn is_account(text: &str) -> bool {
    text.starts_with("S-1-")
        && text.len() <= 184
        && text[4..]
            .split('-')
            .all(|part| !part.is_empty() && part.bytes().all(|b| b.is_ascii_digit()))
}

/// The service's end of the pipe.
pub struct Server(HANDLE);

// The handle is only a number Windows knows the pipe by; it may go to another thread.
unsafe impl Send for Server {}

impl Server {
    /// Makes the pipe `name`, open to the system and to `account` only. Fails when the name is taken.
    pub fn make(name: &str, account: &str) -> io::Result<Server> {
        Server::instance(name, account, true)
    }

    /// One more end of a pipe that [`Server::make`] made, so that one can listen while another is in
    /// use. Only the system account has the right to; for anyone else this fails.
    pub fn more(name: &str, account: &str) -> io::Result<Server> {
        Server::instance(name, account, false)
    }

    fn instance(name: &str, account: &str, first: bool) -> io::Result<Server> {
        if !is_account(account) || name.is_empty() || name.contains(['\\', '/']) {
            return Err(io::ErrorKind::InvalidInput.into());
        }
        // Protected, so nothing is inherited: the system has everything, the one account CLIENT_RIGHTS.
        let rights = wide(&format!(
            "D:P(A;;GA;;;SY)(A;;{CLIENT_RIGHTS:#x};;;{account})"
        ));
        unsafe {
            let mut descriptor: *mut c_void = null_mut();
            if ConvertStringSecurityDescriptorToSecurityDescriptorW(
                rights.as_ptr(),
                SDDL_REVISION_1,
                &mut descriptor,
                null_mut(),
            ) == 0
            {
                return Err(io::Error::last_os_error());
            }
            let attributes = SECURITY_ATTRIBUTES {
                nLength: std::mem::size_of::<SECURITY_ATTRIBUTES>() as u32,
                lpSecurityDescriptor: descriptor,
                bInheritHandle: 0,
            };
            let pipe = CreateNamedPipeW(
                wide(&path(name)).as_ptr(),
                PIPE_ACCESS_DUPLEX
                    | if first {
                        FILE_FLAG_FIRST_PIPE_INSTANCE
                    } else {
                        0
                    },
                PIPE_TYPE_MESSAGE | PIPE_READMODE_MESSAGE | PIPE_WAIT | PIPE_REJECT_REMOTE_CLIENTS,
                INSTANCES,
                MESSAGE_MAX,
                MESSAGE_MAX,
                0,
                &attributes,
            );
            let failed = io::Error::last_os_error();
            LocalFree(descriptor);
            if pipe == INVALID_HANDLE_VALUE {
                return Err(failed);
            }
            Ok(Server(pipe))
        }
    }

    /// Waits until somebody opens the pipe.
    pub fn wait(&self) -> io::Result<()> {
        unsafe {
            if ConnectNamedPipe(self.0, null_mut()) == 0 && GetLastError() != ERROR_PIPE_CONNECTED {
                return Err(io::Error::last_os_error());
            }
        }
        Ok(())
    }

    /// Whether a message waits to be read. An error when whoever opened the pipe is gone.
    pub fn waiting(&self) -> io::Result<bool> {
        let mut there = 0u32;
        if unsafe { PeekNamedPipe(self.0, null_mut(), 0, null_mut(), &mut there, null_mut()) } == 0
        {
            return Err(io::Error::last_os_error());
        }
        Ok(there > 0)
    }

    /// One whole message. An error when it is longer than a message may be.
    pub fn read(&self) -> io::Result<Vec<u8>> {
        let mut message = vec![0u8; MESSAGE_MAX as usize];
        let mut got = 0u32;
        if unsafe {
            ReadFile(
                self.0,
                message.as_mut_ptr(),
                MESSAGE_MAX,
                &mut got,
                null_mut(),
            )
        } == 0
        {
            return Err(io::Error::last_os_error());
        }
        message.truncate(got as usize);
        Ok(message)
    }

    /// One whole message back.
    pub fn write(&self, message: &[u8]) -> io::Result<()> {
        let mut put = 0u32;
        if unsafe {
            WriteFile(
                self.0,
                message.as_ptr(),
                message.len() as u32,
                &mut put,
                null_mut(),
            )
        } == 0
            || put as usize != message.len()
        {
            return Err(io::Error::last_os_error());
        }
        Ok(())
    }

    /// Hangs up on whoever has the pipe open, so that the next one can come.
    pub fn hang_up(&self) {
        unsafe {
            DisconnectNamedPipe(self.0);
        }
    }

    /// The session of whoever opened the pipe.
    pub fn client_session(&self) -> io::Result<u32> {
        let mut session = 0u32;
        if unsafe { GetNamedPipeClientSessionId(self.0, &mut session) } == 0 {
            return Err(io::Error::last_os_error());
        }
        Ok(session)
    }
}

impl Drop for Server {
    fn drop(&mut self) {
        unsafe {
            CloseHandle(self.0);
        }
    }
}

/// The session at the computer's own screen, if there is one.
pub fn screen_session() -> Option<u32> {
    let session = unsafe { WTSGetActiveConsoleSessionId() };
    (session != u32::MAX).then_some(session)
}

/// Whether a caller in session `client` may be heard: only the session at the computer's own screen,
/// and never the services' own session 0.
pub fn at_the_screen(client: u32, screen: Option<u32>) -> bool {
    client != 0 && screen == Some(client)
}

/// The carrier's end of the pipe: one connection kept, because hanging up tells the service that the
/// carrier is gone and ends a sitting. Opened at the first message; opened anew when it broke.
#[derive(Default)]
pub struct Client(Option<std::fs::File>);

impl Client {
    /// Not opened yet.
    pub const fn new() -> Client {
        Client(None)
    }

    /// How long one message may wait for its answer. A service that hangs must not hang Portal.
    pub const LIMIT: std::time::Duration = std::time::Duration::from_secs(2);

    /// One message and its answer. Nothing when no service is there, when it does not answer, or when
    /// it has not answered within [`Client::LIMIT`]; the connection is then let go.
    pub fn ask(&mut self, name: &str, message: &[u8]) -> Option<Vec<u8>> {
        // Once more on a connection that broke: the service hangs up when what shows changes.
        for _ in 0..2 {
            let fresh = self.0.is_none();
            if fresh {
                self.0 = Self::open(name);
            }
            let (answer, hung) = Self::say(self.0.as_mut()?, message);
            if answer.is_some() {
                return answer;
            }
            self.0 = None;
            if hung || fresh {
                // Not asked a second time: that would wait as long again, and a connection just
                // made did not break from age.
                break;
            }
        }
        None
    }

    fn open(name: &str) -> Option<std::fs::File> {
        // "Busy" (231) for the moment in which the service is not yet waiting again: come again,
        // for half a second at most.
        let began = std::time::Instant::now();
        while began.elapsed() < std::time::Duration::from_millis(500) {
            let opened = std::fs::OpenOptions::new()
                .read(true)
                .write(true)
                .open(path(name));
            match opened {
                Err(why) if why.raw_os_error() == Some(231) => {
                    std::thread::sleep(std::time::Duration::from_millis(10));
                }
                opened => return opened.ok(),
            }
        }
        None
    }

    /// The answer, and whether the time ran out. The writing and reading happen on a thread of their
    /// own; when the time is up they are called off, and this returns only once they have stopped.
    fn say(pipe: &mut std::fs::File, message: &[u8]) -> (Option<Vec<u8>>, bool) {
        use std::os::windows::io::AsRawHandle;
        use std::sync::mpsc::RecvTimeoutError::Timeout;
        let handle = pipe.as_raw_handle();
        let (done, wait) = std::sync::mpsc::channel();
        std::thread::scope(|scope| {
            scope.spawn(move || {
                let _ = done.send(Self::say_now(pipe, message));
            });
            match wait.recv_timeout(Self::LIMIT) {
                Ok(answer) => (answer, false),
                Err(_) => {
                    loop {
                        // SAFETY: the handle is the open file's, which outlives this scope; calling
                        // off what another thread waits for on it is what this call is for.
                        unsafe { CancelIoEx(handle.cast(), std::ptr::null()) };
                        let stopped = wait.recv_timeout(std::time::Duration::from_millis(20));
                        if !matches!(stopped, Err(Timeout)) {
                            break;
                        }
                    }
                    (None, true)
                }
            }
        })
    }

    fn say_now(pipe: &mut std::fs::File, message: &[u8]) -> Option<Vec<u8>> {
        use std::io::{Read, Write};
        pipe.write_all(message).ok()?;
        let mut answer = vec![0u8; MESSAGE_MAX as usize];
        let got = pipe.read(&mut answer).ok()?;
        answer.truncate(got);
        (got > 0).then_some(answer)
    }
}
