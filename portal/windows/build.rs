//! Puts the ring into the program's file as its icon, so Explorer, the task bar and other devices show it. Written by
//! hand as a resource file, which Microsoft's linker takes as it is: no further tool is needed.

#[path = "src/ring.rs"]
mod ring;

const SIDES: [u32; 8] = [16, 20, 24, 32, 48, 64, 128, 256];

/// One entry: its size, the size of its head, kind and number, five fields nobody needs, and the data.
fn entry(out: &mut Vec<u8>, kind: u16, id: u16, data: &[u8]) {
    for n in [data.len() as u32, 32, 0xFFFF | u32::from(kind) << 16, 0xFFFF | u32::from(id) << 16, 0, 0, 0, 0] {
        out.extend(n.to_le_bytes());
    }
    out.extend(data);
    out.resize(out.len().next_multiple_of(4), 0);
}

/// A picture as icons hold it: BGRA from the bottom up, then a mask that is not used.
fn picture(side: u32) -> Vec<u8> {
    let mut out = Vec::new();
    for n in [40, side, side * 2, 1 | 32 << 16, 0, 0, 0, 0, 0, 0] {
        out.extend(n.to_le_bytes());
    }
    for row in ring::ring(side).chunks(side as usize * 4).rev() {
        out.extend(row.chunks(4).flat_map(|p| [p[2], p[1], p[0], p[3]]));
    }
    out.resize(out.len() + (side.div_ceil(32) * 4 * side) as usize, 0);
    out
}

fn main() {
    println!("cargo:rerun-if-changed=build.rs");
    println!("cargo:rerun-if-changed=src/ring.rs");
    if std::env::var("CARGO_CFG_TARGET_ENV").as_deref() != Ok("msvc") {
        return;
    }
    let mut out = Vec::new();
    entry(&mut out, 0, 0, &[]);
    let mut group: Vec<u8> = [0u16, 1, SIDES.len() as u16].iter().flat_map(|n| n.to_le_bytes()).collect();
    for (i, side) in SIDES.into_iter().enumerate() {
        let (id, data) = (i as u16 + 1, picture(side));
        entry(&mut out, 3, id, &data);
        // 256 is written as 0.
        group.extend([side as u8, side as u8, 0, 0, 1, 0, 32, 0]);
        group.extend((data.len() as u32).to_le_bytes());
        group.extend(id.to_le_bytes());
    }
    entry(&mut out, 14, 1, &group);
    let file = std::path::Path::new(&std::env::var_os("OUT_DIR").unwrap()).join("icon.res");
    std::fs::write(&file, out).unwrap();
    println!("cargo:rustc-link-arg-bins={}", file.display());
}
