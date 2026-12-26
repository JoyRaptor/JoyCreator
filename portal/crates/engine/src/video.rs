//! Where the pictures of a watched screen go. Never through JSON.

/// How the pictures are packed: H.264, Annex B.
pub struct VideoFormat<'a> {
    /// Picture width.
    pub width: u32,
    /// Picture height.
    pub height: u32,
    /// The parameter sets, for a decoder that wants them first. May be empty.
    pub config: &'a [u8],
}

/// One whole picture.
pub struct VideoPicture<'a> {
    /// Its number, rising.
    pub seq: u32,
    /// When it was on the far screen, microseconds by that computer's clock.
    pub time_us: u64,
    /// A decoder may start here.
    pub key: bool,
    /// One access unit.
    pub data: &'a [u8],
}

/// What a shell does with a watched screen. Called on engine threads: take what is needed and return.
pub trait VideoSink: Send + Sync {
    /// The next 5 ms of the sound we listen to: 48 kHz, two channels, 16 bit little endian. `seq` rises; a gap is
    /// a lost piece.
    fn sound(&self, _seq: u32, _pcm: &[u8]) {}
    /// Before the first picture, and when the size changes.
    fn started(&self, watch: &str, format: &VideoFormat<'_>);
    /// The next picture.
    fn picture(&self, watch: &str, picture: &VideoPicture<'_>);
    /// No more pictures for this watch.
    fn ended(&self, watch: &str);
}
