//! PNG and JPEG encoding through the Windows Imaging Component, plus the
//! small amount of DIB (clipboard bitmap) arithmetic.

use crate::{Error, Result};
use windows::core::GUID;
use windows::Win32::Graphics::Gdi::HBITMAP;
use windows::Win32::Graphics::Imaging::*;
use windows::Win32::UI::WindowsAndMessaging::HICON;
use windows::Win32::System::Com::StructuredStorage::CreateStreamOnHGlobal;
use windows::Win32::System::Com::{
    CoCreateInstance, CLSCTX_INPROC_SERVER, STATFLAG_NONAME, STATSTG, STREAM_SEEK_SET,
};

/// Widest or tallest picture, and most pixels, that will be processed.
const MAX_PIXELS: u64 = 64 * 1024 * 1024;

fn factory() -> Result<IWICImagingFactory> {
    crate::com_init();
    Ok(unsafe { CoCreateInstance(&CLSID_WICImagingFactory, None, CLSCTX_INPROC_SERVER)? })
}

/// Decodes any picture Windows knows into top-down 32-bit BGRA.
pub(crate) fn decode_bgra(bytes: &[u8]) -> Result<(u32, u32, Vec<u8>)> {
    let f = factory()?;
    unsafe {
        let stream = f.CreateStream()?;
        stream.InitializeFromMemory(bytes)?;
        let decoder =
            f.CreateDecoderFromStream(&stream, std::ptr::null(), WICDecodeMetadataCacheOnDemand)?;
        let frame = decoder.GetFrame(0)?;
        let converter = f.CreateFormatConverter()?;
        converter.Initialize(
            &frame,
            &GUID_WICPixelFormat32bppBGRA,
            WICBitmapDitherTypeNone,
            None,
            0.0,
            WICBitmapPaletteTypeCustom,
        )?;
        let (mut w, mut h) = (0, 0);
        converter.GetSize(&mut w, &mut h)?;
        if u64::from(w) * u64::from(h) > MAX_PIXELS {
            return Err(Error::Invalid("picture too large".into()));
        }
        let mut pixels = vec![0; w as usize * h as usize * 4];
        converter.CopyPixels(std::ptr::null(), w * 4, &mut pixels)?;
        Ok((w, h, pixels))
    }
}

fn encode(f: &IWICImagingFactory, source: &IWICBitmapSource, container: &GUID) -> Result<Vec<u8>> {
    unsafe {
        let stream = CreateStreamOnHGlobal(Default::default(), true)?;
        let encoder = f.CreateEncoder(container, std::ptr::null())?;
        encoder.Initialize(&stream, WICBitmapEncoderNoCache)?;
        let mut frame = None;
        encoder.CreateNewFrame(&mut frame, std::ptr::null_mut())?;
        let frame = frame.ok_or_else(|| Error::Invalid("no encoder frame".into()))?;
        frame.Initialize(None)?;
        frame.WriteSource(source, std::ptr::null())?;
        frame.Commit()?;
        encoder.Commit()?;

        let mut stat = STATSTG::default();
        stream.Stat(&mut stat, STATFLAG_NONAME)?;
        stream.Seek(0, STREAM_SEEK_SET, None)?;
        let mut out = vec![0u8; stat.cbSize as usize];
        let mut read = 0;
        stream
            .Read(out.as_mut_ptr().cast(), out.len() as u32, Some(&mut read))
            .ok()?;
        out.truncate(read as usize);
        Ok(out)
    }
}

/// Re-encodes any picture as PNG.
pub(crate) fn to_png(bytes: &[u8]) -> Result<Vec<u8>> {
    let f = factory()?;
    unsafe {
        let stream = f.CreateStream()?;
        stream.InitializeFromMemory(bytes)?;
        let decoder =
            f.CreateDecoderFromStream(&stream, std::ptr::null(), WICDecodeMetadataCacheOnDemand)?;
        let frame = decoder.GetFrame(0)?;
        encode(&f, &frame.into(), &GUID_ContainerFormatPng)
    }
}

/// A small JPEG of any picture Windows knows, its longer side at most `side` pixels.
pub(crate) fn small_jpeg(bytes: &[u8], side: u32) -> Result<Vec<u8>> {
    let f = factory()?;
    unsafe {
        let stream = f.CreateStream()?;
        stream.InitializeFromMemory(bytes)?;
        let decoder =
            f.CreateDecoderFromStream(&stream, std::ptr::null(), WICDecodeMetadataCacheOnDemand)?;
        let frame = decoder.GetFrame(0)?;
        let (mut w, mut h) = (0, 0);
        frame.GetSize(&mut w, &mut h)?;
        if w == 0 || h == 0 || u64::from(w) * u64::from(h) > MAX_PIXELS {
            return Err(Error::Invalid("picture too large".into()));
        }
        let long = w.max(h).max(side);
        let scaled = |v: u32| (u64::from(v) * u64::from(side) / u64::from(long)).max(1) as u32;
        let scaler = f.CreateBitmapScaler()?;
        scaler.Initialize(&frame, scaled(w), scaled(h), WICBitmapInterpolationModeFant)?;
        encode(&f, &scaler.into(), &GUID_ContainerFormatJpeg)
    }
}

/// Encodes a GDI bitmap. The caller still owns and frees the handle.
pub(crate) fn hbitmap_encode(bitmap: HBITMAP, jpeg: bool) -> Result<Vec<u8>> {
    let f = factory()?;
    let alpha = if jpeg {
        WICBitmapIgnoreAlpha
    } else {
        WICBitmapUsePremultipliedAlpha
    };
    let source = unsafe { f.CreateBitmapFromHBITMAP(bitmap, Default::default(), alpha)? };
    let container = if jpeg {
        GUID_ContainerFormatJpeg
    } else {
        GUID_ContainerFormatPng
    };
    encode(&f, &source.into(), &container)
}

/// A PNG of rows of blue, green, red and what is seen through, from the top.
pub(crate) fn bgra_png(width: u32, height: u32, pixels: &[u8]) -> Result<Vec<u8>> {
    if pixels.len() as u64 != u64::from(width) * u64::from(height) * 4 {
        return Err(Error::Invalid("not a picture of that size".into()));
    }
    let f = factory()?;
    let source = unsafe { f.CreateBitmapFromMemory(width, height, &GUID_WICPixelFormat32bppBGRA, width * 4, pixels)? };
    encode(&f, &source.into(), &GUID_ContainerFormatPng)
}

/// A PNG of an icon, with what is see-through in it. The caller still owns and frees the icon.
pub(crate) fn icon_png(icon: HICON) -> Result<Vec<u8>> {
    let f = factory()?;
    let source = unsafe { f.CreateBitmapFromHICON(icon)? };
    encode(&f, &source.into(), &GUID_ContainerFormatPng)
}

fn u32_at(b: &[u8], at: usize) -> Option<u32> {
    Some(u32::from_le_bytes(b.get(at..at + 4)?.try_into().ok()?))
}

/// Puts a BMP file header in front of a clipboard DIB so it can be decoded.
pub(crate) fn dib_to_bmp(dib: &[u8]) -> Option<Vec<u8>> {
    let header = u32_at(dib, 0)? as usize;
    if header < 40 || header > dib.len() {
        return None;
    }
    let bits = u16::from_le_bytes(dib.get(14..16)?.try_into().ok()?);
    let compression = u32_at(dib, 16)?;
    let used = u32_at(dib, 32)? as usize;
    // A plain 40-byte header with BI_BITFIELDS is followed by three masks.
    let masks = if header == 40 && compression == 3 {
        12
    } else {
        0
    };
    let colours = match (used, bits) {
        (0, 1..=8) => 1usize << bits,
        (n, _) => n,
    };
    let offset = colours.checked_mul(4)?.checked_add(header + masks)?;
    if offset > dib.len() {
        return None;
    }
    let mut out = Vec::with_capacity(14 + dib.len());
    out.extend_from_slice(b"BM");
    out.extend_from_slice(&u32::try_from(14 + dib.len()).ok()?.to_le_bytes());
    out.extend_from_slice(&[0; 4]);
    out.extend_from_slice(&u32::try_from(14 + offset).ok()?.to_le_bytes());
    out.extend_from_slice(dib);
    Some(out)
}

/// Builds a bottom-up 32-bit DIB from top-down BGRA.
pub(crate) fn bgra_to_dib(width: u32, height: u32, pixels: &[u8]) -> Vec<u8> {
    let stride = width as usize * 4;
    let mut out = Vec::with_capacity(40 + pixels.len());
    for v in [40, width, height] {
        out.extend_from_slice(&v.to_le_bytes());
    }
    out.extend_from_slice(&1u16.to_le_bytes());
    out.extend_from_slice(&32u16.to_le_bytes());
    out.resize(40, 0);
    if stride > 0 {
        for row in pixels.chunks_exact(stride).rev() {
            out.extend_from_slice(row);
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn dib_round_trip_through_wic() {
        // 2x2, four different opaque colours, top row first.
        let px = vec![255, 0, 0, 255, 0, 255, 0, 255, 0, 0, 255, 255, 9, 9, 9, 255];
        let bmp = dib_to_bmp(&bgra_to_dib(2, 2, &px)).unwrap();
        let png = to_png(&bmp).unwrap();
        assert_eq!(&png[1..4], b"PNG");
        assert_eq!(decode_bgra(&png).unwrap(), (2, 2, px));
    }

    #[test]
    fn bad_dibs_are_refused() {
        assert!(dib_to_bmp(&[]).is_none());
        assert!(dib_to_bmp(&[200; 40]).is_none());
    }
}
