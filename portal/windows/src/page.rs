//! The page, built into the program as one document. Nothing is fetched.

const HTML: &str = include_str!("../ui/index.html");
const CSS: &str = include_str!("../ui/style.css");
const JS: &str = include_str!("../ui/app.js");

pub fn html() -> String {
    HTML.replace("/*STYLE*/", CSS).replace("/*SCRIPT*/", JS)
}

#[cfg(test)]
mod tests {
    #[test]
    fn the_page_is_whole_and_asks_nothing_from_outside() {
        let page = super::html();
        assert!(!page.contains("/*STYLE*/") && !page.contains("/*SCRIPT*/"));
        assert!(!page.contains("http://") && !page.contains("https://"));
    }
}
