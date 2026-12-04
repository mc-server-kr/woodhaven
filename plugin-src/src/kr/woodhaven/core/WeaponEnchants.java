package kr.woodhaven.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Material;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * 전투 램프의 무기·활 인챈트 효과.
 * 근접(검·도끼): 번개 · 독 타격 · 빙결 · 출혈 · 기절 / 활·석궁: 폭발 화살 · 빙결 화살 · 독 화살.
 * 추가 피해는 Ench.hurt (DEALING) 로 줘서 램프 옵션과 다른 인챈트가 다시 붙지 않는다.
 */
final class WeaponEnchants implements Listener {

    private static final Set<EntityType> BOSSES = Set.of(EntityType.ENDER_DRAGON, EntityType.WITHER,
            EntityType.WARDEN, EntityType.ELDER_GUARDIAN);

    /** 출혈 중인 대상 → 끝나는 시각 / 때린 사람 */
    private record Bleed(long until, UUID by) {}

    private final WoodhavenPlugin plugin;
    private final Map<UUID, Bleed> bleeding = new HashMap<>();

    private final org.bukkit.NamespacedKey exploded;

    WeaponEnchants(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        this.exploded = new org.bukkit.NamespacedKey(plugin, "arrow_exploded");
    }

    private static boolean chance(double p) {
        return ThreadLocalRandom.current().nextDouble() < p;
    }

    // ------------------------------------------------------------ 근접

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMelee(EntityDamageByEntityEvent e) {
        if (WeaponSkills.DEALING || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                || !(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity t)
                || e.getFinalDamage() <= 0) {
            return;
        }
        ItemStack w = p.getInventory().getItemInMainHand();
        Location at = t.getLocation().add(0, 1, 0);

        int lightning = Ench.level(w, "lightning");
        if (lightning > 0 && chance(0.05 * lightning)) { // 번개: 5%/레벨. 불은 붙지 않는 번개 연출 + 추가 피해
            t.getWorld().strikeLightningEffect(t.getLocation());
            Ench.hurt(p, t, 4 + 2 * lightning);
        }
        int poison = Ench.level(w, "poison_strike");
        if (poison > 0) {
            t.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 40 + 40 * poison, 0));
            t.getWorld().spawnParticle(Particle.ITEM_SLIME, at, 6, 0.3, 0.4, 0.3, 0);
        }
        int frost = Ench.level(w, "frost_strike");
        if (frost > 0) {
            t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60 + 20 * frost, frost >= 3 ? 1 : 0));
            t.getWorld().spawnParticle(Particle.SNOWFLAKE, at, 10, 0.3, 0.4, 0.3, 0.02);
        }
        int bleed = Ench.level(w, "bleed");
        if (bleed > 0) startBleed(p, t, bleed);
        int stun = Ench.level(w, "stun");
        if (stun > 0 && !BOSSES.contains(t.getType()) && chance(0.04 * stun)) { // 기절: 4%/레벨, 거의 못 움직임
            t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 20 + 10 * stun, 6));
            t.getWorld().spawnParticle(Particle.CRIT, at.add(0, 0.6, 0), 14, 0.3, 0.2, 0.3, 0.1);
            t.getWorld().playSound(t.getLocation(), Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.8f, 0.7f);
        }
    }

    /** 출혈: (3+레벨)초 동안 1초마다 1 피해. 이미 출혈 중이면 시간만 늘린다 (겹쳐서 빨라지지 않는다) */
    private void startBleed(Player by, LivingEntity t, int level) {
        UUID id = t.getUniqueId();
        long until = System.currentTimeMillis() + (3 + level) * 1000L;
        boolean running = bleeding.containsKey(id);
        bleeding.put(id, new Bleed(until, by.getUniqueId()));
        if (running) return;
        plugin.getServer().getScheduler().runTaskTimer(plugin, task -> {
            Bleed b = bleeding.get(id);
            org.bukkit.entity.Entity cur = plugin.getServer().getEntity(id);
            if (b == null || System.currentTimeMillis() > b.until() || !(cur instanceof LivingEntity le) || le.isDead()) {
                bleeding.remove(id);
                task.cancel();
                return;
            }
            Ench.hurt(plugin.getServer().getPlayer(b.by()), le, 1.0);
            le.getWorld().spawnParticle(Particle.BLOCK, le.getLocation().add(0, 1, 0), 8, 0.2, 0.4, 0.2,
                    Material.REDSTONE_BLOCK.createBlockData());
        }, 20, 20);
    }

    // ------------------------------------------------------------ 활·석궁

    /**
     * 총알이 맞았을 때: 총에 붙은 활 계열 인챈트(빙결·독·폭발)를 화살과 같은 효과로 적용한다.
     * scale: 연사가 빠른 총은 폭발이 매 발 터지지 않도록 확률로 줄인다 (빙결·독은 지속 효과라 그대로).
     */
    static void gunHit(Player p, ItemStack gun, LivingEntity t, double scale) {
        if (gun == null || gun.isEmpty()) return;
        int frost = Ench.level(gun, "frost_arrow");
        if (frost > 0) {
            t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80 + 20 * frost, frost >= 3 ? 1 : 0));
            t.getWorld().spawnParticle(Particle.SNOWFLAKE, t.getLocation().add(0, 1, 0), 10, 0.3, 0.4, 0.3, 0.02);
        }
        int poison = Ench.level(gun, "poison_arrow");
        if (poison > 0) {
            t.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60 + 40 * poison, 0));
            t.getWorld().spawnParticle(Particle.ITEM_SLIME, t.getLocation().add(0, 1, 0), 6, 0.3, 0.4, 0.3, 0);
        }
        int lv = Ench.level(gun, "explosive_arrow");
        if (lv > 0 && java.util.concurrent.ThreadLocalRandom.current().nextDouble() < scale) {
            Location at = t.getLocation().add(0, 1, 0);
            at.getWorld().spawnParticle(Particle.EXPLOSION, at, 1);
            at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.3f);
            for (org.bukkit.entity.Entity en : at.getWorld().getNearbyEntities(at, 2.5, 2.5, 2.5)) {
                if (en != t && en instanceof Enemy && en instanceof LivingEntity le) Ench.hurt(p, le, 3.0 * lv);
            }
        }
    }

    /** 빙결 화살·독 화살: 화살이 생명체를 맞혔을 때 */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArrowDamage(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof AbstractArrow a) || !(a.getShooter() instanceof Player)
                || !(e.getEntity() instanceof LivingEntity t) || e.getFinalDamage() <= 0) {
            return;
        }
        ItemStack bow = a.getWeapon();
        int frost = Ench.level(bow, "frost_arrow");
        if (frost > 0) {
            t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80 + 20 * frost, frost >= 3 ? 1 : 0));
            t.getWorld().spawnParticle(Particle.SNOWFLAKE, t.getLocation().add(0, 1, 0), 10, 0.3, 0.4, 0.3, 0.02);
        }
        int poison = Ench.level(bow, "poison_arrow");
        if (poison > 0) {
            t.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60 + 40 * poison, 0));
            t.getWorld().spawnParticle(Particle.ITEM_SLIME, t.getLocation().add(0, 1, 0), 6, 0.3, 0.4, 0.3, 0);
        }
    }

    /** 폭발 화살: 맞은 곳 주변 몬스터에게 피해 (블록은 부수지 않고, 사람·동물은 다치지 않는다) */
    @EventHandler(ignoreCancelled = true)
    public void onArrowHit(ProjectileHitEvent e) {
        if (!(e.getEntity() instanceof AbstractArrow a) || !(a.getShooter() instanceof Player p)) return;
        int lv = Ench.level(a.getWeapon(), "explosive_arrow");
        if (lv == 0) return;
        // 화살 한 발당 한 번만: 관통 화살이 여러 대상을 맞혀도 폭발은 첫 번째 한 번 (피해가 겹쳐 쌓이지 않게)
        var mark = a.getPersistentDataContainer();
        if (mark.has(exploded)) return;
        mark.set(exploded, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
        Location at = e.getHitEntity() != null ? e.getHitEntity().getLocation().add(0, 1, 0) : a.getLocation();
        at.getWorld().spawnParticle(Particle.EXPLOSION, at, 1);
        at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.3f);
        for (org.bukkit.entity.Entity en : at.getWorld().getNearbyEntities(at, 2.5, 2.5, 2.5)) {
            if (en instanceof Enemy && en instanceof LivingEntity le) Ench.hurt(p, le, 3.0 * lv);
        }
    }
}
