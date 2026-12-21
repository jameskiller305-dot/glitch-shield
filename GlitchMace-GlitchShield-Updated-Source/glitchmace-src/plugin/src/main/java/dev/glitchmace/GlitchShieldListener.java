package dev.glitchmace;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.util.Vector;

import java.util.*;

/** Glitch Shield: defensive passives, three active actions and the Firewall ultimate. */
public final class GlitchShieldListener implements Listener {
    private final GlitchMacePlugin plugin;
    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Long> reflectionUntil = new HashMap<>();
    private final Map<UUID, Long> firewallUntil = new HashMap<>();
    private final Map<UUID, Integer> blockedHits = new HashMap<>();
    private final Map<UUID, Double> storedDamage = new HashMap<>();
    private final Map<UUID, Integer> charge = new HashMap<>();
    private final Random random = new Random();

    public GlitchShieldListener(GlitchMacePlugin plugin) { this.plugin = plugin; }

    private double cfg(String path, double fallback) {
        return plugin.getConfig().getDouble("shield." + path, fallback);
    }
    private boolean hasShield(Player p) {
        return Items.isGlitchShield(p.getInventory().getItemInMainHand())
                || Items.isGlitchShield(p.getInventory().getItemInOffHand());
    }
    private boolean ready(Player p, String id, double seconds) {
        long now = System.currentTimeMillis();
        long end = cooldowns.getOrDefault(p.getUniqueId() + ":" + id, 0L);
        if (end > now) {
            p.sendActionBar(Items.line("Cooldown: " + String.format(Locale.US, "%.1f", (end-now)/1000.0) + "s", 0xFF5555));
            return false;
        }
        cooldowns.put(p.getUniqueId() + ":" + id, now + (long)(seconds * 1000));
        return true;
    }
    private List<LivingEntity> targets(Player p, double radius) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : p.getNearbyEntities(radius, radius, radius)) {
            if (!(e instanceof LivingEntity living) || e.equals(p) || e.isDead()) continue;
            if (e instanceof Player other && (other.getGameMode() == GameMode.CREATIVE || other.getGameMode() == GameMode.SPECTATOR)) continue;
            out.add(living);
        }
        return out;
    }
    private void particles(Location at, int count) {
        World w = at.getWorld();
        if (w == null) return;
        w.spawnParticle(Particle.DUST, at, count, .55, .65, .55, 0,
                new Particle.DustOptions(Color.fromRGB(30, 90, 255), 1.25f));
        w.spawnParticle(Particle.DUST, at, Math.max(4, count/2), .45, .55, .45, 0,
                new Particle.DustOptions(Color.fromRGB(255, 35, 100), 1.15f));
        w.spawnParticle(Particle.END_ROD, at, Math.max(2, count/5), .35, .5, .35, .01);
    }

    // F: a short defensive window that sends projectiles back and punishes melee attackers.
    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (!hasShield(p)) return;
        e.setCancelled(true);
        if (!ready(p, "reflection", cfg("error-reflection.cooldown", 20))) return;
        int ticks = (int)(cfg("error-reflection.duration", 4) * 20);
        reflectionUntil.put(p.getUniqueId(), System.currentTimeMillis() + ticks * 50L);
        particles(p.getLocation().add(0, 1, 0), 28);
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1f, .65f);
        p.sendActionBar(Items.line("ERROR REFLECTION — GUARD ACTIVE", 0x55DFFF));
    }

    // Sneak + right-click: radial shield bash.
    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!hasShield(p) || !p.isSneaking()) return;
        if (e.getClickedBlock() != null && e.getClickedBlock().getType().isInteractable()) return;
        e.setCancelled(true);
        systemCrash(p);
    }

    private void systemCrash(Player p) {
        if (!ready(p, "system-crash", cfg("system-crash.cooldown", 30))) return;
        double radius = cfg("system-crash.radius", 6.5);
        Location center = p.getLocation();
        particles(center.add(0, .2, 0), 65);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_IRON_GOLEM_ATTACK, 1f, .55f);
        for (LivingEntity target : targets(p, radius)) {
            Vector push = target.getLocation().toVector().subtract(p.getLocation().toVector()).normalize().multiply(1.35);
            push.setY(.48);
            target.setVelocity(push);
            target.damage(cfg("system-crash.damage", 7), p);
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 70, 1, false, true, true));
            target.getWorld().spawnParticle(Particle.CRIT, target.getLocation().add(0, 1, 0), 12, .35, .45, .35, .08);
        }
    }

    // Q: Firewall ultimate, charged by blocking attacks.
    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        Player p = e.getPlayer();
        if (!hasShield(p)) return;
        e.setCancelled(true);
        firewall(p);
    }

    private void firewall(Player p) {
        int current = charge.getOrDefault(p.getUniqueId(), 0);
        int needed = (int)cfg("firewall.charge-needed", 100);
        if (current < needed) {
            p.sendActionBar(Items.line("FIREWALL CHARGE: " + current + "%", 0xFF5577));
            return;
        }
        if (!ready(p, "firewall", cfg("firewall.cooldown", 120))) return;
        charge.put(p.getUniqueId(), 0);
        long duration = (long)(cfg("firewall.duration", 8) * 1000);
        firewallUntil.put(p.getUniqueId(), System.currentTimeMillis() + duration);
        storedDamage.put(p.getUniqueId(), 0.0);
        p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, (int)(duration/50), 2, false, false, true));
        p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, (int)(duration/50), 2, false, false, true));
        p.sendTitle("§c§lFIREWALL", "§8SYSTEM PROTECTION ENABLED", 5, (int)(duration/50), 10);
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1f, .55f);
        particles(p.getLocation().add(0, 1, 0), 80);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            double stored = storedDamage.getOrDefault(p.getUniqueId(), 0.0);
            double radius = cfg("firewall.radius", 9);
            double blastDamage = Math.min(cfg("firewall.max-blast-damage", 18), cfg("firewall.base-blast-damage", 7) + stored * .65);
            Location at = p.getLocation();
            particles(at, 120);
            p.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 1f, .65f);
            for (LivingEntity target : targets(p, radius)) {
                target.damage(blastDamage, p);
                Vector v = target.getLocation().toVector().subtract(at.toVector()).normalize().multiply(1.7);
                v.setY(.65);
                target.setVelocity(v);
            }
            firewallUntil.remove(p.getUniqueId());
            storedDamage.remove(p.getUniqueId());
        }, Math.max(1L, (long)(cfg("firewall.duration", 8) * 20)));
    }

    // Corrupted Barrier and Data Corruption trigger when the shield takes block wear.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onShieldBlock(PlayerItemDamageEvent e) {
        Player p = e.getPlayer();
        if (!Items.isGlitchShield(e.getItem())) return;
        UUID id = p.getUniqueId();
        int value = Math.min(100, charge.getOrDefault(id, 0) + (int)cfg("firewall.charge-per-block", 18));
        charge.put(id, value);
        p.sendActionBar(Items.line("FIREWALL CHARGE: " + value + "%", 0x55DFFF));

        if (random.nextDouble() < cfg("corrupted-barrier.negate-durability-chance", .25)) {
            e.setCancelled(true);
            particles(p.getLocation().add(0, 1, 0), 12);
        }
        int count = blockedHits.merge(id, 1, Integer::sum);
        if (count >= (int)cfg("data-corruption.blocks-required", 3)) {
            blockedHits.put(id, 0);
            dataCorruption(p);
        }
    }

    private void dataCorruption(Player p) {
        double radius = cfg("data-corruption.radius", 5.5);
        Location at = p.getLocation();
        particles(at.add(0, .5, 0), 42);
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, .8f, .55f);
        for (LivingEntity target : targets(p, radius)) {
            target.damage(cfg("data-corruption.damage", 2.5), p);
            target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 60, 0, false, true, true));
        }
    }

    // Guard window: reflect incoming projectiles or cancel a melee hit and shove its attacker away.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onGuardHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Long until = reflectionUntil.get(p.getUniqueId());
        if (until == null || until < System.currentTimeMillis()) return;
        if (e.getDamager() instanceof Projectile projectile) {
            ProjectileSource source = projectile.getShooter();
            if (source instanceof Entity shooter && shooter.equals(p)) return;
            e.setCancelled(true);
            projectile.setShooter(p);
            projectile.setVelocity(p.getEyeLocation().getDirection().normalize().multiply(2.6));
            particles(p.getLocation().add(0, 1, 0), 18);
            p.getWorld().playSound(p.getLocation(), Sound.ITEM_SHIELD_BLOCK, .8f, 1.4f);
        } else if (e.getDamager() instanceof LivingEntity attacker) {
            e.setCancelled(true);
            Vector away = attacker.getLocation().toVector().subtract(p.getLocation().toVector()).normalize().multiply(1.45);
            away.setY(.45);
            attacker.setVelocity(away);
            attacker.damage(cfg("error-reflection.counter-damage", 4), p);
            particles(p.getLocation().add(0, 1, 0), 18);
        }
    }

    // Firewall absorbs most incoming damage and converts it into the final burst.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFirewallDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        Long until = firewallUntil.get(p.getUniqueId());
        if (until == null || until < System.currentTimeMillis()) return;
        double original = e.getFinalDamage();
        storedDamage.merge(p.getUniqueId(), original, Double::sum);
        e.setDamage(e.getDamage() * .15);
        p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 1, 0), 8, .35, .45, .35, 0,
                new Particle.DustOptions(Color.fromRGB(255, 45, 90), 1.1f));
    }
}
