package dev.glitchmace.shield;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class GlitchShieldPlugin extends JavaPlugin {
    private ShieldItems items;
    private ShieldManager manager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        items = new ShieldItems(this);
        manager = new ShieldManager(this, items);
        getServer().getPluginManager().registerEvents(new ShieldListener(manager, items), this);
        manager.startHudTask();
    }

    @Override
    public void onDisable() {
        if (manager != null) {
            manager.shutdown();
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("/" + label + " <give [player]|reload|resetcooldowns [player]>");
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "give" -> {
                Player target = resolve(sender, args);
                if (target == null) return true;
                target.getInventory().addItem(items.create()).values()
                        .forEach(left -> target.getWorld().dropItemNaturally(target.getLocation(), left));
                sender.sendMessage("Gave the Glitch Shield to " + target.getName() + ".");
            }
            case "reload" -> {
                reloadConfig();
                sender.sendMessage("Glitch Shield config reloaded.");
            }
            case "resetcooldowns" -> {
                Player target = resolve(sender, args);
                if (target == null) return true;
                manager.resetCooldowns(target);
                sender.sendMessage("Reset cooldowns for " + target.getName() + ".");
            }
            default -> sender.sendMessage("Unknown subcommand.");
        }
        return true;
    }

    private Player resolve(CommandSender sender, String[] args) {
        if (args.length >= 2) {
            Player p = Bukkit.getPlayerExact(args[1]);
            if (p == null) sender.sendMessage("Player not found.");
            return p;
        }
        if (sender instanceof Player p) return p;
        sender.sendMessage("Specify a player.");
        return null;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("give", "reload", "resetcooldowns")) {
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            }
        } else if (args.length == 2 && !args[0].equalsIgnoreCase("reload")) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) {
                    out.add(p.getName());
                }
            }
        }
        return out;
    }
}
