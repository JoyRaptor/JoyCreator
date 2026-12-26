//! Whether the thing with the keyboard is a place to type, so that a phone can open its keyboard. Only its kind is
//! asked (UI Automation control type, password flag, read-only flag, which abilities it has): never its name or
//! what is in it.

use crate::{Error, Result};
use std::sync::mpsc::{self, RecvTimeoutError, Sender};
use std::thread::JoinHandle;
use std::time::Duration;
use windows::Win32::System::Com::{CoCreateInstance, CLSCTX_INPROC_SERVER};
use windows::Win32::UI::Accessibility::*;

/// What has the keyboard.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Field {
    /// Not a place to type.
    None,
    /// A place to type.
    Text,
    /// A place to type a secret.
    Password,
}

/// The facts the choice is made from.
#[derive(Clone, Copy, Default)]
struct Facts {
    control: i32,
    enabled: bool,
    focusable: bool,
    password: bool,
    /// `Some(read only)` when it says it holds a value.
    value: Option<bool>,
    text: bool,
    text_edit: bool,
}

fn classify(f: Facts) -> Field {
    if !f.enabled {
        return Field::None;
    }
    let edit = f.control == UIA_EditControlTypeId.0;
    if f.password {
        return Field::Password;
    }
    if f.value == Some(true) {
        return Field::None;
    }
    let writes = f.value == Some(false);
    let yes = if edit || f.text_edit {
        true
    } else if f.control == UIA_ComboBoxControlTypeId.0 {
        writes
    } else if f.control == UIA_DocumentControlTypeId.0 {
        // A word processor gives no value, only text; a web page that cannot be typed into says read only.
        writes || f.text && f.focusable
    } else {
        false
    };
    if yes {
        Field::Text
    } else {
        Field::None
    }
}

fn facts(e: &IUIAutomationElement) -> Facts {
    // SAFETY: plain property reads on a live element. A failed one counts as "no".
    unsafe {
        let pattern = |id| e.GetCurrentPattern(id).ok();
        Facts {
            control: e.CurrentControlType().map_or(0, |c| c.0),
            enabled: e.CurrentIsEnabled().is_ok_and(|b| b.as_bool()),
            focusable: e.CurrentIsKeyboardFocusable().is_ok_and(|b| b.as_bool()),
            password: e.CurrentIsPassword().is_ok_and(|b| b.as_bool()),
            value: pattern(UIA_ValuePatternId).and_then(|p| {
                use windows::core::Interface;
                let v: IUIAutomationValuePattern = p.cast().ok()?;
                v.CurrentIsReadOnly().ok().map(|b| b.as_bool())
            }),
            text: pattern(UIA_TextPatternId).is_some(),
            text_edit: pattern(UIA_TextEditPatternId).is_some(),
        }
    }
}

struct Eyes(IUIAutomation);

impl Eyes {
    fn new() -> Result<Self> {
        crate::com_init();
        // SAFETY: an ordinary in-process COM object.
        let it = unsafe { CoCreateInstance(&CUIAutomation, None, CLSCTX_INPROC_SERVER) }?;
        Ok(Eyes(it))
    }

    fn focused(&self) -> Option<(IUIAutomationElement, Field)> {
        // SAFETY: as above.
        let e = unsafe { self.0.GetFocusedElement() }.ok()?;
        let kind = classify(facts(&e));
        Some((e, kind))
    }

    fn same(&self, a: &IUIAutomationElement, b: &IUIAutomationElement) -> bool {
        // SAFETY: both are live elements.
        unsafe { self.0.CompareElements(a, b) }.is_ok_and(|s| s.as_bool())
    }
}

/// What has the keyboard now.
pub fn focused() -> Result<Field> {
    Ok(Eyes::new()?.focused().map_or(Field::None, |(_, f)| f))
}

/// Reports when the keyboard moves to another thing, or the thing changes kind. Dropping it stops it.
pub struct Watcher {
    stop: Option<Sender<()>>,
    thread: Option<JoinHandle<()>>,
}

impl Watcher {
    /// Looks three times a second. The first report is what has the keyboard now; `on_change` runs on the
    /// watcher's thread.
    pub fn start(mut on_change: impl FnMut(Field) + Send + 'static) -> Result<Self> {
        let (stop, stopped) = mpsc::channel::<()>();
        let thread = std::thread::Builder::new()
            .name("field".into())
            .spawn(move || {
                let Ok(eyes) = Eyes::new() else { return };
                let mut last: Option<(IUIAutomationElement, Field)> = None;
                loop {
                    if let Some((e, kind)) = eyes.focused() {
                        let new = last
                            .as_ref()
                            .is_none_or(|(was, k)| *k != kind || !eyes.same(was, &e));
                        if new {
                            on_change(kind);
                        }
                        last = Some((e, kind));
                    }
                    if stopped.recv_timeout(Duration::from_millis(300)) != Err(RecvTimeoutError::Timeout)
                    {
                        break;
                    }
                }
            })
            .map_err(Error::Io)?;
        Ok(Watcher {
            stop: Some(stop),
            thread: Some(thread),
        })
    }
}

impl Drop for Watcher {
    fn drop(&mut self) {
        self.stop.take();
        if let Some(t) = self.thread.take() {
            if t.thread().id() != std::thread::current().id() {
                let _ = t.join();
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn of(control: UIA_CONTROLTYPE_ID) -> Facts {
        Facts {
            control: control.0,
            enabled: true,
            focusable: true,
            ..Default::default()
        }
    }

    #[test]
    fn what_is_a_place_to_type() {
        let edit = of(UIA_EditControlTypeId);
        assert_eq!(classify(edit), Field::Text);
        assert_eq!(classify(Facts { password: true, ..edit }), Field::Password);
        assert_eq!(classify(Facts { value: Some(true), ..edit }), Field::None);
        assert_eq!(classify(Facts { enabled: false, password: true, ..edit }), Field::None);
        let page = of(UIA_DocumentControlTypeId);
        assert_eq!(classify(Facts { value: Some(true), text: true, ..page }), Field::None);
        assert_eq!(classify(Facts { text: true, ..page }), Field::Text);
        assert_eq!(classify(page), Field::None);
        let combo = of(UIA_ComboBoxControlTypeId);
        assert_eq!(classify(combo), Field::None);
        assert_eq!(classify(Facts { value: Some(false), ..combo }), Field::Text);
        let button = of(UIA_ButtonControlTypeId);
        assert_eq!(classify(button), Field::None);
        assert_eq!(classify(Facts { text: true, ..button }), Field::None);
        assert_eq!(classify(Facts { text_edit: true, ..of(UIA_PaneControlTypeId) }), Field::Text);
    }

    #[test]
    fn asking_windows_works_and_changes_nothing() {
        focused().unwrap();
        drop(Watcher::start(|_| {}).unwrap());
    }
}
