//! What is behind the file explorer: this device's own folders.
//!
//! One engine for phone and PC. The pages ask through [`Explore::command`]
//! with the same names and shapes on both (`tasks/jobs/FILES-1_file_explorer.md`).
//! Nothing here draws, and nothing here talks to another device: looking
//! into other devices is the Portal engine's, which may call the pure
//! functions in [`list`] on the far side.
//!
//! So far: the kinds of files, lists newest first in pages, and the first
//! page. All of it only reads.

pub mod disk;
pub mod kinds;
pub mod list;
pub mod places;

use disk::Disk;
use list::{Ask, Item, Page};
use places::{Fault, Place, Places};
use serde_json::{Value, json};
use std::sync::{Arc, RwLock};

/// The explorer of one device.
pub struct Explore {
    disk: Arc<dyn Disk>,
    here: String,
    places: RwLock<Places>,
}

impl Explore {
    /// `here` is this device's id, as the pages know it. `places` are the
    /// folders the person lets the explorer show.
    pub fn new(disk: Arc<dyn Disk>, here: impl Into<String>, places: Vec<Place>) -> Self {
        let places = RwLock::new(Places::new(&*disk, places));
        Explore {
            disk,
            here: here.into(),
            places,
        }
    }

    /// Replaces the folders the explorer may show.
    pub fn set_places(&self, places: Vec<Place>) {
        *self.places.write().unwrap_or_else(|e| e.into_inner()) = Places::new(&*self.disk, places);
    }

    fn places(&self) -> Places {
        self.places
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .clone()
    }

    /// Answers a call of the pages. `None`: that call is not the explorer's.
    /// `Err` carries plain words for the page.
    pub fn command(&self, cmd: &str, args: &Value) -> Option<Result<Value, Fault>> {
        if !cmd.starts_with("files_") {
            return None;
        }
        Some(self.answer(cmd, args))
    }

    fn answer(&self, cmd: &str, args: &Value) -> Result<Value, Fault> {
        if args["device"]
            .as_str()
            .is_some_and(|device| device != "here" && device != self.here)
        {
            return Err("That device is not this one".into());
        }
        let places = self.places();
        let disk = &*self.disk;
        match cmd {
            "files_home" => {
                let (shelves, page) = list::home(disk, &places, &ask(args)?)?;
                let folders: Vec<Value> = shelves
                    .iter()
                    .map(|s| {
                        json!({
                            "id": s.place.id, "name": s.place.name, "path": s.place.path.to_string_lossy(),
                            "count": s.count, "newest": self.items(&s.newest),
                        })
                    })
                    .collect();
                Ok(
                    json!({"folders": folders, "recent": self.items(&page.items), "more": page.more, "after": page.mark, "cut": page.cut}),
                )
            }
            "files_list" => {
                let ask = ask(args)?;
                let page = match args["path"].as_str() {
                    Some(path) if !path.is_empty() => list::folder(disk, &places, path, &ask)?,
                    _ => list::newest(disk, &places, &ask)?,
                };
                Ok(self.page(&page))
            }
            "files_kinds" => {
                let (counts, cut) = list::kinds_count(disk, &places);
                let mut out = serde_json::Map::new();
                for (kind, n) in counts {
                    out.insert(kind.into(), n.into());
                }
                Ok(json!({"kinds": out, "cut": cut}))
            }
            _ => Err(format!("no {cmd}")),
        }
    }

    fn items(&self, items: &[Item]) -> Vec<Value> {
        items
            .iter()
            .map(|i| {
                let path = i.path.to_string_lossy();
                let mut item = json!({"id": path, "name": i.name, "path": path, "dir": i.dir, "size": i.size, "at": i.at, "kind": i.kind, "on": [self.here]});
                if i.away {
                    // Only in the cloud: its contents are not on this device.
                    item["away"] = true.into();
                }
                item
            })
            .collect()
    }

    fn page(&self, page: &Page) -> Value {
        json!({
            "items": self.items(&page.items), "folders": self.items(&page.folders), "folders_total": page.folders_total, "folders_more": page.folders_more, "total": page.total,
            "more": page.more, "after": page.mark, "left_out": page.left_out, "cut": page.cut,
        })
    }
}

/// Reads what a list is asked: `after`, `count`, `kinds`, `text`, `folders_after`.
fn ask(args: &Value) -> Result<Ask, Fault> {
    let kinds = match &args["kinds"] {
        Value::Null => Vec::new(),
        Value::Array(all) => all
            .iter()
            .map(|k| k.as_str().map(String::from).ok_or("A kind is a word"))
            .collect::<Result<_, _>>()?,
        _ => return Err("Kinds come as a list".into()),
    };
    Ok(Ask {
        after: args["after"].as_str().map(String::from),
        count: usize::try_from(args["count"].as_u64().unwrap_or(0)).unwrap_or(0),
        kinds,
        text: args["text"].as_str().unwrap_or_default().into(),
        folders_after: args["folders_after"].as_str().map(String::from),
    })
}
