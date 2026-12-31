//! The two pages and their art, built into the program. Nothing is fetched from outside.
//!
//! Scripts are files of their own, so that the security line can forbid any script written into a page
//! (a paired device chooses its own file names).

const SHELF: &str = include_str!("../ui/index.html");
const SHELF_CSS: &str = include_str!("../ui/style.css");
const SHELF_JS: &str = include_str!("../ui/app.js");
const EDGE: &str = include_str!("../ui/edge.html");
const EDGE_CSS: &str = include_str!("../ui/edge.css");
const EDGE_JS: &str = include_str!("../ui/edge.js");

// The little drawings of "How it opens".
const WAYS_CSS: &str = include_str!("../ui/ways.css");
const WAYS_JS: &str = include_str!("../ui/ways.js");
const EXPLORER_CSS: &str = include_str!("../ui/explorer.css");
const EXPLORER_JS: &str = include_str!("../ui/explorer.js");

const CROSS: &str = include_str!("../ui/cross.html");
const CROSS_CSS: &str = include_str!("../ui/cross.css");
const CROSS_JS: &str = include_str!("../ui/cross.js");

const HALO: &str = include_str!("../ui/halo.html");
const HALO_CSS: &str = include_str!("../ui/halo.css");
const HALO_JS: &str = include_str!("../ui/halo.js");

include!("pack.rs");

const FAR: &str = include_str!("../ui/far.html");
const FAR_CSS: &str = include_str!("../ui/far.css");
const FAR_JS: &str = include_str!("../ui/far.js");
const VIDEO_JS: &str = include_str!("../ui/far-video.js");

const HTML_TYPE: &str = "text/html; charset=utf-8";
const JS_TYPE: &str = "text/javascript; charset=utf-8";
const CSS_TYPE: &str = "text/css; charset=utf-8";

/// The Controls frame: the pads' editor of the phone, in the PC's window. A fixed list, no path from the request.
const HUB: &[(&str, &str, &[u8])] = &[
    ("/pad/hub.html", HTML_TYPE, include_bytes!("../ui/hub.html")),
    ("/pad/hub.js", JS_TYPE, include_bytes!("../ui/hub.js")),
    ("/pad/hubbridge.js", JS_TYPE, include_bytes!("../ui/hubbridge.js")),
    ("/pad/hub.css", CSS_TYPE, include_bytes!("../ui/hub.css")),
    ("/pad/mixer.css", CSS_TYPE, include_bytes!("../../ui/mixer.css")),
    ("/pad/home.css", CSS_TYPE, include_bytes!("../../ui/home.css")),
    ("/pad/padroom.css", CSS_TYPE, include_bytes!("../../ui/padroom.css")),
    ("/pad/colour.js", JS_TYPE, include_bytes!("../../ui/colour.js")),
    ("/pad/icons.js", JS_TYPE, include_bytes!("../../ui/icons.js")),
    ("/pad/kit.js", JS_TYPE, include_bytes!("../../ui/kit.js")),
    ("/pad/folders.js", JS_TYPE, include_bytes!("../../ui/folders.js")),
    ("/pad/map.js", JS_TYPE, include_bytes!("../../ui/map.js")),
    ("/pad/know.js", JS_TYPE, include_bytes!("../../ui/know.js")),
    ("/pad/screens.js", JS_TYPE, include_bytes!("../../ui/screens.js")),
    ("/pad/screens2.js", JS_TYPE, include_bytes!("../../ui/screens2.js")),
    ("/pad/app.js", JS_TYPE, include_bytes!("../../ui/app.js")),
    ("/pad/padbook.js", JS_TYPE, include_bytes!("../../ui/padbook.js")),
    ("/pad/padplugs.js", JS_TYPE, include_bytes!("../../ui/padplugs.js")),
    ("/pad/padhandle.js", JS_TYPE, include_bytes!("../../ui/padhandle.js")),
    ("/pad/padparts.js", JS_TYPE, include_bytes!("../../ui/padparts.js")),
    ("/pad/padroom.js", JS_TYPE, include_bytes!("../../ui/padroom.js")),
    ("/pad/art/bot.png", "image/png", include_bytes!("../../ui/art/bot.png")),
    ("/pad/art/wall.webp", "image/webp", include_bytes!("../../ui/art/wall.webp")),
    ("/pad/art/archivo.woff2", "font/woff2", include_bytes!("../../ui/art/archivo.woff2")),
    ("/pad/art/plex.woff2", "font/woff2", include_bytes!("../../ui/art/plex.woff2")),
    ("/pad/art/plexmono.woff2", "font/woff2", include_bytes!("../../ui/art/plexmono.woff2")),
];

/// What is at this path: its type and bytes. `/` is the main window, `/edge` the strip.
pub fn file(path: &str) -> Option<(&'static str, Vec<u8>)> {
    let page = |html: &str, css: &str| (HTML_TYPE, html.replace("/*STYLE*/", css).into_bytes());
    Some(match path {
        "/" => page(SHELF, &[SHELF_CSS, WAYS_CSS, EXPLORER_CSS].concat()),
        "/ways.js" => (JS_TYPE, WAYS_JS.into()),
        "/explorer.js" => (JS_TYPE, EXPLORER_JS.into()),
        "/edge" => page(EDGE, EDGE_CSS),
        "/far" => page(FAR, FAR_CSS),
        "/cross" => page(CROSS, CROSS_CSS),
        "/halo" => page(HALO, HALO_CSS),
        "/halo.js" => (JS_TYPE, HALO_JS.into()),
        "/cross.js" => (JS_TYPE, CROSS_JS.into()),
        "/far.js" => (JS_TYPE, FAR_JS.into()),
        "/far-video.js" => (JS_TYPE, VIDEO_JS.into()),
        "/app.js" => (JS_TYPE, SHELF_JS.into()),
        "/edge.js" => (JS_TYPE, EDGE_JS.into()),
        "/art/archivo.woff2" => ("font/woff2", include_bytes!("../../ui/art/archivo.woff2").to_vec()),
        "/art/plex.woff2" => ("font/woff2", include_bytes!("../../ui/art/plex.woff2").to_vec()),
        // Asked for by the page engine itself; without it every page logs a miss.
        "/favicon.ico" => ("image/png", include_bytes!("../../ui/art/bot.png").to_vec()),
        "/art/bot.png" => ("image/png", include_bytes!("../../ui/art/bot.png").to_vec()),
        "/art/wall.webp" => ("image/webp", include_bytes!("../../ui/art/wall.webp").to_vec()),
        "/joybot.webp" => ("image/webp", include_bytes!("../ui/joybot.webp").to_vec()),
        _ => {
            let &(_, kind, body) = PACK.iter().chain(HUB).find(|p| p.0 == path)?;
            (kind, body.to_vec())
        }
    })
}

#[cfg(test)]
mod tests {
    #[test]
    fn every_file_the_controls_frame_names_is_served_and_nothing_else_is() {
        let page = String::from_utf8(super::file("/pad/hub.html").unwrap().1).unwrap();
        for part in page.split("src=\"").chain(page.split("href=\"")).skip(1) {
            let name = part.split('"').next().unwrap();
            if name.ends_with(".js") || name.ends_with(".css") {
                assert!(super::file(&format!("/pad/{name}")).is_some(), "{name}");
            }
        }
        for no in ["/pad/index.html", "/pad/../app.js", "/pad/art/paint.jpg", "/pad/"] {
            assert!(super::file(no).is_none(), "{no}");
        }
    }

    #[test]
    fn the_pages_are_whole_ask_nothing_from_outside_and_run_no_inline_script() {
        for (path, script) in [
            ("/", "/ways.js"),
            ("/", "/explorer.js"),
            ("/", "/app.js"),
            ("/halo", "/halo.js"),
            ("/edge", "/edge.js"),
            ("/far", "/far.js"),
            ("/far", "/far-video.js"),
            ("/cross", "/cross.js"),
        ] {
            let page = String::from_utf8(super::file(path).unwrap().1).unwrap();
            assert!(!page.contains("/*STYLE*/"));
            assert!(page.contains("script-src 'self';"));
            assert!(page.contains(&format!("<script src=\"{script}\"></script>")));
            assert!(!page.contains("<script>"));
            let js = String::from_utf8(super::file(script).unwrap().1).unwrap();
            for part in page.split("url(/pack/").skip(1) {
                let name = part.split(')').next().unwrap();
                assert!(super::file(&format!("/pack/{name}")).is_some(), "{name}");
            }
            for text in [page, js] {
                let text = text.replace("http://www.w3.org/2000/svg", "");
                assert!(!text.contains("http://") && !text.contains("https://"), "{path}");
            }
        }
    }
}
