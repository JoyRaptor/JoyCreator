//! What the screen sees of transfers. One `send_files` is one job, however many files were chosen.

use std::{
    collections::BTreeMap,
    fs,
    path::{Path, PathBuf},
    sync::{Arc, mpsc},
};

use joyportal_contract::DeviceId;
use joyportal_link::lock;
use portal_net::{Direction, JobState, JobUpdate};
use serde_json::{Value, json};

use crate::core::{Inner, hex};

#[derive(Clone, Copy, PartialEq, Eq)]
enum State {
    Waiting,
    Moving,
    Done,
    Failed,
}

impl State {
    fn word(self) -> &'static str {
        match self {
            State::Waiting => "waiting",
            State::Moving => "moving",
            State::Done => "done",
            State::Failed => "failed",
        }
    }
    fn over(self) -> bool {
        matches!(self, State::Done | State::Failed)
    }
}

struct Part {
    id: String,
    name: String,
    done: u64,
    total: u64,
    state: State,
}

struct Group {
    to: String,
    parts: Vec<Part>,
}

/// The outgoing jobs, kept so that a job has the same number after a restart.
#[derive(Default)]
pub(crate) struct Jobs {
    groups: BTreeMap<String, Group>,
    file: PathBuf,
}

impl Jobs {
    pub(crate) fn load(data_dir: &Path) -> Jobs {
        let file = data_dir.join("jobs.json");
        let saved = fs::read(&file)
            .ok()
            .and_then(|b| serde_json::from_slice::<Value>(&b).ok())
            .unwrap_or_default();
        let mut groups = BTreeMap::new();
        for (id, g) in saved.as_object().into_iter().flatten() {
            let parts = g["parts"].as_array().into_iter().flatten().map(|p| Part {
                id: p["id"].as_str().unwrap_or_default().to_owned(),
                name: p["name"].as_str().unwrap_or_default().to_owned(),
                done: 0,
                total: p["total"].as_u64().unwrap_or(0),
                state: match p["state"].as_str() {
                    Some("done") => State::Done,
                    Some("failed") => State::Failed,
                    _ => State::Waiting,
                },
            });
            let group = Group {
                to: g["to"].as_str().unwrap_or_default().to_owned(),
                parts: parts.collect(),
            };
            groups.insert(id.clone(), group);
        }
        Jobs { groups, file }
    }

    fn save(&self) {
        let all: serde_json::Map<String, Value> = self
            .groups
            .iter()
            .map(|(id, g)| {
                let parts: Vec<Value> = g
                    .parts
                    .iter()
                    .map(|p| json!({"id": p.id, "name": p.name, "total": p.total, "state": p.state.word()}))
                    .collect();
                (id.clone(), json!({"to": g.to, "parts": parts}))
            })
            .collect();
        let next = self.file.with_extension("tmp");
        if fs::write(&next, Value::Object(all).to_string()).is_ok() {
            let _ = fs::rename(&next, &self.file);
        }
    }

    fn event(id: &str, g: &Group) -> Value {
        let states = || g.parts.iter().map(|p| p.state);
        let state = if states().all(State::over) {
            if states().any(|s| s == State::Failed) {
                State::Failed
            } else {
                State::Done
            }
        } else if states().any(|s| s == State::Moving) {
            State::Moving
        } else {
            State::Waiting
        };
        let mut name = g.parts.first().map(|p| p.name.clone()).unwrap_or_default();
        if g.parts.len() > 1 {
            name = format!("{name} +{}", g.parts.len() - 1);
        }
        let done: u64 = g.parts.iter().map(|p| p.done).sum();
        let total: u64 = g.parts.iter().map(|p| p.total).sum();
        json!({"job": id, "name": name, "done": done, "total": total, "state": state.word(), "dir": "out",
               "to": g.to})
    }

    /// The device was removed: its jobs have ended. Gives the events to say.
    pub(crate) fn forget(&mut self, to: DeviceId) -> Vec<Value> {
        let to = hex(&to.0);
        let mut events = Vec::new();
        self.groups.retain(|id, g| {
            if g.to != to {
                return true;
            }
            g.parts.iter_mut().for_each(|p| p.state = State::Failed);
            events.push(Jobs::event(id, g));
            false
        });
        self.save();
        events
    }

    /// Each job that is not over, as its event says it.
    pub(crate) fn events(&self) -> Vec<Value> {
        self.groups.iter().map(|(id, g)| Jobs::event(id, g)).collect()
    }

    /// The transfers behind a job.
    pub(crate) fn parts(&self, job: &str) -> Option<Vec<String>> {
        let g = self.groups.get(job)?;
        Some(g.parts.iter().map(|p| p.id.clone()).collect())
    }

    /// Takes in news of an outgoing transfer. Gives the event to say.
    fn heard(&mut self, u: &JobUpdate) -> Option<Value> {
        let (id, g) = self
            .groups
            .iter_mut()
            .find(|(_, g)| g.parts.iter().any(|p| p.id == u.job))?;
        let id = id.clone();
        let part = g.parts.iter_mut().find(|p| p.id == u.job)?;
        let before = (part.state.word(), part.total);
        part.state = match u.state {
            JobState::Waiting => State::Waiting,
            JobState::Moving => State::Moving,
            JobState::Done => State::Done,
            JobState::Failed(_) | JobState::Cancelled => State::Failed,
        };
        (part.done, part.total) = (u.done, u.total);
        if !u.name.is_empty() {
            part.name.clone_from(&u.name);
        }
        let changed = before != (part.state.word(), part.total);
        let event = Jobs::event(&id, g);
        let over = g.parts.iter().all(|p| p.state.over());
        if over {
            self.groups.remove(&id);
        }
        if changed || over {
            self.save();
        }
        Some(event)
    }
}

pub(crate) fn send(
    inner: &Arc<Inner>,
    to: DeviceId,
    paths: Vec<PathBuf>,
) -> Result<String, String> {
    let names: Vec<String> = paths
        .iter()
        .map(|p| {
            p.file_name()
                .map(|n| n.to_string_lossy().into_owned())
                .unwrap_or_default()
        })
        .collect();
    // Held until the job is known, so that no news of it is lost.
    let mut jobs = lock(&inner.jobs);
    let ids = inner.courier.send_files(to, paths)?;
    let first = ids.first().ok_or("There is nothing to send.")?.clone();
    let parts = ids.iter().enumerate().map(|(i, id)| Part {
        id: id.clone(),
        name: names.get(i).cloned().unwrap_or_default(),
        done: 0,
        total: 0,
        state: State::Waiting,
    });
    let group = Group {
        to: hex(&to.0),
        parts: parts.collect(),
    };
    jobs.groups.insert(first.clone(), group);
    jobs.save();
    Ok(first)
}

/// Turns the courier's news into `job` events.
pub(crate) fn follow(inner: &Arc<Inner>, news: &mpsc::Receiver<JobUpdate>) {
    loop {
        // Ends when the courier does, which drops the sender.
        let Ok(u) = news.recv() else { return };
        let event = match u.direction {
            Direction::Outgoing => lock(&inner.jobs).heard(&u),
            Direction::Incoming => {
                if matches!(u.state, JobState::Done) {
                    crate::dropping::landed(inner, &u.job, u.peer, &u.saved);
                }
                let state = match u.state {
                    JobState::Waiting => State::Waiting,
                    JobState::Moving => State::Moving,
                    JobState::Done => State::Done,
                    JobState::Failed(_) | JobState::Cancelled => State::Failed,
                };
                Some(
                    json!({"job": u.job, "name": u.name, "done": u.done, "total": u.total,
                            "state": state.word(), "dir": "in", "from": hex(&u.peer.0)}),
                )
            }
        };
        if let Some(event) = event
            && !inner.stopping()
        {
            inner.emit("job", event);
        }
    }
}
