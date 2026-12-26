//! Real nodes on this PC: no relay, no discovery, loopback only, no internet.

use std::{
    collections::HashMap,
    fs,
    io::{Read, Write},
    path::{Path, PathBuf},
    sync::{Arc, Mutex},
    time::{Duration, Instant},
};

use iroh::endpoint::{Connection, ReadError, VarInt, WriteError, presets};
use iroh_tickets::endpoint::EndpointTicket;
use portal_net::*;
use tokio::sync::mpsc::Receiver;

const LIMIT: Duration = Duration::from_secs(180);
const MB: u64 = 1024 * 1024;

/// A device: its key and folders outlive any one running node.
struct Device {
    key: SecretKey,
    dir: tempfile::TempDir,
    access: Arc<Mutex<HashMap<PeerId, Access>>>,
}

struct Running {
    node: Node,
    input: Receiver<Message>,
    control: Receiver<Message>,
    events: Receiver<Event>,
}

impl Device {
    fn new() -> Self {
        Self {
            key: SecretKey::generate(),
            dir: tempfile::tempdir().unwrap(),
            access: Arc::default(),
        }
    }
    fn id(&self) -> PeerId {
        self.key.public()
    }
    fn allow(&self, other: &Device, access: Access) {
        self.access.lock().unwrap().insert(other.id(), access);
    }
    fn state_dir(&self) -> PathBuf {
        self.dir.path().join("state")
    }
    fn inbox(&self) -> PathBuf {
        self.dir.path().join("in")
    }
    async fn start(&self) -> Running {
        let access = self.access.clone();
        let mut options = Options::new(self.state_dir(), self.inbox());
        options.bind = Some("127.0.0.1:0".parse().unwrap());
        options.local_discovery = false;
        let (node, inbox) = Node::start(
            self.key.clone(),
            RelayChoice::Off,
            move |p| {
                access
                    .lock()
                    .unwrap()
                    .get(&p)
                    .copied()
                    .unwrap_or(Access::Refuse)
            },
            options,
        )
        .await
        .unwrap();
        Running {
            node,
            input: inbox.input,
            control: inbox.control,
            events: inbox.events,
        }
    }
}

impl Running {
    async fn job(&mut self, what: &str, want: impl Fn(&JobUpdate) -> bool) -> JobUpdate {
        let found = tokio::time::timeout(LIMIT, async {
            loop {
                match self.events.recv().await.expect("events closed") {
                    Event::Job(u) if want(&u) => return u,
                    Event::Job(u) => {
                        assert!(
                            !matches!(u.state, JobState::Failed(_)),
                            "job failed while waiting for {what}: {:?}",
                            u.state
                        );
                    }
                    Event::Peer { .. } => {}
                }
            }
        })
        .await;
        found.unwrap_or_else(|_| panic!("timed out waiting for {what}"))
    }

    async fn online(&mut self, peer: PeerId) {
        tokio::time::timeout(LIMIT, async {
            while self.node.peer_state(peer) == State::Offline {
                tokio::time::sleep(Duration::from_millis(20)).await;
            }
        })
        .await
        .expect("never came online");
    }
}

/// Two devices that trust each other, running and told about each other.
async fn pair(a: &Device, b: &Device) -> (Running, Running) {
    a.allow(b, Access::Trusted);
    b.allow(a, Access::Trusted);
    let (ra, rb) = (a.start().await, b.start().await);
    ra.node.add_peer(&rb.node.ticket().await).unwrap();
    rb.node.add_peer(&ra.node.ticket().await).unwrap();
    (ra, rb)
}

/// Writes pseudo-random bytes and returns their hash.
fn make_file(path: &Path, size: u64, seed: u8) -> blake3::Hash {
    let mut source = blake3::Hasher::new_keyed(&[seed; 32]).finalize_xof();
    let mut check = blake3::Hasher::new();
    let mut out = fs::File::create(path).unwrap();
    let mut buf = vec![0u8; MB as usize];
    let mut left = size;
    while left > 0 {
        let n = left.min(MB) as usize;
        source.fill(&mut buf[..n]);
        out.write_all(&buf[..n]).unwrap();
        check.update(&buf[..n]);
        left -= n as u64;
    }
    check.finalize()
}

fn hash_of(path: &Path) -> blake3::Hash {
    let mut file = fs::File::open(path).unwrap();
    let mut hasher = blake3::Hasher::new();
    let mut buf = vec![0u8; MB as usize];
    loop {
        let n = file.read(&mut buf).unwrap();
        if n == 0 {
            return hasher.finalize();
        }
        hasher.update(&buf[..n]);
    }
}

fn entries(dir: &Path) -> Vec<String> {
    let mut names: Vec<String> = fs::read_dir(dir)
        .map(|d| {
            d.map(|e| e.unwrap().file_name().to_string_lossy().into_owned())
                .collect()
        })
        .unwrap_or_default();
    names.sort();
    names
}

fn moving(u: &JobUpdate) -> bool {
    u.state == JobState::Moving
}

#[tokio::test(flavor = "multi_thread")]
async fn a_stranger_is_refused() {
    let (a, b) = (Device::new(), Device::new());
    a.allow(&b, Access::Trusted);
    let ra = a.start().await;
    let mut rb = b.start().await;
    ra.node.add_peer(&rb.node.ticket().await).unwrap();
    let end = Instant::now() + Duration::from_secs(3);
    while Instant::now() < end {
        let _ = ra.node.send(b.id(), Lane::Control, b"hello".to_vec()).await;
        tokio::time::sleep(Duration::from_millis(20)).await;
    }
    assert!(rb.control.try_recv().is_err(), "a stranger's bytes arrived");
    assert!(
        rb.events.try_recv().is_err(),
        "a stranger showed up as a peer"
    );
    assert_eq!(rb.node.peer_state(a.id()), State::Offline);

    // The same from a bare endpoint: the connection is closed with "refused".
    let (_ep, conn) = raw(&rb, SecretKey::generate()).await;
    let closed = tokio::time::timeout(LIMIT, conn.closed()).await.unwrap();
    match closed {
        iroh::endpoint::ConnectionError::ApplicationClosed(c) => {
            assert_eq!(c.error_code, VarInt::from_u32(2));
        }
        other => panic!("unexpected close: {other}"),
    }
}

#[tokio::test(flavor = "multi_thread")]
async fn pairing_only_gets_the_control_lane_and_nothing_else() {
    let (a, b) = (Device::new(), Device::new());
    let (mut ra, mut rb) = pair(&a, &b).await;
    b.allow(&a, Access::PairingOnly);
    ra.online(b.id()).await;
    rb.online(a.id()).await;

    ra.node
        .send(b.id(), Lane::Control, b"pair me".to_vec())
        .await
        .unwrap();
    let got = tokio::time::timeout(LIMIT, rb.control.recv())
        .await
        .unwrap()
        .unwrap();
    assert_eq!(got.data, b"pair me");

    ra.node
        .send(b.id(), Lane::Input, b"key".to_vec())
        .await
        .unwrap();
    assert!(
        tokio::time::timeout(Duration::from_secs(1), rb.input.recv())
            .await
            .is_err()
    );
    assert!(matches!(
        rb.node.send(a.id(), Lane::Input, vec![1]).await,
        Err(Error::NotAllowed)
    ));
    assert!(matches!(
        rb.node
            .send_files(a.id(), vec![a.dir.path().to_path_buf()])
            .await,
        Err(Error::NotAllowed)
    ));

    let file = a.dir.path().join("secret.bin");
    make_file(&file, MB, 1);
    let job = ra.node.send_files(b.id(), vec![file]).await.unwrap();
    let end = tokio::time::timeout(LIMIT, async {
        loop {
            if let Some(Event::Job(u)) = ra.events.recv().await
                && u.job == job
                && matches!(u.state, JobState::Failed(_) | JobState::Done)
            {
                return u.state;
            }
        }
    })
    .await
    .unwrap();
    assert!(matches!(end, JobState::Failed(_)), "{end:?}");
    assert!(entries(&b.inbox()).is_empty());
    assert_eq!(rb.node.stats().file_bytes_in, 0);
}

#[tokio::test(flavor = "multi_thread")]
async fn messages_keep_their_order_and_limits() {
    let (a, b) = (Device::new(), Device::new());
    let (mut ra, mut rb) = pair(&a, &b).await;
    ra.online(b.id()).await;
    rb.online(a.id()).await;
    for i in 0..200u32 {
        ra.node
            .send(b.id(), Lane::Input, i.to_le_bytes().to_vec())
            .await
            .unwrap();
    }
    for i in 0..200u32 {
        let m = tokio::time::timeout(LIMIT, rb.input.recv())
            .await
            .unwrap()
            .unwrap();
        assert_eq!(m.data, i.to_le_bytes());
    }
    rb.node
        .send(a.id(), Lane::Control, vec![7; CONTROL_MAX])
        .await
        .unwrap();
    let m = tokio::time::timeout(LIMIT, ra.control.recv())
        .await
        .unwrap()
        .unwrap();
    assert_eq!(m.data.len(), CONTROL_MAX);
    assert!(matches!(
        ra.node
            .send(b.id(), Lane::Input, vec![0; INPUT_MAX + 1])
            .await,
        Err(Error::TooBig)
    ));
}

#[tokio::test(flavor = "multi_thread")]
async fn one_gigabyte_resumes_after_each_side_is_dropped() {
    let size = 1024 * MB;
    let (a, b) = (Device::new(), Device::new());
    let source = a.dir.path().join("big.bin");
    let want = make_file(&source, size, 2);
    let (ra, mut rb) = pair(&a, &b).await;
    let started = Instant::now();
    let job = ra.node.send_files(b.id(), vec![source]).await.unwrap();

    // Cut one: the receiver goes away without warning.
    rb.job("first 300 MB", |u| moving(u) && u.done >= 300 * MB)
        .await;
    drop(rb);
    tokio::time::sleep(Duration::from_secs(1)).await;
    let mut ra = ra;
    let mut rb = b.start().await;
    rb.node.add_peer(&ra.node.ticket().await).unwrap();
    let again = rb
        .job("resume after receiver restart", |u| {
            u.job == job && moving(u)
        })
        .await;
    assert!(
        again.resumed_from >= 250 * MB,
        "started again: {}",
        again.resumed_from
    );
    println!(
        "receiver restarted: resumed from {} MB",
        again.resumed_from / MB
    );

    // Cut two: the sender goes away; its queue must bring the job back.
    let first = again.resumed_from;
    rb.job("600 MB", |u| moving(u) && u.done >= 600 * MB).await;
    ra.node.shutdown().await;
    rb.job("waiting", |u| u.state == JobState::Waiting).await;
    let before = rb.node.stats().file_bytes_in;
    ra = a.start().await;
    ra.node.add_peer(&rb.node.ticket().await).unwrap();
    let third = rb.job("resume after sender restart", moving).await;
    assert!(
        third.resumed_from > first,
        "lost ground: {}",
        third.resumed_from
    );
    println!(
        "sender restarted: resumed from {} MB",
        third.resumed_from / MB
    );

    let done = rb.job("done", |u| u.state == JobState::Done).await;
    ra.job("sender done", |u| u.state == JobState::Done).await;
    // Proof it did not start again: only the missing bytes crossed this time.
    assert_eq!(
        rb.node.stats().file_bytes_in - before,
        size - third.resumed_from
    );
    assert_eq!(ra.node.stats().file_bytes_out, size - third.resumed_from);
    assert_eq!(done.saved.len(), 1);
    assert_eq!(hash_of(&done.saved[0]), want);
    assert_eq!(entries(&b.inbox()), ["big.bin"]);
    println!("1 GB with two cuts took {:?}", started.elapsed());
}

#[tokio::test(flavor = "multi_thread")]
async fn a_job_waits_for_an_absent_peer_and_survives_a_restart() {
    let (a, b) = (Device::new(), Device::new());
    a.allow(&b, Access::Trusted);
    b.allow(&a, Access::Trusted);
    let file = a.dir.path().join("later.bin");
    let want = make_file(&file, 3 * MB, 3);

    let mut ra = a.start().await;
    let job = ra.node.send_files(b.id(), vec![file]).await.unwrap();
    ra.job("waiting", |u| u.state == JobState::Waiting).await;
    ra.node.shutdown().await;

    let ra = a.start().await;
    let mut rb = b.start().await;
    rb.node.add_peer(&ra.node.ticket().await).unwrap();
    let done = rb
        .job("done", |u| u.job == job && u.state == JobState::Done)
        .await;
    assert_eq!(hash_of(&done.saved[0]), want);
}

#[tokio::test(flavor = "multi_thread")]
async fn a_changed_source_starts_that_file_again() {
    let (a, b) = (Device::new(), Device::new());
    let source = a.dir.path().join("doc.bin");
    make_file(&source, 200 * MB, 4);
    let (ra, mut rb) = pair(&a, &b).await;
    let job = ra
        .node
        .send_files(b.id(), vec![source.clone()])
        .await
        .unwrap();
    rb.job("some", |u| moving(u) && u.done >= 40 * MB).await;
    ra.node.shutdown().await;
    rb.job("waiting", |u| u.state == JobState::Waiting).await;

    let want = make_file(&source, 200 * MB, 5);
    let ra = a.start().await;
    ra.node.add_peer(&rb.node.ticket().await).unwrap();
    let again = rb.job("restart", |u| u.job == job && moving(u)).await;
    assert_eq!(again.resumed_from, 0);
    let done = rb.job("done", |u| u.state == JobState::Done).await;
    assert_eq!(hash_of(&done.saved[0]), want);
}

#[tokio::test(flavor = "multi_thread")]
async fn folders_with_odd_names_and_no_overwriting() {
    let (a, b) = (Device::new(), Device::new());
    let root = a.dir.path().join("Holiday é 日本 (1)");
    let odd = [
        "plain.txt",
        ".hidden",
        "spaces  inside .txt",
        "#%&;'=+,@[]{}!~$^`.bin",
        "🎨 art.png",
        "v1.0/no extension",
        "a/b/c/d/e/f/deep.txt",
        "empty file",
        "COM10",
        "Ω.tar.gz",
    ];
    for (i, name) in odd.iter().enumerate() {
        let p = root.join(name);
        fs::create_dir_all(p.parent().unwrap()).unwrap();
        fs::write(
            &p,
            if *name == "empty file" {
                vec![]
            } else {
                vec![i as u8; 5000 + i]
            },
        )
        .unwrap();
    }
    fs::create_dir_all(root.join("empty folder")).unwrap();
    let outside = a.dir.path().join("outside");
    fs::create_dir_all(&outside).unwrap();
    fs::write(outside.join("private.txt"), "not yours").unwrap();
    #[cfg(windows)]
    assert!(
        std::process::Command::new("cmd")
            .args(["/C", "mklink", "/J"])
            .arg(root.join("escape"))
            .arg(&outside)
            .output()
            .unwrap()
            .status
            .success()
    );
    #[cfg(unix)]
    std::os::unix::fs::symlink(&outside, root.join("escape")).unwrap();
    let single = a.dir.path().join("note.txt");
    fs::write(&single, "one").unwrap();

    let (mut ra, mut rb) = pair(&a, &b).await;
    // Things already there that must not be touched.
    fs::write(b.inbox().join("note.txt"), "mine").unwrap();
    for _ in 0..2 {
        let job = ra
            .node
            .send_files(b.id(), vec![root.clone(), single.clone()])
            .await
            .unwrap();
        rb.job("done", |u| u.job == job && u.state == JobState::Done)
            .await;
        let sent = ra
            .job("sent", |u| u.job == job && u.state == JobState::Done)
            .await;
        assert_eq!(sent.skipped, ["Holiday é 日本 (1)/escape"]);
    }
    let folder = "Holiday é 日本 (1)";
    assert_eq!(
        entries(&b.inbox()),
        [
            folder.to_string(),
            format!("{folder} (2)"),
            "note (2).txt".into(),
            "note (3).txt".into(),
            "note.txt".into()
        ]
    );
    assert_eq!(
        fs::read_to_string(b.inbox().join("note.txt")).unwrap(),
        "mine"
    );
    for copy in [folder.to_string(), format!("{folder} (2)")] {
        for name in odd {
            assert_eq!(
                fs::read(b.inbox().join(&copy).join(name)).unwrap(),
                fs::read(root.join(name)).unwrap(),
                "{copy}/{name}"
            );
        }
        assert!(b.inbox().join(&copy).join("empty folder").is_dir());
        assert!(!b.inbox().join(&copy).join("escape").exists());
    }
}

#[tokio::test(flavor = "multi_thread")]
async fn either_side_can_cancel() {
    let (a, b) = (Device::new(), Device::new());
    let source = a.dir.path().join("big.bin");
    make_file(&source, 300 * MB, 6);
    let (mut ra, mut rb) = pair(&a, &b).await;
    let cancelled = |u: &JobUpdate| u.state == JobState::Cancelled;

    // The sender cancels.
    let job = ra
        .node
        .send_files(b.id(), vec![source.clone()])
        .await
        .unwrap();
    rb.job("moving", |u| moving(u) && u.done > 20 * MB).await;
    ra.node.cancel(&job).await;
    ra.job("sender told", cancelled).await;
    rb.job("receiver told", cancelled).await;
    assert!(entries(&b.inbox()).is_empty(), "{:?}", entries(&b.inbox()));

    // The receiver cancels.
    let job = ra
        .node
        .send_files(b.id(), vec![source.clone()])
        .await
        .unwrap();
    rb.job("moving", |u| u.job == job && moving(u) && u.done > 20 * MB)
        .await;
    rb.node.cancel(&job).await;
    rb.job("receiver", cancelled).await;
    ra.job("sender", |u| u.job == job && u.state == JobState::Cancelled)
        .await;
    assert!(entries(&b.inbox()).is_empty(), "{:?}", entries(&b.inbox()));

    // The receiver cancels while the sender is away.
    let job = ra
        .node
        .send_files(b.id(), vec![source.clone()])
        .await
        .unwrap();
    rb.job("moving", |u| u.job == job && moving(u) && u.done > 20 * MB)
        .await;
    ra.node.shutdown().await;
    rb.job("waiting", |u| u.state == JobState::Waiting).await;
    rb.node.cancel(&job).await;
    rb.job("receiver", cancelled).await;
    let mut ra = a.start().await;
    ra.node.add_peer(&rb.node.ticket().await).unwrap();
    ra.job("sender hears later", |u| {
        u.job == job && u.state == JobState::Cancelled
    })
    .await;
    assert!(entries(&b.inbox()).is_empty());

    // The sender cancels while the receiver is away.
    let job = ra.node.send_files(b.id(), vec![source]).await.unwrap();
    rb.job("moving", |u| u.job == job && moving(u) && u.done > 20 * MB)
        .await;
    rb.node.shutdown().await;
    ra.job("waiting", |u| u.job == job && u.state == JobState::Waiting)
        .await;
    ra.node.cancel(&job).await;
    ra.job("sender", cancelled).await;
    let mut rb = b.start().await;
    rb.node.add_peer(&ra.node.ticket().await).unwrap();
    rb.job("receiver hears later", |u| {
        u.job == job && u.state == JobState::Cancelled
    })
    .await;
    assert!(entries(&b.inbox()).is_empty());
}

/// A bare endpoint, to say things a well-behaved node never would.
async fn raw(to: &Running, key: SecretKey) -> (iroh::Endpoint, Connection) {
    let ep = iroh::Endpoint::builder(presets::Minimal)
        .secret_key(key)
        .relay_mode(iroh::RelayMode::Disabled)
        .clear_ip_transports()
        .bind_addr("127.0.0.1:0")
        .unwrap()
        .bind()
        .await
        .unwrap();
    let ticket: EndpointTicket = to.node.ticket().await.parse().unwrap();
    let conn = ep
        .connect(ticket.endpoint_addr().clone(), ALPN)
        .await
        .unwrap();
    (ep, conn)
}

/// The code the node stopped a one-way stream with.
async fn stopped_with(conn: &Connection, bytes: &[u8]) -> u64 {
    let mut s = conn.open_uni().await.unwrap();
    let _: Result<(), WriteError> = s.write_all(bytes).await;
    let code = tokio::time::timeout(LIMIT, s.stopped())
        .await
        .unwrap()
        .unwrap();
    code.expect("not stopped").into_inner()
}

/// Sends raw bytes on a files stream and returns what came back.
async fn files_answer(conn: &Connection, frame_bytes: &[u8]) -> Result<String, u64> {
    let (mut send, mut recv) = conn.open_bi().await.unwrap();
    send.write_all(&[3]).await.unwrap();
    let _ = send.write_all(frame_bytes).await;
    match tokio::time::timeout(LIMIT, recv.read_to_end(1 << 20))
        .await
        .unwrap()
    {
        Ok(b) => Ok(String::from_utf8_lossy(&b[4.min(b.len())..]).into_owned()),
        Err(iroh::endpoint::ReadToEndError::Read(ReadError::Reset(c))) => Err(c.into_inner()),
        Err(e) => panic!("{e}"),
    }
}

fn framed(body: &str) -> Vec<u8> {
    let mut v = (body.len() as u32).to_le_bytes().to_vec();
    v.extend_from_slice(body.as_bytes());
    v
}

fn offer(job: &str, path: &str, size: u64) -> Vec<u8> {
    let path = path.replace('\\', "\\\\");
    framed(&format!(
        r#"{{"Offer":{{"job":"{job}","files":[{{"path":"{path}","size":{size},"modified":0,"hash":null}}],"dirs":[]}}}}"#
    ))
}

#[tokio::test(flavor = "multi_thread")]
async fn hostile_frames_and_manifests() {
    let b = Device::new();
    let evil = SecretKey::generate();
    b.access
        .lock()
        .unwrap()
        .insert(evil.public(), Access::Trusted);
    let mut rb = b.start().await;
    let (_ep, conn) = raw(&rb, evil).await;
    let job = "0123456789abcdef0123456789abcdef";

    // A claim of 4 GiB, a lane that does not exist.
    let mut huge = vec![2u8];
    huge.extend_from_slice(&u32::MAX.to_le_bytes());
    assert_eq!(stopped_with(&conn, &huge).await, 3);
    let mut long_input = vec![1u8];
    long_input.extend_from_slice(&(INPUT_MAX as u32 + 1).to_le_bytes());
    assert_eq!(stopped_with(&conn, &long_input).await, 3);
    assert_eq!(stopped_with(&conn, &[9, 0, 0]).await, 4);

    for path in [
        "../escaped",
        "a/../../escaped",
        "/abs",
        "C:/abs",
        "C:escaped",
        "\\\\host\\share\\x",
        "a\\..\\..\\x",
        "CON",
        "sub/nul.txt",
        "COM1.log",
        "trail.",
        "trail ",
        "x:stream",
        "x::$DATA",
        ".portal-part/x",
        "a//b",
        "",
    ] {
        let answer = files_answer(&conn, &offer(job, path, 1)).await.unwrap();
        assert!(answer.contains("Reject"), "{path:?}: {answer}");
    }
    let twice = framed(&format!(
        r#"{{"Offer":{{"job":"{job}","files":[{{"path":"a","size":1,"modified":0,"hash":null}},{{"path":"A/b","size":1,"modified":0,"hash":null}}],"dirs":[]}}}}"#
    ));
    assert!(
        files_answer(&conn, &twice)
            .await
            .unwrap()
            .contains("Reject")
    );
    let answer = files_answer(&conn, &offer(job, "enormous", 1 << 60))
        .await
        .unwrap();
    assert!(answer.contains("not enough space"), "{answer}");

    // A job id that is a path, nonsense, and an over-long manifest.
    assert_eq!(
        files_answer(&conn, &offer("../../../x", "a", 1)).await,
        Err(4)
    );
    assert_eq!(files_answer(&conn, &framed("not json")).await, Err(4));
    let over = (64u32 << 20).to_le_bytes();
    assert!(files_answer(&conn, &over).await.is_err());

    // More data than the file was said to have is never written.
    let lie = offer(job, "small.bin", 4);
    let (mut send, mut recv) = conn.open_bi().await.unwrap();
    send.write_all(&[3]).await.unwrap();
    send.write_all(&lie).await.unwrap();
    send.write_all(&framed(r#"{"Begin":{"index":0,"offset":0}}"#))
        .await
        .unwrap();
    send.write_all(&[0u8; 100_000]).await.unwrap();
    let _ = tokio::time::timeout(LIMIT, recv.read_to_end(1 << 20))
        .await
        .unwrap();

    assert!(!b.dir.path().join("escaped").exists());
    assert!(!b.inbox().join("small.bin").exists());
    let part = b.inbox().join(".portal-part");
    let held: u64 = walk(&part)
        .iter()
        .map(|p| fs::metadata(p).unwrap().len())
        .sum();
    assert!(held <= 4, "{held} bytes kept of a 4 byte file");
    assert_eq!(entries(&b.inbox()), [".portal-part"]);

    // And the node still works.
    let mut s = conn.open_uni().await.unwrap();
    s.write_all(&[2]).await.unwrap();
    s.write_all(&framed("still here")).await.unwrap();
    let m = tokio::time::timeout(LIMIT, rb.control.recv())
        .await
        .unwrap()
        .unwrap();
    assert_eq!(m.data, b"still here");
}

fn walk(dir: &Path) -> Vec<PathBuf> {
    let Ok(read) = fs::read_dir(dir) else {
        return Vec::new();
    };
    read.flatten()
        .flat_map(|e| {
            if e.path().is_dir() {
                walk(&e.path())
            } else {
                vec![e.path()]
            }
        })
        .collect()
}

fn report(label: &str, mut t: Vec<Duration>) -> Duration {
    t.sort();
    let median = t[t.len() / 2];
    println!(
        "{label}: {} round trips, median {median:?}, 99th {:?}, worst {:?}",
        t.len(),
        t[t.len() * 99 / 100],
        t[t.len() - 1]
    );
    median
}

#[tokio::test(flavor = "multi_thread")]
async fn input_stays_quick_while_a_big_file_moves() {
    let (a, b) = (Device::new(), Device::new());
    let source = a.dir.path().join("big.bin");
    make_file(&source, 1024 * MB, 7);
    let (mut ra, mut rb) = pair(&a, &b).await;
    ra.online(b.id()).await;
    rb.online(a.id()).await;

    let mut input = std::mem::replace(&mut rb.input, tokio::sync::mpsc::channel(1).1);
    let mut events = std::mem::replace(&mut rb.events, tokio::sync::mpsc::channel(1).1);
    let node = Arc::new(rb.node);
    let echo_node = node.clone();
    let from = a.id();
    tokio::spawn(async move {
        while let Some(m) = input.recv().await {
            let _ = echo_node.send(from, Lane::Input, m.data).await;
        }
    });
    async fn trip(ra: &mut Running, to: PeerId) -> Duration {
        let t = Instant::now();
        ra.node.send(to, Lane::Input, vec![0; 32]).await.unwrap();
        tokio::time::timeout(LIMIT, ra.input.recv())
            .await
            .unwrap()
            .unwrap();
        t.elapsed()
    }
    let mut idle = Vec::new();
    for _ in 0..200 {
        idle.push(trip(&mut ra, b.id()).await);
        tokio::time::sleep(Duration::from_millis(5)).await;
    }
    report("input, idle", idle);

    let done = Arc::new(std::sync::atomic::AtomicBool::new(false));
    let flag = done.clone();
    let started = Instant::now();
    let watch = tokio::spawn(async move {
        let mut updates = 0u32;
        let mut first = None;
        while let Some(e) = events.recv().await {
            if let Event::Job(u) = e {
                if u.state == JobState::Moving {
                    updates += 1;
                    first.get_or_insert_with(Instant::now);
                }
                if u.state == JobState::Done {
                    break;
                }
            }
        }
        flag.store(true, std::sync::atomic::Ordering::SeqCst);
        (updates, first.unwrap().elapsed())
    });
    ra.node.send_files(b.id(), vec![source]).await.unwrap();
    let mut busy = Vec::new();
    while !done.load(std::sync::atomic::Ordering::SeqCst) {
        if node.stats().file_bytes_in > 0 {
            busy.push(trip(&mut ra, b.id()).await);
        }
        let _ = ra.events.try_recv();
        tokio::time::sleep(Duration::from_millis(5)).await;
    }
    let took = started.elapsed();
    let (updates, span) = watch.await.unwrap();
    println!(
        "1 GB, one go: {took:?} ({:.0} MB/s)",
        1024.0 / took.as_secs_f64()
    );
    println!("progress events: {updates} in {span:?}");
    assert!(f64::from(updates) <= span.as_secs_f64() * 10.0 + 2.0);
    let median = report("input, during 1 GB", busy);
    assert!(median < Duration::from_millis(50));
}
