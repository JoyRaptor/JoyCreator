//! Windows' answers and the input records, without pressing anything: this test only reads, and makes
//! records it never sends.
#![cfg(windows)]

use joyportal_lockscreen::guard::Showing;
use joyportal_lockscreen::press::Press;
use joyportal_lockscreen::win::{input_desktop, own_session, session_locked, showing, to_input};
use windows_sys::Win32::UI::Input::KeyboardAndMouse::{
    INPUT_KEYBOARD, INPUT_MOUSE, KEYEVENTF_KEYUP, KEYEVENTF_UNICODE, MOUSEEVENTF_ABSOLUTE,
    MOUSEEVENTF_LEFTDOWN, MOUSEEVENTF_LEFTUP, MOUSEEVENTF_MOVE, MOUSEEVENTF_WHEEL,
};

#[test]
fn only_the_secure_desktop_of_a_locked_session_is_the_lock_screen() {
    assert_eq!(showing(Some("Winlogon"), Some(true)), Showing::Lock);
    // The same desktop while the session is not locked: a permission box.
    assert_eq!(
        showing(Some("Winlogon"), Some(false)),
        Showing::PermissionBox
    );
    // His own desktop is his, whatever the lock says (Windows says "locked" a moment before it switches).
    assert_eq!(showing(Some("Default"), Some(false)), Showing::Person);
    assert_eq!(showing(Some("Default"), Some(true)), Showing::Person);
    // Whenever one of the two answers is missing, or the desktop is one we do not know: not said.
    for (desktop, locked) in [
        (None, None),
        (None, Some(true)),
        (Some("Winlogon"), None),
        (Some("Default"), None),
        (Some("Screen-saver"), Some(true)),
        (Some("winlogon"), Some(true)),
        (Some("Winlogon "), Some(true)),
        (Some(""), Some(true)),
    ] {
        assert_eq!(
            showing(desktop, locked),
            Showing::Unknown,
            "{desktop:?} {locked:?}"
        );
    }
}

#[test]
fn windows_answers_for_this_very_session_and_it_is_not_the_lock_screen() {
    // Where a person is signed in and working this reads "Default" and "not locked". On a build
    // machine without a screen Windows may give no answer. It must never read as the lock screen:
    // a test runs on a desktop that is in use.
    let desktop = input_desktop();
    let locked = own_session().and_then(session_locked);
    println!("desktop {desktop:?}, locked {locked:?}");
    assert_ne!(showing(desktop.as_deref(), locked), Showing::Lock);
    if let Some(name) = &desktop {
        assert_eq!(name, "Default");
    }
    // A session that does not exist gives no answer, not "locked".
    assert_eq!(session_locked(0xFFFF_0000), None);
}

#[test]
fn a_press_becomes_exactly_the_input_it_names() {
    unsafe {
        let down = to_input(&Press::Key {
            code: 0x0d,
            down: true,
        });
        assert_eq!(down.len(), 1);
        assert_eq!(down[0].r#type, INPUT_KEYBOARD);
        let k = down[0].Anonymous.ki;
        assert_eq!((k.wVk, k.wScan, k.dwFlags), (0x0d, 0, 0));
        let up = to_input(&Press::Key {
            code: 0x0d,
            down: false,
        });
        assert_eq!(up[0].Anonymous.ki.dwFlags, KEYEVENTF_KEYUP);

        // A character goes as itself, down and up, not as a key of some keyboard layout.
        let text = to_input(&Press::Text('7'));
        assert_eq!(text.len(), 2);
        let (a, b) = (text[0].Anonymous.ki, text[1].Anonymous.ki);
        assert_eq!((a.wVk, a.wScan, a.dwFlags), (0, 0x37, KEYEVENTF_UNICODE));
        assert_eq!(
            (b.wVk, b.wScan, b.dwFlags),
            (0, 0x37, KEYEVENTF_UNICODE | KEYEVENTF_KEYUP)
        );
        // One outside the first 65536 goes as its two halves, each down and up.
        let wide = to_input(&Press::Text('\u{1F600}'));
        let halves: Vec<u16> = wide.iter().map(|i| i.Anonymous.ki.wScan).collect();
        assert_eq!(halves, [0xD83D, 0xD83D, 0xDE00, 0xDE00]);

        let point = to_input(&Press::Point { x: 65535, y: 1 });
        assert_eq!(point[0].r#type, INPUT_MOUSE);
        let m = point[0].Anonymous.mi;
        assert_eq!(
            (m.dx, m.dy, m.dwFlags),
            (65535, 1, MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE)
        );
        let press = to_input(&Press::Button { down: true })[0].Anonymous.mi;
        let lift = to_input(&Press::Button { down: false })[0].Anonymous.mi;
        assert_eq!(
            (press.dwFlags, lift.dwFlags),
            (MOUSEEVENTF_LEFTDOWN, MOUSEEVENTF_LEFTUP)
        );
        let wheel = to_input(&Press::Wheel(-120))[0].Anonymous.mi;
        assert_eq!(
            (wheel.mouseData as i32, wheel.dwFlags),
            (-120, MOUSEEVENTF_WHEEL)
        );
    }
}
