//! Desktop duplication.
//!
//! Chosen over Windows.Graphics.Capture because it gives a picture only when something changed, says
//! where the pointer is and what it looks like separately from the picture, draws no yellow border and
//! asks nothing of the person. It costs: no lock screen or UAC screen (nor does the other, for a program
//! like ours), and it must be opened again after a change of mode, lock or full screen switch.

use std::sync::{
    Arc, Mutex, MutexGuard, PoisonError, Weak,
    atomic::{AtomicU64, Ordering},
};
use std::time::{Duration, Instant};

use windows::Win32::Graphics::Direct3D11::*;
use windows::Win32::Graphics::Dxgi::*;
use windows_core::{Interface, Result};

use super::{Chip, open_screen, texture, ticks_to_us};

/// The pointer, which travels apart from the picture.
#[derive(Debug, Clone, Default)]
pub struct Cursor {
    /// Shown or not.
    pub visible: bool,
    /// Left of the shape, in screen pixels.
    pub x: i32,
    /// Top of the shape.
    pub y: i32,
    /// Only when it changed.
    pub shape: Option<CursorShape>,
}

/// A new pointer picture, as Windows hands it over.
#[derive(Debug, Clone)]
pub struct CursorShape {
    /// 1 monochrome (two masks, height doubled), 2 colour BGRA, 4 masked colour.
    pub kind: u32,
    /// Width in pixels.
    pub width: u32,
    /// Height in rows.
    pub height: u32,
    /// Bytes per row.
    pub pitch: u32,
    /// The point that does the pointing.
    pub hot: (i32, i32),
    /// The rows.
    pub bytes: Vec<u8>,
}

/// Windows lets one program copy a screen only once at a time. So all that watch the same screen share one copy of it,
/// and each remembers what of it it has had.
pub(crate) struct Shared {
    screen: u32,
    pub(crate) chip: Chip,
    now: Mutex<Option<Now>>,
}

// SAFETY: these are free-threaded COM objects, every thread that uses them has started COM multi-threaded (`start`), the
// device guards itself (`SetMultithreadProtected`), and the duplication is used only under `now`'s lock.
unsafe impl Send for Shared {}
unsafe impl Sync for Shared {}

/// The copy that is open, and the newest of everything it brought.
struct Now {
    /// Tells this opening from the ones before it: after a lock or a change of mode the texture is another one.
    opening: u64,
    duplication: IDXGIOutputDuplication,
    screen: ID3D11Texture2D,
    first: bool,
    /// How many pictures came, and when the last was presented, microseconds.
    pictures: u64,
    presented_us: u64,
    /// How many times the pointer moved or changed, and how it is.
    moves: u64,
    pointer: Option<Cursor>,
    /// How many pointer pictures came, and the last.
    shapes: u64,
    shape: Option<CursorShape>,
}

static OPEN: Mutex<Vec<Weak<Shared>>> = Mutex::new(Vec::new());
static OPENINGS: AtomicU64 = AtomicU64::new(0);

/// A holder that panicked left nothing half done that matters: the next look reads it afresh.
fn lock<T>(m: &Mutex<T>) -> MutexGuard<'_, T> {
    m.lock().unwrap_or_else(PoisonError::into_inner)
}

impl Shared {
    /// The one for this screen, opened when nobody has it yet.
    pub(crate) fn of(screen: u32) -> Result<Arc<Self>> {
        let mut open = lock(&OPEN);
        open.retain(|s| s.strong_count() > 0);
        if let Some(s) = open.iter().filter_map(Weak::upgrade).find(|s| s.screen == screen) {
            return Ok(s);
        }
        let s = Arc::new(Self { screen, chip: open_screen(screen)?, now: Mutex::new(None) });
        open.push(Arc::downgrade(&s));
        Ok(s)
    }
}

/// One watcher's look at the shared copy.
pub(crate) struct Capture {
    shared: Arc<Shared>,
    opening: u64,
    /// Our own copy of the screen; stays on the graphics chip.
    pub(crate) screen: ID3D11Texture2D,
    pictures: u64,
    moves: u64,
    shapes: u64,
}

pub(crate) struct Got {
    /// When Windows presented the new picture, microseconds; `None` when the picture did not change.
    pub(crate) presented_us: Option<u64>,
    pub(crate) cursor: Option<Cursor>,
}

impl Capture {
    pub(crate) fn new(shared: &Arc<Shared>) -> Result<Self> {
        let mut now = lock(&shared.now);
        if now.is_none() {
            *now = Some(Now::open(&shared.chip)?);
        }
        let n = now.as_ref().expect("open");
        Ok(Self {
            shared: shared.clone(),
            opening: n.opening,
            screen: n.screen.clone(),
            pictures: 0,
            moves: 0,
            shapes: 0,
        })
    }

    /// Waits up to `ms` for a change. `Ok(None)`: nothing happened.
    /// `DXGI_ERROR_ACCESS_LOST`: open again.
    pub(crate) fn next(&mut self, ms: u32) -> Result<Option<Got>> {
        let until = Instant::now() + Duration::from_millis(ms.into());
        loop {
            let left = until.saturating_duration_since(Instant::now()).as_millis() as u32;
            // With others looking too, wait in short turns, so that each gets its own.
            let alone = Arc::strong_count(&self.shared) == 1;
            {
                let shared = self.shared.clone();
                let mut open = lock(&shared.now);
                let Some(now) = open.as_mut().filter(|n| n.opening == self.opening) else {
                    return Err(DXGI_ERROR_ACCESS_LOST.into());
                };
                if let Some(got) = self.news(now) {
                    return Ok(Some(got));
                }
                let wait = if alone { left } else { left.min(2) };
                match now.look(&shared.chip.context, wait) {
                    Ok(true) => {
                        if let Some(got) = self.news(now) {
                            return Ok(Some(got));
                        }
                    }
                    Ok(false) => {}
                    Err(e) => {
                        *open = None;
                        return Err(e);
                    }
                }
            }
            if Instant::now() >= until {
                return Ok(None);
            }
            if !alone {
                std::thread::sleep(Duration::from_millis(1));
            }
        }
    }

    /// What this watcher has not had yet.
    fn news(&mut self, now: &Now) -> Option<Got> {
        let picture = now.pictures > self.pictures;
        let moved = now.moves > self.moves;
        if !picture && !moved {
            return None;
        }
        let cursor = moved.then(|| now.pointer.clone()).flatten().map(|mut c| {
            if now.shapes > self.shapes {
                c.shape = now.shape.clone();
            }
            c
        });
        (self.pictures, self.moves, self.shapes) = (now.pictures, now.moves, now.shapes);
        Some(Got { presented_us: picture.then_some(now.presented_us), cursor })
    }
}

impl Now {
    fn open(chip: &Chip) -> Result<Self> {
        unsafe {
            let duplication = chip.output.DuplicateOutput(&chip.device)?;
            let d = duplication.GetDesc();
            // A turned screen would arrive sideways; not handled yet.
            if d.Rotation.0 > 1 {
                return Err(windows_core::Error::new(
                    windows::Win32::Foundation::E_NOTIMPL,
                    "turned screen",
                ));
            }
            let screen = texture(
                &chip.device,
                (d.ModeDesc.Width, d.ModeDesc.Height),
                d.ModeDesc.Format,
                D3D11_BIND_RENDER_TARGET.0 as u32,
                false,
            )?;
            Ok(Self {
                opening: OPENINGS.fetch_add(1, Ordering::Relaxed) + 1,
                duplication,
                screen,
                first: true,
                pictures: 0,
                presented_us: 0,
                moves: 0,
                pointer: None,
                shapes: 0,
                shape: None,
            })
        }
    }

    /// Takes in what Windows has. False when nothing came in `ms`.
    fn look(&mut self, context: &ID3D11DeviceContext, ms: u32) -> Result<bool> {
        unsafe {
            let (mut info, mut resource) = (DXGI_OUTDUPL_FRAME_INFO::default(), None);
            if let Err(e) = self.duplication.AcquireNextFrame(ms, &mut info, &mut resource) {
                return if e.code() == DXGI_ERROR_WAIT_TIMEOUT { Ok(false) } else { Err(e) };
            }
            let got = self.read(context, &info, resource);
            self.duplication.ReleaseFrame()?;
            got.map(|()| true)
        }
    }

    unsafe fn read(
        &mut self,
        context: &ID3D11DeviceContext,
        info: &DXGI_OUTDUPL_FRAME_INFO,
        resource: Option<IDXGIResource>,
    ) -> Result<()> {
        unsafe {
            if info.LastPresentTime != 0 || self.first {
                let desktop: ID3D11Texture2D = resource.expect("resource").cast()?;
                context.CopyResource(&self.screen, &desktop);
                self.presented_us = if info.LastPresentTime != 0 {
                    ticks_to_us(info.LastPresentTime)
                } else {
                    super::now_us()
                };
                self.pictures += 1;
                self.first = false;
            }
            if info.LastMouseUpdateTime != 0 {
                let p = info.PointerPosition;
                if info.PointerShapeBufferSize > 0 {
                    let mut bytes = vec![0u8; info.PointerShapeBufferSize as usize];
                    let (mut used, mut s) = (0, DXGI_OUTDUPL_POINTER_SHAPE_INFO::default());
                    self.duplication.GetFramePointerShape(
                        bytes.len() as u32,
                        bytes.as_mut_ptr().cast(),
                        &mut used,
                        &mut s,
                    )?;
                    bytes.truncate(used as usize);
                    self.shape = Some(CursorShape {
                        kind: s.Type,
                        width: s.Width,
                        height: s.Height,
                        pitch: s.Pitch,
                        hot: (s.HotSpot.x, s.HotSpot.y),
                        bytes,
                    });
                    self.shapes += 1;
                }
                self.pointer = Some(Cursor {
                    visible: p.Visible.as_bool(),
                    x: p.Position.x,
                    y: p.Position.y,
                    shape: None,
                });
                self.moves += 1;
            }
            Ok(())
        }
    }
}
