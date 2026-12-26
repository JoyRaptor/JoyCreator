//! A pretend Syncthing on loopback and made-up settings in a temp folder.

use std::io::{BufRead, BufReader, Write};
use std::net::TcpListener;
use std::path::PathBuf;
use std::sync::{Arc, Mutex};

use joyportal_syncthing::{Problem, State, read_from};

const KEY: &str = "made-up-key-123";

struct Dir(PathBuf);

impl Drop for Dir {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.0);
    }
}

fn settings(name: &str, address: &str, tls: bool) -> Dir {
    let dir = std::env::temp_dir().join(format!("portal-st-{}-{name}", std::process::id()));
    std::fs::create_dir_all(&dir).unwrap();
    let xml = format!(
        "<configuration version=\"37\">\n <device id=\"x\"><address>dynamic</address></device>\n \
         <gui enabled=\"true\" tls=\"{tls}\">\n  <address>{address}</address>\n  \
         <apikey>{KEY}</apikey>\n </gui>\n</configuration>\n"
    );
    std::fs::write(dir.join("config.xml"), xml).unwrap();
    Dir(dir)
}

/// Answers by path; wants the key; remembers every request line.
fn fake(status: &'static str) -> (String, Arc<Mutex<Vec<String>>>) {
    let listener = TcpListener::bind("127.0.0.1:0").unwrap();
    let address = listener.local_addr().unwrap().to_string();
    let seen = Arc::new(Mutex::new(Vec::new()));
    let log = seen.clone();
    std::thread::spawn(move || {
        for stream in listener.incoming() {
            let mut stream = stream.unwrap();
            let mut lines = BufReader::new(stream.try_clone().unwrap()).lines();
            let request = lines.next().unwrap().unwrap();
            let mut keyed = false;
            for line in lines.map_while(Result::ok).take_while(|l| !l.is_empty()) {
                keyed |= line == format!("X-API-Key: {KEY}");
            }
            log.lock().unwrap().push(request.clone());
            let path = request.split(' ').nth(1).unwrap();
            let body = match path.split('?').next().unwrap() {
                "/rest/system/status" => r#"{"myID":"ME"}"#,
                "/rest/config/folders" => {
                    r#"[{"id":"a b","label":"Pictures"},
                    {"id":"two","label":""},{"id":"three","paused":true}]"#
                }
                "/rest/config/devices" => {
                    r#"[{"deviceID":"ME","name":"self"},
                    {"deviceID":"P","name":"Phone"},{"deviceID":"T","name":"Tablet","paused":true}]"#
                }
                "/rest/system/connections" => r#"{"connections":{"P":{"connected":true}}}"#,
                "/rest/system/error" => r#"{"errors":[{"message":"bad made-up-key-123"}]}"#,
                "/rest/db/status" if path.ends_with("a%20b") => {
                    r#"{"state":"syncing",
                    "globalBytes":200,"inSyncBytes":50,"needTotalItems":3}"#
                }
                "/rest/db/status" => {
                    r#"{"state":"idle","globalBytes":0,"inSyncBytes":0,
                    "pullErrors":1}"#
                }
                "/rest/folder/errors" => r#"{"errors":[{"path":"n.txt","error":"denied"}]}"#,
                _ => "{}",
            };
            let code = if keyed { status } else { "403 Forbidden" };
            // Chunked, as Syncthing does for longer answers.
            let _ = write!(
                stream,
                "HTTP/1.1 {code}\r\nTransfer-Encoding: chunked\r\n\r\n{:x}\r\n{body}\r\n0\r\n\r\n",
                body.len()
            );
        }
    });
    (address, seen)
}

#[test]
fn reads_folders_devices_and_errors() {
    let (address, seen) = fake("200 OK");
    let dir = settings("ok", &address, false);
    let got = read_from(&dir.0).unwrap();
    let [a, b, c] = &got.folders[..] else {
        panic!("three folders")
    };
    assert_eq!((a.label.as_str(), a.state), ("Pictures", State::Syncing));
    assert_eq!((a.percent, a.items_left), (Some(25), 3));
    assert_eq!(
        (b.label.as_str(), b.state, b.percent),
        ("two", State::Error, Some(100))
    );
    assert_eq!(b.errors, ["n.txt: denied"]);
    assert_eq!((c.state, c.percent), (State::Paused, None));
    let names: Vec<_> = got
        .devices
        .iter()
        .map(|d| (d.name.as_str(), d.connected, d.paused))
        .collect();
    assert_eq!(names, [("Phone", true, false), ("Tablet", false, true)]);
    assert_eq!(got.errors, ["bad [key]"]);
    assert!(!format!("{got:?}").contains(KEY));
    assert!(
        seen.lock()
            .unwrap()
            .iter()
            .all(|r| r.starts_with("GET /rest/"))
    );
}

#[test]
fn clear_problems() {
    let problem = |dir: &Dir| read_from(&dir.0).unwrap_err();

    let empty = std::env::temp_dir().join("portal-st-nothing-here");
    assert_eq!(read_from(&empty).unwrap_err(), Problem::NotInstalled);

    let free = TcpListener::bind("127.0.0.1:0")
        .unwrap()
        .local_addr()
        .unwrap()
        .to_string();
    assert_eq!(problem(&settings("off", &free, false)), Problem::NotRunning);

    let (address, _) = fake("401 Unauthorized");
    assert_eq!(problem(&settings("no", &address, false)), Problem::Refused);

    assert_eq!(
        problem(&settings("far", "192.0.2.1:8384", false)),
        Problem::NotLocal
    );

    let (address, seen) = fake("200 OK");
    assert_eq!(
        problem(&settings("tls", &address, true)),
        Problem::NeedsHttps
    );
    assert!(seen.lock().unwrap().is_empty());
}

/// Takes five seconds: a Syncthing that accepts and then says nothing.
#[test]
fn silence_times_out() {
    let listener = TcpListener::bind("127.0.0.1:0").unwrap();
    let dir = settings("mute", &listener.local_addr().unwrap().to_string(), false);
    assert_eq!(read_from(&dir.0).unwrap_err(), Problem::TimedOut);
}
