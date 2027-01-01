# CAP-sounddies, the rest: a new encoder when the sound's encoder breaks

Status: planned, not written. What came first (part B): no recorder closes the app when Android's sound encoder breaks, the
film is finished, and the person is told at once. This is part A, for our recorder only (TakeSound: the screen, the camera,
both cameras).

## Seen

Emulator run 53047284638: `Codec reported err 0x80000000`, then an IllegalStateException on both of the sound's threads. Our
recorder's picture went on; the rest of the take had no sound.

## Wanted

The encoder is started anew and the film goes on with sound, its times right. Only when that cannot be is the person told that
the sound has stopped (`sound_stopped`).

## How

- `SoundQueue`: when giving sound fails it asks for a new encoder, on its own thread, and gives the block in hand again. The
  microphone goes on meanwhile; 30 s have room. Only when there is no new encoder is the queue broken, as today.
- `SoundFeed`: the encoder can be exchanged, and the feed's place is set back to the end of the last WRITTEN piece. What the
  dead encoder still held is then a hole, and silence already stands in for a hole.
- `TakeSound`: making the encoder becomes a method used twice, each time with its own `EncoderOut`. The end of the sound goes to
  the encoder in use. An encoder that was made while the take ended is let go.
- A new encoder begins with silence of its own (`EncoderDelay`): pieces that would lie before the last written one are dropped,
  so times never go back.
- `TakeFilm` keeps one sound track. A new encoder that describes its sound differently (`csd-0`) cannot go on in it: then the
  sound has stopped.
- An encoder that breaks before it wrote anything is not followed by another one.

## Checks

- Broken at 3 s: sound before and after, a beep after the break at its right time against the picture, times never going back,
  one film. Broken twice. In a pause. While muted. In the moment of Stop. At the change to the next file.
- Every new encoder breaks too: told within 2 s, picture to the end.

## Not in it

An encoder that hangs without an error: the queue keeps 30 s and then says that there are gaps, as today. The old recorders
get no new encoder: theirs is used by two threads, and ours replaces them.
