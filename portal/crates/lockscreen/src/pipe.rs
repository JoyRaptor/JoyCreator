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
use windows_sys::Win32::Foundation::{CloseHandle, HANDLE, INVALID_HANDLE_VALUE, LocalFree};
use windows_sys::Win32::Security::Authorization::{
    ConvertSidToStringSidW, ConvertStringSecurityDescriptorToSecurityDescriptorW, SDDL_REVISION_1,
};
use windows_sys::Win32::Security::{
    GetTokenInformation, SECURITY_ATTRIBUTES, TOKEN_QUERY, TOKEN_USER, TokenUser,
};
use windows_sys::Win32::Storage::FileSystem::{FILE_FLAG_FIRST_PIPE_INSTANCE, PIPE_ACCESS_DUPLEX};
use windows_sys::Win32::System::Pipes::{
    CreateNamedPipeW, GetNamedPipeClientSessionId, PIPE_READMODE_MESSAGE,
    PIPE_REJECT_REMOTE_CLIENTS, PIPE_TYPE_MESSAGE, PIPE_WAIT,
};
use windows_sys::Win32::System::RemoteDesktop::WTSGetActiveConsoleSessionId;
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
