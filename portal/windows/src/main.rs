#![cfg_attr(not(test), windows_subsystem = "windows")]

#[cfg(windows)]
mod app;
#[cfg(windows)]
mod crossing;
#[cfg(windows)]
mod dragpause;
#[cfg(windows)]
mod hooks;
#[cfg(windows)]
mod power;
#[cfg(windows)]
mod ring;
#[cfg(windows)]
mod hotkey;
#[cfg(windows)]
mod shell;
#[cfg(windows)]
mod win;

#[cfg(windows)]
fn main() {
    if let Err(e) = app::run() {
        rfd::MessageDialog::new()
            .set_title("Joy Portal")
            .set_description(format!("Joy Portal could not start.\n\n{e}"))
            .show();
    }
}

#[cfg(not(windows))]
fn main() {}
