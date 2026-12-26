//! The page and its art, built into the program. Nothing is fetched from outside.

const HTML: &str = include_str!("../ui/index.html");
const CSS: &str = include_str!("../ui/style.css");
const JS: &str = include_str!("../ui/app.js");

pub fn html() -> String {
    HTML.replace("/*STYLE*/", CSS).replace("/*SCRIPT*/", JS)
}

/// The fonts and pictures the page asks for, from the phone room's own art.
pub fn art(name: &str) -> Option<(&'static str, &'static [u8])> {
    Some(match name {
        "archivo.woff2" => ("font/woff2", include_bytes!("../../ui/art/archivo.woff2")),
        "plex.woff2" => ("font/woff2", include_bytes!("../../ui/art/plex.woff2")),
        "bot.png" => ("image/png", include_bytes!("../../ui/art/bot.png")),
        "wall.webp" => ("image/webp", include_bytes!("../../ui/art/wall.webp")),
        _ => return None,
    })
}

#[cfg(test)]
mod tests {
    #[test]
    fn the_page_is_whole_and_asks_nothing_from_outside() {
        let page = super::html();
        assert!(!page.contains("/*STYLE*/") && !page.contains("/*SCRIPT*/"));
        // The only addresses are our own and the name of the drawing language.
        let page = page
            .replace("http://portal.localhost", "")
            .replace("http://www.w3.org/2000/svg", "");
        assert!(!page.contains("http://") && !page.contains("https://"));
        for name in ["archivo.woff2", "plex.woff2", "bot.png", "wall.webp"] {
            assert!(super::art(name).is_some());
        }
    }
}
