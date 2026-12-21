package dev.glitchmace.shield;

import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;

public final class ShieldListener implements Listener {
    private final ShieldManager manager;
    private final ShieldItems items;

    public ShieldListener(ShieldManager manager, ShieldItems items) {
        this.manager = manager;
        this.items = items;
    }

    /** F key: cast the selected ability. Shift + F: cycle the selected ability. */
    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        boolean holding = items.isGlitchShield(p.getInventory().getItemInMainHand())
                || items.isGlitchShield(p.getInventory().getItemInOffHand());
        if (!holding || !p.hasPermission("glitchshield.use")) return;
        e.setCancelled(true);
        if (p.isSneaking()) {
            manager.cycle(p);
        } else {
            manager.cast(p, manager.data(p).selected);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p) {
            manager.handleIncomingDamage(p, e);
        }
    }

    /** Reflected projectiles hit harder. */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onProjectileDamage(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Projectile proj) {
            manager.boostReflected(proj, e);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent e) {
        if (e.getHitEntity() instanceof Player p) {
            manager.tryReflect(p, e);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        manager.endFirewall(e.getPlayer(), false);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        manager.endFirewall(e.getEntity(), false);
        manager.data(e.getEntity()).reflectUntil = 0;
    }
}
