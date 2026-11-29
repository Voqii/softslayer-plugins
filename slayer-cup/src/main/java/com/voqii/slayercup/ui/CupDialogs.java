package com.voqii.slayercup.ui;

import com.voqii.slayercup.CupState;
import com.voqii.slayercup.SlayerCup;

import com.voqii.slayercup.core.FeaturedTrack;
import com.voqii.slayercup.core.GuildContribution;
import com.voqii.slayercup.core.GuildStanding;

import com.voqii.slayercup.hooks.GhostHook;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.voqii.slayercup.ui.Messages.c;
import static com.voqii.slayercup.ui.Messages.u;

/** The /cup dialog screens (§4.2). Built from the immutable standings snapshot. */
public final class CupDialogs {
    private static final int W2 = 148;

    private final SlayerCup plugin;

    public CupDialogs(SlayerCup plugin) {
        this.plugin = plugin;
    }

    private Messages msg() {
        return plugin.messages();
    }

    private String label(String key) {
        return Messages.plain(msg().get(key));
    }

    private ActionButton close() {
        return Kit.button(label("dialog.button-close"), 200, Kit::close);
    }

    private ActionButton back() {
        return Kit.button(label("dialog.button-back"), W2, this::main);
    }

    private static List<DialogBody> bodies(List<Component> lines) {
        List<DialogBody> out = new ArrayList<>();
        for (Component l : lines) out.add(Kit.body(l));
        return out;
    }

    public void main(Player p) {
        CupState s = plugin.state();
        ChatViews v = plugin.views();
        List<Component> lines = new ArrayList<>();
        var w = s.week;
        lines.add(msg().get("dialog.main-week", u("week", ChatViews.weekLabel(w.label())), u("season", w.season()),
                u("week_in_season", w.weekInSeason()), u("season_length", plugin.cfg().seasonLength),
                u("closes_in", v.closesIn()), u("closes_at", v.when(w.endsAt()))));
        lines.add(v.transferLine(true));
        lines.add(v.youLine(p.getUniqueId(), true));
        if (s.tracks.isEmpty()) lines.add(msg().get("no-tracks"));
        for (FeaturedTrack t : s.tracks) lines.add(v.trackLine(t, p.getUniqueId()));
        Component hint = v.gainHint(p.getUniqueId());
        if (hint != null) lines.add(hint);

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(Kit.button(label("dialog.button-drivers"), W2, this::drivers));
        buttons.add(Kit.button(label("dialog.button-guilds"), W2, this::guilds));
        for (FeaturedTrack t : s.tracks) {
            buttons.add(Kit.button(t.displayName(), W2, pl -> track(pl, t.trackId())));
        }
        buttons.add(Kit.button(label("dialog.button-season"), W2, this::season));
        buttons.add(Kit.button(label("dialog.button-how"), W2, this::how));
        Kit.show(p, Kit.menu(msg().get("dialog.title"), bodies(lines), buttons, 2, close()));
    }

    public void track(Player p, int trackId) {
        FeaturedTrack t = plugin.state().track(trackId);
        if (t == null) {
            main(p);
            return;
        }
        List<Component> lines = plugin.views().track(t, p.getUniqueId(), 10, false);
        List<ActionButton> buttons = new ArrayList<>();
        String cmd = t.commandName();
        buttons.add(Kit.button(label("dialog.button-drive"), W2, pl -> {
            Kit.close(pl);
            pl.performCommand("tt " + cmd);
        }));
        if (GhostHook.isAvailable()) {
            buttons.add(Kit.button(label("dialog.button-ghost"), W2, pl -> pl.performCommand("cup race " + cmd)));
        }
        buttons.add(back());
        Kit.show(p, Kit.menu(Component.text(t.displayName()), bodies(lines), buttons, 2, close()));
    }

    public void drivers(Player p) {
        List<Component> lines = plugin.views().drivers(p.getUniqueId(), 1, plugin.cfg().dialogTop, false);
        Kit.show(p, Kit.menu(msg().get("dialog.title-drivers"), bodies(lines), List.of(back()), 1, close()));
    }

    public void guilds(Player p) {
        List<Component> lines = new ArrayList<>();
        if (!plugin.guildsActive()) {
            lines.add(msg().get("guilds-off"));
        } else if (plugin.state().standings.guilds().isEmpty()) {
            lines.add(msg().get("chat.empty"));
        } else {
            for (GuildStanding g : plugin.state().standings.guilds()) {
                Map<UUID, Integer> per = new LinkedHashMap<>();
                Map<UUID, String> names = new LinkedHashMap<>();
                for (GuildContribution gc : g.counted()) {
                    per.merge(gc.uuid(), gc.points(), Integer::sum);
                    names.put(gc.uuid(), gc.name());
                }
                String drivers = per.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue())
                        .map(e -> names.get(e.getKey()) + " " + e.getValue()).collect(Collectors.joining(", "));
                lines.add(Component.text("P" + g.position() + " ").append(Messages.guild(g.guild(), true))
                        .append(Component.text(" " + g.points() + " pts · " + drivers)));
            }
        }
        Kit.show(p, Kit.menu(msg().get("dialog.title-guilds"), bodies(lines), List.of(back()), 1, close()));
    }

    public void season(Player p) {
        CupState.SeasonView sv = plugin.state().season;
        List<Component> lines = new ArrayList<>();
        lines.add(msg().get("chat.season-title", u("season", sv.season()), u("weeks", sv.weeks())));
        lines.addAll(plugin.views().season(10, 5, false));
        Kit.show(p, Kit.menu(msg().get("dialog.title-season", u("season", sv.season())), bodies(lines), List.of(back()), 1, close()));
    }

    public void how(Player p) {
        List<Component> lines = new ArrayList<>();
        for (String l : msg().list("dialog.how-it-works")) lines.add(Component.text(l));
        Kit.show(p, Kit.menu(msg().get("dialog.title-how"), bodies(lines), List.of(back()), 1, close()));
    }

    public static void closeFor(Player p) {
        Kit.close(p);
    }

    public static void forget(UUID uuid) {
        Kit.forget(uuid);
    }

}
