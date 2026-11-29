use std::{
    ops::Deref,
    sync::{atomic::AtomicBool, Arc},
    thread,
    time::{Duration, Instant},
};

use dashmap::DashMap;
use eyre::{eyre, Context as _, Report};
use opus2::Decoder;
use parking_lot::{Mutex, RwLock};
use serenity::all::{ChannelId, GuildId, Http, UserId};
use songbird::{
    driver::{Channels, DecodeConfig, DecodeMode, SampleRate},
    Config, Songbird,
};
use tokio::task::AbortHandle;
use tracing::{debug, info, trace, warn};

use crate::audio_util::{RawAudio, MAX_AUDIO_BUFFER};
use crate::runtime::RUNTIME;

mod discord_receive;
mod discord_speak;
mod jni;
mod log_in;
mod start;
mod svc_receive;
mod text;

pub use text::Click;

type SenderId = i32;

struct Sender {
    audio_buffer_tx: flume::Sender<RawAudio>,
    audio_buffer_rx: flume::Receiver<RawAudio>,
    decoder: Mutex<Decoder>,
    last_audio_received: Mutex<Option<Instant>>,
    /// Jitter-buffer state for playing this sender into Discord (see `discord_speak`).
    playout: Mutex<discord_speak::Playout>,
}

struct DiscordBot {
    token: String,
    pub vc_id: ChannelId,
    songbird: Arc<Songbird>,
    state: RwLock<State>,
    received_audio_tx: flume::Sender<Vec<u8>>,
    received_audio_rx: flume::Receiver<Vec<u8>>,
    client_task: Mutex<Option<AbortHandle>>,
    /// Who is in our voice channel right now (user -> is a bot), kept up to date from the gateway.
    voice_members: Arc<DashMap<UserId, bool>>,
    /// Set once the gateway has sent our guild, so `voice_members` is complete.
    guild_seen: Arc<AtomicBool>,
    clicks_tx: flume::Sender<Click>,
    clicks_rx: flume::Receiver<Click>,
    guild_id: Mutex<Option<GuildId>>,
}

enum State {
    NotLoggedIn,
    LoggingIn,
    LoggedIn {
        http: Arc<Http>,
    },
    Started {
        http: Arc<Http>,
        guild_id: GuildId,
        senders: Arc<DashMap<i32, Sender>>,
    },
}

impl DiscordBot {
    /// `udp_port`: local UDP port for the voice connection, 0 = random (see songbird's `Config::udp_bind_port`).
    pub fn new(token: String, vc_id: ChannelId, udp_port: u16) -> DiscordBot {
        let (received_audio_tx, received_audio_rx) = flume::bounded(MAX_AUDIO_BUFFER);
        let (clicks_tx, clicks_rx) = flume::bounded(64);
        DiscordBot {
            token,
            vc_id,
            songbird: {
                // Decode to the format Simple Voice Chat uses (48 kHz mono, 20 ms frames), so
                // discord_receive can mix everyone who's talking.
                let songbird_config = Config::default()
                    .decode_mode(DecodeMode::Decode(DecodeConfig::new(
                        Channels::Mono,
                        SampleRate::Hz48000,
                    )))
                    .udp_bind_port((udp_port != 0).then_some(udp_port));
                Songbird::serenity_from_config(songbird_config)
            },
            state: RwLock::new(State::NotLoggedIn),
            received_audio_tx,
            received_audio_rx,
            client_task: Mutex::new(None),
            voice_members: Arc::new(DashMap::new()),
            guild_seen: Arc::new(AtomicBool::new(false)),
            clicks_tx,
            clicks_rx,
            guild_id: Mutex::new(None),
        }
    }

    pub fn is_started(&self) -> bool {
        if let Some(lock) = self.state.try_read() {
            matches!(*lock, State::Started { .. })
        } else {
            // if the write lock is being held, the bot is currently
            // logging in, starting, or stopping, so it's not started
            false
        }
    }

    #[tracing::instrument(skip(self), fields(self.vc_id = %self.vc_id))]
    fn disconnect(&self, guild_id: GuildId) {
        let mut tries = 0;
        loop {
            if let Err(error) = RUNTIME.block_on(self.songbird.remove(guild_id)) {
                warn!(?error, "Failed to disconnect from the call: {error}");
                tries += 1;
            } else {
                info!("Successfully disconnected from call");
                break;
            }

            if tries < 5 {
                info!("Trying to disconnect again in 500 milliseconds");
                thread::sleep(Duration::from_millis(500));
            } else {
                warn!("Giving up on call disconnection");
                break;
            }
        }
    }

    #[tracing::instrument(skip(self), fields(self.vc_id = %self.vc_id))]
    pub fn stop(&mut self) -> Result<(), Report> {
        let mut state_lock = self.state.write();

        let State::Started { http, guild_id, .. } = &*state_lock else {
            info!("Bot is not started");
            return Ok(());
        };

        self.disconnect(*guild_id);

        // senders will be dropped here and the decoders will free themselves (thanks Rust)
        *state_lock = State::LoggedIn { http: http.clone() };

        Ok(())
    }

    pub fn block_for_speaking_opus_data(&self) -> Result<Vec<u8>, Report> {
        // If we don't have a timeout, the sender thread will continue to block when the bot stops
        self.received_audio_rx
            .recv_timeout(Duration::from_secs(1))
            .wrap_err("failed to recv receive_audio")
    }

    #[tracing::instrument(skip(self), fields(self.vc_id = %self.vc_id))]
    pub fn reset_senders(&self) -> Result<(), Report> {
        /// Make sure to mirror this value on the Java side (`DiscordBot.MILLISECONDS_UNTIL_RESET`)
        const DURATION_UNTIL_RESET: Duration = Duration::from_millis(1000);

        trace!("Getting state read lock");

        let State::Started { senders, .. } = &*self.state.read() else {
            return Err(eyre!("Bot is not started"));
        };

        debug!("Resetting senders");

        let now = Instant::now();
        for sender in senders.deref() {
            let id = sender.key();
            let sender = sender.value();
            let mut lock = sender.last_audio_received.lock();
            if let Some(last_audio_received) = *lock {
                if now.duration_since(last_audio_received) > DURATION_UNTIL_RESET {
                    *lock = None;
                    drop(lock); // drop it before reset in case reset takes a while
                    if let Err(error) = sender.decoder.lock().reset_state() {
                        // realistically this shouldn't ever happen but if
                        // it does we don't want to skip other resets so
                        // just debug log the error
                        info!(?error, "error when resetting decoder: {error}");
                    } else {
                        debug!(id, "Reset");
                    }
                }
            }
        }

        debug!("Reset senders");

        Ok(())
    }
}

impl Drop for DiscordBot {
    #[tracing::instrument(skip(self), fields(self.vc_id = %self.vc_id))]
    fn drop(&mut self) {
        if let Some(client_task) = &*self.client_task.lock() {
            info!("Aborting client task");
            client_task.abort();
        }
    }
}
