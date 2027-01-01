//! Look for something on a site, in the window that shows it: bring it forward, leave full screen, and go to the page
//! of results in the same tab. With no such window the results open in the browser this computer uses.
//!
//! The address is made here; only the words come from elsewhere, and every byte of them that is not plain is escaped.
//! Keys go only to a window that was seen to be that site's just before.

use crate::{focus, input::Input, programs, taskbar, Error, Result};
use std::time::{Duration, Instant};
use windows::core::{w, HSTRING, PCWSTR};
use windows::Win32::Foundation::{HWND, LPARAM};
use windows::Win32::UI::Shell::{ShellExecuteExW, SEE_MASK_FLAG_NO_UI, SEE_MASK_NOASYNC, SHELLEXECUTEINFOW};
use windows::Win32::UI::WindowsAndMessaging::{EnumWindows, SW_SHOWNORMAL};

/// The most of what is looked for, in bytes.
pub const WORDS_MAX: usize = 400;

/// Where a site keeps its results. Only these sites can be asked.
fn results(site: &str, words: &str) -> Option<(&'static str, String)> {
    let (name, page) = match site {
        "youtube" => ("YouTube", "https://www.youtube.com/results?search_query="),
        _ => return None,
    };
    let mut url = page.to_owned();
    for b in words.bytes() {
        if b.is_ascii_alphanumeric() {
            url.push(char::from(b));
        } else {
            url.push_str(&format!("%{b:02X}"));
        }
    }
    Some((name, url))
}

/// Whether this window shows that site now.
fn shows(window: HWND, name: &str) -> bool {
    focus::program_of(window).is_some_and(|(path, title)| programs::site_of(&programs::id_of(&path), &title) == name)
}

/// The topmost window that shows the site.
fn find(name: &'static str) -> Option<HWND> {
    unsafe extern "system" fn each(window: HWND, data: LPARAM) -> windows::core::BOOL {
        // SAFETY: `data` points at the pair below, alive during the call.
        let (name, found) = unsafe { &mut *(data.0 as *mut (&'static str, Option<HWND>)) };
        if shows(window, name) {
            *found = Some(window);
        }
        found.is_none().into()
    }
    let mut state = (name, None);
    // SAFETY: the callback only uses the pair while the call lasts.
    unsafe {
        let _ = EnumWindows(Some(each), LPARAM(&mut state as *mut _ as isize));
    }
    state.1
}

fn open(url: &str) -> Result<()> {
    crate::com_init();
    let url = HSTRING::from(url);
    let mut what = SHELLEXECUTEINFOW {
        cbSize: size_of::<SHELLEXECUTEINFOW>() as u32,
        fMask: SEE_MASK_FLAG_NO_UI | SEE_MASK_NOASYNC,
        lpVerb: w!("open"),
        lpFile: PCWSTR(url.as_ptr()),
        nShow: SW_SHOWNORMAL.0,
        ..Default::default()
    };
    // SAFETY: both texts live until the call is over.
    unsafe { ShellExecuteExW(&mut what) }?;
    Ok(())
}

fn tap(input: &mut Input, key: &str) -> Result<()> {
    input.key(key, true)?;
    input.key(key, false)
}

/// Go to `url` in this window. False when it cannot be done there and nothing was typed.
fn go(window: HWND, name: &str, url: &str, input: &mut Input) -> Result<bool> {
    let ready = || focus::foreground() == window && shows(window, name);
    // A key held on a pad would turn what follows into shortcuts.
    input.release_all()?;
    let nudge = |strong| {
        let _ = input.nudge(strong);
    };
    if taskbar::bring_front(window.0 as usize as u64, nudge).is_err() || !ready() {
        return Ok(false);
    }
    if focus::fills_monitor(window) {
        tap(input, "escape")?;
        let until = Instant::now() + Duration::from_millis(1500);
        while focus::fills_monitor(window) {
            if Instant::now() > until {
                return Ok(false); // the browser's own full screen, which has no address line
            }
            std::thread::sleep(Duration::from_millis(40));
        }
        std::thread::sleep(Duration::from_millis(200));
    }
    if !ready() {
        return Ok(false);
    }
    input.key("ctrl", true)?;
    let pressed = tap(input, "l");
    input.key("ctrl", false)?;
    pressed?;
    std::thread::sleep(Duration::from_millis(120));
    if !ready() {
        return Ok(false);
    }
    input.type_text(url)?;
    std::thread::sleep(Duration::from_millis(80));
    if !ready() {
        return Err(Error::Invalid("Another window came in front. Try again.".into()));
    }
    // The browser may have added the end of an older address, marked: that goes first.
    tap(input, "delete")?;
    tap(input, "enter")?;
    Ok(true)
}

/// Look for these words on the site. True when it was done in the window that was there, false when one was opened.
pub fn search(site: &str, words: &str, input: &mut Input) -> Result<bool> {
    let words = words.trim();
    if words.is_empty() || words.len() > WORDS_MAX {
        return Err(Error::Invalid("There is nothing to look for, or too much.".into()));
    }
    let Some((name, url)) = results(site, words) else {
        return Err(Error::Invalid("That site cannot be searched from here.".into()));
    };
    if let Some(window) = find(name) {
        if go(window, name, &url, input)? {
            return Ok(true);
        }
    }
    open(&url).map(|()| false)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn whatever_the_words_are_the_address_stays_that_page() {
        let of = |w: &str| results("youtube", w).unwrap().1;
        assert_eq!(of("garfield"), "https://www.youtube.com/results?search_query=garfield");
        assert_eq!(of("a b&c=d#e"), "https://www.youtube.com/results?search_query=a%20b%26c%3Dd%23e");
        assert_eq!(of("\u{e9}\n\"%"), "https://www.youtube.com/results?search_query=%C3%A9%0A%22%25");
        assert!(results("file:///c:/", "x").is_none());
    }

    #[test]
    fn nothing_happens_without_words_or_for_another_site() {
        let mut input = Input::new();
        assert!(search("youtube", "  ", &mut input).is_err());
        assert!(search("youtube", &"x".repeat(WORDS_MAX + 1), &mut input).is_err());
        assert!(search("elsewhere", "x", &mut input).is_err());
    }
}
