//! Can a black cover hide the screen from a person while capture still sees what is under it?
//! Covers only a small window of our own, for a moment. Reads back that spot alone.

#[cfg(windows)]
fn main() {
    use joyportal_screen::win::*;
    use std::time::Duration;

    start().expect("start");
    let mut live = LiveScreen::new(0, Target::Native, 60, 20_000_000).expect("live screen");
    let mut decoder = Decoder::new(&live.chip, live.size).expect("decoder");
    let (x, y) = (live.chip.origin.0 + 100, live.chip.origin.1 + 100);
    let spot = live.place(x + 120, y + 80);
    // Luma of the spot in a fresh key frame.
    let mut look = |live: &mut LiveScreen| {
        std::thread::sleep(Duration::from_millis(400));
        let mut luma = 0;
        for _ in 0..5 {
            live.request_key();
            for f in live.step(50).expect("step").frames {
                for d in decoder.decode(&f.data, f.capture_us).expect("decode") {
                    luma = decoder.pixel(&d, spot.0, spot.1).expect("pixel")[0];
                }
            }
        }
        luma
    };
    const RED: u32 = 0x0000_00ff; // luma about 63
    const GREEN: u32 = 0x0000_ff00; // luma about 173
    let under = TestWindow::new(x, y, 240, 160, 0x00ff_ffff, WindowKind::Plain).expect("window");
    println!("white window: luma {} (white is 235)", look(&mut live));
    println!("a click there reaches: {}", under.clicked_class());
    under.paint(RED);
    println!("window alone: luma {} (red is 63)", look(&mut live));
    let cover = TestWindow::new(x, y, 240, 160, 0, WindowKind::Cover).expect("cover");
    println!("plain black cover: luma {} (black is 16)", look(&mut live));
    println!("exclude from capture: {:?}", cover.hide_from_capture());
    println!(
        "excluded cover: capture sees luma {} (red means it sees through)",
        look(&mut live)
    );
    // Is a change under the cover still noticed, without asking for a key frame?
    while !live.step(100).expect("step").frames.is_empty() {}
    under.paint(GREEN);
    let noticed = (0..20).any(|_| !live.step(20).expect("step").frames.is_empty());
    println!(
        "change under the cover noticed: {noticed}, luma now {} (green is 173)",
        look(&mut live)
    );
    println!(
        "click at the middle reaches the window under: {}, the cover: {}",
        under.takes_clicks(),
        cover.takes_clicks()
    );
}

#[cfg(not(windows))]
fn main() {}
