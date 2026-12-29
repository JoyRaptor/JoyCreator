//! What is in all places, remembered: so the newest out of every folder
//! answers at once instead of walking the disk each time.
//!
//! The index is made by one walk, kept in memory, and written to a file of
//! the program's own (never into his folders) so the first answer after a
//! start is immediate, with the moment it was made. A later walk makes a new
//! one; what differs between the two is told to the page as what was added
//! and what is gone, so a list corrects itself without jumping.
//!
//! An index belongs to the exact places it was made for. When they change
//! it is not used again. It can be a moment old: a file that was deleted
//! since may still be in it, and opening that file then says it is gone.

use crate::disk::Disk;
use crate::kinds;
use crate::list::{self, Ask, Item, Page, Rank, Shelf};
use crate::places::{Fault, Places};
use serde_json::{Value, json};
use std::collections::HashMap;
use std::io::{BufRead, Write};
use std::path::{Path, PathBuf};

/// The format of the saved file. Another number: the file is made anew.
const FORMAT: u64 = 1;

/// One file.
#[derive(Clone, Debug)]
struct Row {
    rank: Rank,
    /// Which folder of [`Index::dirs`] it lies in.
    dir: u32,
    name: String,
    size: u64,
    at: i64,
    kind: &'static str,
    away: bool,
}

/// One folder with files in it, and the places it counts for.
#[derive(Clone, Debug)]
struct Dir {
    path: PathBuf,
    within: Vec<u32>,
}

/// Everything in all places, newest first.
#[derive(Clone, Debug, Default)]
pub struct Index {
    /// When the walk that made it began: milliseconds since 1970.
    pub as_of: i64,
    /// The walk stopped at its limit.
    pub cut: bool,
    /// Things that could not be read.
    pub left_out: u32,
    places: Vec<PathBuf>,
    dirs: Vec<Dir>,
    rows: Vec<Row>,
}

impl Index {
    /// Walks all places once. `before` is the index made last time, if
    /// there is one: a file that is as it was is not looked into again.
    pub fn build(disk: &dyn Disk, places: &Places, before: Option<&Index>, now: i64) -> Index {
        let known: HashMap<(&Path, &str), &Row> = before
            .map(|b| {
                b.rows
                    .iter()
                    .map(|r| ((b.dirs[r.dir as usize].path.as_path(), r.name.as_str()), r))
                    .collect()
            })
            .unwrap_or_default();
        let mut index = Index {
            as_of: now,
            places: places.all().iter().map(|p| p.path.clone()).collect(),
            ..Index::default()
        };
        let mut dir_of: HashMap<PathBuf, u32> = HashMap::new();
        let (left_out, cut) = list::walk(disk, places.all(), &mut |within, dir, seen| {
            let n = *dir_of.entry(dir.to_path_buf()).or_insert_with(|| {
                index.dirs.push(Dir {
                    path: dir.to_path_buf(),
                    within: within.iter().map(|&m| m as u32).collect(),
                });
                index.dirs.len() as u32 - 1
            });
            let kind = if kinds::needs_look(&seen.name) && !seen.away {
                match known.get(&(dir, seen.name.as_str())) {
                    Some(was) if was.size == seen.size && was.at == seen.at && !was.away => {
                        was.kind
                    }
                    _ => list::looked(disk, &dir.join(&seen.name), &seen.name),
                }
            } else {
                kinds::of(&seen.name, None)
            };
            index.rows.push(Row {
                rank: list::rank(seen.at, &dir.join(&seen.name)),
                dir: n,
                name: seen.name,
                size: seen.size,
                at: seen.at,
                kind,
                away: seen.away,
            });
        });
        (index.left_out, index.cut) = (left_out, cut);
        index.rows.sort_by_key(|r| r.rank);
        index
    }

    /// Whether it was made for exactly these places.
    pub fn fits(&self, places: &Places) -> bool {
        self.places.iter().eq(places.all().iter().map(|p| &p.path))
    }

    /// How many files it holds.
    pub fn len(&self) -> usize {
        self.rows.len()
    }

    /// Whether it holds no file.
    pub fn is_empty(&self) -> bool {
        self.rows.is_empty()
    }

    fn item(&self, r: &Row) -> Item {
        Item {
            path: self.dirs[r.dir as usize].path.join(&r.name),
            name: r.name.clone(),
            dir: false,
            size: r.size,
            at: r.at,
            kind: r.kind,
            away: r.away,
        }
    }

    /// One page of the newest files out of all places, as [`list::newest`] gives it.
    pub fn newest(&self, ask: &Ask) -> Result<Page, Fault> {
        let after = ask.after.as_deref().map(list::rank_of).transpose()?;
        if let Some(k) = ask.kinds.iter().find(|k| !kinds::known(k)) {
            return Err(format!("There is no kind called {k}"));
        }
        let words: Vec<String> = ask
            .text
            .to_lowercase()
            .split_whitespace()
            .map(String::from)
            .collect();
        let fits = |r: &Row| {
            (ask.kinds.is_empty() || ask.kinds.iter().any(|k| k == r.kind))
                && (words.is_empty() || {
                    let small = r.name.to_lowercase();
                    words.iter().all(|w| small.contains(w.as_str()))
                })
        };
        let count = list::count_of(ask);
        let start = after.map_or(0, |a| self.rows.partition_point(|r| r.rank <= a));
        let plain = ask.kinds.is_empty() && words.is_empty();
        let mut page = Page {
            total: if plain {
                self.rows.len() as u64
            } else {
                self.rows.iter().filter(|r| fits(r)).count() as u64
            },
            left_out: self.left_out,
            cut: self.cut,
            ..Page::default()
        };
        let mut last = None;
        for r in self.rows[start..].iter().filter(|r| fits(r)) {
            if page.items.len() == count {
                page.more = true;
                break;
            }
            page.items.push(self.item(r));
            last = Some(r.rank);
        }
        page.mark = if page.more {
            last.as_ref().map(list::mark_of)
        } else {
            None
        };
        Ok(page)
    }

    /// The first page, as [`list::home`] gives it.
    pub fn home(&self, places: &Places, ask: &Ask) -> Result<(Vec<Shelf>, Page), Fault> {
        let mut shelves: Vec<Shelf> = places
            .all()
            .iter()
            .map(|p| Shelf {
                place: p.clone(),
                count: 0,
                newest: Vec::new(),
            })
            .collect();
        for r in &self.rows {
            for &n in &self.dirs[r.dir as usize].within {
                let Some(shelf) = shelves.get_mut(n as usize) else {
                    continue;
                };
                shelf.count += 1;
                if shelf.newest.len() < 3 {
                    shelf.newest.push(self.item(r));
                }
            }
        }
        Ok((
            shelves,
            self.newest(&Ask {
                after: None,
                ..ask.clone()
            })?,
        ))
    }

    /// How many files of each kind there are, in the table's order.
    pub fn kinds_count(&self) -> Vec<(&'static str, u64)> {
        let mut counts: Vec<(&'static str, u64)> = kinds::all().iter().map(|k| (*k, 0)).collect();
        for r in &self.rows {
            if let Some(c) = counts.iter_mut().find(|c| c.0 == r.kind) {
                c.1 += 1;
            }
        }
        counts.retain(|c| c.1 > 0);
        counts
    }

    /// What `self` has that `before` had not or had otherwise, and the paths `before` had that are gone.
    pub fn changes(&self, before: &Index) -> (Vec<Item>, Vec<PathBuf>) {
        let was: HashMap<(&Path, &str), &Row> = before
            .rows
            .iter()
            .map(|r| {
                (
                    (before.dirs[r.dir as usize].path.as_path(), r.name.as_str()),
                    r,
                )
            })
            .collect();
        let mut still = std::collections::HashSet::new();
        let mut added = Vec::new();
        for r in &self.rows {
            let key = (self.dirs[r.dir as usize].path.as_path(), r.name.as_str());
            match was.get(&key) {
                Some(w)
                    if w.size == r.size && w.at == r.at && w.kind == r.kind && w.away == r.away => {
                }
                _ => added.push(self.item(r)),
            }
            still.insert(key);
        }
        let gone = before
            .rows
            .iter()
            .filter(|r| {
                !still.contains(&(before.dirs[r.dir as usize].path.as_path(), r.name.as_str()))
            })
            .map(|r| before.dirs[r.dir as usize].path.join(&r.name))
            .collect();
        (added, gone)
    }

    /// Writes it out: a line of JSON for the head, each folder and each file.
    pub fn save(&self, out: &mut dyn Write) -> std::io::Result<()> {
        let text = |p: &Path| p.to_string_lossy().into_owned();
        let places: Vec<String> = self.places.iter().map(|p| text(p)).collect();
        writeln!(
            out,
            "{}",
            json!({"format": FORMAT, "as_of": self.as_of, "cut": self.cut, "left_out": self.left_out, "places": places, "files": self.rows.len()})
        )?;
        for d in &self.dirs {
            writeln!(out, "{}", json!(["d", text(&d.path), d.within]))?;
        }
        for r in &self.rows {
            writeln!(
                out,
                "{}",
                json!(["f", r.dir, r.name, r.size, r.at, r.kind, r.away])
            )?;
        }
        Ok(())
    }

    /// Reads what [`Index::save`] wrote. `None` for anything else: a file of
    /// another format, one that was cut off, or one that is not ours at all.
    pub fn load(from: &mut dyn BufRead) -> Option<Index> {
        let mut lines = from.lines();
        let head: Value = serde_json::from_str(&lines.next()?.ok()?).ok()?;
        if head["format"].as_u64()? != FORMAT {
            return None;
        }
        let mut index = Index {
            as_of: head["as_of"].as_i64()?,
            cut: head["cut"].as_bool()?,
            left_out: u32::try_from(head["left_out"].as_u64()?).ok()?,
            places: head["places"]
                .as_array()?
                .iter()
                .map(|p| p.as_str().map(PathBuf::from))
                .collect::<Option<_>>()?,
            ..Index::default()
        };
        for line in lines {
            let line: Value = serde_json::from_str(&line.ok()?).ok()?;
            match line[0].as_str()? {
                "d" => index.dirs.push(Dir {
                    path: PathBuf::from(line[1].as_str()?),
                    within: line[2]
                        .as_array()?
                        .iter()
                        .map(|n| n.as_u64().and_then(|n| u32::try_from(n).ok()))
                        .collect::<Option<_>>()?,
                }),
                "f" => {
                    let dir = u32::try_from(line[1].as_u64()?).ok()?;
                    let name = line[2].as_str()?.to_string();
                    let path = index.dirs.get(dir as usize)?.path.join(&name);
                    let at = line[4].as_i64()?;
                    let kind = line[5].as_str()?;
                    index.rows.push(Row {
                        rank: list::rank(at, &path),
                        dir,
                        size: line[3].as_u64()?,
                        at,
                        // A kind the table no longer has is told anew from the name.
                        kind: kinds::all()
                            .iter()
                            .find(|k| **k == kind)
                            .copied()
                            .unwrap_or_else(|| kinds::of(&name, None)),
                        away: line[6].as_bool()?,
                        name,
                    });
                }
                _ => return None,
            }
        }
        // A file that was cut off while it was written has fewer files than its head says.
        if index.rows.len() as u64 != head["files"].as_u64()? {
            return None;
        }
        index.rows.sort_by_key(|r| r.rank);
        Some(index)
    }
}
