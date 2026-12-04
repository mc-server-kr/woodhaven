package kr.woodhaven.core;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * 전투 램프의 방어구 인챈트 효과.
 * 경계(투구) · 응급 보호막·반격(흉갑) · 화염 면역·질주(바지) · 착지 충격파(신발).
 */
final class ArmorEnchants implements Listener {

    private static final long SHIELD_COOLDOWN_MS = 90_000;

    private final WoodhavenPlugin plugin;
    private final Map<UUID, Long> shieldReady = new HashMap<>();
    private int beat;

    ArmorEnchants(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20, 20);
    }

    private static boolean chance(double p) {
        return ThreadLocalRandom.current().nextDouble() < p;
    }

    private void tick() {
        beat++;
        long now = System.currentTimeMillis();
        shieldReady.values().removeIf(t -> t <= now); // 대기 시간이 끝난 기록은 지운다 (쌓이지 않게)
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            var inv = p.getInventory();
            // 질주: 달리는 동안 속도 증가
            int sprint = Ench.level(inv.getLeggings(), "sprint");
            if (sprint > 0 && p.isSprinting()) Ench.grant(p, PotionEffectType.SPEED, sprint - 1, 40);
            // 경계: 2초마다 가까운 몬스터를 발광으로 표시 (발광은 다른 사람 눈에도 보인다)
            if (beat % 2 == 0 && Ench.level(inv.getHelmet(), "alert") > 0) {
                for (Entity en : p.getNearbyEntities(12, 6, 12)) {
                    if (en instanceof Enemy && en instanceof LivingEntity le) {
                        le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 60, 0, false, false, false));
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------ 화염 면역

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBurn(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        switch (e.getCause()) {
            case FIRE, FIRE_TICK, LAVA, HOT_FLOOR -> { }
            default -> { return; }
        }
        int lv = Ench.level(p.getInventory().getLeggings(), "fire_immunity");
        if (lv == 0) return;
        if (lv >= 3) { // 3레벨은 완전 면역
            e.setCancelled(true);
            if (e.getCause() == EntityDamageEvent.DamageCause.FIRE_TICK) p.setFireTicks(0);
        } else {
            e.setDamage(e.getDamage() * (1 - 0.35 * lv));
        }
    }

    // ------------------------------------------------------------ 응급 보호막

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        int lv = Ench.level(p.getInventory().getChestplate(), "emergency_shield");
        if (lv == 0) return;
        double after = p.getHealth() - e.getFinalDamage();
        var max = p.getAttribute(Attribute.MAX_HEALTH);
        long now = System.currentTimeMillis();
        if (max == null || after <= 0 || after > max.getValue() * 0.3 || now < shieldReady.getOrDefault(p.getUniqueId(), 0L)) {
            return;
        }
        shieldReady.put(p.getUniqueId(), now + SHIELD_COOLDOWN_MS);
        p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 200, lv - 1));
        p.sendActionBar(Component.text("응급 보호막!", NamedTextColor.GOLD));
        p.playSound(p.getLocation(), Sound.ITEM_TOTEM_USE, 0.4f, 1.6f);
    }

    // ------------------------------------------------------------ 반격

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (WeaponSkills.DEALING || !(e.getEntity() instanceof Player p) || e.getFinalDamage() <= 0) return;
        int lv = Ench.level(p.getInventory().getChestplate(), "counter");
        if (lv == 0) return;
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity s) d = s;
        if (!(d instanceof LivingEntity attacker) || attacker == p) return;
        if (chance(0.08 * lv)) { // 8%/레벨
            Ench.hurt(p, attacker, 2 + lv);
            attacker.getWorld().spawnParticle(Particle.CRIT, attacker.getLocation().add(0, 1, 0), 12, 0.3, 0.4, 0.3, 0.2);
            p.sendActionBar(Component.text("반격!", NamedTextColor.RED));
        }
    }

    // ------------------------------------------------------------ 착지 충격파

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLand(EntityDamageEvent e) {
        if (e.getCause() != EntityDamageEvent.DamageCause.FALL || !(e.getEntity() instanceof Player p)) return;
        int lv = Ench.level(p.getInventory().getBoots(), "landing_shock");
        double fall = e.getDamage();
        if (lv == 0 || fall < 2) return; // 5칸쯤부터
        double radius = 3 + lv;
        for (Entity en : p.getNearbyEntities(radius, 2, radius)) {
            if (!(en instanceof Enemy) || !(en instanceof LivingEntity le)) continue;
            Ench.hurt(p, le, Math.min(20, fall * 0.6 * lv));
            Vector away = le.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
            if (away.lengthSquared() > 0) le.setVelocity(away.normalize().multiply(0.8).setY(0.35));
        }
        p.getWorld().spawnParticle(Particle.EXPLOSION, p.getLocation(), 1);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.2f);
    }
}
