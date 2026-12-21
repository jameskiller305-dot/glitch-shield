package dev.glitchmace;

import org.bukkit.*;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Active right-click powers carried by each of the eight Glitched Fragments. */
public final class FragmentAbilities implements Listener {
    private final GlitchMacePlugin plugin;
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    public FragmentAbilities(GlitchMacePlugin plugin) { this.plugin = plugin; }

    @EventHandler
    public void onUse(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack held = event.getPlayer().getInventory().getItemInMainHand();
        int id = Items.fragmentOf(held);
        if (id < 1 || id > 8) return;
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null
                && event.getClickedBlock().getType().isInteractable()) return;
        event.setCancelled(true);
        Player p = event.getPlayer();
        long now = System.currentTimeMillis();
        long ready = cooldowns.getOrDefault(p.getUniqueId(), 0L);
        if (ready > now) {
            p.sendActionBar(Items.line("Fragment cooldown: " + String.format("%.1f", (ready-now)/1000.0) + "s", 0xFF5555));
            return;
        }
        int[] cd = {35, 42, 48, 55, 38, 55, 45, 70};
        cooldowns.put(p.getUniqueId(), now + cd[id-1] * 1000L);
        activate(p, id);
    }

    private void activate(Player p, int id) {
        Location c = p.getLocation().clone().add(0, 0.4, 0);
        World w = p.getWorld();
        double radius = id == 8 ? 13 : (id == 6 || id == 2 ? 10 : 8);
        int color = Items.FRAG_COLORS[id-1];
        w.playSound(c, Sound.BLOCK_BEACON_POWER_SELECT, 1.8f, 0.55f + id * 0.12f);
        w.spawnParticle(Particle.DUST, c, 100, 2.5, 1.5, 2.5, 0,
                new Particle.DustOptions(Color.fromRGB(color), 2.4f));
        switch (id) {
            case 1 -> { // Nullification
                for (LivingEntity e : targets(c, radius, p)) {
                    e.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 140, 2));
                    e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 2));
                    e.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 100, 200));
                    e.getWorld().spawnParticle(Particle.REVERSE_PORTAL, e.getLocation().add(0,1,0), 35, .5,.7,.5,.08);
                }
                p.sendActionBar(Items.line("NULLIFICATION", color));
            }
            case 2 -> { // Overflow
                for (LivingEntity e : targets(c, radius, p)) {
                    e.damage(13, p);
                    Vector v = e.getLocation().toVector().subtract(c.toVector()).normalize().multiply(2.1).setY(1.05);
                    e.setVelocity(v);
                }
                w.spawnParticle(Particle.EXPLOSION, c, 14, 3, 1.5, 3, .1);
                p.sendActionBar(Items.line("OVERFLOW", color));
            }
            case 3 -> { // Segfault
                for (LivingEntity e : targets(c, radius, p)) {
                    for (int i=0;i<4;i++) {
                        final int hit = i;
                        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (e.isValid() && !e.isDead() && p.isOnline()) {
                                e.damage(4.5, p);
                                e.getWorld().spawnParticle(Particle.CRIT, e.getLocation().add(0,1,0), 16, .35,.5,.35,.2);
                            }
                        }, hit * 8L);
                    }
                }
                p.sendActionBar(Items.line("SEGMENTATION FAULT", color));
            }
            case 4 -> { // Stack
                for (LivingEntity e : targets(c, radius, p)) {
                    e.damage(7, p);
                    e.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 160, 0));
                    e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 1));
                }
                for (int i=0;i<6;i++) {
                    double a = Math.PI*2*i/6;
                    Location l = c.clone().add(Math.cos(a)*3, .2, Math.sin(a)*3);
                    w.spawnParticle(Particle.PORTAL, l, 45, .35, .8, .35, .2);
                }
                p.sendActionBar(Items.line("MEMORY OVERLOAD", color));
            }
            case 5 -> { // Leak
                double drained = 0;
                for (LivingEntity e : targets(c, radius, p)) {
                    double amount = Math.min(12, Math.max(0, e.getHealth()-1));
                    if (amount > 0) { e.damage(amount, p); drained += amount; }
                }
                p.setHealth(Math.min(p.getMaxHealth(), p.getHealth() + Math.min(16, drained * .55)));
                p.sendActionBar(Items.line("DATA DRAIN", color));
            }
            case 6 -> { // Kernel Panic
                for (LivingEntity e : targets(c, radius, p)) {
                    e.damage(16, p);
                    e.setVelocity(e.getVelocity().setY(1.35));
                    e.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 60, 0));
                }
                w.spawnParticle(Particle.EXPLOSION_EMITTER, c, 3, 2, 1, 2, 0);
                p.sendActionBar(Items.line("KERNEL PANIC", color));
            }
            case 7 -> { // Deadlock
                for (LivingEntity e : targets(c, radius, p)) {
                    e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 8));
                    e.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 100, 200));
                    e.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 100, 3));
                    e.setVelocity(new Vector(0,0,0));
                }
                p.sendActionBar(Items.line("DEADLOCK", color));
            }
            case 8 -> { // Fatal
                for (LivingEntity e : targets(c, radius, p)) {
                    e.damage(22, p);
                    e.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 100, 1));
                    e.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 100, 0));
                }
                w.spawnParticle(Particle.EXPLOSION_EMITTER, c, 6, 4, 2, 4, 0);
                p.sendActionBar(Items.line("FATAL SYSTEM FAILURE", color));
            }
        }
    }

    private java.util.List<LivingEntity> targets(Location c, double radius, Player owner) {
        java.util.List<LivingEntity> out = new java.util.ArrayList<>();
        for (LivingEntity e : c.getNearbyLivingEntities(radius, radius, radius)) {
            if (e.equals(owner) || e.isDead() || (e instanceof Player pl &&
                    (pl.getGameMode() == GameMode.CREATIVE || pl.getGameMode() == GameMode.SPECTATOR))) continue;
            out.add(e);
        }
        return out;
    }
}
