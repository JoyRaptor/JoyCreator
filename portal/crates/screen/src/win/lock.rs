/// Locks this computer, as Win+L does. For the end of a session when the owner has asked for it.
///
/// Note: a locked computer cannot be seen or unlocked through this crate. Capture does not get the lock
/// screen.
pub fn lock() -> windows_core::Result<()> {
    unsafe { windows::Win32::System::Shutdown::LockWorkStation() }
}
