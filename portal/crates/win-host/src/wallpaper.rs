//! This computer's own wallpaper, small. Reads only.

use std::path::PathBuf;

use windows::Win32::UI::WindowsAndMessaging::{
    SPI_GETDESKWALLPAPER, SYSTEM_PARAMETERS_INFO_UPDATE_FLAGS, SystemParametersInfoW,
};

use crate::{Result, image};

/// The most bytes another device will take.
pub const BYTES_MAX: usize = 64 * 1024;
const SIDE: u32 = 320;

/// The picture file behind the desktop, or `None` for a plain colour.
pub fn path() -> Option<PathBuf> {
    let mut name = [0u16; 520];
    // SAFETY: the buffer is as long as the length given.
    unsafe {
        SystemParametersInfoW(
            SPI_GETDESKWALLPAPER,
            name.len() as u32,
            Some(name.as_mut_ptr().cast()),
            SYSTEM_PARAMETERS_INFO_UPDATE_FLAGS(0),
        )
    }
    .ok()?;
    let end = name.iter().position(|c| *c == 0).unwrap_or(name.len());
    (end > 0).then(|| PathBuf::from(String::from_utf16_lossy(&name[..end])))
}

/// A JPEG preview of the picture in `file`, at most [`BYTES_MAX`] bytes.
pub fn small(file: &std::path::Path) -> Result<Vec<u8>> {
    let bytes = std::fs::read(file)?;
    let mut side = SIDE;
    loop {
        let jpeg = image::small_jpeg(&bytes, side)?;
        if jpeg.len() <= BYTES_MAX || side <= 64 {
            return Ok(jpeg);
        }
        side /= 2;
    }
}

#[cfg(test)]
mod tests {
    #[test]
    fn a_big_picture_becomes_a_small_jpeg() {
        // A 1000 x 500 one-colour bitmap, written by hand.
        let (w, h) = (1000u32, 500u32);
        let mut bmp = b"BM".to_vec();
        bmp.extend((54 + w * h * 3).to_le_bytes());
        bmp.extend([0; 4]);
        bmp.extend(54u32.to_le_bytes());
        bmp.extend(40u32.to_le_bytes());
        bmp.extend(w.to_le_bytes());
        bmp.extend(h.to_le_bytes());
        bmp.extend([1, 0, 24, 0]);
        bmp.extend([0; 24]);
        bmp.resize((54 + w * h * 3) as usize, 90);
        let file = std::env::temp_dir().join(format!("portal-wall-{}.bmp", std::process::id()));
        std::fs::write(&file, bmp).unwrap();
        let jpeg = super::small(&file).unwrap();
        let _ = std::fs::remove_file(file);
        assert_eq!(&jpeg[..2], [0xFF, 0xD8]);
        assert!(jpeg.len() <= super::BYTES_MAX);
    }
}
