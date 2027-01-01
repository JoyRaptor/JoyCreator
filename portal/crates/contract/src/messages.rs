//! Every message. The table at the end is the contract: number, name, lane, who may send it, size limit, fields.
//!
//! A published kind never changes its fields. To change one, add a new kind with a new number and raise the minor
//! version.

use crate::clip::NotSecret;
use crate::door::{Right, Rights};
use crate::names::{Name, RelPath};
use crate::pen::{self, Point};
use crate::wire::{Bad, Bytes, DeviceId, Field, Id, Line, List, Private, Reader};
use crate::{choice, record};

/// Bytes before every message body: kind (2), body length (4), number on its lane (8).
pub const HEAD: usize = 14;
/// The longest body any kind may ever have, unknown kinds included.
pub const BODY_MAX: usize = 70_000;
/// The most bytes of a file in one message. It is also the most an urgent message can find ahead of it.
pub const PIECE_MAX: usize = 64 * 1024;
/// The longest frame of the folder service.
pub const SYNC_MAX: usize = 60_000;
/// The most characters in one question to a phone's AI.
pub const WORDS_MAX: usize = 4000;

choice! {
    /// The four lanes, most urgent first.
    Lane {
        /// Pen, pointer, keys, and the few tiny messages that keep a connection healthy.
        Input = 0,
        /// Clipboard, what is in focus, and questions about folders.
        Talk = 1,
        /// Everything big.
        Files = 2,
        /// Pictures of a screen.
        Screen = 3,
    }
}

choice! {
    /// What a device is. A kind added later reads as Other.
    DeviceKind else Other {
        /// A Windows computer.
        Windows = 1,
        /// An Android phone or tablet.
        Android = 2,
        /// A Mac.
        Mac = 3,
        /// Anything else.
        Other = 4,
    }
}

choice! {
    /// Why a device says goodbye.
    Bye {
        /// It is going to sleep.
        Sleeping = 1,
        /// Portal is closing.
        Closing = 2,
        /// It has removed the device it is talking to.
        Removed = 3,
    }
}

choice! {
    /// Why a pairing ended without one.
    PairEnd {
        /// The owner said the numbers differ, or No.
        No = 1,
        /// Nobody answered in time.
        Late = 2,
        /// The messages did not fit together.
        Broken = 3,
        /// The two versions cannot talk: one of them needs an update.
        Version = 4,
        /// The owner left the pairing screen, or the connection ended.
        Gone = 5,
    }
}

choice! {
    /// Why a request could not be answered.
    Fail {
        /// There is nothing there.
        NotFound = 1,
        /// The owner has not allowed that place.
        NotAllowed = 2,
        /// Too much is going on; ask again later.
        Busy = 3,
        /// The disk is full.
        NoSpace = 4,
        /// It changed since it was offered or asked for.
        Changed = 5,
        /// The receiver stopped it.
        Stopped = 6,
        /// This device cannot do that at all.
        Unable = 7,
    }
}

choice! {
    /// A button of the pointer.
    Button {
        /// Left.
        Left = 1,
        /// Right.
        Right = 2,
        /// Middle.
        Middle = 3,
        /// Back.
        Back = 4,
        /// Forward.
        Forward = 5,
    }
}

choice! {
    /// Volume and playing.
    MediaKey {
        /// Play or pause.
        PlayPause = 1,
        /// Next.
        Next = 2,
        /// Previous.
        Previous = 3,
        /// Stop.
        Stop = 4,
        /// A step louder.
        Louder = 5,
        /// A step quieter.
        Quieter = 6,
        /// Sound off or on.
        Mute = 7,
    }
}

choice! {
    /// What has the keyboard, as far as typing goes. Since 1.1.
    TextField {
        /// Not a place to type.
        None = 0,
        /// A place to type.
        Text = 1,
        /// A place to type a secret.
        Password = 2,
    }
}

choice! {
    /// What the key bar asks beyond keys, clicks and text. Since 1.18.
    BarAct {
        /// One tap of a key nothing listens to, so that a lone Alt or Win opens no menu.
        Mask = 1,
        /// Type these characters as key presses.
        Chars = 2,
        /// Bring this window to the front.
        Switch = 3,
        /// Remember where this open program lies, so that it can be started later.
        Pin = 4,
        /// Go to this program's window, or start it.
        Launch = 5,
        /// Lock the computer.
        Lock = 6,
        /// Ask this of OBS.
        Obs = 7,
    }
}

choice! {
    /// What a pad asks about the brushes of the program that runs there. Since 1.25.
    BrushAct {
        /// Which there are, and then which is in use.
        All = 1,
        /// The pictures of these.
        Pictures = 2,
        /// Take this one.
        Pick = 3,
        /// Which is in use. Only in answers.
        Now = 4,
    }
}

choice! {
    /// What a pad asks of the home theater (Kodi) that runs there. Since 1.25.
    FilmAct {
        /// What runs, now and at every change, until `Cancel`.
        Watch = 1,
        /// Go to this place in it.
        Seek = 2,
        /// Play this one.
        Play = 3,
        /// Which films and shows have these words in their name.
        Find = 4,
        /// These pictures.
        Pictures = 5,
    }
}

choice! {
    /// What a press at a place of the screen would take hold of. Since 1.20.
    Hold {
        /// Nothing that moves or changes a window's size.
        None = 0,
        /// The window, to move it.
        Move = 1,
        /// Its left edge.
        Left = 2,
        /// Its right edge.
        Right = 3,
        /// Its top edge.
        Top = 4,
        /// Its bottom edge.
        Bottom = 5,
        /// A corner.
        TopLeft = 6,
        /// A corner.
        TopRight = 7,
        /// A corner.
        BottomLeft = 8,
        /// A corner.
        BottomRight = 9,
    }
}

choice! {
    /// Which of the system's own pointers shows. Since 1.20.
    PointerLook {
        /// One that a program draws itself.
        Own = 0,
        /// The arrow.
        Arrow = 1,
        /// The bar for text.
        Text = 2,
        /// The hand.
        Link = 3,
        /// Waiting, with or without the arrow.
        Busy = 4,
        /// All four ways.
        Move = 5,
        /// Left and right.
        EastWest = 6,
        /// Up and down.
        NorthSouth = 7,
        /// Upper left to lower right.
        Falling = 8,
        /// Lower left to upper right.
        Rising = 9,
        /// The cross.
        Cross = 10,
        /// Not here.
        No = 11,
    }
}

choice! {
    /// A side of a screen.
    Edge {
        /// Left.
        Left = 1,
        /// Right.
        Right = 2,
        /// Top.
        Top = 3,
        /// Bottom.
        Bottom = 4,
    }
}

choice! {
    /// What a clip is.
    ClipKind {
        /// Plain text.
        Text = 1,
        /// A picture, as PNG.
        Picture = 2,
        /// Copied files and folders.
        Files = 3,
    }
}

choice! {
    /// Which newest things.
    Shelf {
        /// Screenshots.
        Screenshots = 1,
        /// Downloads.
        Downloads = 2,
    }
}

choice! {
    /// How a live screen's pictures are packed. Since 1.2.
    VideoCodec {
        /// H.264 as Annex B, one access unit to a picture.
        H264 = 1,
    }
}

/// The longest one picture of a live screen may be.
pub const PICTURE_MAX: u32 = 8 * 1024 * 1024;
/// The most bytes of a picture in one message.
pub const SLICE_MAX: usize = 32 * 1024;

record! {
    /// One screen of a computer, in that computer's own pixels.
    ScreenShape {
        /// Its number in other messages.
        screen: u8,
        /// Left edge.
        x: i32,
        /// Top edge.
        y: i32,
        /// Width, at least 1.
        width: u32,
        /// Height, at least 1.
        height: u32,
    }
}

record! {
    /// A folder the owner has allowed.
    Root {
        /// Its number in other messages.
        root: u32,
        /// What to call it.
        name: Line<255>,
    }
}

record! {
    /// A file or folder in a list.
    Entry {
        /// Its name.
        name: Name,
        /// A folder, or a file.
        folder: bool,
        /// Bytes; 0 for a folder.
        size: u64,
        /// Last change, milliseconds since 1970 by that device's clock.
        changed_ms: u64,
    }
}

record! {
    /// One of the newest things on a device.
    Fresh {
        /// The allowed folder it is in.
        root: u32,
        /// Where in that folder.
        path: RelPath,
        /// Bytes.
        size: u64,
        /// Last change, milliseconds since 1970 by that device's clock.
        changed_ms: u64,
    }
}

record! {
    /// A file as it was when the asker last saw it.
    Seen {
        /// Bytes.
        size: u64,
        /// Last change.
        changed_ms: u64,
    }
}

record! {
    /// One line he and Joybot exchanged with the AI.
    Said {
        /// His, or else Joybot's.
        me: bool,
        /// The words.
        text: Private<8000>,
    }
}

record! {
    /// One that stays the owner's own when another goes.
    Stays {
        /// Which.
        who: DeviceId,
        /// As in `Vouch`, on the way to it, the one that stands for it last. Empty: the signer stands for it itself.
        through: List<DeviceId, 8>,
    }
}

record! {
    /// One folder that is kept the same, as the device that says it has it.
    FolderHere {
        /// Which.
        id: Id,
        /// What it is called there.
        name: Line<128>,
        /// 1 the same, 2 only receives, 3 gives, 4 a safe copy. Others: a later version's.
        how: u8,
        /// 1 all the same, 2 working, 3 waits, 4 asks its person, 5 no room, 6 paused, 7 not found, 8 something is
        /// stuck, 9 still counting. Others: a later version's.
        now: u8,
        /// Files there.
        files: u64,
        /// Bytes there.
        bytes: u64,
        /// Files still to come.
        behind: u64,
    }
}

fn ask_ok(m: &Ask) -> bool {
    let words = m.words.reveal();
    !words.is_empty() && words.chars().count() <= WORDS_MAX
}

fn folders_are_empty(list: &[Entry]) -> bool {
    list.iter().all(|e| !e.folder || e.size == 0)
}

fn clip_ok(m: &ClipOffer) -> bool {
    let files = m.files.as_slice();
    let inside = match (m.what, &m.text) {
        (ClipKind::Text, Some(t)) => {
            let t = t.reveal().as_bytes();
            t.len() as u64 == m.size && crate::digest(&[t]) == m.hash
        }
        (ClipKind::Text | ClipKind::Picture, None) => true,
        (ClipKind::Files, None) => {
            let all = files.iter().try_fold(0u64, |n, e| n.checked_add(e.size));
            all == Some(m.size) && crate::clip::files_hash(&m.origin, &m.files, m.more) == m.hash
        }
        _ => false,
    };
    inside
        && files.is_empty() == (m.what != ClipKind::Files)
        && (!m.more || !files.is_empty())
        && folders_are_empty(files)
        && !m.held_by.as_slice().is_empty()
}

/// Reading on is only possible in a file that was seen before, up to its end.
fn from_ok(from: u64, seen: &Option<Seen>) -> bool {
    from == 0 || seen.as_ref().is_some_and(|s| from <= s.size)
}

/// Who may send a kind, and when.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum Class {
    /// From a device that is not paired, and only while the owner has pairing open.
    Pairing,
    /// Between paired devices, from the first moment.
    Greeting,
    /// Between paired devices, after the greeting. Does nothing to the computer.
    Upkeep,
    /// Asks this device to do or tell something: needs that right.
    Does(Right),
    /// The same, and one of the two rights is enough.
    Either(Right, Right),
    /// Only from one of the owner's own devices: it needs every right there is.
    Own,
    /// Only as the answer to a request this device made on this connection and has not closed.
    Answer,
}

/// Far more than any screen, and far from where numbers run over.
const FAR: i32 = 1 << 20;

fn near(v: i32) -> bool {
    (-FAR..=FAR).contains(&v)
}

macro_rules! messages {
    ($(
        $(#[$m:meta])*
        $n:literal $name:ident ($lane:ident, $class:expr, $max:expr) { $($(#[$fm:meta])* $f:ident: $t:ty),* $(,)? }
        $(where $ok:expr)? ;
    )*) => {
        /// The number of a message.
        #[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Debug)]
        #[repr(u16)]
        pub enum Kind { $($(#[$m])* $name = $n),* }

        impl Kind {
            /// Every kind there is.
            pub const ALL: &'static [Kind] = &[$(Kind::$name),*];

            /// The kind with this number, if this version knows it.
            pub fn from_number(n: u16) -> Option<Kind> {
                match n { $($n => Some(Kind::$name),)* _ => None }
            }
            /// The one lane it may travel on.
            pub fn lane(self) -> Lane {
                match self { $(Kind::$name => Lane::$lane),* }
            }
            /// Who may send it.
            pub fn class(self) -> Class {
                match self { $(Kind::$name => $class),* }
            }
            /// Name and type of each field, in order. CONTRACT.md is compared with it.
            pub fn fields(self) -> &'static [(&'static str, &'static str)] {
                match self { $(Kind::$name => &[$((stringify!($f), stringify!($t))),*]),* }
            }
            /// The longest its body may be. Checked before memory is reserved.
            pub fn max_body(self) -> usize {
                match self { $(Kind::$name => $max),* }
            }
        }

        $(
            $(#[$m])*
            #[derive(Clone, PartialEq, Eq)]
            pub struct $name { $($(#[$fm])* pub $f: $t),* }

            impl From<$name> for Message {
                fn from(m: $name) -> Message { Message::$name(m) }
            }
        )*

        /// Any message.
        #[derive(Clone, PartialEq, Eq)]
        pub enum Message { $($(#[$m])* $name($name)),* }

        impl Message {
            /// Its number.
            pub fn kind(&self) -> Kind {
                match self { $(Message::$name(_) => Kind::$name),* }
            }

            /// Its body as bytes, or why it breaks the contract.
            pub fn encode(&self) -> Result<Vec<u8>, Bad> {
                self.check()?;
                let mut out = Vec::new();
                match self {
                    $(Message::$name(m) => { let _ = m; $(m.$f.put(&mut out);)* })*
                }
                if out.len() > self.kind().max_body() { Err(Bad::TooLong) } else { Ok(out) }
            }

            /// A body back into a message. Every limit is checked and nothing may be left over.
            pub fn decode(kind: Kind, body: &[u8]) -> Result<Message, Bad> {
                if body.len() > kind.max_body() { return Err(Bad::TooLong); }
                let mut r = Reader::new(body);
                let m = match kind {
                    $(Kind::$name => Message::$name($name { $($f: Field::take(&mut r)?),* })),*
                };
                r.end()?;
                m.check()?;
                Ok(m)
            }

            fn check(&self) -> Result<(), Bad> {
                let ok = match self {
                    $(Message::$name(m) => { let _ = m; true $(&& { let f: fn(&$name) -> bool = $ok; f(m) })? }),*
                };
                if ok { Ok(()) } else { Err(Bad::Value) }
            }
        }
    };
}

/// Prints the name only. What a message holds may be private, so it can never slip into a log this way.
impl std::fmt::Debug for Message {
    fn fmt(&self, f: &mut std::fmt::Formatter) -> std::fmt::Result {
        write!(f, "{:?}", self.kind())
    }
}

use Class::{Answer, Does, Either, Greeting, Own, Pairing, Upkeep};

messages! {
    // ---- 0x0001-0x000F: the connection itself ----

    /// The first message each way between paired devices. Its layout never changes, in any version.
    0x0001 Hello (Input, Greeting, 128) {
        /// "JOYP".
        mark: [u8; 4],
        /// The version it speaks.
        major: u16,
        /// The version it speaks.
        minor: u16,
        /// What it is.
        device: DeviceKind,
        /// What its owner calls it.
        name: Line<64>,
    } where |m| m.mark == *b"JOYP";

    /// "I heard your Hello." Nothing else may be sent before this has come back. Its layout never changes.
    0x0002 HelloBack (Input, Greeting, 8) {
        /// The version both now speak.
        major: u16,
        /// The version both now speak.
        minor: u16,
        /// What the receiver of this message may do on the sender's device.
        you_may: Rights,
    };

    /// Are you there?
    0x0003 Ping (Input, Upkeep, 8) {
        /// Comes back in the Pong.
        token: u64,
    };

    /// Yes.
    0x0004 Pong (Input, Upkeep, 8) {
        /// From the Ping.
        token: u64,
    };

    /// Goodbye, and why.
    0x0005 Going (Input, Upkeep, 1) {
        /// Why.
        why: Bye,
    };

    /// "I do not know that kind of message." The connection goes on.
    0x0006 NotUnderstood (Input, Upkeep, 10) {
        /// The kind's number.
        kind: u16,
        /// Its number on its lane.
        number: u64,
    };

    /// "I know it and did not do it." The connection goes on.
    0x0007 Refused (Input, Upkeep, 11) {
        /// The kind's number.
        kind: u16,
        /// Its number on its lane.
        number: u64,
        /// Why.
        why: crate::door::Refusal,
    };

    /// The owner changed what the receiver of this message may do.
    0x0008 YouMay (Input, Upkeep, 4) {
        /// Everything it may do now.
        rights: Rights,
    };

    /// The end of a request without a result.
    0x0009 Failed (Talk, Answer, 17) {
        /// The request.
        req: Id,
        /// Why.
        why: Fail,
    };

    /// The asker no longer wants the answer, or the sender stops a transfer.
    0x000A Cancel (Talk, Upkeep, 16) {
        /// The request.
        req: Id,
    };

    /// "You greeted me, but you are not in my list." Sent to nobody but a device that said `Hello`, once; then the
    /// connection ends. Whoever hears it tells the owner and offers to pair again, and changes nothing by itself.
    0x000B NotPaired (Input, Greeting, 0) {};

    /// Since 1.9. I am resting (in a pocket, to spare the battery), or no longer. While either side rests and nothing is
    /// held down, neither pings and silence ends nothing: the transport says when the connection is gone.
    0x000C Rest (Input, Upkeep, 1) {
        /// Resting from now on.
        on: bool,
    };

    // ---- 0x0010-0x001F: pairing. 0x0018-0x001F are kept for carrying over Joy Creator's pairing ----

    /// "I would like to pair." Carries a fingerprint of the asker's random word, not the word.
    0x0010 PairAsk (Input, Pairing, 128) {
        /// The version it speaks.
        major: u16,
        /// The version it speaks.
        minor: u16,
        /// What it is.
        device: DeviceKind,
        /// What its owner calls it.
        name: Line<64>,
        /// See `pairing::commit`.
        commit: [u8; 32],
    };

    /// The asked device's name and random word.
    0x0011 PairWord (Input, Pairing, 128) {
        /// The version it speaks.
        major: u16,
        /// The version it speaks.
        minor: u16,
        /// What it is.
        device: DeviceKind,
        /// What its owner calls it.
        name: Line<64>,
        /// 32 random bytes.
        word: [u8; 32],
    };

    /// The asker's random word, now that it can no longer be chosen to fit.
    0x0012 PairShow (Input, Pairing, 32) {
        /// 32 random bytes.
        word: [u8; 32],
    };

    /// The owner said on this device that the numbers are the same.
    0x0013 PairYes (Input, Pairing, 32) {
        /// Which numbers: see `pairing::attempt`.
        attempt: [u8; 32],
    };

    /// No pairing.
    0x0014 PairNo (Input, Pairing, 1) {
        /// Why.
        why: PairEnd,
    };

    // ---- 0x0100-0x013F: pointer, keys, playing ----

    /// Move the pointer by this much, in 1/256 of a pixel.
    0x0100 PointerMove (Input, Does(Right::Control), 8) {
        /// To the right.
        dx: i32,
        /// Down.
        dy: i32,
    } where |m| near(m.dx) && near(m.dy);

    /// Put the pointer somewhere on a screen.
    0x0101 PointerTo (Input, Does(Right::Control), 9) {
        /// Which screen.
        screen: u8,
        /// 0 is the left edge, the largest number the right.
        x: u32,
        /// 0 is the top edge, the largest number the bottom.
        y: u32,
    };

    /// Press or let go of a pointer button.
    0x0102 PointerButton (Input, Does(Right::Control), 2) {
        /// Which.
        button: Button,
        /// Down, or up.
        down: bool,
    };

    /// Turn the wheel. 120 is one notch; smaller steps are smooth scrolling.
    0x0103 Scroll (Input, Does(Right::Control), 8) {
        /// Above 0 shows what is further to the right.
        dx: i32,
        /// Above 0 is the wheel turned away from the person: it shows what is further up.
        dy: i32,
    } where |m| near(m.dx) && near(m.dy);

    /// Press or let go of a key, by its place on the keyboard (USB HID usage page 7).
    0x0104 Key (Input, Does(Right::Control), 3) {
        /// USB usage number, 0x04 to 0xE7.
        usage: u16,
        /// Down, or up.
        down: bool,
    } where |m| (0x04..=0xE7).contains(&m.usage);

    /// Type this text, whatever keyboard the computer has.
    0x0105 Type (Input, Does(Right::Control), 4100) {
        /// The text. Never logged.
        text: Private<4096>,
    };

    /// Let go of every key, button and pen this device holds down.
    0x0106 LetGo (Input, Does(Right::Control), 0) {};

    /// Volume and playing.
    0x0107 Media (Input, Does(Right::Media), 1) {
        /// Which.
        key: MediaKey,
    };

    /// Set the volume.
    0x0108 Volume (Input, Does(Right::Media), 2) {
        /// 0 is silent, 1000 is full.
        level: u16,
    } where |m| m.level <= 1000;

    /// "You were silent, so I let go of everything you held here." Press again what is still held, and begin a new pen
    /// stream if the present one is the one named here.
    0x0109 HaveLetGo (Input, Upkeep, 5) {
        /// The pen stream that was ended, if there was one.
        stream: Option<u32>,
    };

    /// Where the pointer has got to, made to be lost: the newest one says it all.
    0x010A PointerTrack (Input, Does(Right::Control), 18) {
        /// Goes up with each one. The receiver ignores a number it has passed.
        seq: u32,
        /// How many of those sent on the stream came before clicks and keys, this one included.
        mark: u32,
        /// Sent on the stream. One that is not is ignored while its mark is ahead of the stream's.
        stays: bool,
        /// Which screen `x` and `y` are a place on, as in `PointerTo`; 255: they are not a place but the movement so
        /// far on this connection, in 1/256 of a pixel, wrapping around.
        screen: u8,
        /// Across.
        x: u32,
        /// Down.
        y: u32,
    };

    /// While `on`: something is half done there by keys (a scrub), and if this device is lost, press Escape. Since 1.15.
    0x010B IfLost (Input, Does(Right::Control), 1) {
        /// Armed or not.
        on: bool,
    };

    /// Something of the key bar, in order with keys, clicks and text. CONTRACT.md, "The key bar". Since 1.18.
    0x010C Bar (Input, Does(Right::Control), 4100) {
        /// What to do.
        act: BarAct,
        /// The characters, the window, the program or the request; empty for the others. Never logged.
        what: Private<4096>,
    } where |m| m.what.reveal().is_empty() == matches!(m.act, BarAct::Mask | BarAct::Lock);

    // ---- 0x0140-0x017F: pen ----

    /// Pen points, on the glass or hovering, in order.
    0x0140 Pen (Input, Does(Right::Pen), 1400) {
        /// Goes up each time the pen comes into range.
        stream: u32,
        /// The number of the first point here. The first point of a stream is 0.
        first: u64,
        /// Which screen.
        screen: u8,
        /// 1 to 64 points.
        points: List<Point, 64>,
    } where pen::points_ok;

    /// The pen went out of range.
    0x0141 PenGone (Input, Does(Right::Pen), 12) {
        /// The stream that ends.
        stream: u32,
        /// How many points it had.
        points: u64,
    };

    // ---- 0x0180-0x01BF: edge hopping ----

    /// The pointer comes onto your screen over this edge. What it does then comes as ordinary pointer and key messages.
    0x0180 HopIn (Input, Does(Right::Control), 18) {
        /// Names this visit.
        req: Id,
        /// The edge it comes in by.
        edge: Edge,
        /// Which screen.
        screen: u8,
    };

    /// The visiting pointer went off an edge: take it back.
    0x0181 HopOut (Input, Answer, 21) {
        /// The visit.
        req: Id,
        /// The edge it left by.
        edge: Edge,
        /// Where along that edge: 0 is left or top.
        along: u32,
    };

    /// The visit is over from the visitor's side.
    0x0182 HopEnd (Input, Does(Right::Control), 16) {
        /// The visit.
        req: Id,
    };

    // ---- 0x0200-0x023F: screens and focus ----

    /// How are your screens arranged?
    0x0200 ScreensAsk (Talk, Either(Right::Control, Right::Pen), 16) {
        /// Names the request.
        req: Id,
    };

    /// All screens.
    0x0201 Screens (Talk, Answer, 512) {
        /// The request.
        req: Id,
        /// 1 to 16 screens.
        screens: List<ScreenShape, 16>,
    } where |m| !m.screens.as_slice().is_empty() && m.screens.as_slice().iter().all(|s| s.width > 0 && s.height > 0);

    /// Tell me which program is in front, now and at each change, until I cancel.
    0x0202 FocusWatch (Talk, Does(Right::Focus), 16) {
        /// Names the request.
        req: Id,
    };

    /// The program in front.
    0x0203 FocusNow (Talk, Answer, 600) {
        /// The request.
        req: Id,
        /// The program's file name, such as "krita.exe".
        program: Line<128>,
        /// The window's title. Private: never logged.
        title: Line<256>,
        /// Whether it fills the screen.
        full_screen: bool,
    };

    /// Since 1.1. What has the keyboard, now and at each change: an answer to `FocusWatch`. Never what is in it.
    0x0204 FieldNow (Talk, Answer, 32) {
        /// The request.
        req: Id,
        /// What kind of place.
        field: TextField,
        /// Goes up at every move of the focus and every click or key made at the computer itself.
        seq: u64,
    };

    /// Since 1.3. Tell me what plays there, now and at each change, until I cancel.
    0x0205 MediaWatch (Talk, Does(Right::Media), 16) {
        /// Names the request.
        req: Id,
    };

    /// Since 1.3. What plays. Private: never logged.
    0x0206 MediaNow (Talk, Answer, 540) {
        /// The request.
        req: Id,
        /// Empty when nothing plays.
        title: Line<256>,
        /// Empty when unknown.
        artist: Line<128>,
        /// Playing, not paused.
        playing: bool,
        /// 0 to 100; 255 when unknown.
        volume: u8,
        /// How far into it, in milliseconds.
        position_ms: u32,
        /// How long it is; 0 when unknown.
        length_ms: u32,
    } where |m| m.volume <= 100 || m.volume == 255;

    /// Since 1.5. Show me your wallpaper, now and at each change, until I cancel. Only an own device may.
    0x0207 WallWatch (Talk, Does(Right::Screen), 16) {
        /// Names the request.
        req: Id,
    };

    /// Since 1.5. A small picture of the wallpaper or home screen. Empty: there is none to show.
    0x0208 WallNow (Talk, Answer, 65556) {
        /// The request.
        req: Id,
        /// A JPEG.
        jpeg: Bytes<65536>,
    };

    /// Since 1.6. Tell me of new messages you get, until I cancel. Only an own device may.
    0x0209 TextsWatch (Talk, Does(Right::Screen), 16) {
        /// Names the request.
        req: Id,
    };

    /// Since 1.6. A message that just arrived there, from an app its owner chose. Private: never logged or stored.
    0x020A TextNotice (Talk, Answer, 4900) {
        /// The request.
        req: Id,
        /// Names it, for a reply.
        notice: u32,
        /// The app's name.
        app: Line<128>,
        /// Who it is from.
        who: Private<256>,
        /// What it says.
        text: Private<4096>,
        /// Whether it can be answered.
        can_reply: bool,
    };

    /// Since 1.6. Answer that message with these words.
    0x020B TextReply (Talk, Does(Right::Screen), 4120) {
        /// Names this request.
        req: Id,
        /// The message answered.
        notice: u32,
        /// The words. Private.
        text: Private<4096>,
    };

    /// Since 1.6. Whether the answer was handed to the app there.
    0x020C TextReplied (Talk, Answer, 17) {
        /// The request.
        req: Id,
        /// It was.
        ok: bool,
    };

    /// Since 1.7. Tell me whether you are plugged in and how full your battery is, now and as it changes, until I
    /// cancel. Only an own device may.
    0x020D PowerWatch (Talk, Does(Right::Screen), 16) {
        /// Names the request.
        req: Id,
    };

    /// Since 1.7. How this device is powered.
    0x020E PowerNow (Talk, Answer, 18) {
        /// The request.
        req: Id,
        /// Mains or charger.
        plugged: bool,
        /// Percent of the battery, 0 to 100; 255 without a battery, or not known.
        charge: u8,
    } where |m| m.charge <= 100 || m.charge == 255;

    /// Since 1.8. Where I can be reached now. Only to an own device, at each connection and at each change.
    0x020F Whereabouts (Talk, Does(Right::Screen), 1100) {
        /// My present relay's address; empty when none.
        relay: Line<256>,
        /// My direct addresses, as "address:port".
        addrs: List<Line<64>, 12>,
    };

    /// How one control pad is on an own device. The record is JSON; CONTRACT.md, "Pads".
    0x0210 PadIs (Talk, Does(Right::Screen), 16_400) {
        /// The pad.
        pad: Id,
        /// Version, who made it, deleted, what it came from, and the pad.
        record: Private<16_384>,
    };

    /// The same as `PadIs`, for a pad whose record is too large for it. Since 1.25.
    0x0221 PadWhole (Talk, Does(Right::Screen), 64_100) {
        /// The pad.
        pad: Id,
        /// As in `PadIs`.
        record: Private<64_000>,
    };

    /// Which programs have a window open there?
    0x0211 AppsAsk (Talk, Does(Right::Screen), 16) {
        /// Names this request.
        req: Id,
    };

    /// The programs, as JSON; CONTRACT.md, "Programs".
    0x0212 Apps (Talk, Answer, 64_100) {
        /// The request.
        req: Id,
        /// A list of programs.
        list: Private<64_000>,
    };

    /// Take one key press in your own window, for a button labelled so. CONTRACT.md, "Teaching a button".
    0x0213 KeyListen (Talk, Does(Right::Control), 256) {
        /// Names this request.
        req: Id,
        /// What the press is for.
        label: Line<64>,
    };

    /// Listen no longer.
    0x0214 KeyListenStop (Talk, Does(Right::Control), 16) {
        /// The request.
        req: Id,
    };

    /// The press, as `ctrl+j`, or `none`.
    0x0215 KeyHeard (Talk, Answer, 256) {
        /// The request.
        req: Id,
        /// Key names joined by `+`.
        keys: Line<64>,
    };

    /// Another device of the owner's, for a device that does not know it yet. CONTRACT.md, "Introducing". Since 1.16.
    0x0216 Introduce (Talk, Does(Right::Control), 1500) {
        /// Its key.
        who: DeviceId,
        /// What it calls itself.
        name: Line<64>,
        /// What it is.
        device: DeviceKind,
        /// Its relay's address; empty when none.
        relay: Line<256>,
        /// Its direct addresses, as "address:port".
        addrs: List<Line<64>, 12>,
    };

    /// The owner removed this key; remove it too.
    0x0217 ForgetKey (Talk, Does(Right::Control), 40) {
        /// The key.
        who: DeviceId,
        /// How long ago, in milliseconds.
        age_ms: u64,
    };

    /// Tell me which window is in front and which are open, now and at each change, until I cancel. Only an own device
    /// may. Since 1.18.
    0x0218 BarWatch (Talk, Does(Right::Control), 16) {
        /// Names the request.
        req: Id,
    };

    /// The windows, as JSON; CONTRACT.md, "The key bar". Private: never logged.
    0x0219 BarNow (Talk, Answer, 64_100) {
        /// The request.
        req: Id,
        /// The one in front, and all.
        now: Private<64_000>,
    };

    /// The picture of a program in that list, once for each watch.
    0x021A BarIcon (Talk, Answer, 33_000) {
        /// The request.
        req: Id,
        /// The program.
        app: Line<128>,
        /// A PNG.
        png: Bytes<32768>,
    };

    /// Something the key bar asked for could not be done.
    0x021B BarSaid (Talk, Answer, 300) {
        /// The request.
        req: Id,
        /// What was asked.
        act: BarAct,
        /// Why not, in plain words.
        error: Line<256>,
    };

    /// A pad's row of brushes (ZBrush). Only an own device may. Since 1.25.
    0x0222 BrushAsk (Talk, Does(Right::Control), 8_300) {
        /// Names the request.
        req: Id,
        /// What is asked.
        act: BrushAct,
        /// A JSON list of brushes, as they were named in the answer to `All`.
        which: Private<8192>,
    } where |m| m.act != BrushAct::Now;

    /// The answer, as JSON; CONTRACT.md, "Brushes". Private: a brush may be named after anything.
    0x0223 BrushSaid (Talk, Answer, 64_100) {
        /// The request.
        req: Id,
        /// `All`: the list, and more comes. `Pictures`: all were sent. `Now`: the one in use.
        act: BrushAct,
        /// What there is to say.
        said: Private<64_000>,
    };

    /// The picture of one.
    0x0224 BrushPicture (Talk, Answer, 33_300) {
        /// The request.
        req: Id,
        /// The brush.
        which: Private<256>,
        /// A PNG; empty when it has none.
        png: Bytes<32768>,
    };

    /// Look for something on a site, on that computer. Since 1.25.
    0x0225 WebFind (Talk, Does(Right::Control), 600) {
        /// Names the request.
        req: Id,
        /// Which site, by the name the computer knows it by; never an address.
        site: Line<32>,
        /// What to look for.
        words: Private<400>,
    };

    /// How that went.
    0x0226 WebFound (Talk, Answer, 300) {
        /// The request.
        req: Id,
        /// In the window that showed the site; else one was opened.
        here: bool,
        /// Why not, in plain words; empty when it went well.
        error: Line<256>,
    };

    /// A pad's home theater (Kodi). Since 1.25.
    0x0227 FilmAsk (Talk, Does(Right::Control), 4_200) {
        /// Names the request.
        req: Id,
        /// What is asked.
        act: FilmAct,
        /// For `Seek`: milliseconds from the beginning. Else 0.
        at_ms: u32,
        /// `Play`: an id from an answer. `Find`: the words, maybe none. `Pictures`: a JSON list of names from answers.
        what: Private<4096>,
    } where |m| m.act == FilmAct::Seek || m.at_ms == 0;

    /// The answer, as JSON; CONTRACT.md, "Films".
    0x0228 FilmSaid (Talk, Answer, 64_100) {
        /// The request.
        req: Id,
        /// What was asked; `Watch` goes on. Never `Pictures`: those answer themselves.
        act: FilmAct,
        /// What there is to say.
        said: Private<64_000>,
    } where |m| m.act != FilmAct::Pictures;

    /// A piece of a picture.
    0x0229 FilmPicture (Files, Answer, 60_100) {
        /// The request.
        req: Id,
        /// Its name.
        name: Line<32>,
        /// How many pictures of this request come after this one.
        left: u8,
        /// The last piece of this picture.
        end: bool,
        /// A JPEG or PNG, piece after piece; nothing at all when there is none.
        bytes: Bytes<60_000>,
    };

    /// Which app on which machine I am, for the device that hears it alone: the same again after a reinstall, when my
    /// key is a new one. CONTRACT.md, "Installed again". Since 1.22.
    0x021C MachineMark (Talk, Own, 32) {
        /// Made for the receiver: no two devices are told the same.
        mark: [u8; 32],
    } where |m| m.mark != [0; 32];

    /// What the owner last said of this key: a guest from now on, or their own again. Since 1.22.
    0x021D Standing (Talk, Own, 41) {
        /// The key.
        who: DeviceId,
        /// Yes: own again. No: a guest.
        own: bool,
        /// How long ago, in milliseconds.
        age_ms: u64,
    };

    /// `by` was paired with `who` by hand and holds it as the owner's own. Signed by `by`, so that anyone may pass it on
    /// and nobody can change it. CONTRACT.md, "Introducing". Since 1.22.
    0x021E Vouch (Talk, Own, 1800) {
        /// Who says it.
        by: DeviceId,
        /// Of whom.
        who: DeviceId,
        /// When, on the clock of `by`, in milliseconds since 1970. Of two, the later counts.
        at_ms: u64,
        /// What it calls itself.
        name: Line<64>,
        /// What it is. Not signed: a later version may know kinds that this one reads as `Other`.
        device: DeviceKind,
        /// It counts only while all of these are the owner's own too.
        through: List<DeviceId, 8>,
        /// Ed25519, by the key `by`.
        signature: Box<[u8; 64]>,
        /// Its relay's address as the sender knows it; empty when none. Not signed.
        relay: Line<256>,
        /// Where the sender last saw it. Not signed.
        addrs: List<Line<64>, 12>,
    } where |m| m.by != m.who;

    /// This key is gone everywhere: removed by the owner, or its app was installed again. Since 1.22, instead of
    /// `ForgetKey`.
    0x021F Gone (Talk, Own, 49) {
        /// The key.
        who: DeviceId,
        /// How long ago, in milliseconds.
        age_ms: u64,
        /// The latest `at_ms` said of it that whoever removed it knew: only a later one brings it back.
        seen_ms: u64,
        /// Its app was installed again. What it brought stays.
        again: bool,
    };

    /// This key is gone everywhere, or a guest from now on, and who said so first. Between two that both know it, instead
    /// of `Gone` and of `Standing` with `own` no. CONTRACT.md, "What stays when one goes". Since 1.23.
    0x0220 Parted (Talk, Own, 9_500) {
        /// Who said it first.
        by: DeviceId,
        /// The key.
        who: DeviceId,
        /// When, on the clock of `by`, in milliseconds since 1970.
        at_ms: u64,
        /// A guest from now on, or else gone.
        guest: bool,
        /// As in `Gone`. Not signed.
        again: bool,
        /// All that stay with `by`. Empty: nothing is said about that.
        stays: List<Stays, 32>,
        /// Ed25519, by the key `by`. All zeros: not signed, and then nothing may be said of who stays.
        signature: Box<[u8; 64]>,
        /// As in `Gone`. Not signed.
        seen_ms: u64,
        /// How long ago it was said, in milliseconds. Not signed.
        age_ms: u64,
        /// How long ago the first who had it from `by` itself did. Not signed.
        told_ms: u64,
    } where |m| m.by != m.who && (m.stays.as_slice().is_empty() || *m.signature != [0; 64]);

    // ---- 0x0240-0x027F: omniclip ----

    /// Something was copied. The same clip may be offered again when more is known.
    0x0240 ClipOffer (Talk, Does(Right::ClipGive), 37_000) {
        /// Names this copy, on every device.
        clip: Id,
        /// The device it was copied on, as the sender knows it.
        origin: DeviceId,
        /// How long ago it was copied, in milliseconds, when this was sent. So no two clocks need to agree.
        age_ms: u64,
        /// What it is.
        what: ClipKind,
        /// Its whole size in bytes. For files: of those listed here, added up.
        size: u64,
        /// SHA-256 of it: the same content is shown once. For files see `clip::files_hash`.
        hash: [u8; 32],
        /// The devices that hold all of it.
        held_by: List<DeviceId, 32>,
        /// The text itself, when it is text of at most 16 KiB. Otherwise fetched on paste.
        text: Option<Private<16384>>,
        /// What was copied, when it is files and folders: the first 128 things, not what is inside the folders.
        files: List<Entry, 128>,
        /// Whether more than these were copied. `ClipFolder` lists them all.
        more: bool,
        /// Takes no bytes: see `clip::NotSecret`.
        checked: NotSecret,
    } where clip_ok;

    /// These devices hold the clip now.
    0x0241 ClipHeld (Talk, Does(Right::ClipGive), 1100) {
        /// The clip.
        clip: Id,
        /// All of them.
        held_by: List<DeviceId, 32>,
    };

    /// The owner removed a clip from the list.
    0x0242 ClipForget (Talk, Does(Right::ClipGive), 16) {
        /// The clip.
        clip: Id,
    };

    /// Send me the whole clip, or one file of it. Answered with `Piece`s.
    0x0243 ClipWant (Talk, Does(Right::ClipTake), 1200) {
        /// Names the request.
        req: Id,
        /// The clip.
        clip: Id,
        /// Which file, beginning with a name that was copied. Empty for text and pictures.
        path: RelPath,
        /// Where to begin: more than 0 to carry on after a cut.
        from: u64,
        /// The file as the asker saw it. If it is different now, the answer is `Failed` (changed).
        seen: Option<Seen>,
    } where |m| if m.path.names().is_empty() { m.seen.is_none() } else { from_ok(m.from, &m.seen) };

    /// What is in this folder of a clip? Answered with `Folder`.
    0x0244 ClipFolder (Talk, Does(Right::ClipTake), 1200) {
        /// Names the request.
        req: Id,
        /// The clip.
        clip: Id,
        /// Which folder, beginning with a name that was copied. Empty lists the copied things themselves.
        path: RelPath,
        /// How many entries to skip: for the next page.
        skip: u32,
    };

    /// Since 1.3. Put this clip on your clipboard now: the owner asked from the sender.
    0x0245 ClipPaste (Talk, Does(Right::ClipGive), 48) {
        /// The clip.
        clip: Id,
        /// SHA-256 of its content: the receiver may hold the same under another number.
        hash: [u8; 32],
    };

    // ---- 0x0280-0x02BF: browsing, read only ----

    /// Which folders may I see?
    0x0280 RootsAsk (Talk, Does(Right::Browse), 16) {
        /// Names the request.
        req: Id,
    };

    /// The folders the owner allowed.
    0x0281 Roots (Talk, Answer, 20_000) {
        /// The request.
        req: Id,
        /// The folders.
        roots: List<Root, 64>,
    };

    /// What is in this folder?
    0x0282 FolderAsk (Talk, Does(Right::Browse), 1200) {
        /// Names the request.
        req: Id,
        /// Below which allowed folder.
        root: u32,
        /// Which folder.
        path: RelPath,
        /// How many entries to skip: for the next page.
        skip: u32,
    };

    /// A page of a folder.
    0x0283 Folder (Talk, Answer, 40_000) {
        /// The request.
        req: Id,
        /// Up to 128 entries.
        entries: List<Entry, 128>,
        /// Whether there are more after these.
        more: bool,
        /// How many were left out because their names are not safe on every system.
        left_out: u32,
    } where |m| folders_are_empty(m.entries.as_slice());

    /// The newest things.
    0x0284 FreshAsk (Talk, Does(Right::Browse), 17) {
        /// Names the request.
        req: Id,
        /// Which.
        shelf: Shelf,
    };

    /// The newest things, newest first.
    0x0285 FreshList (Talk, Answer, 40_000) {
        /// The request.
        req: Id,
        /// Up to 32.
        items: List<Fresh, 32>,
    };

    /// A small picture of a file. Answered with `Piece`s of a JPEG.
    0x0286 SmallPicture (Talk, Does(Right::Browse), 1200) {
        /// Names the request.
        req: Id,
        /// Below which allowed folder.
        root: u32,
        /// Which file.
        path: RelPath,
        /// The longest side, 16 to 1024 pixels.
        side: u16,
    } where |m| (16..=1024).contains(&m.side) && !m.path.names().is_empty();

    /// A file, or its end. Answered with `Piece`s.
    0x0287 ReadFile (Talk, Does(Right::Browse), 1200) {
        /// Names the request.
        req: Id,
        /// Below which allowed folder.
        root: u32,
        /// Which file.
        path: RelPath,
        /// Where to begin: more than 0 to carry on after a cut.
        from: u64,
        /// The file as the asker saw it. If it is different now, the answer is `Failed` (changed).
        seen: Option<Seen>,
    } where |m| !m.path.names().is_empty() && from_ok(m.from, &m.seen);

    // ---- 0x0300-0x033F: files ----

    /// I am sending you this. Again with the same `req` after a cut: the transfer carries on.
    0x0300 FileOffer (Files, Does(Right::SendFiles), 400) {
        /// Names the transfer, for as long as it lasts, over any number of connections.
        req: Id,
        /// The file, or the folder that holds everything in it.
        name: Name,
        /// How many files and folders follow, 1 to 1,000,000.
        items: u32,
        /// All bytes together.
        bytes: u64,
    } where |m| (1..=1_000_000).contains(&m.items);

    /// The next file or folder of a transfer.
    0x0301 FileStart (Files, Does(Right::SendFiles), 1200) {
        /// The transfer.
        req: Id,
        /// Counts from 0.
        item: u32,
        /// Its place, beginning with the offered name.
        path: RelPath,
        /// A folder: nothing follows for it.
        folder: bool,
        /// Its bytes; 0 for a folder.
        size: u64,
        /// Last change, milliseconds since 1970. With `size` it shows whether the file changed after a cut.
        changed_ms: u64,
    } where |m| !m.path.names().is_empty() && !(m.folder && m.size != 0);

    /// The receiver has this much of it already: go on from there.
    0x0302 FileFrom (Files, Answer, 28) {
        /// The transfer.
        req: Id,
        /// The item.
        item: u32,
        /// Bytes safely on disk.
        have: u64,
    };

    /// Bytes of a file, following exactly on the ones before.
    0x0303 FileData (Files, Does(Right::SendFiles), PIECE_MAX + 32) {
        /// The transfer.
        req: Id,
        /// The item.
        item: u32,
        /// Where these bytes belong.
        at: u64,
        /// 1 to 65,536 bytes.
        bytes: Bytes<PIECE_MAX>,
    } where |m| !m.bytes.as_slice().is_empty() && m.at.checked_add(m.bytes.as_slice().len() as u64).is_some();

    /// All bytes of an item are sent.
    0x0304 FileEnd (Files, Does(Right::SendFiles), 52) {
        /// The transfer.
        req: Id,
        /// The item.
        item: u32,
        /// SHA-256 of the whole file.
        hash: [u8; 32],
    };

    /// The receiver has the whole item, or the fingerprint was wrong and it must come again from the start.
    0x0305 FileKept (Files, Answer, 21) {
        /// The transfer.
        req: Id,
        /// The item.
        item: u32,
        /// Kept, or send it again.
        ok: bool,
    };

    /// Everything arrived and is in place. Ends the transfer.
    0x0306 FileDone (Files, Answer, 16) {
        /// The transfer.
        req: Id,
    };

    /// Bytes that answer `ClipWant`, `SmallPicture` or `ReadFile`.
    0x0307 Piece (Files, Answer, PIECE_MAX + 48) {
        /// The request.
        req: Id,
        /// The whole size.
        size: u64,
        /// Last change of the file, or of the file a small picture was made from. 0 for text and pictures of a clip.
        changed_ms: u64,
        /// Where these bytes belong.
        at: u64,
        /// Up to 65,536 bytes.
        bytes: Bytes<PIECE_MAX>,
        /// Nothing follows. Ends the request.
        last: bool,
    } where |m| m.at.checked_add(m.bytes.as_slice().len() as u64).is_some_and(|end| end <= m.size && (!m.last || end == m.size));

    /// Since 1.4. A file is being dragged to this place on your screen: which folder is there?
    0x0308 DropAsk (Talk, Does(Right::SendFiles), 25) {
        /// Names the drop.
        req: Id,
        /// Which screen.
        screen: u8,
        /// The place, as `PointerTo` says it.
        x: u32,
        /// The place, down.
        y: u32,
    };

    /// Since 1.4. The folder there.
    0x0309 DropAt (Talk, Answer, 280) {
        /// The drop.
        req: Id,
        /// False when not certain: then nothing is to be sent there.
        sure: bool,
        /// The folder's name, to show. Empty when not sure.
        name: Line<256>,
    };

    /// Since 1.4. This transfer, once it has arrived, belongs in the folder of that drop.
    0x030A DropInto (Talk, Does(Right::SendFiles), 32) {
        /// The drop.
        drop: Id,
        /// The transfer (its `FileOffer`'s `req`).
        job: Id,
    };

    // ---- 0x0400-0x04FF: the live screen ----

    /// "Show me that screen." The answers go on until `Cancel` or `Failed`. Since 1.2.
    0x0400 WatchAsk (Talk, Does(Right::Screen), 22) {
        /// The request.
        req: Id,
        /// Which screen, as in `Screens`.
        screen: u8,
        /// The widest picture wanted. The height follows the screen's shape.
        max_width: u32,
        /// The most pictures a second wanted.
        max_fps: u8,
    } where |m| m.max_width >= 64 && (1..=120).contains(&m.max_fps);

    /// The pictures that follow are like this. Sent first, and again when the size changes. Since 1.2.
    0x0401 Watching (Screen, Answer, 1100) {
        /// The request.
        req: Id,
        /// Which screen.
        screen: u8,
        /// How the pictures are packed.
        codec: VideoCodec,
        /// Picture width.
        width: u32,
        /// Picture height.
        height: u32,
        /// What a decoder needs before the first picture: for H.264 the parameter sets. May be empty.
        config: Bytes<1024>,
    } where |m| m.width > 0 && m.height > 0;

    /// A slice of one picture. Since 1.2.
    0x0402 Picture (Screen, Answer, 32809) {
        /// The request.
        req: Id,
        /// The picture's number, rising.
        seq: u32,
        /// When it was on the screen, microseconds by the sender's clock.
        time_us: u64,
        /// A decoder may start here.
        key: bool,
        /// The whole picture's length.
        size: u32,
        /// Where this slice begins.
        at: u32,
        /// The bytes.
        bytes: Bytes<32768>,
    } where |m| {
        let n = m.bytes.as_slice().len() as u64;
        n > 0 && m.size <= PICTURE_MAX && u64::from(m.at) + n <= u64::from(m.size)
    };

    /// "That picture is here, whole." The sender judges the link by it. Since 1.2.
    0x0403 PictureGot (Input, Does(Right::Screen), 20) {
        /// The watch.
        req: Id,
        /// The picture.
        seq: u32,
    };

    /// "I cannot go on from what I have: send a picture a decoder may start from." Since 1.2.
    0x0404 KeyAsk (Input, Does(Right::Screen), 16) {
        /// The watch.
        req: Id,
    };

    /// What the watcher wishes of the far computer. Since 1.2.
    0x0405 WatchWishes (Talk, Does(Right::Screen), 18) {
        /// The watch.
        req: Id,
        /// Cover the screen there while we watch. Someone sitting there always has a way out.
        hide: bool,
        /// Lock that computer when the watch ends.
        lock_after: bool,
    };

    /// Where the pointer is on the watched screen. It is not in the pictures. Since 1.2.
    0x0406 PointerAt (Input, Answer, 25) {
        /// The watch.
        req: Id,
        /// As in `PointerTo`.
        x: u32,
        /// As in `PointerTo`.
        y: u32,
        /// Whether it shows.
        visible: bool,
    };

    /// What the pointer looks like now. Since 1.2.
    0x0407 PointerShape (Talk, Answer, 65564) {
        /// The watch.
        req: Id,
        /// Pixels.
        width: u16,
        /// Pixels.
        height: u16,
        /// The point that does the pointing.
        hot_x: u16,
        /// The point that does the pointing.
        hot_y: u16,
        /// Row by row, red, green, blue, how solid.
        rgba: Bytes<65536>,
    } where |m| m.width > 0 && m.height > 0
        && u64::from(m.width) * u64::from(m.height) * 4 == m.rgba.as_slice().len() as u64;

    /// What would a press at this place take hold of? Nothing is moved or pressed. Since 1.20.
    0x0408 Feel (Talk, Does(Right::Control), 33) {
        /// Names the question.
        req: Id,
        /// Which screen.
        screen: u8,
        /// The place, as `PointerTo` says it.
        x: u32,
        /// The place, down.
        y: u32,
        /// How far a finger reaches to each side, in the same measure.
        rx: u32,
        /// The same, up and down.
        ry: u32,
    };

    /// The answer. Never says which window or program it is. Since 1.20.
    0x0409 Felt (Talk, Answer, 26) {
        /// The question.
        req: Id,
        /// What it would take hold of.
        what: Hold,
        /// Where a press really does so; the place asked about when there is nothing.
        x: u32,
        /// The same, down.
        y: u32,
        /// Whether that window fills the screen.
        full: bool,
    };

    /// Which pointer the next `PointerShape` shows; sent just before it. Since 1.20.
    0x040E PointerIs (Talk, Answer, 17) {
        /// The watch.
        req: Id,
        /// Which.
        look: PointerLook,
    };

    /// Send me what your speakers play; `quiet` keeps them silent meanwhile. Since 1.14.
    0x040A SoundAsk (Talk, Does(Right::Screen), 20) {
        /// Names this listening.
        req: Id,
        /// Mute the speakers there while it lasts.
        quiet: bool,
    };

    /// No more sound.
    0x040B SoundStop (Talk, Does(Right::Screen), 16) {
        /// The listening.
        req: Id,
    };

    /// 0: sound is coming. Else it has ended, and why.
    0x040C SoundState (Talk, Does(Right::Screen), 20) {
        /// The listening.
        req: Id,
        /// CONTRACT.md, "Sound".
        why: u8,
    };

    /// 5 ms of sound, made to be lost: goes as a datagram.
    0x040D SoundPiece (Screen, Does(Right::Screen), 1000) {
        /// The listening.
        req: Id,
        /// Goes up with each one.
        seq: u32,
        /// 48 kHz, two channels, 16 bit little endian.
        pcm: Bytes<960>,
    };

    // ---- 0x0700-0x0705: Joybot asks a phone's AI ----

    /// Ask your AI this. Since 1.19. Own devices only. Private: never logged.
    0x0700 Ask (Talk, Does(Right::Think), 64_100) {
        /// Names the question.
        req: Id,
        /// The last lines he and Joybot exchanged with the AI, the oldest first.
        past: List<Said, 6>,
        /// At least one character, at most [`WORDS_MAX`].
        words: Private<16_000>,
    } where |m| ask_ok(m);

    /// More of the answer, in order. Private: never logged.
    0x0701 AnswerPiece (Talk, Answer, 4114) {
        /// The question.
        req: Id,
        /// At least one byte.
        text: Private<4096>,
    } where |m| !m.text.reveal().is_empty();

    /// The answer is over: 0 whole, else why not. CONTRACT.md, "Joybot's AI".
    0x0702 AnswerEnd (Talk, Answer, 17) {
        /// The question.
        req: Id,
        /// The reason.
        why: u8,
    };

    /// No more of it.
    0x0703 AskStop (Talk, Does(Right::Think), 16) {
        /// The question.
        req: Id,
    };

    /// Tell me whether your AI is set up, and its model's name, now and at each change, until I cancel.
    0x0704 ThinkWatch (Talk, Does(Right::Think), 16) {
        /// Names the watch.
        req: Id,
    };

    /// How it is now.
    0x0705 ThinkNow (Talk, Answer, 147) {
        /// The watch.
        req: Id,
        /// An AI is set up.
        ready: bool,
        /// Its model, or empty.
        model: Line<128>,
    };

    // ---- 0x0800-0x0801: folders kept the same ----

    /// A frame of the folder service: small, urgent things. What is in it is the service's own affair.
    0x0800 SyncTalk (Talk, Own, SYNC_MAX + 12) {
        /// Which line: chosen at random by the device with the smaller key, which begins it.
        line: u64,
        /// None: that line is over.
        bytes: Bytes<SYNC_MAX>,
    };

    /// The same, for contents of files.
    0x0801 SyncData (Files, Own, SYNC_MAX + 12) {
        /// Which line.
        line: u64,
        /// At least one byte.
        bytes: Bytes<SYNC_MAX>,
    } where |m| !m.bytes.as_slice().is_empty();

    /// The folders this device keeps the same with others, all of them, in place of what it said before. No places and no
    /// names of files. CONTRACT.md, "What is where". Since 1.24.
    0x0802 FoldersHere (Talk, Own, 22_100) {
        /// The first 128.
        all: List<FolderHere, 128>,
    };

    /// His wish for one folder and one device: whether it is to be kept there. Of two, the one with the higher `n`
    /// counts, and at the same `n` the more careful one. Since 1.24.
    0x0803 FolderWish (Talk, Own, 89) {
        /// The folder.
        id: Id,
        /// The device it is about.
        who: DeviceId,
        /// 0 not there, 1 there, 2 there, but only receiving.
        want: u8,
        /// One more than the highest known of this folder and device when it was made.
        n: u64,
        /// The device it was made on.
        by: DeviceId,
    } where |m| m.want <= 2 && m.n > 0;

    // ---- 0x0900-0x0901: the lock screen from afar ----

    /// One step of the lock screen from afar, between an own device and a computer: keys swapped, a number asked, a
    /// handshake, a sealed press, what shows. What is in it is the lock screen service's own affair; whoever carries
    /// it can read nothing that is typed. Since 1.21.
    0x0900 LockTalk (Talk, Own, 1205) {
        /// Which step.
        what: u8,
        /// The step's own bytes.
        bytes: Bytes<1200>,
    };

    /// A sealed piece of the lock screen's picture; with no bytes, the ask for the next one. Since 1.21.
    0x0901 LockPiece (Screen, Own, 65556) {
        /// The piece.
        bytes: Bytes<65552>,
    };

    // ---- 0x0A00-0x0A02: the file explorer on another own device ----

    /// The file explorer of an own device asks another: to look into its folders, or to fetch what is offered into
    /// one. The words are JSON; whoever is asked works every path out itself. Since 1.25.
    0x0A00 FilesAsk (Talk, Own, 60020) {
        /// Made by the asker; the answer carries it.
        req: Id,
        /// What is asked.
        bytes: Bytes<60000>,
    } where |m| !m.bytes.as_slice().is_empty();

    /// A piece of the answer in words. Since 1.25.
    0x0A01 FilesSaid (Talk, Own, 60021) {
        /// The ask.
        req: Id,
        /// 0 more comes, 1 that was all, 2 no, and why.
        end: u8,
        /// The words.
        bytes: Bytes<60000>,
    } where |m| m.end <= 2;

    /// A piece of the answer in bytes of a file or a small picture. Since 1.25.
    0x0A02 FilesBytes (Files, Own, 60021) {
        /// The ask.
        req: Id,
        /// 0 more comes, 1 that was all.
        end: u8,
        /// The bytes.
        bytes: Bytes<60000>,
    } where |m| m.end <= 1;
}

impl Kind {
    /// The lowest minor version that knows this kind. A device never sends a kind the agreed minor does not have.
    pub fn since(self) -> u16 {
        match self {
            Kind::FieldNow => 1,
            Kind::MediaWatch | Kind::MediaNow | Kind::ClipPaste => 3,
            Kind::DropAsk | Kind::DropAt | Kind::DropInto => 4,
            Kind::WallWatch | Kind::WallNow => 5,
            Kind::TextsWatch | Kind::TextNotice | Kind::TextReply | Kind::TextReplied => 6,
            Kind::PowerWatch | Kind::PowerNow => 7,
            Kind::Whereabouts => 8,
            Kind::Rest => 9,
            Kind::PointerTrack => 10,
            Kind::IfLost => 15,
            Kind::SyncTalk | Kind::SyncData => 17,
            Kind::Ask | Kind::AnswerPiece | Kind::AnswerEnd | Kind::AskStop | Kind::ThinkWatch | Kind::ThinkNow => 19,
            Kind::Feel | Kind::Felt | Kind::PointerIs => 20,
            Kind::LockTalk | Kind::LockPiece => 21,
            Kind::Introduce | Kind::ForgetKey => 16,
            // 1.21 is the lock screen's.
            Kind::MachineMark | Kind::Standing | Kind::Vouch | Kind::Gone => 22,
            Kind::Parted => 23,
            Kind::FoldersHere | Kind::FolderWish => 24,
            Kind::Bar | Kind::BarWatch | Kind::BarNow | Kind::BarIcon | Kind::BarSaid => 18,
            Kind::PadIs => 11,
            Kind::FilesAsk | Kind::FilesSaid | Kind::FilesBytes => 25,
            Kind::PadWhole | Kind::BrushAsk | Kind::BrushSaid | Kind::BrushPicture => 25,
            Kind::WebFind | Kind::WebFound => 25,
            Kind::FilmAsk | Kind::FilmSaid | Kind::FilmPicture => 25,
            Kind::AppsAsk | Kind::Apps => 12,
            Kind::KeyListen | Kind::KeyListenStop | Kind::KeyHeard => 13,
            Kind::SoundAsk | Kind::SoundStop | Kind::SoundState | Kind::SoundPiece => 14,
            Kind::WatchAsk
            | Kind::Watching
            | Kind::Picture
            | Kind::PictureGot
            | Kind::KeyAsk
            | Kind::WatchWishes
            | Kind::PointerAt
            | Kind::PointerShape => 2,
            _ => 0,
        }
    }

    /// The kinds that may answer this request; empty for a kind that is not a request.
    pub fn answers(self) -> &'static [Kind] {
        match self {
            Kind::HopIn => &[Kind::HopOut, Kind::Failed],
            Kind::ScreensAsk => &[Kind::Screens, Kind::Failed],
            Kind::FocusWatch => &[Kind::FocusNow, Kind::FieldNow, Kind::Failed],
            Kind::RootsAsk => &[Kind::Roots, Kind::Failed],
            Kind::DropAsk => &[Kind::DropAt, Kind::Failed],
            Kind::Feel => &[Kind::Felt, Kind::Failed],
            Kind::MediaWatch => &[Kind::MediaNow, Kind::Failed],
            Kind::WallWatch => &[Kind::WallNow, Kind::Failed],
            Kind::TextsWatch => &[Kind::TextNotice, Kind::Failed],
            Kind::TextReply => &[Kind::TextReplied, Kind::Failed],
            Kind::PowerWatch => &[Kind::PowerNow, Kind::Failed],
            Kind::Ask => &[Kind::AnswerPiece, Kind::AnswerEnd, Kind::Failed],
            Kind::ThinkWatch => &[Kind::ThinkNow, Kind::Failed],
            Kind::FolderAsk | Kind::ClipFolder => &[Kind::Folder, Kind::Failed],
            Kind::FreshAsk => &[Kind::FreshList, Kind::Failed],
            Kind::AppsAsk => &[Kind::Apps, Kind::Failed],
            Kind::KeyListen => &[Kind::KeyHeard, Kind::Failed],
            Kind::WebFind => &[Kind::WebFound, Kind::Failed],
            Kind::FilmAsk => &[Kind::FilmSaid, Kind::FilmPicture, Kind::Failed],
            Kind::BrushAsk => &[Kind::BrushSaid, Kind::BrushPicture, Kind::Failed],
            Kind::BarWatch => &[Kind::BarNow, Kind::BarIcon, Kind::BarSaid, Kind::Failed],
            Kind::ClipWant | Kind::SmallPicture | Kind::ReadFile => &[Kind::Piece, Kind::Failed],
            Kind::WatchAsk => &[
                Kind::Watching,
                Kind::Picture,
                Kind::PointerAt,
                Kind::PointerShape,
                Kind::PointerIs,
                Kind::Failed,
            ],
            Kind::FileOffer => &[Kind::FileFrom, Kind::FileKept, Kind::FileDone, Kind::Failed],
            _ => &[],
        }
    }

    /// Whether a device with these rights may send it, as far as rights go.
    pub fn allowed_by(self, rights: Rights) -> bool {
        match self.class() {
            Does(r) => rights.has(r),
            Either(a, b) => rights.has(a) || rights.has(b),
            Own => rights.is_mine(),
            _ => true,
        }
    }
}

impl Message {
    /// The request an answer or a cancel belongs to, or that this message opens.
    pub fn req(&self) -> Option<Id> {
        Some(match self {
            Message::Failed(m) => m.req,
            Message::Cancel(m) => m.req,
            Message::HopIn(m) => m.req,
            Message::HopOut(m) => m.req,
            Message::HopEnd(m) => m.req,
            Message::ScreensAsk(m) => m.req,
            Message::Screens(m) => m.req,
            Message::FocusWatch(m) => m.req,
            Message::FocusNow(m) => m.req,
            Message::FieldNow(m) => m.req,
            Message::MediaWatch(m) => m.req,
            Message::MediaNow(m) => m.req,
            Message::WallWatch(m) => m.req,
            Message::WallNow(m) => m.req,
            Message::TextsWatch(m) => m.req,
            Message::TextNotice(m) => m.req,
            Message::TextReply(m) => m.req,
            Message::TextReplied(m) => m.req,
            Message::PowerWatch(m) => m.req,
            Message::PowerNow(m) => m.req,
            Message::Ask(m) => m.req,
            Message::AnswerPiece(m) => m.req,
            Message::AnswerEnd(m) => m.req,
            Message::AskStop(m) => m.req,
            Message::ThinkWatch(m) => m.req,
            Message::ThinkNow(m) => m.req,
            Message::DropAsk(m) => m.req,
            Message::DropAt(m) => m.req,
            Message::ClipWant(m) => m.req,
            Message::ClipFolder(m) => m.req,
            Message::RootsAsk(m) => m.req,
            Message::Roots(m) => m.req,
            Message::FolderAsk(m) => m.req,
            Message::Folder(m) => m.req,
            Message::FreshAsk(m) => m.req,
            Message::AppsAsk(m) => m.req,
            Message::Apps(m) => m.req,
            Message::KeyListen(m) => m.req,
            Message::KeyListenStop(m) => m.req,
            Message::KeyHeard(m) => m.req,
            Message::BarWatch(m) => m.req,
            Message::BarNow(m) => m.req,
            Message::BarIcon(m) => m.req,
            Message::BarSaid(m) => m.req,
            Message::WebFind(m) => m.req,
            Message::WebFound(m) => m.req,
            Message::FilmAsk(m) => m.req,
            Message::FilmSaid(m) => m.req,
            Message::FilmPicture(m) => m.req,
            Message::BrushAsk(m) => m.req,
            Message::BrushSaid(m) => m.req,
            Message::BrushPicture(m) => m.req,
            Message::FreshList(m) => m.req,
            Message::SmallPicture(m) => m.req,
            Message::ReadFile(m) => m.req,
            Message::WatchAsk(m) => m.req,
            Message::Watching(m) => m.req,
            Message::Picture(m) => m.req,
            Message::PictureGot(m) => m.req,
            Message::KeyAsk(m) => m.req,
            Message::WatchWishes(m) => m.req,
            Message::PointerAt(m) => m.req,
            Message::PointerShape(m) => m.req,
            Message::PointerIs(m) => m.req,
            Message::Feel(m) => m.req,
            Message::Felt(m) => m.req,
            Message::FileOffer(m) => m.req,
            Message::FileStart(m) => m.req,
            Message::FileFrom(m) => m.req,
            Message::FileData(m) => m.req,
            Message::FileEnd(m) => m.req,
            Message::FileKept(m) => m.req,
            Message::FileDone(m) => m.req,
            Message::Piece(m) => m.req,
            _ => return None,
        })
    }

    /// Whether this answer is the last for its request.
    pub fn is_last(&self) -> bool {
        match self {
            Message::FocusNow(_)
            | Message::FieldNow(_)
            | Message::MediaNow(_)
            | Message::WallNow(_)
            | Message::PowerNow(_)
            | Message::AnswerPiece(_)
            | Message::ThinkNow(_)
            | Message::TextNotice(_)
            | Message::BarNow(_)
            | Message::BarIcon(_)
            | Message::BarSaid(_)
            | Message::BrushPicture(_)
            | Message::FileFrom(_)
            | Message::FileKept(_)
            | Message::Watching(_)
            | Message::Picture(_)
            | Message::PointerAt(_)
            | Message::PointerShape(_)
            | Message::PointerIs(_) => false,
            Message::Piece(p) => p.last,
            Message::BrushSaid(m) => m.act != BrushAct::All,
            Message::FilmSaid(m) => m.act != FilmAct::Watch,
            Message::FilmPicture(m) => m.end && m.left == 0,
            m => m.kind().class() == Class::Answer,
        }
    }

    /// The whole frame, ready for its lane.
    pub fn frame(&self, number: u64) -> Result<Vec<u8>, Bad> {
        let body = self.encode()?;
        let mut out = Vec::with_capacity(HEAD + body.len());
        (self.kind() as u16).put(&mut out);
        (body.len() as u32).put(&mut out);
        number.put(&mut out);
        out.extend_from_slice(&body);
        Ok(out)
    }
}
