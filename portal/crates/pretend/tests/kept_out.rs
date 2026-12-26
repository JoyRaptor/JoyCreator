//! The network without encryption must never reach a real program.

use std::path::Path;

#[test]
fn only_tests_may_depend_on_the_pretend_network() {
    let root = Path::new(env!("CARGO_MANIFEST_DIR")).join("../..");
    let mut looked = 0;
    for dir in std::fs::read_dir(root.join("crates")).unwrap() {
        let file = dir.unwrap().path().join("Cargo.toml");
        let Ok(text) = std::fs::read_to_string(&file) else {
            continue;
        };
        looked += 1;
        let mut section = "";
        for line in text.lines().map(str::trim) {
            if line.starts_with('[') {
                section = line;
            }
            // Any mention outside the crate's own [package] part, renamed ("package = ...") or not.
            let named = section != "[package]"
                && (line.contains("joyportal-pretend") || line.contains("crates/pretend"));
            assert!(
                !named || section.contains("dev-dependencies"),
                "{} uses it in {section}",
                file.display()
            );
        }
    }
    assert!(looked >= 3);
}
