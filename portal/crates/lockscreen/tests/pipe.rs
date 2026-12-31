//! The local channel with a real pipe, made by this ordinary test process under a name of its own and
//! gone when the test ends. Nothing is installed or registered; no service is involved.
#![cfg(windows)]

use joyportal_lockscreen::pipe::{
    CLIENT_RIGHTS, Server, at_the_screen, own_account, path, screen_session,
};
use std::fs::OpenOptions;
use std::io::ErrorKind;
use std::os::windows::fs::OpenOptionsExt;
use std::process::Command;

fn name(tag: &str) -> String {
    format!("joyportal-lock-test-{tag}-{}", std::process::id())
}

fn open(name: &str) -> std::io::Result<std::fs::File> {
    OpenOptions::new()
        .access_mode(CLIENT_RIGHTS)
        .open(path(name))
}

#[test]
fn the_account_it_was_made_for_gets_in_and_is_seen_in_its_session() {
    let me = own_account().unwrap();
    assert!(me.starts_with("S-1-5-"), "{me}");
    let name = name("mine");
    let server = Server::make(&name, &me).unwrap();
    let _client = open(&name).unwrap();
    let session = server.client_session().unwrap();
    // This test runs where the person sits, or on a build machine in the services' session.
    assert_eq!(
        at_the_screen(session, screen_session()),
        session != 0 && screen_session() == Some(session)
    );
}

#[test]
fn an_account_it_was_not_made_for_is_refused() {
    // Made for the system account only. This process is not that account, so it stands for any other
    // account on the computer trying to get in.
    let name = name("theirs");
    let _server = Server::make(&name, "S-1-5-18").unwrap();
    assert_eq!(open(&name).unwrap_err().kind(), ErrorKind::PermissionDenied);
    assert_eq!(
        OpenOptions::new()
            .read(true)
            .open(path(&name))
            .unwrap_err()
            .kind(),
        ErrorKind::PermissionDenied
    );
    // And a second process, not just this one: Windows' own command line trying to write into it.
    let tried = Command::new("cmd")
        .args(["/C", &format!("echo in> {}", path(&name))])
        .output()
        .unwrap();
    assert!(!tried.status.success(), "another process got into the pipe");
}

#[test]
fn nobody_can_stand_in_for_the_service_or_make_more_of_its_pipe() {
    let me = own_account().unwrap();
    let name = name("first");
    let _server = Server::make(&name, &me).unwrap();
    // The name is taken: a second maker fails, whoever it is.
    assert!(Server::make(&name, &me).is_err());
    // The allowed account may talk, but it may not make a further end of the pipe to answer in the
    // service's place, though there is room for one. (This process made the first end, and even so.)
    assert_eq!(
        Server::more(&name, &me).err().map(|e| e.kind()),
        Some(ErrorKind::PermissionDenied)
    );
    drop(open(&name).unwrap());
}

#[test]
fn only_a_plain_account_and_a_plain_name_go_into_the_rights() {
    for account in [
        "",
        "Everyone",
        "S-1-",
        "S-1-5-18)(A;;GA;;;WD",
        "S-1-5-x",
        "WD",
        "S-1-5--18",
    ] {
        let made = Server::make(&name("bad"), account);
        assert_eq!(
            made.err().map(|e| e.kind()),
            Some(ErrorKind::InvalidInput),
            "{account:?}"
        );
    }
    for bad in ["", r"a\b", "a/b"] {
        assert!(Server::make(bad, "S-1-5-18").is_err(), "{bad:?}");
    }
}

#[test]
fn only_the_session_at_the_computers_own_screen_is_heard() {
    assert!(at_the_screen(1, Some(1)));
    assert!(at_the_screen(3, Some(3)));
    // Another session (a second person signed in, a remote one), no screen session at all, and the
    // services' own session even if Windows should ever name it.
    assert!(!at_the_screen(2, Some(1)));
    assert!(!at_the_screen(1, None));
    assert!(!at_the_screen(0, Some(0)));
}

#[test]
fn whole_messages_go_in_and_out_and_a_hang_up_is_noticed() {
    use std::io::{Read, Write};
    let name = name("talk");
    let server = Server::make(&name, &own_account().unwrap()).unwrap();
    for round in 0..2u8 {
        // After a hang-up the pipe takes nobody until the service waits again: whoever comes in
        // between is told "busy" and has to come again.
        if round == 1 {
            assert_eq!(open(&name).unwrap_err().raw_os_error(), Some(231));
        }
        let comer = {
            let name = name.clone();
            std::thread::spawn(move || {
                loop {
                    match open(&name) {
                        Ok(client) => break client,
                        Err(_) => std::thread::sleep(std::time::Duration::from_millis(5)),
                    }
                }
            })
        };
        server.wait().unwrap();
        let mut client = comer.join().unwrap();
        assert!(!server.waiting().unwrap());
        // The longest message a carrier sends: one byte and a full sealed message.
        let long = vec![round; 1 + 65535];
        client.write_all(&long).unwrap();
        assert!(server.waiting().unwrap());
        assert_eq!(server.read().unwrap(), long);
        server.write(&[round, 7]).unwrap();
        let mut back = [0u8; 8];
        assert_eq!(client.read(&mut back).unwrap(), 2);
        assert_eq!(back[..2], [round, 7]);
        if round == 0 {
            // The carrier goes: the service notices and hangs up, and the next one can come.
            drop(client);
            assert!(server.waiting().is_err());
            server.hang_up();
        } else {
            // The service hangs up: the carrier's end is dead.
            server.hang_up();
            assert!(client.write_all(&[1]).is_err());
        }
    }
}
