package Commands;

import Utils.ConfigManagement;
import Utils.KudosUtils.*;
import Utils.UrbanceDebug;
import Utils.WorkaroundManagement;
import de.urbance.Main;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class Kudo implements CommandExecutor, TabCompleter {
    private Main plugin;
    private KudosMessage kudosMessage;
    private KudosManagement kudosManagement;
    private FileConfiguration locale;
    private FileConfiguration config;

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (WorkaroundManagement.isLegacyConfig || WorkaroundManagement.isSQLMigrationNeeded || WorkaroundManagement.isConfigMigrationNeeded) {
            return false;
        }

        this.plugin = Main.getPlugin(Main.class);
        this.locale = ConfigManagement.getLocalesConfig();
        this.config = ConfigManagement.getConfig();
        this.kudosMessage = new KudosMessage(plugin);
        this.kudosManagement = new KudosManagement();
        String reason = null;
        if (config.getBoolean("kudo-award.general-settings.enable-reasons") && args.length > 1)
            reason = kudosManagement.getReason(args, 2);
        if (!validateInput(args, sender, reason)) return false;

        awardKudo(sender, args, reason);
        return false;
    }

    private void awardKudo(CommandSender sender, String[] args, String reason) {
        Player targetPlayer = findVisibleTarget(sender, args[0]);
        if (targetPlayer == null) return;

        if (!playerCanReceiveKudo(sender, targetPlayer)) return;
        if (kudosManagement.isMilestone(targetPlayer)) {
            if (!new KudosMilestone().sendMilestone(sender, targetPlayer, reason)) {
                return;
            }
        } else {
            if (!new KudosAward().sendKudoAward(sender, targetPlayer, reason)) return;
        }
    }

    private boolean playerCanReceiveKudo(CommandSender sender, Player targetPlayer) {
        if (!validatePlayerCooldown(sender)) return false;

        KudosLimitation kudosLimitation = new KudosLimitation();

        if (config.getBoolean("kudo-award.limitation.enabled") && kudosLimitation.playerReachedLimitation(targetPlayer)) {
            String messagePlayerReceivedTooManyKudos = locale.getString("error.player-received-too-many-kudos-last-time");

            Map<String, String> placeholder = new HashMap<>();
            placeholder.put("kudos_targetplayer_name", targetPlayer.getName());

            kudosMessage.sendSender(sender, kudosMessage.setPlaceholders(messagePlayerReceivedTooManyKudos, placeholder));
            return false;
        } else {
            return true;
        }

    }

    private boolean validateInput(String[] args, CommandSender sender, String reason) {
        if (!(sender.hasPermission("kudos.player.award") || sender.hasPermission("kudos.player.*"))) {
            kudosMessage.noPermission(sender);
            return false;
        }
        if (args.length == 0) {
            kudosMessage.sendSender(sender, locale.getString("error.specify-player"));
            return false;
        }
        Player target = findVisibleTarget(sender, args[0]);
        if (target == null) {
            Map<String, String> placeholderValues = new HashMap<>();
            placeholderValues.put("kudos_targetplayer_name", args[0]);
            kudosMessage.sendSender(sender, kudosMessage.setPlaceholders(locale.getString("error.player-not-online"), placeholderValues));
            return false;
        }
        if (sender == target) {
            kudosMessage.sendSender(sender, locale.getString("error.cant-give-yourself-kudo"));
            return false;
        }
        if (args.length > 1) {
            if (config.getBoolean("kudo-award.general-settings.enable-reasons")) {
                int maximumReasonLength = config.getInt("kudo-award.general-settings.reason-length");
                if (reason.length() < maximumReasonLength) {
                    return true;
                }
                kudosMessage.sendSender(sender, locale.getString("error.award-reason-is-too-long").replace("%kudos_maximum_award_reason_chars%", String.valueOf(maximumReasonLength)));
                return false;
            }
            kudosMessage.wrongUsage(sender);
            return false;
        }
        return true;
    }

    // voqii: resolve the target the same way the sender sees the server. A vanished player the
    // sender can't see is treated exactly like an offline one (same "not online" message), so
    // /kudo can't be used to award, or to probe for, vanished staff. Staff who can see vanished
    // players (canSee == true) are unaffected. Exact name first, then a unique-ish prefix match
    // over visible players only (Bukkit.getPlayer's prefix match would happily pick a vanished one).
    static Player findVisibleTarget(CommandSender sender, String name) {
        // An exact (case-insensitive) name always means that player: if they're hidden from the
        // sender, the answer is "not online", never a fallback to some longer visible name
        // (Staff vanished + "/kudo Staff" must not award Staff2).
        Player exact = Bukkit.getPlayerExact(name);
        if (exact != null) return canSee(sender, exact) ? exact : null;

        String lower = name.toLowerCase(Locale.ROOT);
        Player best = null;
        int bestDelta = Integer.MAX_VALUE;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!canSee(sender, p)) continue;
            String pn = p.getName().toLowerCase(Locale.ROOT);
            if (!pn.startsWith(lower)) continue;
            int delta = pn.length() - lower.length();
            if (delta < bestDelta) { best = p; bestDelta = delta; }
            if (delta == 0) break;
        }
        return best;
    }

    static boolean canSee(CommandSender sender, Player target) {
        return !(sender instanceof Player) || ((Player) sender).canSee(target);
    }

    private boolean validatePlayerCooldown(CommandSender sender) {
        UrbanceDebug.sendInfo("Step: Kudos.Award.Validate.Cooldown");

        // voqii: anything that isn't a player (console, RCON, command blocks) has no cooldown
        if (!(sender instanceof Player))
            return true;

        UUID senderUUID = ((Player) sender).getUniqueId();

        UrbanceDebug.sendInfo(sender.getName() + " kudos to a player");
        UrbanceDebug.sendInfo("senderUUID: " + senderUUID);
        UrbanceDebug.sendInfo("Date: " + LocalDateTime.now());

        int totalAwardedKudos = plugin.data.getTotalAwardedKudos(senderUUID);

        if (totalAwardedKudos == -1) {
            kudosMessage.sendSender(sender, locale.getString("error.something-went-wrong-please-contact-server-administrator"));
            return false;
        }

        UrbanceDebug.sendInfo("totalAwardedKudos: " + totalAwardedKudos);

        if (totalAwardedKudos == 0)
            return true;

        String stringLastKudoAwardedAt = plugin.data.getLastKudoAwardedDateFromPlayer(senderUUID);

        if (stringLastKudoAwardedAt == null ) {
            kudosMessage.sendSender(sender, locale.getString("error.something-went-wrong-please-contact-server-administrator"));
            return false;
        }

        DateTimeFormatter dateFormat = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

        LocalDateTime lastKudoAwardedAt = LocalDateTime.parse(stringLastKudoAwardedAt, dateFormat);
        LocalDateTime nextKudoCanAwardedAt = lastKudoAwardedAt.plusSeconds(config.getLong("kudo-award.general-settings.cooldown"));

        UrbanceDebug.sendInfo("lastKudoAwardedAt: " + lastKudoAwardedAt);
        UrbanceDebug.sendInfo("nextKudoCanAwardedAt:  " + nextKudoCanAwardedAt);

        if (LocalDateTime.now().isAfter(nextKudoCanAwardedAt))
            return true;

        Long secondsUntilNextKudoCanAwarded = Duration.between(LocalDateTime.now(), nextKudoCanAwardedAt).getSeconds();

        if (secondsUntilNextKudoCanAwarded >= 0) {
            UrbanceDebug.sendInfo("secondsUntilNextKudoCanAwarded: " + secondsUntilNextKudoCanAwarded);

            Map<String, String> placeholderValues = new HashMap<>();
            placeholderValues.put("kudos_cooldown", String.valueOf(secondsUntilNextKudoCanAwarded));

            kudosMessage.sendSender(sender, kudosMessage.setPlaceholders(locale.getString("error.must-wait-before-use-again"), placeholderValues));

            return false;
        }

        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        List<String> commandArguments = new ArrayList<>();
        List<String> tabCompletions = new ArrayList<>();
        FileConfiguration config = Main.getPlugin(Main.class).config;

        if (!(sender.hasPermission("kudos.player.award") || sender.hasPermission("kudos.player.*")))
            return commandArguments;

        if (WorkaroundManagement.isConfigMigrationNeeded) {
            return tabCompletions;
        }

        switch (args.length) {
            case 1 -> {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    if (!canSee(sender, player)) continue; // vanished
                    commandArguments.add(player.getName());
                }
                StringUtil.copyPartialMatches(args[0], commandArguments, tabCompletions);
            }
            case 2 -> {
                if (config.getBoolean("kudo-award.general-settings.enable-reasons")) {
                    tabCompletions.add("reason");
                }
                StringUtil.copyPartialMatches(args[1], commandArguments, tabCompletions);
            }
        }
        return tabCompletions;
    }
}
