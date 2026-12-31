//! The lock screen service and its helper, one program. Running it by hand does nothing: without a word
//! it is the service, which only Windows can start; with `helper` it answers on its input and output,
//! which only the service holds. With `watch` it only asks an installed service what is showing, for a
//! minute and a half, and writes that down: the first try on a real PC.

use std::process::ExitCode;

#[cfg(windows)]
fn main() -> ExitCode {
    use joyportal_lockscreen::service;
    let mut words = std::env::args().skip(1);
    let done = match (words.next().as_deref(), words.next()) {
        (None, _) => service::run(),
        (Some("helper"), None) => service::helper(),
        (Some("watch"), None) => {
            return match service::watch(service::PIPE, 90, &mut std::io::stdout()) {
                Ok(true) => ExitCode::SUCCESS,
                _ => {
                    eprintln!(
                        "Joy Portal's lock screen service is not on this computer. Nothing was done."
                    );
                    ExitCode::from(3)
                }
            };
        }
        _ => Err(std::io::ErrorKind::InvalidInput.into()),
    };
    match done {
        Ok(()) => ExitCode::SUCCESS,
        Err(why) => {
            eprintln!(
                "Joy Portal's lock screen service is started by Windows only. Nothing was done. ({why})"
            );
            ExitCode::from(2)
        }
    }
}

#[cfg(not(windows))]
fn main() -> ExitCode {
    eprintln!("Joy Portal's lock screen service is for Windows only. Nothing was done.");
    ExitCode::from(2)
}
