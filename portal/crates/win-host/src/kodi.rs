//! Where a Kodi of this computer keeps the pictures of its library. They are only read.

use std::path::{Path, PathBuf};

/// Kodi's package in the store.
const PACKAGE: &str = "XBMCFoundation.Kodi_";

/// The folders of pictures there are, for each of its profiles.
pub fn pictures() -> Vec<PathBuf> {
    let var = |name| std::env::var_os(name).map(PathBuf::from);
    let mut homes: Vec<PathBuf> = var("APPDATA").map(|d| d.join("Kodi")).into_iter().collect();
    for package in folders(&var("LOCALAPPDATA").unwrap_or_default().join("Packages")) {
        if package.file_name().is_some_and(|n| n.to_string_lossy().starts_with(PACKAGE)) {
            homes.push(package.join("LocalCache").join("Roaming").join("Kodi"));
        }
    }
    // A portable one keeps them beside its program, which is known only while it is open.
    let beside = crate::taskbar::list().open.into_iter().filter(|w| w.app == "kodi");
    homes.extend(beside.filter_map(|w| Some(Path::new(&w.path).parent()?.join("portable_data"))));
    homes.iter().flat_map(|h| of(h)).collect()
}

fn of(home: &Path) -> Vec<PathBuf> {
    let user = home.join("userdata");
    let profiles = folders(&user.join("profiles"));
    std::iter::once(user).chain(profiles).map(|p| p.join("Thumbnails")).filter(|p| p.is_dir()).collect()
}

fn folders(dir: &Path) -> Vec<PathBuf> {
    // A relative one would be looked for wherever this program happens to stand.
    if !dir.is_absolute() {
        return Vec::new();
    }
    std::fs::read_dir(dir).into_iter().flatten().flatten().map(|e| e.path()).filter(|p| p.is_dir()).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn every_profile_has_its_own() {
        let home = std::env::temp_dir().join(format!("joyportal-kodi-{}", std::process::id()));
        let (main, other) = (home.join("userdata/Thumbnails"), home.join("userdata/profiles/Claude test/Thumbnails"));
        for d in [&main, &other] {
            std::fs::create_dir_all(d).unwrap();
        }
        let found = of(&home);
        std::fs::remove_dir_all(&home).unwrap();
        assert_eq!(found.len(), 2);
        assert!(of(&home).is_empty());
    }
}
