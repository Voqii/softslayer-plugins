use std::{
    io::{self, Read},
    sync::Arc,
};

use dashmap::DashMap;
use eyre::{Context, Report};
use songbird::input::{
    codecs::{get_codec_registry, get_probe},
    core::io::MediaSource,
    Input, RawAdapter,
};
use tracing::{debug, trace};

use crate::audio_util::{combine_audio_parts, RawAudio, CHANNELS, RAW_AUDIO_SIZE, SAMPLE_RATE};

use super::Sender;

/// Frames (20 ms each) a Minecraft player's audio waits before it starts playing into Discord. Packets from the
/// player's client don't arrive exactly every 20 ms, but songbird asks for audio exactly every 20 ms; this much
/// slack means a late packet is still in time instead of leaving a gap in the middle of a word.
const PREBUFFER_FRAMES: usize = 3;

/// If more than this many frames pile up (the client's clock runs a little fast, or a burst arrived after a
/// network hiccup), skip back down to [`PREBUFFER_FRAMES`] so the delay can't keep growing.
const MAX_QUEUED_FRAMES: usize = 10;

/// Length of the fade used when audio starts or stops abruptly (2 ms). A jump straight from a non-zero sample to
/// silence (or back) is heard as a click.
const FADE_SAMPLES: usize = 96;

/// Bytes in one 20 ms frame as songbird reads it (f32 samples).
const FRAME_BYTES: usize = RAW_AUDIO_SIZE * std::mem::size_of::<f32>();

/// Per-sender jitter-buffer state.
#[derive(Default)]
pub struct Playout {
    /// Whether this sender is currently being played (false while waiting for [`PREBUFFER_FRAMES`]).
    playing: bool,
    /// Last sample played, so a sudden stop can fade out from it instead of clicking.
    last_sample: i16,
}

#[inline]
pub fn create_playable_input(senders: Arc<DashMap<i32, Sender>>) -> Result<Input, Report> {
    let audio_source = SendersAudioSource::new(senders);
    let input: Input = RawAdapter::new(audio_source, SAMPLE_RATE, CHANNELS).into();
    let input = match input {
        Input::Live(i, _) => i,
        _ => unreachable!("From<RawAdapter> for Input always gives Input::Live"),
    };
    let parsed = input
        .promote(get_codec_registry(), get_probe())
        .wrap_err("Unable to promote input")?;
    Ok(Input::Live(parsed, None))
}

/// The audio songbird plays into Discord: every Minecraft player in the call, mixed.
///
/// Songbird reads this through a byte buffer that asks for whatever size suits it (1 KB at first, and only up to
/// the end of its ring buffer when it wraps around), so a read can be smaller than one frame. The unread rest of a
/// frame is kept for the next read. Upstream wrote one whole frame per read regardless and silently lost what
/// didn't fit, which cut out part of a frame a few times a second: the clicking Discord heard.
struct SendersAudioSource {
    senders: Arc<DashMap<i32, Sender>>,
    /// The current frame as little-endian f32 bytes, and how much of it has been read.
    frame: Vec<u8>,
    frame_pos: usize,
}

impl SendersAudioSource {
    fn new(senders: Arc<DashMap<i32, Sender>>) -> Self {
        SendersAudioSource {
            senders,
            frame: Vec::with_capacity(FRAME_BYTES),
            frame_pos: 0,
        }
    }

    /// Mixes the next 20 ms from every sender.
    fn next_frame(&self) -> RawAudio {
        let parts: Vec<RawAudio> = self
            .senders
            .iter()
            .filter_map(|kv| next_sender_frame(kv.value()))
            .collect();
        combine_audio_parts(parts)
    }
}

/// The next 20 ms of one sender, or `None` if they have nothing to play right now.
fn next_sender_frame(sender: &Sender) -> Option<RawAudio> {
    let rx = &sender.audio_buffer_rx;
    let mut playout = sender.playout.lock();

    // Whether this frame doesn't follow on from the one played before it (so its start needs smoothing).
    let mut discontinuous = false;
    if !playout.playing {
        if rx.len() < PREBUFFER_FRAMES {
            return fade_out(&mut playout);
        }
        trace!("Prebuffered, starting playback");
        playout.playing = true;
        discontinuous = true;
    }

    if rx.len() > MAX_QUEUED_FRAMES {
        let mut skipped = 0;
        while rx.len() > PREBUFFER_FRAMES && rx.try_recv().is_ok() {
            skipped += 1;
        }
        debug!(skipped, "Minecraft audio was piling up, skipped ahead");
        discontinuous = true;
    }

    match rx.try_recv() {
        Ok(mut frame) => {
            if discontinuous {
                // Ramp from wherever the last frame ended (silence at the start, or the frame before a skip).
                ramp_from(&mut frame, playout.last_sample);
            }
            playout.last_sample = frame[RAW_AUDIO_SIZE - 1];
            Some(frame)
        }
        Err(_) => {
            // Ran dry (packet late or lost, or they stopped talking): wait for the buffer to refill.
            trace!("Minecraft audio ran out, buffering again");
            playout.playing = false;
            fade_out(&mut playout)
        }
    }
}

/// A short fade from the last sample played down to silence, or `None` if it already ended at silence.
fn fade_out(playout: &mut Playout) -> Option<RawAudio> {
    if playout.last_sample == 0 {
        return None;
    }
    let mut frame = [0i16; RAW_AUDIO_SIZE];
    let from = playout.last_sample as f32;
    for (i, sample) in frame.iter_mut().take(FADE_SAMPLES).enumerate() {
        *sample = (from * (1.0 - (i + 1) as f32 / FADE_SAMPLES as f32)) as i16;
    }
    playout.last_sample = 0;
    Some(frame)
}

/// Blends the start of `frame` from `from` into the frame's own audio, so there's no step at the joint.
fn ramp_from(frame: &mut RawAudio, from: i16) {
    let step = from as f32 - frame[0] as f32;
    if step.abs() < 64.0 {
        return;
    }
    for (i, sample) in frame.iter_mut().take(FADE_SAMPLES).enumerate() {
        let w = 1.0 - i as f32 / FADE_SAMPLES as f32;
        *sample = (*sample as f32 + step * w).clamp(i16::MIN as f32, i16::MAX as f32) as i16;
    }
}

impl Read for SendersAudioSource {
    fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
        if buf.is_empty() {
            return Ok(0);
        }
        if self.frame_pos >= self.frame.len() {
            self.frame.clear();
            self.frame_pos = 0;
            for sample in self.next_frame() {
                // Thanks FelixMcFelix :)
                let converted = (sample as f32) / (i16::MIN as f32).abs();
                self.frame.extend_from_slice(&converted.to_le_bytes());
            }
        }
        let n = buf.len().min(self.frame.len() - self.frame_pos);
        buf[..n].copy_from_slice(&self.frame[self.frame_pos..self.frame_pos + n]);
        self.frame_pos += n;
        Ok(n)
    }
}

impl MediaSource for SendersAudioSource {
    #[inline]
    fn is_seekable(&self) -> bool {
        false
    }

    #[inline]
    fn byte_len(&self) -> Option<u64> {
        None
    }
}

impl io::Seek for SendersAudioSource {
    fn seek(&mut self, _pos: io::SeekFrom) -> io::Result<u64> {
        Err(io::ErrorKind::Unsupported.into())
    }
}

#[cfg(test)]
mod tests {
    use std::time::Instant;

    use opus2::Decoder;
    use parking_lot::Mutex;
    use songbird::input::LiveInput;

    use super::*;
    use crate::audio_util::{MAX_AUDIO_BUFFER, OPUS_CHANNELS};

    fn sender() -> Sender {
        let (audio_buffer_tx, audio_buffer_rx) = flume::bounded(MAX_AUDIO_BUFFER);
        Sender {
            audio_buffer_tx,
            audio_buffer_rx,
            decoder: Mutex::new(Decoder::new(SAMPLE_RATE, OPUS_CHANNELS).unwrap()),
            last_audio_received: Mutex::new(Some(Instant::now())),
            playout: Mutex::new(Playout::default()),
        }
    }

    /// Frame `n` of a continuous 440 Hz tone.
    fn tone_frame(n: usize) -> RawAudio {
        let mut frame = [0i16; RAW_AUDIO_SIZE];
        for (i, s) in frame.iter_mut().enumerate() {
            let t = (n * RAW_AUDIO_SIZE + i) as f64 / SAMPLE_RATE as f64;
            *s = (12000.0 * (2.0 * std::f64::consts::PI * 440.0 * t).sin()) as i16;
        }
        frame
    }

    /// Reads `frames` 20 ms packets the way songbird's mixer does: through the real RawAdapter + symphonia
    /// MediaSourceStream + RawReader, one packet per tick. `before_tick(tick)` runs before each packet is read,
    /// so tests can deliver Minecraft packets on whatever schedule they like.
    fn play(
        senders: Arc<DashMap<i32, Sender>>,
        frames: usize,
        mut before_tick: impl FnMut(usize),
    ) -> Vec<f32> {
        // The first packet read happens while probing, before any tick.
        before_tick(0);
        let Input::Live(LiveInput::Parsed(mut parsed), _) = create_playable_input(senders).unwrap() else {
            panic!("expected a parsed live input");
        };
        let mut out = Vec::new();
        for tick in 1..=frames {
            before_tick(tick);
            let packet = parsed.format.next_packet().unwrap();
            for chunk in packet.buf().chunks_exact(4) {
                out.push(f32::from_le_bytes(chunk.try_into().unwrap()));
            }
        }
        out
    }

    /// Largest jump between neighbouring samples (as a fraction of full scale). A 440 Hz tone at this level
    /// never moves more than ~0.022 per sample; a click is a much bigger jump.
    fn biggest_jump(samples: &[f32]) -> f32 {
        samples.windows(2).map(|w| (w[1] - w[0]).abs()).fold(0.0, f32::max)
    }

    const SMOOTH: f32 = 0.03;

    #[test]
    fn steady_audio_plays_without_clicks_or_gaps() {
        let senders = Arc::new(DashMap::new());
        senders.insert(1, sender());
        let s = senders.clone();
        let mut next = 0;
        // Several seconds, so songbird's 64 KB read buffer wraps around many times.
        let out = play(senders, 400, |_| {
            let tx = &s.get(&1).unwrap().audio_buffer_tx;
            tx.send(tone_frame(next)).unwrap();
            next += 1;
        });
        // The tone starts once the prebuffer is full; after that it must be continuous to the end.
        let start = out.iter().position(|s| *s != 0.0).expect("tone never started");
        let heard = &out[start..];
        assert!(heard.len() > 390 * RAW_AUDIO_SIZE, "lost audio: {} samples", heard.len());
        let jump = biggest_jump(heard);
        assert!(jump < SMOOTH, "click: jump of {jump}");
        // Nothing went missing: from the frame where it started, what Discord got is exactly the tone, in order.
        let first = start / RAW_AUDIO_SIZE * RAW_AUDIO_SIZE;
        let expected: Vec<f32> = (0..(out.len() - first) / RAW_AUDIO_SIZE)
            .flat_map(|n| tone_frame(n).map(|s| s as f32 / 32768.0))
            .collect();
        assert!(out[first..] == expected[..], "audio was lost or reordered");
    }

    #[test]
    fn jittery_packets_still_play_smoothly() {
        // Packets arrive on average every 20 ms, but bunched: nothing for 2 ticks, then 3 at once, etc.
        let senders = Arc::new(DashMap::new());
        senders.insert(1, sender());
        let s = senders.clone();
        let mut next = 0;
        let pattern = [1usize, 0, 0, 3, 1, 2, 0, 1, 0, 2];
        let out = play(senders, 400, |tick| {
            let tx = &s.get(&1).unwrap().audio_buffer_tx;
            for _ in 0..pattern[tick % pattern.len()] {
                tx.send(tone_frame(next)).unwrap();
                next += 1;
            }
        });
        let start = out.iter().position(|s| *s != 0.0).expect("tone never started");
        let jump = biggest_jump(&out[start..]);
        assert!(jump < SMOOTH, "click with jittery packets: jump of {jump}");
        // No dropouts either: once started, the tone plays straight through.
        let first = start / RAW_AUDIO_SIZE * RAW_AUDIO_SIZE;
        let expected: Vec<f32> = (0..(out.len() - first) / RAW_AUDIO_SIZE)
            .flat_map(|n| tone_frame(n).map(|s| s as f32 / 32768.0))
            .collect();
        assert!(out[first..] == expected[..], "gap in the audio with jittery packets");
    }

    #[test]
    fn stopping_mid_tone_fades_instead_of_clicking() {
        let senders = Arc::new(DashMap::new());
        senders.insert(1, sender());
        let s = senders.clone();
        let mut next = 0;
        // Talk for 47 ticks, then stop dead (no more packets) at a loud point in the wave (sample ~0.33).
        let out = play(senders, 80, |tick| {
            if tick < 47 {
                let tx = &s.get(&1).unwrap().audio_buffer_tx;
                tx.send(tone_frame(next)).unwrap();
                next += 1;
            }
        });
        let jump = biggest_jump(&out);
        assert!(jump < SMOOTH, "click when audio stopped: jump of {jump}");
        assert!(out[out.len() - RAW_AUDIO_SIZE..].iter().all(|s| *s == 0.0), "didn't go quiet");
    }

    #[test]
    fn delay_cannot_keep_growing() {
        // The client sends slightly faster than songbird reads (11 packets per 10 ticks).
        let senders = Arc::new(DashMap::new());
        senders.insert(1, sender());
        let s = senders.clone();
        let mut next = 0;
        play(senders.clone(), 1000, |tick| {
            let tx = &s.get(&1).unwrap().audio_buffer_tx;
            let n = if tick % 10 == 0 { 2 } else { 1 };
            for _ in 0..n {
                // try_send: with an ever-growing delay the queue fills up, and a blocking send would hang.
                let _ = tx.try_send(tone_frame(next));
                next += 1;
            }
        });
        let queued = senders.get(&1).unwrap().audio_buffer_rx.len();
        // A fixed bound (not MAX_QUEUED_FRAMES, so changing that constant can't hide a regression): 0.25 s.
        assert!(queued <= 12, "{queued} frames queued (delay keeps growing)");
    }

    #[test]
    fn small_reads_do_not_lose_audio() {
        // Read one frame in odd-sized pieces: every byte of it must come out, in order.
        let senders = Arc::new(DashMap::new());
        senders.insert(1, sender());
        for n in 0..PREBUFFER_FRAMES + 1 {
            senders.get(&1).unwrap().audio_buffer_tx.send(tone_frame(n)).unwrap();
        }
        let mut source = SendersAudioSource::new(senders);
        let mut bytes = Vec::new();
        let mut buf = [0u8; 1000];
        while bytes.len() < FRAME_BYTES * 2 {
            let n = source.read(&mut buf[..7 + bytes.len() % 300]).unwrap();
            bytes.extend_from_slice(&buf[..n]);
        }
        let samples: Vec<f32> = bytes
            .chunks_exact(4)
            .map(|c| f32::from_le_bytes(c.try_into().unwrap()))
            .collect();
        let expected: Vec<f32> = (0..2)
            .flat_map(|n| tone_frame(n).map(|s| s as f32 / 32768.0))
            .collect();
        assert_eq!(&samples[..expected.len()], &expected[..]);
    }
}
