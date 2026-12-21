package dev.glitchmace.shield;

import org.bukkit.scheduler.BukkitTask;

import java.util.EnumMap;
import java.util.Map;

public final class PlayerData {
    public double energy;
    public Ability selected = Ability.ERROR_REFLECTION;
    public final Map<Ability, Long> cooldownEnd = new EnumMap<>(Ability.class);
    public long reflectUntil;

    // Firewall state (null task = inactive)
    public BukkitTask firewallTask;
    public long firewallEnd;
    public double stored;

    public boolean firewallActive() {
        return firewallTask != null;
    }
}
