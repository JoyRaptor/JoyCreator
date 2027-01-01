//! Pictures of the omniclip. They travel as PNG (CONTRACT.md) and are shown as small JPEGs.

use std::{fs, io::Cursor, path::Path};

use image::{
    DynamicImage, ImageDecoder, ImageFormat, ImageReader, Limits, codecs::jpeg::JpegEncoder,
};

/// The largest picture file, and the largest PNG, that the omniclip carries.
pub(crate) const BYTES_MAX: usize = 32 << 20;
/// The most pixels: more than an 8K screen, and still little enough to open on a phone.
const PIXELS_MAX: u64 = 40_000_000;

const NOT_A_PICTURE: &str = "That picture could not be read.";
const TOO_LARGE: &str = "That picture is too large to share (over 32 MB or 40 million pixels).";

pub(crate) struct Picture {
    pub png: Vec<u8>,
    pub width: u32,
    pub height: u32,
}

fn reader(bytes: &[u8]) -> Result<ImageReader<Cursor<&[u8]>>, String> {
    let mut reader = ImageReader::new(Cursor::new(bytes))
        .with_guessed_format()
        .map_err(|_| NOT_A_PICTURE)?;
    let mut limits = Limits::default();
    limits.max_alloc = Some(256 << 20);
    reader.limits(limits);
    Ok(reader)
}

/// Width and height of a PNG, without opening all of it. An error for anything else, or too large.
pub(crate) fn size_of_png(bytes: &[u8]) -> Result<(u32, u32), String> {
    let reader = reader(bytes)?;
    if reader.format() != Some(ImageFormat::Png) {
        return Err(NOT_A_PICTURE.into());
    }
    if bytes.len() > BYTES_MAX {
        return Err(TOO_LARGE.into());
    }
    let (w, h) = reader.into_dimensions().map_err(|_| NOT_A_PICTURE)?;
    if u64::from(w) * u64::from(h) > PIXELS_MAX {
        return Err(TOO_LARGE.into());
    }
    Ok((w, h))
}

/// A JPEG, turned the way it says.
fn turned(bytes: &[u8]) -> Result<DynamicImage, String> {
    let mut decoder = reader(bytes)?.into_decoder().map_err(|_| NOT_A_PICTURE)?;
    let (w, h) = decoder.dimensions();
    if u64::from(w) * u64::from(h) > PIXELS_MAX {
        return Err(TOO_LARGE.into());
    }
    let turn = decoder.orientation().ok();
    let mut picture = DynamicImage::from_decoder(decoder).map_err(|_| NOT_A_PICTURE)?;
    if let Some(turn) = turn {
        picture.apply_orientation(turn);
    }
    Ok(picture)
}

/// A small JPEG of a PNG or JPEG file.
pub(crate) fn small_of(path: &Path, side: u32) -> Result<Vec<u8>, String> {
    let length = fs::metadata(path).map_err(|_| NOT_A_PICTURE)?.len();
    if length > BYTES_MAX as u64 {
        return Err(TOO_LARGE.into());
    }
    let bytes = fs::read(path).map_err(|_| NOT_A_PICTURE)?;
    match reader(&bytes)?.format() {
        Some(ImageFormat::Png) => {
            size_of_png(&bytes)?;
            small_jpeg(&bytes, side)
        }
        Some(ImageFormat::Jpeg) => shrunk(turned(&bytes)?, side),
        _ => Err(NOT_A_PICTURE.into()),
    }
}

/// The picture in a PNG or JPEG file, as PNG. A PNG is taken as it is; a JPEG is turned the way it says.
pub(crate) fn read(path: &Path) -> Result<Picture, String> {
    let length = fs::metadata(path).map_err(|_| NOT_A_PICTURE)?.len();
    if length > BYTES_MAX as u64 {
        return Err(TOO_LARGE.into());
    }
    let bytes = fs::read(path).map_err(|_| NOT_A_PICTURE)?;
    let format = reader(&bytes)?.format();
    let png = match format {
        Some(ImageFormat::Png) => bytes,
        Some(ImageFormat::Jpeg) => {
            let mut png = Vec::new();
            turned(&bytes)?
                .write_to(&mut Cursor::new(&mut png), ImageFormat::Png)
                .map_err(|_| NOT_A_PICTURE)?;
            png
        }
        _ => return Err(NOT_A_PICTURE.into()),
    };
    let (width, height) = size_of_png(&png)?;
    Ok(Picture { png, width, height })
}

/// A JPEG of a PNG, its longer side at most `side` pixels. What is see-through shows white.
pub(crate) fn small_jpeg(png: &[u8], side: u32) -> Result<Vec<u8>, String> {
    shrunk(reader(png)?.decode().map_err(|_| NOT_A_PICTURE)?, side)
}

/// The same as a PNG that stays see-through.
pub(crate) fn small_png(picture: &[u8], side: u32) -> Result<Vec<u8>, String> {
    let mut picture = reader(picture)?.decode().map_err(|_| NOT_A_PICTURE)?;
    if picture.width().max(picture.height()) > side {
        picture = picture.thumbnail(side, side);
    }
    let mut png = Vec::new();
    picture.write_to(&mut Cursor::new(&mut png), ImageFormat::Png).map_err(|_| NOT_A_PICTURE)?;
    Ok(png)
}

fn shrunk(mut picture: DynamicImage, side: u32) -> Result<Vec<u8>, String> {
    if picture.width().max(picture.height()) > side {
        picture = picture.thumbnail(side, side);
    }
    let mut pixels = picture.to_rgba8();
    for p in pixels.pixels_mut() {
        let a = u32::from(p.0[3]);
        for c in &mut p.0[..3] {
            *c = ((u32::from(*c) * a + 255 * (255 - a)) / 255) as u8;
        }
    }
    let mut jpeg = Vec::new();
    DynamicImage::ImageRgb8(DynamicImage::ImageRgba8(pixels).to_rgb8())
        .write_with_encoder(JpegEncoder::new_with_quality(&mut jpeg, 82))
        .map_err(|_| NOT_A_PICTURE)?;
    Ok(jpeg)
}
