package dev.glitchmace.shield;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Tameable;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class ShieldManager {
    private static final Particle.DustOptions BLUE = new Particle.DustOptions(Color.fromRGB(0, 170, 255), 1.3f);
    private static final Particle.DustOptions RED = new Particle.DustOptions(Color.fromRGB(255, 30, 60), 1.3f);
    private static final Particle.DustOptions WHITE = new Particle.DustOptions(Color.fromRGB(255, 255, 255), 0.8f);
    private static final Particle.DustOptions PURPLE = new Particle.DustOptions(Color.fromRGB(90, 0, 150), 1.1f);

    private final GlitchShieldPlugin plugin;
    private final ShieldItems items;
    private final Map<UUID, PlayerData> data = new HashMap<>();
    private final NamespacedKey reflectedKey;
    private int hudTick;

    public ShieldManager(GlitchShieldPlugin plugin, ShieldItems items) {
        this.plugin = plugin;
        this.items = items;
        this.reflectedKey = new NamespacedKey(plugin, "reflected");
    }

    // ------------------------------------------------------------------ state

    public PlayerData data(Player p) {
        return data.computeIfAbsent(p.getUniqueId(), id -> new PlayerData());
    }

    private double cfg(String path) {
        return plugin.getConfig().getDouble(path);
    }

    public void resetCooldowns(Player p) {
        data(p).cooldownEnd.clear();
    }

    public void shutdown() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            endFirewall(p, false);
        }
        data.clear();
    }

    // ------------------------------------------------------------------ helpers

    private static double rnd() {
        return ThreadLocalRandom.current().nextDouble();
    }

    private static double rnd(double min, double max) {
        return min + rnd() * (max - min);
    }

    private static void glitch(Location l, int n, double sx, double sy, double sz) {
        World w = l.getWorld();
        w.spawnParticle(Particle.DUST, l, n, sx, sy, sz, 0, BLUE);
        w.spawnParticle(Particle.DUST, l, n, sx, sy, sz, 0, RED);
        w.spawnParticle(Particle.DUST, l, Math.max(1, n / 2), sx, sy, sz, 0, WHITE);
    }

    private boolean isEnemy(Player owner, LivingEntity e) {
        if (e.equals(owner) || e.isDead() || !e.isValid()) return false;
        if (e instanceof org.bukkit.entity.ArmorStand) return false;
        if (e instanceof Tameable t && owner.equals(t.getOwner())) return false;
        if (e instanceof Player other) {
            GameMode gm = other.getGameMode();
            return gm == GameMode.SURVIVAL || gm == GameMode.ADVENTURE;
        }
        return true;
    }

    private static Vector horizontalForward(Player p) {
        Vector v = p.getLocation().getDirection().setY(0);
        if (v.lengthSquared() < 1.0E-4) return new Vector(0, 0, 1);
        return v.normalize();
    }

    public void cycle(Player p) {
        PlayerData d = data(p);
        d.selected = d.selected.next();
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, SoundCategory.PLAYERS, 0.8f, 1.6f);
        p.sendActionBar(Component.text("Selected: ", NamedTextColor.GRAY)
                .append(Component.text(d.selected.display(), d.selected.color())));
    }

    // ------------------------------------------------------------------ casting

    public void cast(Player p, Ability a) {
        PlayerData d = data(p);
        long now = System.currentTimeMillis();
        long end = d.cooldownEnd.getOrDefault(a, 0L);
        if (end > now) {
            p.sendActionBar(Component.text(a.display() + " recharging: "
                    + String.format("%.1fs", (end - now) / 1000.0), NamedTextColor.RED));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, SoundCategory.PLAYERS, 0.8f, 0.6f);
            return;
        }
        boolean ok = switch (a) {
            case ERROR_REFLECTION -> errorReflection(p, d);
            case SYSTEM_CRASH -> systemCrash(p);
            case DATA_CORRUPTION -> dataCorruption(p);
            case FIREWALL -> firewall(p, d);
        };
        if (ok) {
            d.cooldownEnd.put(a, now + (long) (cfg(a.key() + ".cooldown") * 1000));
        }
    }

    // ------------------------------------------------------------------ passive

    /** Handles the Firewall barrier and the Corrupted Barrier passive for incoming damage. */
    public void handleIncomingDamage(Player p, EntityDamageEvent e) {
        PlayerData d = data(p);

        // Firewall absorbs everything except unavoidable damage.
        if (d.firewallActive()) {
            switch (e.getCause()) {
                case VOID, KILL, SUICIDE, WORLD_BORDER -> { }
                default -> {
                    absorb(p, d, e);
                    return;
                }
            }
        }

        boolean holding = items.isGlitchShield(p.getInventory().getItemInMainHand())
                || items.isGlitchShield(p.getInventory().getItemInOffHand());
        if (!holding) return;

        double maxEnergy = cfg("passive.max-energy");
        Location chest = p.getLocation().add(0, 1.1, 0);

        if (p.isBlocking() && facingSource(p, e)) {
            d.energy = Math.min(maxEnergy, d.energy + cfg("passive.energy-per-block"));
            p.getWorld().playSound(chest, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.PLAYERS, 0.8f, 1.8f);
            if (rnd() < cfg("passive.particle-chance")) {
                Vector fwd = horizontalForward(p);
                glitch(chest.clone().add(fwd.multiply(0.8)), 14, 0.35, 0.45, 0.35);
                p.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, chest, 10, 0.5, 0.5, 0.5, 0.1);
            }
        }

        if (rnd() < cfg("passive.negate-chance")) {
            e.setDamage(e.getDamage() * (1.0 - cfg("passive.negate-amount")));
            p.getWorld().spawnParticle(Particle.END_ROD, chest, 8, 0.4, 0.5, 0.4, 0.02);
            p.getWorld().playSound(chest, Sound.BLOCK_BEACON_DEACTIVATE, SoundCategory.PLAYERS, 0.5f, 2.0f);
        }
    }

    private boolean facingSource(Player p, EntityDamageEvent e) {
        Location src = e.getDamageSource().getSourceLocation();
        if (src == null) return true;
        Vector to = src.toVector().subtract(p.getLocation().toVector()).setY(0);
        if (to.lengthSquared() < 1.0E-4) return true;
        return horizontalForward(p).dot(to.normalize()) > 0;
    }

    // ------------------------------------------------------------------ Ability 1: Error Reflection

    private boolean errorReflection(Player p, PlayerData d) {
        long now = System.currentTimeMillis();
        if (d.reflectUntil > now) return false;
        d.reflectUntil = now + (long) (cfg("error-reflection.window") * 1000);

        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 1.0f, 1.9f);
        p.sendActionBar(Component.text("Error Reflection armed", NamedTextColor.AQUA));

        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || p.isDead() || d.reflectUntil <= System.currentTimeMillis()) {
                    d.reflectUntil = 0;
                    cancel();
                    return;
                }
                t++;
                Location c = p.getLocation().add(0, 1.0, 0);
                for (int i = 0; i < 16; i++) {
                    double a = (Math.PI * 2 / 16) * i + t * 0.25;
                    double h = Math.sin(t * 0.3 + i) * 0.7;
                    Location l = c.clone().add(Math.cos(a) * 1.4, h, Math.sin(a) * 1.4);
                    l.getWorld().spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, (i % 2 == 0) ? BLUE : RED);
                }
                if (t % 4 == 0) {
                    p.getWorld().spawnParticle(Particle.END_ROD, c, 2, 1.0, 0.8, 1.0, 0.0);
                }
            }
        }.runTaskTimer(plugin, 0L, 2L);
        return true;
    }

    public void tryReflect(Player p, ProjectileHitEvent e) {
        PlayerData d = data(p);
        if (d.reflectUntil <= System.currentTimeMillis()) return;
        Projectile proj = e.getEntity();
        ProjectileSource src = proj.getShooter();
        if (p.equals(src)) return;

        e.setCancelled(true);
        d.reflectUntil = 0;

        Location eye = p.getEyeLocation();
        Vector dir;
        if (src instanceof LivingEntity shooter) {
            dir = shooter.getEyeLocation().toVector().subtract(eye.toVector());
        } else {
            dir = proj.getVelocity().multiply(-1);
        }
        if (dir.lengthSquared() < 1.0E-4) dir = eye.getDirection();
        dir.normalize();

        double speed = Math.max(proj.getVelocity().length(), 1.4);
        proj.teleport(eye.clone().add(dir.clone().multiply(1.3)));
        proj.setVelocity(dir.clone().multiply(speed));
        if (proj instanceof Fireball f) {
            f.setDirection(dir);
        }
        if (proj instanceof AbstractArrow arrow) {
            arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        }
        proj.setShooter(p);
        proj.getPersistentDataContainer().set(reflectedKey, PersistentDataType.BYTE, (byte) 1);

        Location at = eye.clone().add(dir.clone().multiply(1.0));
        glitch(at, 30, 0.5, 0.5, 0.5);
        p.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, at, 25, 0.4, 0.4, 0.4, 0.2);
        p.getWorld().playSound(at, Sound.ITEM_SHIELD_BLOCK, SoundCategory.PLAYERS, 1.2f, 0.6f);
        p.getWorld().playSound(at, Sound.ENTITY_WARDEN_SONIC_CHARGE, SoundCategory.PLAYERS, 0.6f, 2.0f);
        p.sendActionBar(Component.text("ERROR REFLECTED", NamedTextColor.AQUA));
    }

    public void boostReflected(Projectile proj, EntityDamageByEntityEvent e) {
        if (proj.getPersistentDataContainer().has(reflectedKey, PersistentDataType.BYTE)) {
            e.setDamage(e.getDamage() * cfg("error-reflection.damage-multiplier"));
        }
    }

    // ------------------------------------------------------------------ Ability 2: System Crash

    private boolean systemCrash(Player p) {
        double radius = cfg("system-crash.radius");
        double kb = cfg("system-crash.knockback");
        int slowTicks = (int) (cfg("system-crash.slowness-seconds") * 20);
        int slowAmp = Math.max(0, (int) cfg("system-crash.slowness-level") - 1);
        Location center = p.getLocation();
        World w = center.getWorld();

        w.playSound(center, Sound.BLOCK_ANVIL_LAND, SoundCategory.PLAYERS, 1.5f, 0.5f);
        w.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 1.0f, 1.4f);
        w.spawnParticle(Particle.EXPLOSION_EMITTER, center, 1);

        for (LivingEntity le : w.getNearbyLivingEntities(center, radius)) {
            if (!isEnemy(p, le)) continue;
            Vector push = le.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (push.lengthSquared() < 0.01) {
                push = new Vector(rnd(-1, 1), 0, rnd(-1, 1));
            }
            push.normalize().multiply(kb).setY(0.45);
            le.setVelocity(push);
            le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slowTicks, slowAmp));
            glitch(le.getLocation().add(0, 1, 0), 12, 0.3, 0.5, 0.3);
        }

        // expanding circular shockwave
        final int steps = 8;
        new BukkitRunnable() {
            int t = 1;

            @Override
            public void run() {
                double r = radius * t / steps;
                int points = (int) Math.max(24, r * 14);
                for (int i = 0; i < points; i++) {
                    double a = (Math.PI * 2 / points) * i;
                    Location l = center.clone().add(Math.cos(a) * r, 0.15, Math.sin(a) * r);
                    w.spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, (i % 2 == 0) ? BLUE : RED);
                    if (i % 3 == 0) {
                        w.spawnParticle(Particle.DUST, l.clone().add(0, 0.3, 0), 1, 0.1, 0.1, 0.1, 0, WHITE);
                    }
                }
                if (++t > steps) cancel();
            }
        }.runTaskTimer(plugin, 0L, 1L);
        return true;
    }

    // ------------------------------------------------------------------ Ability 3: Data Corruption

    private boolean dataCorruption(Player p) {
        double range = cfg("data-corruption.range");
        double cone = Math.toRadians(cfg("data-corruption.cone-degrees"));
        int weakTicks = (int) (cfg("data-corruption.weakness-seconds") * 20);
        int weakAmp = Math.max(0, (int) cfg("data-corruption.weakness-level") - 1);
        int nauseaTicks = (int) (cfg("data-corruption.nausea-seconds") * 20);
        int unstableTicks = (int) (cfg("data-corruption.instability-seconds") * 20);

        Location eye = p.getEyeLocation();
        Vector look = eye.getDirection().normalize();
        World w = p.getWorld();

        w.playSound(eye, Sound.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.0f, 1.6f);
        w.playSound(eye, Sound.BLOCK_BEACON_POWER_SELECT, SoundCategory.PLAYERS, 1.0f, 0.5f);

        for (LivingEntity le : w.getNearbyLivingEntities(eye, range)) {
            if (!isEnemy(p, le)) continue;
            Vector to = le.getLocation().add(0, le.getHeight() / 2, 0).toVector().subtract(eye.toVector());
            if (to.length() > range || to.lengthSquared() < 1.0E-4) continue;
            if (to.clone().normalize().angle(look) > cone) continue;

            le.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, weakTicks, weakAmp));
            le.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, nauseaTicks, 0));
            destabilize(le, unstableTicks);
        }

        // visual wave: an expanding arc
        Vector flat = horizontalForward(p);
        Location origin = p.getLocation().add(0, 1.1, 0);
        final int steps = 10;
        new BukkitRunnable() {
            int t = 1;

            @Override
            public void run() {
                double dist = range * t / steps;
                for (double deg = -Math.toDegrees(cone); deg <= Math.toDegrees(cone); deg += 5) {
                    Vector v = flat.clone().rotateAroundY(Math.toRadians(deg));
                    for (double h = -0.6; h <= 0.6; h += 0.4) {
                        Location l = origin.clone().add(v.clone().multiply(dist)).add(0, h, 0);
                        w.spawnParticle(Particle.DUST, l, 1, 0.05, 0.05, 0.05, 0,
                                ((int) deg / 5 + (int) (h * 10)) % 2 == 0 ? BLUE : RED);
                    }
                }
                w.spawnParticle(Particle.ELECTRIC_SPARK, origin.clone().add(flat.clone().multiply(dist)), 6, 0.6, 0.5, 0.6, 0.1);
                if (++t > steps) cancel();
            }
        }.runTaskTimer(plugin, 0L, 1L);
        return true;
    }

    private void destabilize(LivingEntity target, int ticks) {
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!target.isValid() || target.isDead() || t >= ticks) {
                    cancel();
                    return;
                }
                if (t % 2 == 0) {
                    Vector jitter = new Vector(rnd(-1, 1) * 0.18, 0, rnd(-1, 1) * 0.18);
                    target.setVelocity(target.getVelocity().add(jitter));
                    target.setRotation(target.getLocation().getYaw() + (float) rnd(-30, 30),
                            target.getLocation().getPitch() + (float) rnd(-8, 8));
                    glitch(target.getLocation().add(0, 1, 0), 4, 0.3, 0.6, 0.3);
                }
                t++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    // ------------------------------------------------------------------ Ultimate: Firewall

    private boolean firewall(Player p, PlayerData d) {
        if (d.firewallActive()) return false;
        double radius = cfg("firewall.radius");
        long duration = (long) (cfg("firewall.duration") * 1000);

        d.firewallEnd = System.currentTimeMillis() + duration;
        d.stored = d.energy * cfg("firewall.energy-to-stored");
        d.energy = 0;

        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 1.5f, 0.5f);
        w.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, SoundCategory.PLAYERS, 0.6f, 1.8f);

        d.firewallTask = new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || p.isDead()) {
                    endFirewall(p, false);
                    return;
                }
                if (System.currentTimeMillis() >= d.firewallEnd) {
                    endFirewall(p, true);
                    return;
                }
                t++;
                Location c = p.getLocation().add(0, 1.0, 0);
                double pulse = radius + Math.sin(t * 0.3) * 0.15;

                // digital shell: random points on a sphere, alternating blue/red
                for (int i = 0; i < 45; i++) {
                    Vector v = new Vector(rnd(-1, 1), rnd(-1, 1), rnd(-1, 1));
                    if (v.lengthSquared() < 1.0E-4) continue;
                    v.normalize().multiply(pulse);
                    Particle.DustOptions col = (i % 3 == 0) ? RED : (i % 3 == 1 ? BLUE : PURPLE);
                    w.spawnParticle(Particle.DUST, c.clone().add(v), 1, 0, 0, 0, 0, col);
                }
                // white pixel fragments
                for (int i = 0; i < 4; i++) {
                    Vector v = new Vector(rnd(-1, 1), rnd(-1, 1), rnd(-1, 1));
                    if (v.lengthSquared() < 1.0E-4) continue;
                    v.normalize().multiply(pulse * rnd(0.8, 1.05));
                    w.spawnParticle(Particle.DUST, c.clone().add(v), 1, 0, 0, 0, 0, WHITE);
                }
                // horizontal scan ring sweeping up and down
                double y = Math.sin(t * 0.25) * pulse;
                double rr = Math.sqrt(Math.max(0, pulse * pulse - y * y));
                for (int i = 0; i < 28; i++) {
                    double a = (Math.PI * 2 / 28) * i;
                    w.spawnParticle(Particle.END_ROD, c.clone().add(Math.cos(a) * rr, y, Math.sin(a) * rr),
                            1, 0, 0, 0, 0);
                }
                if (t % 20 == 0) {
                    w.playSound(c, Sound.BLOCK_BEACON_AMBIENT, SoundCategory.PLAYERS, 1.0f, 1.5f);
                }
            }
        }.runTaskTimer(plugin, 0L, 2L);
        return true;
    }

    private void absorb(Player p, PlayerData d, EntityDamageEvent e) {
        double dmg = e.getFinalDamage();
        e.setCancelled(true);
        d.stored += dmg;

        Location c = p.getLocation().add(0, 1.0, 0);
        p.getWorld().playSound(c, Sound.ITEM_SHIELD_BLOCK, SoundCategory.PLAYERS, 1.0f, 0.7f);

        Entity attacker = null;
        if (e instanceof EntityDamageByEntityEvent ee) {
            attacker = ee.getDamager();
            if (attacker instanceof Projectile pr && pr.getShooter() instanceof Entity s) {
                attacker = s;
            }
        }
        if (attacker instanceof LivingEntity victim && !victim.equals(p)) {
            d.stored += cfg("firewall.attacker-energy-bonus");
            // corrupted energy arcs from the barrier to the attacker
            Location from = c.clone();
            Location to = victim.getLocation().add(0, 1, 0);
            Vector step = to.toVector().subtract(from.toVector());
            double len = step.length();
            if (len > 0.1) {
                step.normalize().multiply(0.5);
                Location cur = from.clone();
                for (double i = 0; i < len; i += 0.5) {
                    cur.add(step);
                    cur.getWorld().spawnParticle(Particle.DUST, cur, 1, 0.05, 0.05, 0.05, 0,
                            ((int) i % 2 == 0) ? BLUE : RED);
                }
            }
            glitch(to, 16, 0.4, 0.6, 0.4);
            double zap = cfg("firewall.attacker-zap-damage");
            if (zap > 0 && isEnemy(p, victim)) {
                victim.damage(zap, p);
            }
        }
    }

    public void endFirewall(Player p, boolean explode) {
        PlayerData d = data.get(p.getUniqueId());
        if (d == null || !d.firewallActive()) return;
        d.firewallTask.cancel();
        d.firewallTask = null;
        double stored = d.stored;
        d.stored = 0;
        if (!explode) return;

        double radius = cfg("firewall.explosion-radius");
        double launch = cfg("firewall.launch-strength");
        double damage = Math.min(cfg("firewall.max-damage"), stored * cfg("firewall.damage-per-stored"));
        Location center = p.getLocation().add(0, 1, 0);
        World w = center.getWorld();

        w.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, SoundCategory.PLAYERS, 2.0f, 0.6f);
        w.playSound(center, Sound.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 1.5f, 0.8f);
        w.spawnParticle(Particle.EXPLOSION_EMITTER, center, 2, 0.5, 0.5, 0.5, 0);
        glitch(center, 120, 2.0, 1.5, 2.0);
        w.spawnParticle(Particle.ELECTRIC_SPARK, center, 80, 2.5, 1.5, 2.5, 0.4);

        // outward shockwave rings
        new BukkitRunnable() {
            int t = 1;

            @Override
            public void run() {
                double r = radius * t / 8.0;
                int points = (int) Math.max(30, r * 16);
                for (int i = 0; i < points; i++) {
                    double a = (Math.PI * 2 / points) * i;
                    Location l = center.clone().add(Math.cos(a) * r, -0.8 + t * 0.1, Math.sin(a) * r);
                    w.spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, (i % 2 == 0) ? BLUE : RED);
                }
                if (++t > 8) cancel();
            }
        }.runTaskTimer(plugin, 0L, 1L);

        for (LivingEntity le : w.getNearbyLivingEntities(center, radius)) {
            if (!isEnemy(p, le)) continue;
            Vector push = le.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (push.lengthSquared() < 0.01) {
                push = new Vector(rnd(-1, 1), 0, rnd(-1, 1));
            }
            push.normalize().multiply(launch).setY(0.8);
            le.setVelocity(push);
            if (damage > 0) {
                le.damage(damage, p);
            }
        }
    }

    // ------------------------------------------------------------------ HUD + ambient effects

    public void startHudTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                hudTick++;
                long now = System.currentTimeMillis();
                for (Player p : plugin.getServer().getOnlinePlayers()) {
                    boolean main = items.isGlitchShield(p.getInventory().getItemInMainHand());
                    boolean off = items.isGlitchShield(p.getInventory().getItemInOffHand());
                    if (!main && !off) continue;
                    PlayerData d = data(p);

                    // action bar
                    Ability a = d.selected;
                    long cd = d.cooldownEnd.getOrDefault(a, 0L) - now;
                    Component status = d.firewallActive()
                            ? Component.text("FIREWALL " + String.format("%.1fs", Math.max(0, d.firewallEnd - now) / 1000.0), NamedTextColor.GOLD)
                            : (cd > 0
                            ? Component.text(String.format("%.1fs", cd / 1000.0), NamedTextColor.RED)
                            : Component.text("READY", NamedTextColor.GREEN));
                    int max = (int) cfg("passive.max-energy");
                    int filled = (int) Math.round(10.0 * d.energy / Math.max(1, max));
                    Component bar = Component.text("\u2588".repeat(filled), NamedTextColor.AQUA)
                            .append(Component.text("\u2591".repeat(10 - filled), NamedTextColor.DARK_GRAY));
                    p.sendActionBar(Component.text(a.display(), a.color())
                            .append(Component.text(" [", NamedTextColor.DARK_GRAY))
                            .append(status)
                            .append(Component.text("]  ", NamedTextColor.DARK_GRAY))
                            .append(Component.text("Corruption ", NamedTextColor.GRAY))
                            .append(bar));

                    // ambient glitch particles + floating fragments
                    if (hudTick % 2 == 0) {
                        Location l = p.getLocation().add(0, 1.0, 0);
                        Vector side = horizontalForward(p).rotateAroundY(Math.toRadians(main ? -70 : 70)).multiply(0.6);
                        Location hand = l.clone().add(side);
                        if (rnd() < 0.7) {
                            hand.getWorld().spawnParticle(Particle.DUST, hand, 1, 0.25, 0.3, 0.25, 0, rnd() < 0.5 ? BLUE : RED);
                        }
                        if (rnd() < 0.35) {
                            hand.getWorld().spawnParticle(Particle.DUST, hand, 1, 0.5, 0.5, 0.5, 0, WHITE);
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 5L);
    }
}
