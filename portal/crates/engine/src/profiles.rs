//! Which set of shortcuts fits a window: section 7 of `KEYBAR_SPEC.md`. The data is `ui/keybar-profiles.json`; the
//! phone reads the same file. Titles come in, the id of a profile comes out, and nothing is kept.

use std::sync::OnceLock;

use serde_json::Value;

const DATA: &str = include_str!("../../../ui/keybar-profiles.json");

struct Profile {
    id: String,
    process: Vec<String>,
    title: Vec<String>,
    extends: String,
}

/// What is known of a window.
#[derive(Clone, Copy, Default)]
pub(crate) struct Facts<'a> {
    /// The program's file name, as `chrome.exe`.
    pub file: &'a str,
    pub class: &'a str,
    pub title: &'a str,
    /// A terminal in which Claude Code runs, and nothing else.
    pub claude: bool,
}

/// How each browser ends its titles.
const BROWSERS: [&str; 7] =
    ["google chrome", "microsoft edge", "mozilla firefox", "brave", "zen browser", "little zen", "librewolf"];
/// What Edge calls people who have not named their profile themselves.
const EDGE_NAMES: [&str; 5] = ["personal", "work", "guest", "inprivate", "[inprivate]"];

fn all() -> &'static [Profile] {
    static ALL: OnceLock<Vec<Profile>> = OnceLock::new();
    ALL.get_or_init(|| {
        let list: Vec<Value> = serde_json::from_str(DATA).unwrap_or_default();
        let words = |v: &Value| v.as_array().into_iter().flatten().filter_map(|w| w.as_str().map(plain)).collect();
        let text = |v: &Value| v.as_str().unwrap_or_default().to_owned();
        list.iter()
            .map(|p| Profile {
                id: text(&p["id"]),
                process: words(&p["match"]["process"]),
                title: words(&p["match"]["title"]),
                extends: text(&p["extends"]),
            })
            .collect()
    })
}

/// Small letters, one kind of dash and of blank, and none of the marks that cannot be seen (Edge puts one into its own
/// name).
fn plain(s: &str) -> String {
    s.chars()
        .filter(|c| !matches!(c, '\u{200b}'..='\u{200f}' | '\u{202a}'..='\u{202e}' | '\u{2060}'..='\u{2069}' | '\u{feff}'))
        .map(|c| match c {
            '\u{2010}'..='\u{2015}' => '-',
            c if c.is_whitespace() => ' ',
            c => c,
        })
        .flat_map(char::to_lowercase)
        .collect()
}

/// `*` stands for anything. Both sides are in small letters.
fn fits(pattern: &str, name: &str) -> bool {
    let mut parts = pattern.split('*');
    let Some(mut left) = name.strip_prefix(parts.next().unwrap_or_default()) else {
        return false;
    };
    let mut parts: Vec<&str> = parts.collect();
    let Some(last) = parts.pop() else {
        return left.is_empty();
    };
    for part in parts {
        let Some(at) = left.find(part) else {
            return false;
        };
        left = &left[at + part.len()..];
    }
    left.ends_with(last)
}

/// "… and 3 more pages" off the end, as Edge says it. `None`: it was not there.
fn without_more(page: &str) -> Option<&str> {
    let rest = page.strip_suffix(" more pages").or_else(|| page.strip_suffix(" more page"))?;
    let (page, n) = rest.rsplit_once(" and ")?;
    n.parse::<u32>().is_ok().then_some(page)
}

/// The page's own title out of a browser window's, already plain.
fn page_of(title: &str) -> &str {
    let mut page = title;
    for name in BROWSERS {
        // Behind the name there may be "(Incognito)" or a person's name, and nothing that looks like another part.
        if let Some(at) = title.rfind(&format!(" - {name}")) {
            page = &title[..at];
            break;
        }
        if title == name {
            return "";
        }
    }
    if title.contains(" - microsoft edge")
        && let Some((before, person)) = page.rsplit_once(" - ")
    {
        let usual = EDGE_NAMES.contains(&person) || person.strip_prefix("profile ").is_some_and(|n| n.parse::<u32>().is_ok());
        // "… and 2 more pages" stands before the person: then it is one, whatever the name.
        if usual || without_more(before).is_some() {
            page = before;
        }
    }
    let page = without_more(page).unwrap_or(page).trim();
    // "(3) YouTube": what has not been seen yet.
    match page.strip_prefix('(').and_then(|p| p.split_once(") ")) {
        Some((n, rest)) if n.trim_end_matches('+').parse::<u32>().is_ok() => rest,
        _ => page,
    }
}

/// A page is a site's when the site names itself last (" - YouTube"), or when its name is all there is ("ChatGPT").
fn is_site(page: &str, pattern: &str) -> bool {
    match pattern.strip_prefix(" - ") {
        Some(site) => page == site || page.ends_with(pattern),
        None => page == pattern,
    }
}

fn is_browser(file: &str) -> bool {
    let browser = all().iter().find(|p| p.id == "browser");
    browser.is_some_and(|b| b.process.iter().any(|p| fits(p, file)))
}

/// Whether this window is a terminal: the only kind in which `claude.exe` below it means something.
pub(crate) fn is_terminal(file: &str, class: &str) -> bool {
    class == "ConsoleWindowClass"
        || all().iter().any(|p| p.id == "terminal" && p.process.iter().any(|t| fits(t, &file.to_lowercase())))
}

/// The id of the profile that fits, or "".
pub(crate) fn find(w: Facts) -> &'static str {
    let (file, title) = (w.file.to_lowercase(), plain(w.title));
    let id = |p: &'static Profile| p.id.as_str();
    if is_browser(&file) {
        let page = page_of(&title);
        // A program in a terminal is never a page.
        let sites = all().iter().filter(|p| p.extends != "terminal");
        let site = sites.clone().find(|p| p.title.iter().any(|t| is_site(page, t)));
        if let Some(site) = site {
            return id(site);
        }
    }
    let terminal = is_terminal(&file, w.class);
    if terminal {
        let inside = all().iter().filter(|p| p.extends == "terminal");
        let found = inside.clone().find(|p| w.claude || p.title.iter().any(|t| title.contains(t.as_str())));
        if let Some(found) = found {
            return id(found);
        }
    }
    if file == "explorer.exe" {
        return match w.class {
            "CabinetWClass" => "explorer",
            "Progman" | "WorkerW" | "Shell_TrayWnd" | "Shell_SecondaryTrayWnd" => "desktop",
            _ => "",
        };
    }
    let by_file = all().iter().find(|p| p.process.iter().any(|t| fits(t, &file)));
    // Claude's own desktop app is a `claude.exe` too, and none of Claude Code's keys work there.
    by_file.filter(|p| p.extends != "terminal" || terminal).map_or("", id)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn page(file: &str, title: &str) -> &'static str {
        find(Facts { file, class: "Chrome_WidgetWin_1", title, claude: false })
    }

    fn program(file: &str) -> &'static str {
        find(Facts { file, class: "App", title: "anything", claude: false })
    }

    #[test]
    fn the_data_is_read_and_whole() {
        assert!(all().len() > 40);
        for p in all() {
            assert!(!p.id.is_empty() && !(p.process.is_empty() && p.title.is_empty()), "{}", p.id);
            assert!(p.extends.is_empty() || all().iter().any(|q| q.id == p.extends), "{}", p.id);
        }
    }

    #[test]
    fn a_site_is_known_by_how_each_browser_writes_its_title() {
        for (file, title, want) in [
            ("chrome.exe", "A song - YouTube - Google Chrome", "youtube"),
            ("chrome.exe", "(12) A song - YouTube - Google Chrome", "youtube"),
            ("chrome.exe", "(3) YouTube - Google Chrome", "youtube"),
            ("chrome.exe", "YouTube - Google Chrome (Incognito)", "youtube"),
            ("CHROME.EXE", "Letter - Google Docs - Google Chrome - Sam", "gdocs"),
            ("msedge.exe", "A song - YouTube - Personal - Microsoft\u{200b} Edge", "youtube"),
            ("msedge.exe", "A song - YouTube and 5 more pages - Personal - Microsoft\u{200b} Edge", "youtube"),
            ("msedge.exe", "A song - YouTube and 1 more page - Sam at home - Microsoft\u{200b} Edge", "youtube"),
            ("msedge.exe", "Budget - Google Sheets - Profile 2 - Microsoft Edge", "gsheets"),
            ("msedge.exe", "A song - YouTube - [InPrivate] - Microsoft\u{200b} Edge", "youtube"),
            ("msedge.exe", "A song - YouTube - Microsoft\u{200b} Edge", "youtube"),
            ("firefox.exe", "A song - YouTube \u{2014} Mozilla Firefox", "youtube"),
            ("zen.exe", "A song - YouTube - Little Zen", "youtube"),
            ("zen.exe", "A song - YouTube \u{2014} Zen Browser", "youtube"),
            ("librewolf.exe", "A song - YouTube \u{2014} LibreWolf", "youtube"),
            ("firefox.exe", "Inbox (4) - sam@example.com - Gmail \u{2014} Mozilla Firefox Private Browsing", "gmail"),
            ("brave.exe", "Poster \u{2013} Figma - Brave", "figma"),
            ("brave.exe", "ChatGPT - Brave", "chatgpt"),
            ("msedge.exe", "ChatGPT - Personal - Microsoft\u{200b} Edge", "chatgpt"),
            // A page in a window of its own has no browser's name.
            ("chrome.exe", "YouTube", "youtube"),
        ] {
            assert_eq!(page(file, title), want, "{title}");
        }
    }

    #[test]
    fn a_page_that_only_speaks_of_a_site_is_just_a_page() {
        for (file, title) in [
            ("chrome.exe", "ChatGPT - Wikipedia - Google Chrome"),
            ("msedge.exe", "ChatGPT - Wikipedia - Microsoft\u{200b} Edge"),
            ("msedge.exe", "ChatGPT - Wikipedia - Personal - Microsoft\u{200b} Edge"),
            ("firefox.exe", "Is ChatGPT any good? \u{2014} Mozilla Firefox"),
            ("chrome.exe", "How to use Gmail - Some blog - Google Chrome"),
            ("chrome.exe", "A song - YouTube Music - Google Chrome"),
            ("chrome.exe", "Claude Code overview - Google Chrome"),
            ("chrome.exe", "New Tab - Google Chrome"),
            ("firefox.exe", "Mozilla Firefox"),
            ("chrome.exe", ""),
        ] {
            assert_eq!(page(file, title), "browser", "{title}");
        }
        assert_eq!(page("chrome.exe", "ChatGPT tips - YouTube - Google Chrome"), "youtube");
        // Only a browser shows pages.
        assert_eq!(page("notepad.exe", "ideas - YouTube"), "notepad");
        assert_eq!(page("other.exe", "ideas - YouTube"), "");
    }

    #[test]
    fn claude_code_is_found_in_a_terminal_and_nowhere_else() {
        let terminal = Facts { file: "WindowsTerminal.exe", class: "CASCADIA_HOSTING_WINDOW_CLASS", title: "PowerShell", claude: false };
        assert_eq!(find(terminal), "terminal");
        assert_eq!(find(Facts { claude: true, ..terminal }), "claudecode");
        assert_eq!(find(Facts { title: "\u{2733} Claude Code", ..terminal }), "claudecode");
        let console = Facts { file: "claude.exe", class: "ConsoleWindowClass", title: "x", claude: false };
        assert_eq!(find(console), "claudecode");
        assert_eq!(find(Facts { file: "cmd.exe", ..console }), "");
        // The desktop app.
        assert_eq!(page("claude.exe", "Claude"), "");
        assert_eq!(find(Facts { file: "Code.exe", claude: true, ..Facts::default() }), "vscode");
    }

    #[test]
    fn programs_go_by_their_file() {
        assert_eq!(program("photoshop.exe"), "photoshop");
        assert_eq!(program("Ableton Live 12 Suite.exe"), "ableton");
        assert_eq!(program("Ableton Live 12 Suite.exe.bak"), "");
        assert_eq!(program("winword.exe"), "word");
        assert_eq!(program("ChatGPT.exe"), "chatgpt");
        assert_eq!(program("Figma.exe"), "figma");
        assert_eq!(program("unheard-of.exe"), "");
        assert_eq!(program(""), "");
        let explorer = |class| find(Facts { file: "Explorer.EXE", class, title: "Music", claude: false });
        assert_eq!(explorer("CabinetWClass"), "explorer");
        assert_eq!((explorer("Progman"), explorer("WorkerW")), ("desktop", "desktop"));
        assert_eq!(explorer("Shell_TrayWnd"), "desktop");
        assert_eq!(explorer("Something"), "");
        assert_eq!(program("T3 Code (Beta).exe"), "t3code");
    }

    #[test]
    fn a_star_stands_for_anything() {
        assert!(fits("a*c", "abbc") && fits("a*c", "ac") && fits("*", "") && fits("a*b*c", "a-b-c") && fits("abc", "abc"));
        assert!(!fits("a*c", "ab") && !fits("abc", "abcd") && !fits("ab*ba", "aba") && !fits("a*b*c", "a-c"));
    }
}
