//! How two devices become a pair: both show the same number and the owner says yes on BOTH.
//!
//! The number is only for comparing. The keys are the devices' own keys, which the encrypted connection has proved.
//! The number says that no third device sits between the two.
//!
//! One opening of the desk serves one attempt. So a stranger gets one guess in a million each time the owner opens
//! pairing, and cannot nag.

use crate::door::{Door, Peer, Refusal, Rights};
use crate::messages::{
    Class, DeviceKind, Kind, Message, PairAsk, PairEnd, PairNo, PairShow, PairWord, PairYes,
};
use crate::wire::{DeviceId, Line};
use crate::{VERSION, Version, digest};
use std::collections::VecDeque;

/// The desk shuts by itself this long after it was opened, however far the pairing got.
pub const DESK_MS: u64 = 120_000;

/// How many devices that were at the desk last are remembered; see [`Door::known_before`].
pub const SEEN_MAX: usize = 8;

/// 32 fresh random bytes from the system. A new one for every opening and every ask.
pub struct Word(pub [u8; 32]);

/// The fingerprint of the asker's word, tied to both devices.
pub fn commit(asker: &DeviceId, asked: &DeviceId, word: &[u8; 32]) -> [u8; 32] {
    digest(&[b"joy portal pair commit 1", &asker.0, &asked.0, word])
}

/// The six figures both devices show.
pub fn number(
    asker: &DeviceId,
    asked: &DeviceId,
    asker_word: &[u8; 32],
    asked_word: &[u8; 32],
) -> String {
    let h = digest(&[
        b"joy portal pair number 1",
        &asker.0,
        &asked.0,
        asker_word,
        asked_word,
    ]);
    let n = h[..8].iter().fold(0u64, |n, b| n << 8 | u64::from(*b)) % 1_000_000;
    format!("{n:06}")
}

/// Names one attempt: its two devices and their two words. The owner's answer and `PairYes` carry it, so a yes to an
/// earlier number never counts for a later one.
pub fn attempt(
    asker: &DeviceId,
    asked: &DeviceId,
    asker_word: &[u8; 32],
    asked_word: &[u8; 32],
) -> [u8; 32] {
    digest(&[
        b"joy portal pair attempt 1",
        &asker.0,
        &asked.0,
        asker_word,
        asked_word,
    ])
}

/// How a device introduces itself.
#[derive(Clone)]
pub struct Card {
    /// What it is.
    pub device: DeviceKind,
    /// What its owner calls it.
    pub name: Line<64>,
}

struct Showing {
    peer: DeviceId,
    commit: [u8; 32],
    attempt: [u8; 32],
    card: Card,
    i_said: Option<Rights>,
    they_said: bool,
}

enum Stage {
    Shut,
    Open {
        word: [u8; 32],
    },
    Asked {
        peer: DeviceId,
        card: Card,
        commit: [u8; 32],
        word: [u8; 32],
    },
    Asking {
        peer: DeviceId,
        commit: [u8; 32],
        word: [u8; 32],
    },
    Showing(Showing),
}

/// What to do after a step.
pub enum Step {
    /// Send this to that device, if it is connected.
    Send(DeviceId, Message),
    /// Show the owner this number with this name, and ask whether the other device shows the same.
    Show {
        /// The other device.
        peer: DeviceId,
        /// What it calls itself. Anyone can call themselves anything.
        name: Line<64>,
        /// Six figures.
        number: String,
        /// Give this back with the owner's answer.
        attempt: [u8; 32],
    },
    /// Both said yes: save this device.
    Paired(DeviceId),
    /// It ended without a pairing.
    Ended(PairEnd),
    /// The device that was saved a moment ago said No to the very same numbers; its No and our Yes crossed. It is STILL
    /// saved here. Show it, and offer the owner to remove it.
    TakenBack {
        /// The device.
        peer: DeviceId,
        /// What it said.
        why: PairEnd,
    },
}

/// The pairing that was made last, for as long as a No to it may still be under way.
struct Saved {
    peer: DeviceId,
    attempt: [u8; 32],
    until_ms: u64,
}

/// The place where a pairing happens. At most one at a time.
pub struct Desk {
    me: DeviceId,
    stage: Stage,
    until_ms: u64,
    /// The run that ended last: its No or Yes may still have to be sent.
    ended: Option<[u8; 32]>,
    saved: Option<Saved>,
    seen: VecDeque<DeviceId>,
}

impl Desk {
    pub(crate) fn new(me: DeviceId) -> Desk {
        Desk {
            me,
            stage: Stage::Shut,
            until_ms: 0,
            ended: None,
            saved: None,
            seen: VecDeque::new(),
        }
    }

    /// Remember who was here.
    fn see(&mut self, peer: DeviceId) {
        self.seen.retain(|p| *p != peer);
        self.seen.push_back(peer);
        if self.seen.len() > SEEN_MAX {
            self.seen.pop_front();
        }
    }

    pub(crate) fn has_seen(&self, peer: &DeviceId) -> bool {
        self.seen.contains(peer)
    }

    /// Whether this device was saved so shortly ago that its No may still come.
    pub(crate) fn just_saved(&self, peer: &DeviceId) -> bool {
        self.saved.as_ref().is_some_and(|s| s.peer == *peer)
    }

    /// A new pairing takes the place of a running one, which ends as if the owner had left the screen.
    fn make_room(&mut self) -> Vec<Step> {
        match self.with() {
            Some(_) => self.end(PairEnd::Gone),
            None => Vec::new(),
        }
    }

    /// The owner opened pairing on this device: the next one to ask is heard. Carry out the steps: a pairing that was
    /// still running is ended by them on the other side too.
    #[must_use]
    pub fn open(&mut self, word: Word, now_ms: u64) -> Vec<Step> {
        let steps = self.make_room();
        self.stage = Stage::Open { word: word.0 };
        self.until_ms = now_ms + DESK_MS;
        steps
    }

    /// The device a pairing is going on with.
    pub fn with(&self) -> Option<DeviceId> {
        match &self.stage {
            Stage::Shut | Stage::Open { .. } => None,
            Stage::Asked { peer, .. } | Stage::Asking { peer, .. } => Some(*peer),
            Stage::Showing(s) => Some(s.peer),
        }
    }

    /// Names the run that is going on, from the first question to the end: the asker's fingerprint. Both sides know it,
    /// and so does the connection it runs over.
    pub(crate) fn run(&self) -> Option<[u8; 32]> {
        match &self.stage {
            Stage::Shut | Stage::Open { .. } => None,
            Stage::Asked { commit, .. } | Stage::Asking { commit, .. } => Some(*commit),
            Stage::Showing(s) => Some(s.commit),
        }
    }

    /// The run that a message of ours is about. A No is always about the one that has just ended.
    pub(crate) fn run_of(&self, kind: Kind) -> Option<[u8; 32]> {
        match kind {
            Kind::PairNo => self.ended,
            _ => self.run().or(self.ended),
        }
    }

    /// Shut, and remember which run that ended.
    fn leave(&mut self) -> Stage {
        self.ended = self.run().or(self.ended);
        std::mem::replace(&mut self.stage, Stage::Shut)
    }

    /// Ends whatever goes on, and tells the other device.
    fn end(&mut self, why: PairEnd) -> Vec<Step> {
        let with = self.with();
        match (self.leave(), with) {
            (Stage::Shut, _) => Vec::new(),
            (_, Some(p)) => vec![Step::Send(p, PairNo { why }.into()), Step::Ended(why)],
            _ => vec![Step::Ended(why)],
        }
    }

    /// The owner left the pairing screen.
    #[must_use]
    pub fn shut(&mut self) -> Vec<Step> {
        self.end(PairEnd::Gone)
    }

    /// The connection that the pairing ran over is gone. Nothing can be sent any more.
    pub fn lost(&mut self, peer: &DeviceId) -> Vec<Step> {
        if self.with() != Some(*peer) {
            return Vec::new();
        }
        self.leave();
        vec![Step::Ended(PairEnd::Gone)]
    }

    /// The owner picked a device to pair with. Carry out the steps, in order, over an encrypted connection to exactly
    /// that key: they end a pairing that was still running, and ask the new device.
    #[must_use]
    pub fn ask(&mut self, peer: DeviceId, me: &Card, word: Word, now_ms: u64) -> Vec<Step> {
        let mut steps = self.make_room();
        self.see(peer);
        let commit = commit(&self.me, &peer, &word.0);
        self.stage = Stage::Asking {
            peer,
            commit,
            word: word.0,
        };
        self.until_ms = now_ms + DESK_MS;
        let Version { major, minor } = VERSION;
        let ask = PairAsk {
            major,
            minor,
            device: me.device,
            name: me.name.clone(),
            commit,
        };
        steps.push(Step::Send(peer, ask.into()));
        steps
    }

    /// Whether a pairing message from this device would be read at all.
    pub(crate) fn hears(&self, from: &DeviceId) -> bool {
        match &self.stage {
            Stage::Shut => false,
            Stage::Open { .. } => true,
            Stage::Asked { peer, .. } | Stage::Asking { peer, .. } => peer == from,
            Stage::Showing(s) => s.peer == *from,
        }
    }

    /// Shuts the desk when its time is up. `Talk::tick` calls it; when nobody at all is connected, call it yourself, at
    /// least every second.
    #[must_use]
    pub fn tick(&mut self, now_ms: u64) -> Vec<Step> {
        self.saved.take_if(|s| now_ms >= s.until_ms);
        if now_ms < self.until_ms {
            return Vec::new();
        }
        self.end(PairEnd::Late)
    }
}

impl Door {
    /// A pairing message that passed the door. A message out of place ends the attempt, except a Yes or No that is still
    /// under way from an earlier one: that does nothing.
    pub fn pair_step(
        &mut self,
        ok: crate::Allowed,
        me: &Card,
        now_ms: u64,
    ) -> Result<Vec<Step>, Refusal> {
        let from = ok.from();
        let (their_yes, their_run) = (ok.their_yes(), ok.their_run());
        let message = ok.into_message();
        if let Message::PairNo(m) = &message
            && self.desk.just_saved(&from)
        {
            let same = |s: &mut Saved| their_yes == Some(s.attempt) && now_ms < s.until_ms;
            if self.peer(&from).is_some() && self.desk.saved.take_if(same).is_some() {
                let why = m.why;
                return Ok(vec![Step::TakenBack { peer: from, why }]);
            }
            // Late, and about an earlier attempt: it means nothing any more.
            if !self.desk.hears(&from) {
                return Ok(Vec::new());
            }
        }
        if message.kind().class() != Class::Pairing
            || now_ms >= self.desk.until_ms
            || !self.desk.hears(&from)
        {
            return Err(Refusal::PairingShut);
        }
        let my_id = self.desk.me;
        let no = |why| vec![Step::Send(from, PairNo { why }.into()), Step::Ended(why)];
        let broken = || no(PairEnd::Broken);
        let run = self.desk.run();
        let stage = self.desk.leave();
        let apart = |major, minor| VERSION.agree(Version { major, minor }).is_none();
        let (stage, steps) = match (stage, message) {
            // Nobody has begun yet, so there is nothing to say no to.
            (Stage::Open { word }, Message::PairNo(_)) => (Stage::Open { word }, Vec::new()),
            // On this connection another run went on last, so this No belongs to that one.
            (s, Message::PairNo(_)) if their_run.is_some() && their_run != run => (s, Vec::new()),
            (_, Message::PairNo(m)) => (Stage::Shut, vec![Step::Ended(m.why)]),
            // A yes to earlier numbers: here there are none on the screen yet.
            (
                s @ (Stage::Open { .. } | Stage::Asked { .. } | Stage::Asking { .. }),
                Message::PairYes(_),
            ) => (s, Vec::new()),
            (Stage::Open { .. }, Message::PairAsk(m)) if apart(m.major, m.minor) => {
                self.desk.ended = Some(m.commit);
                (Stage::Shut, no(PairEnd::Version))
            }
            (Stage::Asking { .. }, Message::PairWord(m)) if apart(m.major, m.minor) => {
                (Stage::Shut, no(PairEnd::Version))
            }
            (Stage::Open { word }, Message::PairAsk(m)) => {
                let Version { major, minor } = VERSION;
                self.desk.see(from);
                let reply = PairWord {
                    major,
                    minor,
                    device: me.device,
                    name: me.name.clone(),
                    word,
                };
                let card = Card {
                    device: m.device,
                    name: m.name,
                };
                (
                    Stage::Asked {
                        peer: from,
                        card,
                        commit: m.commit,
                        word,
                    },
                    vec![Step::Send(from, reply.into())],
                )
            }
            (Stage::Asking { peer, commit, word }, Message::PairWord(m)) => {
                let number = number(&my_id, &peer, &word, &m.word);
                let attempt = attempt(&my_id, &peer, &word, &m.word);
                let card = Card {
                    device: m.device,
                    name: m.name,
                };
                let show = Step::Show {
                    peer,
                    name: card.name.clone(),
                    number,
                    attempt,
                };
                (
                    Stage::Showing(Showing {
                        peer,
                        commit,
                        attempt,
                        card,
                        i_said: None,
                        they_said: false,
                    }),
                    vec![Step::Send(peer, PairShow { word }.into()), show],
                )
            }
            (
                Stage::Asked {
                    peer,
                    card,
                    commit: c,
                    word,
                },
                Message::PairShow(m),
            ) => {
                if commit(&peer, &my_id, &m.word) != c {
                    (Stage::Shut, broken())
                } else {
                    let number = number(&peer, &my_id, &m.word, &word);
                    let attempt = attempt(&peer, &my_id, &m.word, &word);
                    let show = Step::Show {
                        peer,
                        name: card.name.clone(),
                        number,
                        attempt,
                    };
                    (
                        Stage::Showing(Showing {
                            peer,
                            commit: c,
                            attempt,
                            card,
                            i_said: None,
                            they_said: false,
                        }),
                        vec![show],
                    )
                }
            }
            // A yes to an earlier number, still under way on an old connection. It means nothing now.
            (Stage::Showing(s), Message::PairYes(m)) if m.attempt != s.attempt => {
                (Stage::Showing(s), Vec::new())
            }
            (Stage::Showing(mut s), Message::PairYes(_)) if !s.they_said => {
                s.they_said = true;
                (Stage::Showing(s), Vec::new())
            }
            _ => (Stage::Shut, broken()),
        };
        self.desk.stage = stage;
        Ok(self.with_pair(steps, now_ms))
    }

    /// The owner answered on THIS device. `about` is the `attempt` that came with the number on the screen; an answer to
    /// any other number does nothing. `Some` holds what the other device may do here; [`Rights::CAREFUL`] unless the
    /// owner chose more. `None` is a no, and ends the attempt even after a yes.
    pub fn pair_answer(&mut self, about: [u8; 32], yes: Option<Rights>, now_ms: u64) -> Vec<Step> {
        let late = self.desk.tick(now_ms);
        if !late.is_empty() {
            return late;
        }
        let Stage::Showing(s) = &mut self.desk.stage else {
            return Vec::new();
        };
        if s.attempt != about {
            return Vec::new();
        }
        if yes.is_none() {
            return self.desk.end(PairEnd::No);
        }
        if s.i_said.is_some() {
            return Vec::new();
        }
        s.i_said = yes;
        let yes = PairYes { attempt: about };
        let steps = vec![Step::Send(s.peer, yes.into())];
        self.with_pair(steps, now_ms)
    }

    /// Only here does a device become paired: both sides said yes.
    fn with_pair(&mut self, mut steps: Vec<Step>, now_ms: u64) -> Vec<Step> {
        if let Stage::Showing(Showing {
            peer,
            attempt,
            card,
            i_said: Some(rights),
            they_said: true,
            ..
        }) = &self.desk.stage
        {
            let (peer, card, rights) = (*peer, card.clone(), *rights);
            self.desk.saved = Some(Saved {
                peer,
                attempt: *attempt,
                until_ms: now_ms + DESK_MS,
            });
            self.desk.leave();
            self.restore(
                peer,
                Peer {
                    name: card.name,
                    device: card.device,
                    rights,
                },
            );
            steps.push(Step::Paired(peer));
        }
        steps
    }
}
