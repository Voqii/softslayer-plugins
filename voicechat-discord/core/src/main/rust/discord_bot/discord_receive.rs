use opus2::{Application, Encoder};
use parking_lot::Mutex;
use serenity::all::ChannelId;
use songbird::{Event, EventContext, EventHandler};
use tracing::{debug, trace, warn};

use crate::audio_util::{mix_voices, OPUS_CHANNELS, SAMPLE_RATE};

/// Largest possible Opus packet (RFC 6716, section 3.4).
const MAX_OPUS_PACKET: usize = 1275;

/// Turns every 20 ms tick of Discord audio into one Opus packet for Simple Voice Chat.
///
/// Songbird decodes each Discord user separately (this also takes care of DAVE end-to-end encryption).
/// We mix everyone who is speaking and encode the result, so several people can talk at once.
/// Upstream forwarded only the first speaker's packet, which made overlapping speech glitch.
pub struct VoiceHandler {
    pub vc_id: ChannelId,
    pub received_audio_tx: flume::Sender<Vec<u8>>,
    encoder: Mutex<Encoder>,
}

impl VoiceHandler {
    pub fn new(vc_id: ChannelId, received_audio_tx: flume::Sender<Vec<u8>>) -> VoiceHandler {
        VoiceHandler {
            vc_id,
            received_audio_tx,
            encoder: Mutex::new(new_encoder()),
        }
    }
}

/// Bitrate for audio going to Simple Voice Chat. 20 ms frames at this rate are 240 bytes, far below any packet
/// limit. Voice doesn't need it, but music played into Discord (music bots) does.
const BRIDGE_BITRATE: i32 = 96_000;

/// The encoder for Discord audio going to Simple Voice Chat. Upstream used the VoIP profile at the default
/// bitrate, which is tuned for speech and turns music to mush; the general-audio profile at a higher bitrate
/// keeps voices just as clear and music too.
pub fn new_encoder() -> Encoder {
    let mut encoder =
        Encoder::new(SAMPLE_RATE, OPUS_CHANNELS, Application::Audio).expect("Unable to make opus encoder");
    if let Err(error) = encoder.set_bitrate(opus2::Bitrate::Bits(BRIDGE_BITRATE)) {
        warn!(?error, "Unable to set the opus bitrate: {error}");
    }
    encoder
}

/// Mixes and encodes one tick. `None` if nobody had audio.
pub fn encode_tick<'a>(
    encoder: &mut Encoder,
    voices: impl IntoIterator<Item = &'a [i16]>,
) -> Option<Vec<u8>> {
    let mixed = mix_voices(voices)?;
    let mut packet = vec![0u8; MAX_OPUS_PACKET];
    match encoder.encode(&mixed, &mut packet) {
        Ok(len) => {
            packet.truncate(len);
            Some(packet)
        }
        Err(error) => {
            warn!(?error, "Unable to encode mixed Discord audio: {error}");
            None
        }
    }
}

#[serenity::async_trait]
impl EventHandler for VoiceHandler {
    #[tracing::instrument(skip(self, ctx), fields(self.vc_id = %self.vc_id))]
    async fn act(&self, ctx: &EventContext<'_>) -> Option<Event> {
        if let EventContext::VoiceTick(tick) = ctx {
            if tick.speaking.is_empty() {
                trace!("No one speaking");
                return None;
            }
            if self.received_audio_tx.is_full() {
                debug!("Receive buffer is full");
                return None;
            }
            let voices = tick
                .speaking
                .values()
                .filter_map(|data| data.decoded_voice.as_deref());
            let Some(packet) = encode_tick(&mut self.encoder.lock(), voices) else {
                debug!("Speaking users had no decoded audio");
                return None;
            };
            if self.received_audio_tx.send(packet).is_err() {
                warn!("received_audio rx dropped");
            }
        }
        None
    }
}

#[cfg(test)]
mod tests {
    use opus2::Decoder;

    use super::*;
    use crate::audio_util::RAW_AUDIO_SIZE;

    /// 20 ms of a sine tone, starting at sample `offset` so consecutive frames are continuous.
    fn tone(freq: f64, amplitude: f64, offset: usize) -> Vec<i16> {
        (0..RAW_AUDIO_SIZE)
            .map(|i| {
                let t = (offset + i) as f64 / SAMPLE_RATE as f64;
                (amplitude * (2.0 * std::f64::consts::PI * freq * t).sin()) as i16
            })
            .collect()
    }

    /// Strength of one frequency in a block of samples (Goertzel), normalised by length.
    fn power_at(samples: &[i16], freq: f64) -> f64 {
        let w = 2.0 * std::f64::consts::PI * freq / SAMPLE_RATE as f64;
        let coeff = 2.0 * w.cos();
        let (mut s1, mut s2) = (0.0, 0.0);
        for &x in samples {
            let s0 = x as f64 + coeff * s1 - s2;
            s2 = s1;
            s1 = s0;
        }
        (s1 * s1 + s2 * s2 - coeff * s1 * s2) / (samples.len() as f64).powi(2)
    }

    /// Runs `frames` ticks of the given speakers through the real path: each Discord user's audio is
    /// Opus-encoded (as their client would), decoded (as songbird does), then mixed + encoded by
    /// `encode_tick`, and finally decoded again (as the Simple Voice Chat client does).
    fn round_trip(freqs: &[f64], frames: usize) -> Vec<i16> {
        let mut user_encoders: Vec<Encoder> = freqs
            .iter()
            .map(|_| Encoder::new(SAMPLE_RATE, OPUS_CHANNELS, Application::Voip).unwrap())
            .collect();
        let mut user_decoders: Vec<Decoder> = freqs
            .iter()
            .map(|_| Decoder::new(SAMPLE_RATE, OPUS_CHANNELS).unwrap())
            .collect();
        let mut bridge = new_encoder();
        let mut svc_decoder = Decoder::new(SAMPLE_RATE, OPUS_CHANNELS).unwrap();

        let mut heard = Vec::new();
        for frame in 0..frames {
            let decoded: Vec<Vec<i16>> = freqs
                .iter()
                .enumerate()
                .map(|(u, &f)| {
                    let packet = user_encoders[u]
                        .encode_vec(&tone(f, 6000.0, frame * RAW_AUDIO_SIZE), MAX_OPUS_PACKET)
                        .unwrap();
                    let mut pcm = vec![0i16; RAW_AUDIO_SIZE];
                    let n = user_decoders[u].decode(&packet, &mut pcm, false).unwrap();
                    pcm.truncate(n);
                    pcm
                })
                .collect();
            let packet = encode_tick(&mut bridge, decoded.iter().map(|v| v.as_slice()))
                .expect("speakers had audio");
            let mut pcm = vec![0i16; RAW_AUDIO_SIZE];
            let n = svc_decoder.decode(&packet, &mut pcm, false).unwrap();
            heard.extend_from_slice(&pcm[..n]);
        }
        // Skip the first 100 ms: codec start-up.
        heard.split_off(RAW_AUDIO_SIZE * 5)
    }

    /// Every speaker must come through clearly above background, and at a level close to the loudest
    /// one. (Comparing only against background isn't enough: codec distortion of one tone leaks energy
    /// into other frequencies, so a single speaker can look like several.)
    fn assert_all_heard(freqs: &[f64]) {
        let heard = round_trip(freqs, 50);
        let unrelated = power_at(&heard, 3100.0);
        let powers: Vec<f64> = freqs.iter().map(|&f| power_at(&heard, f)).collect();
        let loudest = powers.iter().cloned().fold(0.0, f64::max);
        for (f, p) in freqs.iter().zip(&powers) {
            assert!(*p > 50.0 * unrelated, "{f} Hz speaker missing: {p} vs background {unrelated}");
            assert!(loudest / p < 4.0, "{f} Hz speaker drowned out: {p} vs loudest {loudest}");
        }
    }

    /// Music-like test signal: a chord with harmonics up to ~12 kHz, a little vibrato and noise.
    fn music(len: usize) -> Vec<f32> {
        let mut seed = 12345u32;
        (0..len)
            .map(|i| {
                let t = i as f64 / SAMPLE_RATE as f64;
                let mut x = 0.0;
                for (k, base) in [220.0, 277.18, 329.63, 440.0].iter().enumerate() {
                    for h in 1..=24 {
                        let f = base * h as f64 * (1.0 + 0.002 * (2.0 * std::f64::consts::PI * 5.0 * t + k as f64).sin());
                        if f < 15000.0 {
                            x += (2.0 * std::f64::consts::PI * f * t + h as f64).sin() / (h as f64);
                        }
                    }
                }
                seed = seed.wrapping_mul(1103515245).wrapping_add(12345);
                x * 0.08 + ((seed >> 16) as f64 / 65536.0 - 0.5) * 0.02
            })
            .map(|x| x as f32)
            .collect()
    }

    /// SNR (dB) of `out` against `reference`, at the best alignment (codecs add delay).
    fn snr_db(reference: &[f32], out: &[f32]) -> f64 {
        let skip = 4800;
        let n = reference.len() - skip - 2000;
        let mut best = f64::MIN;
        for lag in 0..1500 {
            let (mut sig, mut err) = (0.0f64, 0.0f64);
            for i in skip..skip + n {
                let r = reference[i] as f64;
                let o = out[i + lag] as f64;
                sig += r * r;
                err += (r - o) * (r - o);
            }
            best = best.max(10.0 * (sig / err).log10());
        }
        best
    }

    /// One music bot through the whole Discord -> Minecraft chain: the bot's own Opus encode (music bots use
    /// 128 kbps), songbird's decode, our re-encode with `bridge`, and Simple Voice Chat's decode.
    fn music_through(bridge: &mut Encoder) -> f64 {
        let frames = 150;
        let src = music(RAW_AUDIO_SIZE * frames);
        let mut bot = Encoder::new(SAMPLE_RATE, OPUS_CHANNELS, Application::Audio).unwrap();
        bot.set_bitrate(opus2::Bitrate::Bits(128_000)).unwrap();
        let mut songbird = Decoder::new(SAMPLE_RATE, OPUS_CHANNELS).unwrap();
        let mut svc = Decoder::new(SAMPLE_RATE, OPUS_CHANNELS).unwrap();
        let mut out = Vec::new();
        for frame in src.chunks(RAW_AUDIO_SIZE) {
            let pcm: Vec<i16> = frame.iter().map(|x| (x * 32767.0) as i16).collect();
            let p = bot.encode_vec(&pcm, MAX_OPUS_PACKET).unwrap();
            let mut dec = vec![0i16; RAW_AUDIO_SIZE];
            songbird.decode(&p, &mut dec, false).unwrap();
            let p = encode_tick(bridge, [dec.as_slice()]).unwrap();
            let mut heard = vec![0i16; RAW_AUDIO_SIZE];
            svc.decode(&p, &mut heard, false).unwrap();
            out.extend(heard.iter().map(|s| *s as f32 / 32767.0));
        }
        snr_db(&src, &out)
    }

    #[test]
    fn music_comes_through_clearly() {
        let mut old = Encoder::new(SAMPLE_RATE, OPUS_CHANNELS, Application::Voip).unwrap();
        let old_snr = music_through(&mut old);
        let new_snr = music_through(&mut new_encoder());
        println!("music SNR: upstream VoIP encoder {old_snr:.1} dB, ours {new_snr:.1} dB");
        assert!(new_snr > old_snr + 6.0, "ours {new_snr:.1} dB vs upstream {old_snr:.1} dB");
        assert!(new_snr > 15.0, "music SNR only {new_snr:.1} dB");
    }

    #[test]
    fn two_people_talking_at_once_are_both_heard() {
        assert_all_heard(&[440.0, 1250.0]);
    }

    #[test]
    fn three_speakers_are_all_heard() {
        assert_all_heard(&[300.0, 900.0, 1700.0]);
    }

    #[test]
    fn mixing_does_not_make_anyone_quieter() {
        // Each speaker should be about as loud in the mix as when they talk alone.
        let together = round_trip(&[440.0, 1250.0], 50);
        let alone_a = round_trip(&[440.0], 50);
        let alone_b = round_trip(&[1250.0], 50);
        let ratio_a = power_at(&together, 440.0) / power_at(&alone_a, 440.0);
        let ratio_b = power_at(&together, 1250.0) / power_at(&alone_b, 1250.0);
        println!("together/alone power: 440 Hz {ratio_a:.2}, 1250 Hz {ratio_b:.2}");
        assert!(ratio_a > 0.7 && ratio_b > 0.7, "440 Hz {ratio_a:.2}, 1250 Hz {ratio_b:.2}");
    }

    #[test]
    fn single_speaker_still_works() {
        let heard = round_trip(&[700.0], 50);
        assert!(power_at(&heard, 700.0) > 50.0 * power_at(&heard, 3100.0));
    }

    #[test]
    fn nobody_speaking_sends_nothing() {
        let mut encoder = Encoder::new(SAMPLE_RATE, OPUS_CHANNELS, Application::Voip).unwrap();
        assert!(encode_tick(&mut encoder, std::iter::empty()).is_none());
        // A speaking user whose frame decoded to nothing counts as silent.
        let empty: Vec<i16> = Vec::new();
        assert!(encode_tick(&mut encoder, [empty.as_slice()]).is_none());
    }

    #[test]
    fn loud_overlapping_speech_clips_instead_of_wrapping_around() {
        let loud = vec![30000i16; RAW_AUDIO_SIZE];
        let quiet_negative = vec![-30000i16; RAW_AUDIO_SIZE];
        let mixed = mix_voices([loud.as_slice(), loud.as_slice()]).unwrap();
        assert!(mixed.iter().all(|&s| s == i16::MAX));
        let mixed = mix_voices([quiet_negative.as_slice(), quiet_negative.as_slice()]).unwrap();
        assert!(mixed.iter().all(|&s| s == i16::MIN));
    }

    #[test]
    fn odd_frame_lengths_are_padded_or_truncated() {
        let short = vec![100i16; 10];
        let long = vec![50i16; RAW_AUDIO_SIZE * 2];
        let mixed = mix_voices([short.as_slice(), long.as_slice()]).unwrap();
        assert_eq!(mixed[0], 150);
        assert_eq!(mixed[9], 150);
        assert_eq!(mixed[10], 50);
        assert_eq!(mixed[RAW_AUDIO_SIZE - 1], 50);
    }
}
