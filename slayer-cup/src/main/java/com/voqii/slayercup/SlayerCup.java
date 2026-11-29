package com.voqii.slayercup;

import com.voqii.slayercup.cmd.CupCommand;
import com.voqii.slayercup.config.CupConfig;
import com.voqii.slayercup.guild.FreezeService;
import com.voqii.slayercup.guild.GuildProvider;
import com.voqii.slayercup.guild.NoGuildProvider;
import com.voqii.slayercup.hooks.DiscordWebhook;
import com.voqii.slayercup.hooks.GhostHook;
import com.voqii.slayercup.perf.PerfStats;
import com.voqii.slayercup.rewards.RewardRunner;
import com.voqii.slayercup.store.CupStore;
import com.voqii.slayercup.time.OffsetClock;
import com.voqii.slayercup.ts.BackfillScheduler;
import com.voqii.slayercup.ts.FinishListener;
import com.voqii.slayercup.ts.TsCompat;
import com.voqii.slayercup.ui.Announcer;
import com.voqii.slayercup.ui.ChatViews;
import com.voqii.slayercup.ui.ClientCaps;
import com.voqii.slayercup.ui.CupDialogs;
import com.voqii.slayercup.ui.Messages;
import com.voqii.slayercup.ui.NoticeService;
import com.voqii.slayercup.week.WeekManager;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.List;
import java.util.logging.Level;

/**
 * Slayer Cup: a weekly racing championship built on TimingSystem time trials. Every week a few tracks are featured;
 * each driver's best time of the week on each scores F1 points for the driver and their guild.
 */
public final class SlayerCup extends JavaPlugin {
    private static SlayerCup instance;

    private CupConfig cfg;
    private final Messages messages = new Messages();
    private final CupState state = new CupState();
    private CupStore store;
    private OffsetClock clock;
    private GuildProvider guilds = new NoGuildProvider();
    private FreezeService freeze;
    private CupService service;
    private WeekManager weeks;
    private Announcer announcer;
    private NoticeService notices;
    private ChatViews views;
    private CupDialogs dialogs;
    private ClientCaps caps;
    private RewardRunner rewards;
    private DiscordWebhook webhook;
    private BackfillScheduler backfillScheduler;
    private final PerfStats perfLive = new PerfStats();
    private final PerfStats perfInject = new PerfStats();
    private final PerfStats perfUi = new PerfStats();
    private final PerfStats perfAttr = new PerfStats();
    private boolean started;

    public static SlayerCup get() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;
        // 1. TimingSystem API check
        Plugin ts = Bukkit.getPluginManager().getPlugin("TimingSystem");
        List<String> missing = ts == null ? List.of("TimingSystem plugin") : TsCompat.verify(ts.getClass().getClassLoader());
        if (!missing.isEmpty()) {
            getLogger().severe("TimingSystem API mismatch (missing " + String.join(", ", missing) + "); SlayerCup is disabled.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        getLogger().info("TimingSystem API check OK (" + ts.getPluginMeta().getVersion() + ")");

        // 2. config and messages
        saveDefaultConfig();
        if (!new File(getDataFolder(), "messages.yml").exists()) {
            saveResource("messages.yml", false);
        }
        reloadConfig();
        CupConfig.Parsed parsed = CupConfig.parse(getConfig());
        for (String e : parsed.errors()) {
            getLogger().severe("config.yml " + e + " (using the default for this key)");
        }
        cfg = parsed.config();
        messages.load(new File(getDataFolder(), "messages.yml"), getResource("messages.yml"));

        // 3. storage
        store = new CupStore(new File(getDataFolder(), "cup.db"), getLogger());
        WeekManager.Loaded loaded;
        try {
            store.open();
            loaded = store.await(store.call(WeekManager::load), 10);
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "Couldn't open plugins/SlayerCup/cup.db; SlayerCup is disabled.", e);
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        long offset = 0;
        try {
            offset = Long.parseLong(loaded.meta().getOrDefault("clock_offset_s", "0"));
        } catch (NumberFormatException ignored) {
            // 0
        }
        clock = new OffsetClock(offset);
        if (offset != 0) {
            getLogger().warning("Debug clock offset is active: " + offset + " s (now = " + clock.now() + ")");
        }

        // 4. hooks
        caps = new ClientCaps(this);
        if (Bukkit.getPluginManager().isPluginEnabled("SimpleClans")) {
            try {
                guilds = (GuildProvider) Class.forName("com.voqii.slayercup.guild.SimpleClansProvider")
                        .getDeclaredConstructor().newInstance();
                getLogger().info("SimpleClans found: guild scoring " + (cfg.guildsEnabled ? "on" : "off (guilds.enabled: false)"));
            } catch (ReflectiveOperationException | LinkageError e) {
                getLogger().log(Level.WARNING, "SimpleClans is installed but couldn't be hooked; guild scoring off", e);
                guilds = new NoGuildProvider();
            }
        } else {
            getLogger().info("SimpleClans not found: guild scoring off");
        }
        freeze = new FreezeService(state, store, getLogger(), guilds);
        service = new CupService(this);
        announcer = new Announcer(this);
        notices = new NoticeService(this);
        views = new ChatViews(this);
        dialogs = new CupDialogs(this);
        rewards = new RewardRunner(this);
        webhook = new DiscordWebhook(getLogger());
        weeks = new WeekManager(this);
        if (!GhostHook.isAvailable()) {
            getLogger().info("TimingGhost not found: passed notices use [Drive it]");
        }

        // 5. the cup itself
        try {
            weeks.start(loaded);
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "Couldn't load or open the cup week; SlayerCup is disabled.", e);
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        service.refreshGuildOfRecord();
        service.setReady(true);

        // 6. listeners, command, clock, backfill
        register(new FinishListener(this));
        register(notices);
        if (guilds.available()) {
            try {
                register((Listener) Class.forName("com.voqii.slayercup.guild.GuildListener").getConstructor(SlayerCup.class).newInstance(this));
            } catch (ReflectiveOperationException | LinkageError e) {
                getLogger().log(Level.WARNING, "Couldn't listen to SimpleClans tag changes", e);
            }
        }
        PluginCommand cmd = getCommand("cup");
        if (cmd != null) {
            CupCommand handler = new CupCommand(this);
            cmd.setExecutor(handler);
            cmd.setTabCompleter(handler);
        }
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            try {
                if (com.voqii.slayercup.hooks.PapiHook.register(this)) {
                    getLogger().info("Registered PlaceholderAPI expansion slayercup");
                }
            } catch (LinkageError e) {
                getLogger().log(Level.WARNING, "Couldn't register the PlaceholderAPI expansion", e);
            }
        } else {
            getLogger().info("PlaceholderAPI not found: placeholders off");
        }
        warmUp();
        weeks.startClock();
        backfillScheduler = new BackfillScheduler(this);
        backfillScheduler.start();
        started = true;
        getLogger().info("Week " + state.weekId() + " (" + state.week.label() + ") status=" + state.week.status()
                + " tracks=" + WeekManager.names(state.tracks) + " closes " + java.time.Instant.ofEpochSecond(state.week.endsAt()));
    }

    /**
     * Renders every message once and runs the scoring path on throwaway data, so the first real finish of the day
     * doesn't pay MiniMessage parser and JIT warm-up inside the finish handler.
     */
    private void warmUp() {
        long t0 = System.nanoTime();
        try {
            for (String key : messages.keys()) {
                messages.get(key, Messages.u("track", "x"), Messages.u("player", "x"), Messages.u("pos", 1),
                        Messages.c("guild", Messages.guild(new com.voqii.slayercup.core.GuildRef("x", "x"), true)));
            }
            var engine = new com.voqii.slayercup.core.ScoringEngine(cfg.rules().toRules(List.of()));
            var ft = new com.voqii.slayercup.core.FeaturedTrack(1, -1, "warm", "warm", false);
            var bests = new com.voqii.slayercup.core.WeekBests();
            var before = engine.compute(0, List.of(ft), bests);
            for (int i = 0; i < 50; i++) {
                engine.offer(bests, new com.voqii.slayercup.core.RunRecord(-1, java.util.UUID.nameUUIDFromBytes(new byte[]{(byte) i}),
                        "w" + i, 60_000 - i, i, null, null, null, com.voqii.slayercup.core.Source.INJECT));
                var after = engine.compute(0, List.of(ft), bests);
                com.voqii.slayercup.core.StandingsDiff.diff(before, after, java.util.UUID.nameUUIDFromBytes(new byte[]{(byte) i}), -1,
                        new com.voqii.slayercup.core.StandingsDiff.Rules(10));
                before = after;
            }
        } catch (RuntimeException e) {
            getLogger().log(Level.FINE, "warm-up failed", e);
        }
        getLogger().fine("Warm-up took " + (System.nanoTime() - t0) / 1_000_000 + " ms");
    }

    private void register(Listener l) {
        getServer().getPluginManager().registerEvents(l, this);
    }

    @Override
    public void onDisable() {
        if (weeks != null) weeks.stopClock();
        if (backfillScheduler != null) backfillScheduler.removeHandler();
        Bukkit.getScheduler().cancelTasks(this);
        if (store != null) {
            int dropped = store.close(10);
            if (dropped > 0) getLogger().warning("Shutdown dropped " + dropped + " pending database tasks");
        }
        started = false;
        instance = null;
    }

    /** /cup reload: validates first; on error nothing changes. @return the errors (empty = reloaded) */
    public List<String> reloadAll() {
        File f = new File(getDataFolder(), "config.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        var in = getResource("config.yml");
        if (in != null) {
            y.setDefaults(YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)));
        }
        CupConfig.Parsed parsed = CupConfig.parse(y);
        if (!parsed.errors().isEmpty()) {
            return parsed.errors();
        }
        reloadConfig();
        cfg = parsed.config();
        messages.load(new File(getDataFolder(), "messages.yml"), getResource("messages.yml"));
        service.refreshGuildOfRecord();
        getLogger().info("Reloaded config.yml and messages.yml (week, scoring and track settings apply from the next cup)");
        return List.of();
    }

    // ------------------------------------------------------------------ accessors

    public boolean started() {
        return started;
    }

    public boolean guildsActive() {
        return cfg.guildsEnabled && guilds.available();
    }

    public CupConfig cfg() {
        return cfg;
    }

    public Messages messages() {
        return messages;
    }

    public CupState state() {
        return state;
    }

    public CupStore store() {
        return store;
    }

    public OffsetClock clock() {
        return clock;
    }

    public GuildProvider guilds() {
        return guilds;
    }

    public FreezeService freeze() {
        return freeze;
    }

    public CupService service() {
        return service;
    }

    public WeekManager weeks() {
        return weeks;
    }

    public Announcer announcer() {
        return announcer;
    }

    public NoticeService notices() {
        return notices;
    }

    public ChatViews views() {
        return views;
    }

    public CupDialogs dialogs() {
        return dialogs;
    }

    public ClientCaps caps() {
        return caps;
    }

    public RewardRunner rewards() {
        return rewards;
    }

    public DiscordWebhook webhook() {
        return webhook;
    }

    public PerfStats perfLive() {
        return perfLive;
    }

    /** The UI part of live finishes (action bar, broadcasts, passed notices). */
    public PerfStats perfUi() {
        return perfUi;
    }

    /** Guild attribution of live finishes. */
    public PerfStats perfAttr() {
        return perfAttr;
    }

    public PerfStats perfInject() {
        return perfInject;
    }
}
