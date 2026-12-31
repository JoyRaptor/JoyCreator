//! This computer's screens, as the engine uses them.

use windows::Win32::Graphics::Dxgi::{CreateDXGIFactory1, IDXGIFactory1};

use windows::Win32::UI::WindowsAndMessaging::{
    CURSORINFO, GetCursorInfo, IDC_APPSTARTING, IDC_ARROW, IDC_CROSS, IDC_HAND, IDC_IBEAM, IDC_NO, IDC_SIZEALL,
    IDC_SIZENESW, IDC_SIZENS, IDC_SIZENWSE, IDC_SIZEWE, IDC_WAIT, LoadCursorW,
};

use super::{Curtain, LiveScreen, Target, lock, open_screen, start};
use crate::source::{fit_size, fraction};
use crate::{LiveSource, PointerLook, PointerNews, ScreenInfo, ScreenSource, SourceStep, pointer};

/// The screens of this Windows computer.
#[derive(Debug, Default)]
pub struct WindowsScreens;

/// Screens with their DXGI numbers, main first, then left to right.
fn arranged() -> Vec<(u32, ScreenInfo)> {
    let mut all = Vec::new();
    // SAFETY: plain enumeration; every object is released when dropped.
    unsafe {
        let Ok(factory) = CreateDXGIFactory1::<IDXGIFactory1>() else {
            return Vec::new();
        };
        let (mut a, mut number) = (0, 0);
        while let Ok(adapter) = factory.EnumAdapters1(a) {
            a += 1;
            let mut o = 0;
            while let Ok(output) = adapter.EnumOutputs(o) {
                o += 1;
                if let Ok(d) = output.GetDesc() {
                    let r = d.DesktopCoordinates;
                    if d.AttachedToDesktop.as_bool() {
                        all.push((
                            number,
                            ScreenInfo {
                                screen: 0,
                                x: r.left,
                                y: r.top,
                                width: (r.right - r.left).max(1) as u32,
                                height: (r.bottom - r.top).max(1) as u32,
                            },
                        ));
                    }
                }
                number += 1;
            }
        }
    }
    all.sort_by_key(|(_, s)| ((s.x, s.y) != (0, 0), s.x, s.y));
    for (i, (_, s)) in all.iter_mut().enumerate() {
        s.screen = i as u8;
    }
    all
}

/// Which of Windows' own pointers shows now. Their handles are the same in every program.
fn look() -> PointerLook {
    let mut now = CURSORINFO {
        cbSize: size_of::<CURSORINFO>() as u32,
        ..Default::default()
    };
    // SAFETY: reads only; a shared pointer of the system needs no giving back.
    unsafe {
        if GetCursorInfo(&mut now).is_err() || now.hCursor.is_invalid() {
            return PointerLook::Own;
        }
        [
            (IDC_ARROW, PointerLook::Arrow),
            (IDC_IBEAM, PointerLook::Text),
            (IDC_HAND, PointerLook::Link),
            (IDC_WAIT, PointerLook::Busy),
            (IDC_APPSTARTING, PointerLook::Busy),
            (IDC_SIZEALL, PointerLook::Move),
            (IDC_SIZEWE, PointerLook::EastWest),
            (IDC_SIZENS, PointerLook::NorthSouth),
            (IDC_SIZENWSE, PointerLook::Falling),
            (IDC_SIZENESW, PointerLook::Rising),
            (IDC_CROSS, PointerLook::Cross),
            (IDC_NO, PointerLook::No),
        ]
        .into_iter()
        .find(|(id, _)| LoadCursorW(None, *id).is_ok_and(|c| c == now.hCursor))
        .map_or(PointerLook::Own, |(_, look)| look)
    }
}

impl ScreenSource for WindowsScreens {
    fn screens(&self) -> Vec<ScreenInfo> {
        // Sizes must be real pixels, whatever the scaling.
        let _ = start();
        arranged().into_iter().map(|a| a.1).collect()
    }

    fn open(
        &self,
        screen: u8,
        max_width: u32,
        fps: u32,
        bitrate: u32,
    ) -> Result<Box<dyn LiveSource>, String> {
        start().map_err(|e| format!("This computer cannot make video: {}", e.message()))?;
        let (number, info) = arranged()
            .into_iter()
            .find(|(_, s)| s.screen == screen)
            .ok_or("There is no screen with that number.")?;
        // Ask the chip itself: its pixels are what is captured.
        let chip = open_screen(number).map_err(|e| e.message())?;
        let size = fit_size(chip.size, max_width);
        drop(chip);
        let live = LiveScreen::new(number, Target::Size(size.0, size.1), fps, bitrate)
            .map_err(|e| format!("The screen cannot be captured: {}", e.message()))?;
        Ok(Box::new(Watched {
            live,
            info,
            hot: (0, 0),
            curtain: None,
        }))
    }

    fn lock(&self) {
        let _ = lock();
    }
}

struct Watched {
    live: LiveScreen,
    info: ScreenInfo,
    /// The pointing point inside the present pointer picture.
    hot: (i32, i32),
    curtain: Option<Curtain>,
}

impl LiveSource for Watched {
    fn size(&self) -> (u32, u32) {
        self.live.size
    }

    fn headers(&self) -> Vec<u8> {
        self.live.encoder.headers().to_vec()
    }

    fn step(&mut self, wait_ms: u32, picture: bool) -> Result<SourceStep, String> {
        let step = self
            .live
            .step_when(wait_ms, picture)
            .map_err(|e| e.message())?;
        let pointer = step.cursor.map(|c| {
            let image = c.shape.and_then(|s| {
                pointer::to_rgba(s.kind, s.width, s.height, s.pitch, s.hot, &s.bytes)
            });
            if let Some(i) = &image {
                self.hot = (i32::from(i.hot_x), i32::from(i.hot_y));
            }
            PointerNews {
                x: fraction(c.x + self.hot.0, self.info.width),
                y: fraction(c.y + self.hot.1, self.info.height),
                visible: c.visible,
                look: if image.is_some() { look() } else { PointerLook::Own },
                image,
            }
        });
        Ok(SourceStep {
            frames: step.frames,
            pointer,
        })
    }

    fn set_bitrate(&mut self, bps: u32) {
        let _ = self.live.set_bitrate(bps);
    }

    fn request_key(&mut self) {
        self.live.request_key();
    }

    fn hide(&mut self, on: bool) -> Result<(), String> {
        if !on {
            self.curtain = None;
        } else if self.curtain.is_none() {
            let areas: Vec<_> = arranged()
                .into_iter()
                .map(|(_, s)| (s.x, s.y, s.width as i32, s.height as i32))
                .collect();
            self.curtain = Some(Curtain::show(&areas)?);
        }
        Ok(())
    }

    fn taken_back(&self) -> bool {
        self.curtain.as_ref().is_some_and(Curtain::taken_back)
    }
}
