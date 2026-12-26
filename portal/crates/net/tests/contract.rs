//! Pairing, hostile file messages, what strangers get, and input while a big file moves.

mod common;

use std::{
    collections::HashMap,
    fs,
    sync::{
        Arc, Mutex,
        atomic::{AtomicBool, Ordering},
    },
    time::{Duration, Instant},
};

use common::*;
use joyportal_contract::{
    DeviceId, Id, Lane, Message,
    messages::{Fail, FileData, FileOffer, FileStart, Ping},
    names::{Name, RelPath},
    wire::Bytes,
};
use joyportal_link::{Heard, LinkError, Network};
use joyportal_trust::{Answer, Place, Trust, Vault, VaultError};
use portal_net::JobState;
use zeroize::Zeroizing;

/// Secrets in memory only: a test must never touch the real Windows store.
#[derive(Default, Clone)]
struct MemoryVault(Arc<Mutex<HashMap<String, Vec<u8>>>>);

impl Vault for MemoryVault {
    fn read(&self, name: &str) -> Result<Option<Zeroizing<Vec<u8>>>, VaultError> {
        Ok(self
            .0
            .lock()
            .unwrap()
            .get(name)
            .cloned()
            .map(Zeroizing::new))
    }
    fn write(&self, name: &str, secret: &[u8]) -> Result<(), VaultError> {
        self.0.lock().unwrap().insert(name.into(), secret.to_vec());
        Ok(())
    }
    fn delete(&self, name: &str) -> Result<(), VaultError> {
        self.0.lock().unwrap().remove(name);
        Ok(())
    }
}

fn trusted_device(name: &str) -> (Trust, Device) {
    let dir = tempfile::tempdir().unwrap();
    let place = Place {
        folder: dir.path().join("trust"),
        name: format!("portal-net test {name}"),
    };
    let trust = Trust::open(&place, Box::new(MemoryVault::default())).expect("trust");
    let device = Device {
        secret: *trust.key().secret(),
        dir,
        door: trust.shared_door(),
    };
    (trust, device)
}

#[test]
fn pairing_shows_one_number_on_both_and_then_a_file_goes() {
    let (mut ta, a) = trusted_device("a");
    let (mut tb, b) = trusted_device("b");
    let (ra, rb) = (a.start(), b.start());
    introduce(&ra, &rb);
    assert!(tb.open_pairing(now_ms()).unwrap().is_empty());

    let talk_a = ra.connect(&b.id());
    talk_a.pairing(ta.ask(b.id(), &card("A"), now_ms()).unwrap());
    let (number_a, attempt_a) = ra.number();
    let (number_b, attempt_b) = rb.number();
    assert_eq!(number_a, number_b);
    assert_eq!(number_a.len(), 6);
    assert!(
        ta.door().peer(&b.id()).is_none(),
        "saved before anyone said yes"
    );

    let talk_b = rb.talk(a.id());
    let paired = |h: &Heard| {
        matches!(
            h,
            Heard::Pairing(joyportal_contract::pairing::Step::Paired(_))
        )
    };
    // What the owner's yes asks to be sent, and what it shows at once.
    let shown_a = talk_a.pairing(ta.answer(attempt_a, Answer::Yes, now_ms()));
    let shown_b = talk_b.pairing(tb.answer(attempt_b, Answer::Yes, now_ms()));
    if !shown_a.iter().any(paired) {
        ra.hear("paired on A", paired);
    }
    if !shown_b.iter().any(paired) {
        rb.hear("paired on B", paired);
    }
    assert!(ta.save().unwrap());
    assert!(tb.save().unwrap());
    ra.ready(b.id());
    rb.ready(a.id());

    let file = a.dir.path().join("first.bin");
    let want = make_file(&file, 5 * MB, 8);
    ra.courier().send_files(b.id(), vec![file]).unwrap();
    let done = rb.job("done", |u| u.state == JobState::Done);
    assert_eq!(hash_of(&done.saved[0]), want);
    ra.job("sent", |u| u.state == JobState::Done);
}

#[test]
fn file_messages_that_reach_outside_or_lie_are_turned_down() {
    let (evil, b) = (Device::new(), Device::new());
    evil.allow(&b);
    b.allow(&evil);
    let re = Station::start(&evil, false);
    let rb = b.start();
    introduce(&re, &rb);
    re.ready(b.id());
    let send = |m: Message| {
        re.ready(b.id()).send(&m).unwrap();
    };
    let name = |s: &str| Name::new(s).unwrap();
    let offer = |n: u8, what: &str, bytes: u64| -> Message {
        FileOffer {
            req: Id([n; 16]),
            name: name(what),
            items: 2,
            bytes,
        }
        .into()
    };
    let start = |n: u8, item: u32, path: &str, size: u64| -> Message {
        FileStart {
            req: Id([n; 16]),
            item,
            path: RelPath::parse(path).unwrap(),
            folder: false,
            size,
            changed_ms: 0,
        }
        .into()
    };
    let data = |n: u8, at: u64, len: usize| -> Message {
        FileData {
            req: Id([n; 16]),
            item: 0,
            at,
            bytes: Bytes::new(vec![7; len]).unwrap(),
        }
        .into()
    };
    let failed = |n: u8, why: Fail| {
        re.message(
            "failed",
            |m| matches!(m, Message::Failed(f) if f.req == Id([n; 16]) && f.why == why),
        );
    };

    // Paths that could leave the folder cannot even be written in the contract.
    for bad in ["../x", "a/../../x", "C:/x", "x:stream", "CON", "trail."] {
        assert!(RelPath::parse(bad).is_err(), "{bad}");
    }
    send(offer(1, ".portal-part", 1));
    failed(1, Fail::NotAllowed);
    send(offer(2, "enormous", 1 << 60));
    failed(2, Fail::NoSpace);
    // A file outside what was offered.
    send(offer(3, "mine", 10));
    send(start(3, 0, "other/file", 1));
    failed(3, Fail::Unable);
    // An item beyond the count.
    send(offer(4, "d", 10));
    send(start(4, 9, "d/f", 1));
    failed(4, Fail::Unable);
    // More bytes than the file was said to have.
    send(offer(5, "small", 4));
    send(start(5, 0, "small", 4));
    re.message("from", |m| matches!(m, Message::FileFrom(f) if f.have == 0));
    send(data(5, 0, 1000));
    failed(5, Fail::Unable);
    // A gap.
    send(offer(6, "gap", 4000));
    send(start(6, 0, "gap", 4000));
    send(data(6, 100, 10));
    failed(6, Fail::Unable);
    // Files bigger than the offer said.
    send(offer(7, "liar", 1));
    send(start(7, 0, "liar", 1 << 40));
    failed(7, Fail::Unable);

    assert!(entries(&b.inbox()).is_empty(), "{:?}", entries(&b.inbox()));
    assert_eq!(rb.courier().stats().bytes_in, 0);
}

#[test]
fn strangers_get_little_and_only_for_a_while() {
    let b = Device::new();
    let rb = b.start();
    let strangers: Vec<Device> = (0..9).map(|_| Device::new()).collect();
    let stations: Vec<Station> = strangers.iter().map(|d| Station::start(d, false)).collect();
    let links: Vec<_> = stations
        .iter()
        .enumerate()
        .map(|(n, s)| {
            introduce(s, &rb);
            let link = s.net.connect(&b.id());
            std::thread::sleep(Duration::from_millis(100));
            match link {
                Ok(link) => Some(link),
                // The door may turn the ninth away before the dialler is done; no other may fail.
                Err(LinkError::Closed) if n == 8 => None,
                Err(e) => panic!("stranger {n}: {e:?}"),
            }
        })
        .collect();
    let closed_within = |i: usize, limit: Duration| {
        let end = Instant::now() + limit;
        let Some(link) = &links[i] else {
            return true;
        };
        while Instant::now() < end {
            if link.recv(Duration::from_millis(100)) == Err(LinkError::Closed) {
                return true;
            }
        }
        false
    };
    let started = Instant::now();
    assert!(
        closed_within(8, Duration::from_secs(3)),
        "a ninth was let in"
    );
    assert!(!closed_within(0, Duration::from_secs(2)));
    assert!(closed_within(0, Duration::from_secs(12)), "never closed");
    assert!(started.elapsed() > Duration::from_secs(4));

    // Unpaired, a file offer gets nowhere: the door closes before anything reaches the disk.
    let offer = FileOffer {
        req: Id([1; 16]),
        name: Name::new("sneaky").unwrap(),
        items: 1,
        bytes: 1,
    };
    let late = Device::new();
    let rl = Station::start(&late, false);
    introduce(&rl, &rb);
    // The eight places come free one by one.
    std::thread::sleep(Duration::from_secs(1));
    let link = rl.net.connect(&b.id()).expect("connect");
    link.send(Lane::Files, &frame(&offer.into())).unwrap();
    let end = Instant::now() + Duration::from_secs(12);
    while link.recv(Duration::from_millis(100)) != Err(LinkError::Closed) {
        assert!(Instant::now() < end, "a stranger with a file was kept");
    }
    assert!(entries(&b.inbox()).is_empty());

    // A stranger that greets is closed out by the door, and nothing of theirs reaches us.
    let talker = Device::new();
    talker.allow(&b);
    let rt = talker.start();
    introduce(&rt, &rb);
    rt.hear("closed", |h| matches!(h, Heard::Closed(_)));
    while let Ok((_, h)) = rb.heard.try_recv() {
        assert!(
            matches!(h, Heard::Closed(_) | Heard::Refused(_)),
            "something got in"
        );
    }
}

/// The bytes of a message as `Talk` would put them on a lane: kind, length, number, body.
fn frame(message: &Message) -> Vec<u8> {
    let body = message.encode().unwrap();
    let mut out = (message.kind() as u16).to_be_bytes().to_vec();
    out.extend((body.len() as u32).to_be_bytes());
    out.extend(1u64.to_be_bytes());
    out.extend(body);
    out
}

#[test]
fn broken_frames_and_streams_close_the_connection() {
    let (evil, b) = (Device::new(), Device::new());
    b.allow(&evil);
    let re = Station::start(&evil, false);
    let rb = b.start();
    introduce(&re, &rb);
    // A header that claims four gigabytes: nothing is set aside for it.
    let link = re.net.connect(&b.id()).unwrap();
    link.send(Lane::Talk, &[0xff; 14]).unwrap();
    let end = Instant::now() + Duration::from_secs(5);
    while link.recv(Duration::from_millis(100)) != Err(LinkError::Closed) {
        assert!(Instant::now() < end, "still open");
    }

    // A stream that names a lane there is not, spoken with iroh directly.
    let runtime = tokio::runtime::Runtime::new().unwrap();
    runtime.block_on(async {
        let endpoint = iroh::Endpoint::builder(iroh::endpoint::presets::Minimal)
            .relay_mode(iroh::RelayMode::Disabled)
            .clear_ip_transports()
            .bind_addr("127.0.0.1:0")
            .unwrap()
            .bind()
            .await
            .unwrap();
        let ticket: iroh_tickets::endpoint::EndpointTicket = rb.net.ticket().parse().unwrap();
        let conn = endpoint
            .connect(ticket.endpoint_addr().clone(), portal_net::ALPN)
            .await
            .unwrap();
        let (mut send, _recv) = conn.open_bi().await.unwrap();
        send.write_all(&[9]).await.unwrap();
        tokio::time::timeout(Duration::from_secs(5), conn.closed())
            .await
            .expect("left open");
        endpoint.close().await;
    });
}

#[test]
fn connecting_reaches_that_key_or_fails() {
    let (a, b, c) = (Device::new(), Device::new(), Device::new());
    let (ra, rb) = (a.start(), b.start());
    // The address of B under the key of C.
    let ticket: iroh_tickets::endpoint::EndpointTicket = rb.net.ticket().parse().unwrap();
    let mut addr = ticket.endpoint_addr().clone();
    addr.id = iroh::EndpointId::from_bytes(&c.id().0).unwrap();
    ra.net
        .add_peer(&iroh_tickets::endpoint::EndpointTicket::new(addr).to_string())
        .unwrap();
    let result = ra.net.connect(&c.id()).map(|l| l.peer());
    println!("another key at that address: {result:?}");
    assert!(matches!(
        result,
        Err(LinkError::WrongKey | LinkError::NoAnswer)
    ));
    introduce(&ra, &rb);
    assert_eq!(ra.net.connect(&b.id()).unwrap().peer(), b.id());
    assert_eq!(ra.net.me(), DeviceId(a.id().0));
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

#[test]
fn input_stays_quick_while_a_big_file_moves() {
    let (a, b) = (Device::new(), Device::new());
    let source = a.dir.path().join("big.bin");
    make_file(&source, 1024 * MB, 7);
    let (ra, rb) = pair(&a, &b);
    ra.ready(b.id());
    rb.ready(a.id());
    // Ping and Pong travel on the input lane, and `Talk` answers by itself.
    let mut token = 1 << 40;
    let mut trip = |ra: &Station| {
        token += 1;
        let talk = ra.ready(b.id());
        let t = Instant::now();
        talk.send(&Ping { token }.into()).unwrap();
        ra.message(
            "pong",
            |m| matches!(m, Message::Pong(p) if p.token == token),
        );
        t.elapsed()
    };
    let idle: Vec<_> = (0..200)
        .map(|_| {
            std::thread::sleep(Duration::from_millis(5));
            trip(&ra)
        })
        .collect();
    report("input, idle", idle);

    let done = Arc::new(AtomicBool::new(false));
    let flag = done.clone();
    let started = Instant::now();
    ra.courier().send_files(b.id(), vec![source]).unwrap();
    let mut rb = rb;
    let news = std::mem::replace(&mut rb.news, std::sync::mpsc::channel().1);
    let watch = std::thread::spawn(move || {
        let (mut updates, mut first) = (0u32, None);
        loop {
            let u = news.recv_timeout(LIMIT).expect("news");
            if u.state == JobState::Moving {
                updates += 1;
                first.get_or_insert_with(Instant::now);
            }
            if u.state == JobState::Done {
                break;
            }
        }
        flag.store(true, Ordering::SeqCst);
        (updates, first.unwrap().elapsed())
    });
    let mut busy = Vec::new();
    while !done.load(Ordering::SeqCst) {
        busy.push(trip(&ra));
        std::thread::sleep(Duration::from_millis(5));
    }
    let took = started.elapsed();
    let (updates, span) = watch.join().unwrap();
    println!(
        "1 GB, one go: {took:?} ({:.0} MB/s)",
        1024.0 / took.as_secs_f64()
    );
    println!("progress events: {updates} in {span:?}");
    assert!(f64::from(updates) <= span.as_secs_f64() * 10.0 + 2.0);
    let median = report("input, during 1 GB", busy);
    assert!(median < Duration::from_millis(100));
    assert!(fs::metadata(b.inbox().join("big.bin")).is_ok());
}
