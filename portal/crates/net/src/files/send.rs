//! The sending side of one job.

use std::{
    collections::HashSet,
    fs,
    io::{self, Read},
    path::{Path, PathBuf},
    sync::{Arc, atomic::Ordering},
    time::{Duration, SystemTime},
};

use iroh::endpoint::{Connection, RecvStream, SendStream};
use tokio::sync::mpsc;
use tokio_util::sync::CancellationToken;

use super::{
    Direction, Entry, Event, Have, JobState, JobUpdate, Known, MANIFEST_MAX, MAX_ENTRIES, Msg,
    NOTE_MAX, OutRecord, PIECE, Progress,
};
use crate::{
    Inner,
    conn::KIND_FILES,
    frame::{self, Fault, code},
    paths,
};

/// Only hashes of files this big are worth writing down.
const REMEMBER_HASH_OVER: u64 = 8 << 20;

#[derive(Debug)]
pub(crate) enum Outcome {
    Finished,
    Failed,
    Cancelled,
    PeerCancelled,
    /// The receiver has been told of our cancel.
    Told,
    /// Worth another try later.
    Again,
}

pub(crate) fn job_name(paths: &[PathBuf]) -> String {
    let first = paths
        .first()
        .and_then(|p| p.file_name())
        .map_or_else(|| "files".into(), |n| n.to_string_lossy().into_owned());
    match paths.len() {
        0 | 1 => first,
        n => format!("{first} and {} more", n - 1),
    }
}

pub(crate) fn nanos(t: SystemTime) -> i64 {
    match t.duration_since(SystemTime::UNIX_EPOCH) {
        Ok(d) => i64::try_from(d.as_nanos()).unwrap_or(i64::MAX),
        Err(_) => 0,
    }
}

struct Manifest {
    files: Vec<(Entry, PathBuf)>,
    dirs: Vec<String>,
    skipped: Vec<String>,
}

/// Lists what to send. Links are never followed, so nothing outside is reached.
fn scan(sources: &[PathBuf]) -> Result<Manifest, String> {
    let mut m = Manifest {
        files: Vec::new(),
        dirs: Vec::new(),
        skipped: Vec::new(),
    };
    let mut tops = HashSet::new();
    let mut todo = Vec::new();
    for source in sources {
        let meta = fs::symlink_metadata(source)
            .map_err(|e| format!("cannot read {}: {e}", source.display()))?;
        let Some(name) = source.file_name().and_then(|n| n.to_str()) else {
            m.skipped.push(source.to_string_lossy().into_owned());
            continue;
        };
        let mut n = 1;
        let mut top = name.to_string();
        while !tops.insert(top.to_lowercase()) {
            n += 1;
            top = paths::numbered(name, n, meta.is_dir());
        }
        todo.push((top, source.clone()));
    }
    todo.reverse();
    while let Some((rel, path)) = todo.pop() {
        if paths::check_relative(&rel).is_err() || paths::is_link_path(&path) {
            m.skipped.push(rel);
            continue;
        }
        let meta = fs::symlink_metadata(&path).map_err(|e| format!("cannot read {rel}: {e}"))?;
        if meta.is_dir() {
            m.dirs.push(rel.clone());
            let mut inside = Vec::new();
            for item in fs::read_dir(&path).map_err(|e| format!("cannot open {rel}: {e}"))? {
                let item = item.map_err(|e| format!("cannot open {rel}: {e}"))?;
                match item.file_name().to_str() {
                    Some(n) => inside.push((format!("{rel}/{n}"), item.path())),
                    None => m
                        .skipped
                        .push(format!("{rel}/{}", item.file_name().to_string_lossy())),
                }
            }
            inside.sort_by(|a, b| b.0.cmp(&a.0));
            todo.append(&mut inside);
        } else if meta.is_file() {
            let entry = Entry {
                path: rel,
                size: meta.len(),
                modified: meta.modified().map(nanos).unwrap_or(0),
                hash: None,
            };
            m.files.push((entry, path));
        } else {
            m.skipped.push(rel);
        }
        if m.files.len() + m.dirs.len() + todo.len() > MAX_ENTRIES {
            return Err(format!("more than {MAX_ENTRIES} files and folders"));
        }
    }
    Ok(m)
}

pub(crate) async fn tell_cancel(conn: &Connection, job: &str) -> Result<(), Fault> {
    let (mut send, mut recv) = conn
        .open_bi()
        .await
        .map_err(|e| Fault::Lost(e.to_string()))?;
    send.write_all(&[KIND_FILES]).await?;
    frame::write_frame(
        &mut send,
        &Msg::Cancel {
            job: job.to_string(),
        }
        .bytes(),
    )
    .await?;
    let _ = send.finish();
    let answer = tokio::time::timeout(Duration::from_secs(10), read_msg(&mut recv, NOTE_MAX)).await;
    match answer {
        Ok(Ok(_)) | Ok(Err(Fault::Refused)) => Ok(()),
        Ok(Err(e)) => Err(e),
        Err(_) => Err(Fault::Lost("no answer".into())),
    }
}

async fn read_msg(recv: &mut RecvStream, cap: usize) -> Result<Msg, Fault> {
    let body = frame::read_frame(recv, cap)
        .await?
        .ok_or_else(|| Fault::Lost("stream closed".into()))?;
    serde_json::from_slice(&body).map_err(|_| Fault::Bad("unreadable message".into()))
}

/// Why an attempt stopped early.
enum Stop {
    Fault(Fault),
    Failed(String),
}

impl From<Fault> for Stop {
    fn from(f: Fault) -> Self {
        Stop::Fault(f)
    }
}

pub(crate) async fn attempt(
    inner: &Arc<Inner>,
    conn: &Connection,
    record: OutRecord,
    stop: CancellationToken,
) -> Outcome {
    let mut update = JobUpdate::new(
        &record.id,
        record.peer,
        Direction::Outgoing,
        JobState::Waiting,
    );
    update.name = job_name(&record.paths);
    let mut progress = Progress::new(update);
    let Ok((mut send, mut recv)) = conn.open_bi().await else {
        return Outcome::Again;
    };
    let _ = send.set_priority(-100);

    let result = tokio::select! {
        r = transfer(inner, &record, &stop, &mut send, &mut recv, &mut progress) => r,
        () = stop.cancelled() => {
            let _ = send.reset(code(frame::CANCEL));
            let _ = recv.stop(code(frame::CANCEL));
            return Outcome::Cancelled;
        }
        () = inner.stop.cancelled() => return Outcome::Again,
    };
    match result {
        Ok(()) => {
            progress.end(inner, JobState::Done).await;
            Outcome::Finished
        }
        Err(Stop::Failed(why)) | Err(Stop::Fault(Fault::Bad(why))) => {
            progress.end(inner, JobState::Failed(why.clone())).await;
            Outcome::Failed
        }
        Err(Stop::Fault(Fault::Refused)) => {
            let why = "the other device does not allow it".to_string();
            progress.end(inner, JobState::Failed(why.clone())).await;
            Outcome::Failed
        }
        Err(Stop::Fault(Fault::Cancelled)) => {
            progress.end(inner, JobState::Cancelled).await;
            Outcome::PeerCancelled
        }
        Err(Stop::Fault(Fault::Lost(_))) => {
            if !inner.stop.is_cancelled() {
                progress.update.state = JobState::Waiting;
                inner.emit(Event::Job(progress.update)).await;
            }
            Outcome::Again
        }
    }
}

async fn transfer(
    inner: &Arc<Inner>,
    record: &OutRecord,
    stop: &CancellationToken,
    send: &mut SendStream,
    recv: &mut RecvStream,
    progress: &mut Progress,
) -> Result<(), Stop> {
    let sources = record.paths.clone();
    let mut manifest = tokio::task::spawn_blocking(move || scan(&sources))
        .await
        .map_err(|e| Stop::Failed(e.to_string()))?
        .map_err(Stop::Failed)?;
    for (entry, _) in &mut manifest.files {
        entry.hash = record
            .hashes
            .get(&entry.path)
            .filter(|k| k.size == entry.size && k.modified == entry.modified)
            .map(|k| k.hash.clone());
    }
    progress.update.total = manifest.files.iter().map(|(e, _)| e.size).sum();
    progress.update.skipped = std::mem::take(&mut manifest.skipped);

    let offer = Msg::Offer {
        job: record.id.clone(),
        files: manifest.files.iter().map(|(e, _)| e.clone()).collect(),
        dirs: std::mem::take(&mut manifest.dirs),
    }
    .bytes();
    if offer.len() > MANIFEST_MAX {
        return Err(Stop::Failed("the list of files is too long".into()));
    }
    // Written down first: from here on the receiver may know the job.
    inner.files.update_out(&record.id, |r| r.offered = true);
    send.write_all(&[KIND_FILES]).await.map_err(Fault::from)?;
    frame::write_frame(send, &offer).await?;

    let have = match read_msg(recv, MANIFEST_MAX).await? {
        Msg::Accept { have } if have.len() == manifest.files.len() => have,
        Msg::Reject { reason } => return Err(Stop::Failed(reason)),
        _ => return Err(Stop::Fault(Fault::Bad("unexpected answer".into()))),
    };
    let held: u64 = manifest
        .files
        .iter()
        .zip(&have)
        .map(|((e, _), h)| if h.done { e.size } else { h.offset.min(e.size) })
        .sum();
    progress.update.done = held;
    progress.update.resumed_from = held;
    progress.begin(inner).await;

    // Results are read while files are written, so neither side ever stalls the other.
    let wanted: usize = have.iter().filter(|h| !h.done).count();
    let results = async {
        let mut failed = 0;
        for _ in 0..wanted {
            match read_msg(recv, NOTE_MAX).await? {
                Msg::Result { ok: true, .. } => {}
                Msg::Result { ok: false, .. } => failed += 1,
                Msg::Reject { reason } => return Err(Stop::Failed(reason)),
                _ => return Err(Stop::Fault(Fault::Bad("unexpected message".into()))),
            }
        }
        match read_msg(recv, NOTE_MAX).await? {
            Msg::Finished => Ok(failed),
            Msg::Reject { reason } => Err(Stop::Failed(reason)),
            _ => Err(Stop::Fault(Fault::Bad("unexpected message".into()))),
        }
    };
    let sending = async {
        for (index, ((entry, path), have)) in manifest.files.iter().zip(&have).enumerate() {
            if !have.done {
                send_file(
                    inner, record, stop, send, progress, index, entry, path, have,
                )
                .await?;
            }
        }
        let _ = send.finish();
        Ok::<(), Stop>(())
    };
    // The receiver's word comes first: it says why a write stopped.
    tokio::pin!(results, sending);
    let mut sent = false;
    let failed = loop {
        tokio::select! {
            biased;
            r = &mut results => break r?,
            s = &mut sending, if !sent => {
                sent = true;
                if let Err(e) = s {
                    return Err(match tokio::time::timeout(Duration::from_secs(2), &mut results).await {
                        Ok(Err(why @ (Stop::Failed(_) | Stop::Fault(Fault::Cancelled | Fault::Refused)))) => why,
                        _ => e,
                    });
                }
            }
        }
    };
    if failed > 0 {
        return Err(Stop::Fault(Fault::Lost(format!(
            "{failed} files changed or did not match"
        ))));
    }
    Ok(())
}

/// Hashes the first `len` bytes of a file, giving up if cancelled.
fn hash_prefix(path: &Path, len: u64, stop: &CancellationToken) -> io::Result<blake3::Hasher> {
    let mut file = fs::File::open(path)?.take(len);
    let mut hasher = blake3::Hasher::new();
    let mut buf = vec![0u8; PIECE];
    loop {
        if stop.is_cancelled() {
            return Err(io::Error::other("cancelled"));
        }
        let n = file.read(&mut buf)?;
        if n == 0 {
            return Ok(hasher);
        }
        hasher.update(&buf[..n]);
    }
}

#[allow(clippy::too_many_arguments)]
async fn send_file(
    inner: &Arc<Inner>,
    record: &OutRecord,
    stop: &CancellationToken,
    send: &mut SendStream,
    progress: &mut Progress,
    index: usize,
    entry: &Entry,
    path: &Path,
    have: &Have,
) -> Result<(), Stop> {
    let changed = || Stop::Fault(Fault::Lost(format!("{} changed while sending", entry.path)));
    let mut offset = if have.offset <= entry.size {
        have.offset
    } else {
        0
    };
    let mut hasher = blake3::Hasher::new();
    if offset > 0 {
        let (p, s) = (path.to_path_buf(), stop.clone());
        let prefix = tokio::task::spawn_blocking(move || hash_prefix(&p, offset, &s))
            .await
            .map_err(|e| Stop::Failed(e.to_string()))?
            .map_err(|e| Stop::Failed(format!("cannot read {}: {e}", entry.path)))?;
        if have.prefix.as_deref() == Some(prefix.finalize().to_hex().as_str()) {
            hasher = prefix;
        } else {
            // What the receiver holds is not the start of this file: begin again.
            progress.update.done -= offset;
            progress.update.resumed_from -= offset;
            offset = 0;
        }
    }
    frame::write_frame(send, &Msg::Begin { index, offset }.bytes()).await?;

    let (tx, mut rx) = mpsc::channel::<Vec<u8>>(4);
    let (p, left) = (path.to_path_buf(), entry.size - offset);
    let reader = tokio::task::spawn_blocking(move || -> io::Result<blake3::Hasher> {
        let mut file = fs::File::open(p)?;
        io::Seek::seek(&mut file, io::SeekFrom::Start(offset))?;
        let mut left = left;
        while left > 0 {
            let mut buf = vec![0u8; PIECE.min(usize::try_from(left).unwrap_or(PIECE))];
            file.read_exact(&mut buf)?;
            hasher.update(&buf);
            left -= buf.len() as u64;
            if tx.blocking_send(buf).is_err() {
                break;
            }
        }
        Ok(hasher)
    });
    while let Some(piece) = rx.recv().await {
        let n = piece.len() as u64;
        send.write_all(&piece).await.map_err(Fault::from)?;
        inner.file_bytes_out.fetch_add(n, Ordering::Relaxed);
        progress.add(inner, n);
    }
    let hasher = match reader.await {
        Ok(Ok(h)) => h,
        Ok(Err(e)) if e.kind() == io::ErrorKind::UnexpectedEof => return Err(changed()),
        Ok(Err(e)) => return Err(Stop::Failed(format!("cannot read {}: {e}", entry.path))),
        Err(e) => return Err(Stop::Failed(e.to_string())),
    };
    let now = fs::metadata(path).map_err(|_| changed())?;
    let same = now.len() == entry.size && now.modified().map(nanos).unwrap_or(0) == entry.modified;
    let hash = hasher.finalize().to_hex().to_string();
    if same && entry.size > REMEMBER_HASH_OVER && entry.hash.as_ref() != Some(&hash) {
        let known = Known {
            size: entry.size,
            modified: entry.modified,
            hash: hash.clone(),
        };
        inner.files.update_out(&record.id, |r| {
            r.hashes.insert(entry.path.clone(), known);
        });
    }
    frame::write_frame(
        send,
        &Msg::End {
            hash,
            changed: !same,
        }
        .bytes(),
    )
    .await?;
    Ok(())
}
