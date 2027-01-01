//! The drives of this PC, and the folders on them that are the system's or must stay where they are. Reads only.

use std::path::{Path, PathBuf};

use windows::core::{GUID, HSTRING};
use windows::Win32::Storage::FileSystem::{GetDriveTypeW, GetLogicalDrives, GetVolumeInformationW};
use windows::Win32::System::Com::CoTaskMemFree;
use windows::Win32::UI::Shell::{
    FOLDERID_Desktop, FOLDERID_Documents, FOLDERID_Downloads, FOLDERID_Music, FOLDERID_Pictures, FOLDERID_Profile,
    FOLDERID_ProgramData, FOLDERID_ProgramFiles, FOLDERID_ProgramFilesX86, FOLDERID_Public, FOLDERID_RoamingAppData,
    FOLDERID_SkyDrive, FOLDERID_UserProfiles, FOLDERID_Videos, FOLDERID_Windows, SHGetKnownFolderPath, KF_FLAG_DEFAULT,
};

/// `GetDriveTypeW`'s numbers: a stick or card, a disk, another computer's share, a disc.
const REMOVABLE: u32 = 2;
const FIXED: u32 = 3;
const REMOTE: u32 = 4;
const DISC: u32 = 5;

/// Every drive that answers, by the name Windows' Explorer gives it. A share of a computer that is off can take many
/// seconds to say so: never call this where somebody waits.
pub fn drives() -> Vec<(String, PathBuf)> {
    // SAFETY: a plain question.
    let bits = unsafe { GetLogicalDrives() };
    (0..26u8).filter(|n| bits & (1 << n) != 0).filter_map(|n| drive(char::from(b'A' + n))).collect()
}

fn drive(letter: char) -> Option<(String, PathBuf)> {
    let top = format!("{letter}:\\");
    let wide = HSTRING::from(&top);
    // SAFETY: the text lives through both calls, and the buffer is as long as it is said to be.
    let (kind, label) = unsafe {
        let mut name = [0u16; 261];
        let told = GetVolumeInformationW(&wide, Some(&mut name), None, None, None, None).is_ok();
        let long = name.iter().position(|c| *c == 0).unwrap_or(0);
        (GetDriveTypeW(&wide), told.then(|| String::from_utf16_lossy(&name[..long])))
    };
    // An empty card reader has a letter and nothing to look into.
    let label = label?;
    let name = match (label.trim(), kind) {
        ("", FIXED) => "Local Disk",
        ("", REMOVABLE) => "USB Drive",
        ("", REMOTE) => "Network Drive",
        ("", DISC) => "Disc",
        ("", _) => "Drive",
        (label, _) => label,
    };
    Some((format!("{name} ({letter}:)"), PathBuf::from(top)))
}

fn known(id: &GUID) -> Option<PathBuf> {
    // SAFETY: the text is the shell's to give and ours to free.
    unsafe {
        let p = SHGetKnownFolderPath(id, KF_FLAG_DEFAULT, None).ok()?;
        let path = p.to_string().ok();
        CoTaskMemFree(Some(p.0.cast_const().cast()));
        path.map(PathBuf::from)
    }
}

/// The system's folders and the programs' own: not for a file page.
pub fn shut(drives: &[(String, PathBuf)]) -> Vec<PathBuf> {
    let ids = [&FOLDERID_Windows, &FOLDERID_ProgramFiles, &FOLDERID_ProgramFilesX86, &FOLDERID_ProgramData];
    let mut all: Vec<PathBuf> = ids.into_iter().filter_map(known).collect();
    // `AppData`, with `Local`, `LocalLow` and `Roaming` in it.
    all.extend(known(&FOLDERID_RoamingAppData).and_then(|p| p.parent().map(Path::to_path_buf)));
    for (_, top) in drives {
        all.extend(["$Recycle.Bin", "System Volume Information", "Recovery", "$WinREAgent"].map(|n| top.join(n)));
    }
    all
}

/// Folders Windows itself knows by their place: he works in them, but they stay where they are.
pub fn fixed() -> Vec<PathBuf> {
    let ids = [
        &FOLDERID_UserProfiles, &FOLDERID_Profile, &FOLDERID_Public, &FOLDERID_Desktop, &FOLDERID_Documents,
        &FOLDERID_Downloads, &FOLDERID_Music, &FOLDERID_Pictures, &FOLDERID_Videos, &FOLDERID_SkyDrive,
    ];
    ids.into_iter().filter_map(known).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_drive_of_windows_is_there_with_its_own_folders_shut() {
        let all = drives();
        let windows = known(&FOLDERID_Windows).unwrap();
        let (name, top) = all.iter().find(|(_, top)| windows.starts_with(top)).unwrap();
        assert!(name.ends_with(&format!("({}:)", top.to_string_lossy().chars().next().unwrap())), "{name}");
        let shut = shut(&all);
        assert!(shut.contains(&windows) && shut.iter().any(|p| p.ends_with("AppData")));
        let fixed = fixed();
        assert!(fixed.iter().all(|p| p.is_absolute()) && fixed.iter().any(|p| p.ends_with("Users")));
        // His own folders can be worked in.
        assert!(!shut.iter().any(|s| fixed.iter().any(|f| f.starts_with(s))));
    }
}
