package kr.woodhaven.core;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/**
 * 사냥 숙련도: 동물 사냥과 활·석궁·총 명중으로 오른다.
 * 스킬 '매의 눈' (활·석궁·총을 들고 Shift+좌클릭): 화살은 빠르고 항상 치명타·화살 안 줄어듦, 총은 탄 안 줄고 정확·피해 증가.
 * 만렙: 화살 3발 + 유도, 총은 관통 +2·피해 x1.5. 패시브: 동물 드롭 추가(레벨당 1%), 30레벨부터 고기가 익어서 나옴.
 */
final class Hunting implements Listener {

    private static final Map<Material, Material> COOKED = Map.of(
            Material.BEEF, Material.COOKED_BEEF, Material.PORKCHOP, Material.COOKED_PORKCHOP,
            Material.CHICKEN, Material.COOKED_CHICKEN, Material.MUTTON, Material.COOKED_MUTTON,
            Material.RABBIT, Material.COOKED_RABBIT, Material.COD, Material.COOKED_COD,
            Material.SALMON, Material.COOKED_SALMON);

    private final WoodhavenPlugin plugin;
    private final SkillManager skills;
    private final Map<UUID, Long> readyAt = new HashMap<>();
    private final Map<UUID, Long> activeUntil = new HashMap<>();

    Hunting(WoodhavenPlugin plugin, SkillManager skills) {
        this.plugin = plugin;
        this.skills = skills;
    }

    boolean hawkEye(Player p) {
        return activeUntil.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis();
    }

    private static boolean ranged(ItemStack it) {
        Material m = it.getType();
        return m == Material.BOW || m == Material.CROSSBOW || Guns.isGun(CustomItems.idOf(it));
    }

    // ------------------------------------------------------------ 스킬

    /** 활·석궁: Shift+좌클릭 (총은 좌클릭이 발사라 Shift+F, Guns.onSwap) */
    @EventHandler(priority = EventPriority.HIGH)
    public void onLeftClick(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !e.getPlayer().isSneaking()) return;
        if (e.getAction() != Action.LEFT_CLICK_AIR && e.getAction() != Action.LEFT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        Material m = p.getInventory().getItemInMainHand().getType();
        if (m != Material.BOW && m != Material.CROSSBOW) return;
        if (Guns.isGun(CustomItems.idOf(p.getInventory().getItemInMainHand()))) return; // 총은 좌클릭이 발사
        e.setCancelled(true);
        activate(p);
    }

    void activate(Player p) {
        long now = System.currentTimeMillis();
        long left = readyAt.getOrDefault(p.getUniqueId(), 0L) - now;
        SkillType t = SkillType.HUNTING;
        if (left > 0) {
            p.sendActionBar(Component.text(t.skill + " 쿨타임 " + (left / 1000 + 1) + "초", NamedTextColor.RED));
            return;
        }
        int lv = skills.level(p, t);
        readyAt.put(p.getUniqueId(), now + t.cooldownMs(lv));
        activeUntil.put(p.getUniqueId(), now + t.durationSec(lv) * 1000L);
        p.playSound(p.getLocation(), Sound.ENTITY_PARROT_IMITATE_PHANTOM, 0.6f, 1.8f);
        p.playSound(p.getLocation(), Sound.ITEM_SPYGLASS_USE, 1f, 1.2f);
        p.getWorld().spawnParticle(Particle.END_ROD, p.getEyeLocation(), 20, 0.3, 0.3, 0.3, 0.02);
        p.sendActionBar(Component.text(t.skill + "! " + t.durationSec(lv) + "초 동안 "
                + (SkillType.maxed(lv) ? "화살 3발·유도, 총은 관통+2·피해 x1.5" : "정확하고 강한 사격, 탄·화살이 줄지 않음"),
                NamedTextColor.GREEN));
        UUID pid = p.getUniqueId();
        skills.notifyActive(p, "사냥 · " + t.skill, t.durationSec(lv), () -> activeUntil.getOrDefault(pid, 0L), () -> readyAt.getOrDefault(pid, 0L));
    }

    @EventHandler(ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p) || !(e.getProjectile() instanceof AbstractArrow arrow)) return;
        if (!hawkEye(p)) return;
        ItemStack used = e.getConsumable();
        boolean infinite = e.getBow() != null
                && e.getBow().containsEnchantment(org.bukkit.enchantments.Enchantment.INFINITY)
                && used != null && used.getType() == Material.ARROW;
        if (used != null && !infinite && p.getGameMode() != org.bukkit.GameMode.CREATIVE) {
            ItemStack back = used.clone();
            back.setAmount(1);
            plugin.getServer().getScheduler().runTask(plugin, () ->
                    p.getInventory().addItem(back).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r)));
        }
        arrow.setPickupStatus(AbstractArrow.PickupStatus.CREATIVE_ONLY); // 돌려준 화살을 주워서 불리지 못하게
        arrow.setCritical(true);
        arrow.setVelocity(arrow.getVelocity().multiply(1.5));
        if (!SkillType.maxed(skills.level(p, SkillType.HUNTING))) return;
        homing(p, arrow);
        for (double deg : new double[]{-7, 7}) { // 만렙: 양옆으로 두 발 더
            Vector v = arrow.getVelocity().clone().rotateAroundY(Math.toRadians(deg));
            Arrow extra = p.getWorld().spawnArrow(arrow.getLocation(), v, (float) v.length(), 0);
            extra.setShooter(p);
            extra.setCritical(true);
            extra.setPickupStatus(AbstractArrow.PickupStatus.CREATIVE_ONLY);
            extra.setDamage(arrow.getDamage());
            homing(p, extra);
        }
    }

    /** 유도: 2초 동안 앞쪽 16칸 안의 가장 가까운 몬스터 쪽으로 조금씩 휜다 */
    private void homing(Player p, AbstractArrow arrow) {
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (++ticks > 40 || !arrow.isValid() || arrow.isInBlock() || arrow.isOnGround()) {
                    cancel();
                    return;
                }
                Vector v = arrow.getVelocity();
                double speed = v.length();
                if (speed < 0.2) return;
                LivingEntity best = null;
                double bestD = 256;
                for (Entity en : arrow.getNearbyEntities(16, 16, 16)) {
                    if (!(en instanceof LivingEntity le) || !(en instanceof Enemy) || en instanceof Player) continue;
                    Vector to = le.getLocation().add(0, le.getHeight() / 2, 0).toVector()
                            .subtract(arrow.getLocation().toVector());
                    double d = to.lengthSquared();
                    if (d < bestD && to.normalize().dot(v.clone().normalize()) > 0.3) {
                        best = le;
                        bestD = d;
                    }
                }
                if (best == null) return;
                Vector want = best.getLocation().add(0, best.getHeight() / 2, 0).toVector()
                        .subtract(arrow.getLocation().toVector()).normalize().multiply(speed);
                arrow.setVelocity(v.multiply(0.75).add(want.multiply(0.25)));
                arrow.getWorld().spawnParticle(Particle.END_ROD, arrow.getLocation(), 1, 0, 0, 0, 0);
            }
        }.runTaskTimer(plugin, 1, 1);
    }

    // ------------------------------------------------------------ 경험치·패시브

    /** 활·석궁·총으로 맞힘: 멀수록 경험치 (0.5 + 거리/16, 최대 4) */
    void rangedHit(Player p, LivingEntity t, double dist, String weapon) {
        if (t instanceof Tameable tm && tm.isTamed()) return;
        skills.addXp(p, SkillType.HUNTING, Math.min(4, 0.5 + dist / 16));
    }

    /** 화살 명중: 경험치 + 사냥 레벨 피해 보너스 (레벨당 +0.6%) */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArrowHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Projectile pr) || !(pr.getShooter() instanceof Player p)) return;
        if (!(pr instanceof AbstractArrow) || !(e.getEntity() instanceof LivingEntity t) || t instanceof Player) return;
        e.setDamage(e.getDamage() * (1 + skills.level(p, SkillType.HUNTING) * 0.006));
        if (p.getWorld() != t.getWorld()) return; // 화살이 날아가는 사이 다른 월드로 갔으면 경험치 없음
        rangedHit(p, t, p.getLocation().distance(t.getLocation()), "arrow");
    }

    @EventHandler
    public void onKill(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        Player p = dead.getKiller();
        if (p == null || !(dead instanceof Animals) || (dead instanceof Tameable t && t.isTamed())) return;
        AttributeInstance hp = dead.getAttribute(Attribute.MAX_HEALTH);
        double xp = (hp == null ? 10 : hp.getValue()) / 2;
        CreatureSpawnEvent.SpawnReason why = dead.getEntitySpawnReason();
        if (why == CreatureSpawnEvent.SpawnReason.BREEDING || why == CreatureSpawnEvent.SpawnReason.EGG
                || why == CreatureSpawnEvent.SpawnReason.SPAWNER || why == CreatureSpawnEvent.SpawnReason.SPAWNER_EGG) {
            xp *= 0.25; // 번식장·스포너 무한 사냥 방지
        }
        skills.addXp(p, SkillType.HUNTING, xp);
        int lv = skills.level(p, SkillType.HUNTING);
        List<ItemStack> drops = e.getDrops();
        if (drops.isEmpty()) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (r.nextDouble() < SkillType.HUNTING.passiveChance(lv)) { // 추가 드롭
            ItemStack extra = drops.get(r.nextInt(drops.size())).clone();
            extra.setAmount(1);
            drops.add(extra);
        }
        // 사냥용 소총으로 잡으면 고기 하나 더
        if ("hunting_rifle".equals(CustomItems.idOf(p.getInventory().getItemInMainHand()))) {
            drops.stream().filter(d -> COOKED.containsKey(d.getType()) || COOKED.containsValue(d.getType()))
                    .findFirst().ifPresent(d -> {
                        ItemStack more = d.clone();
                        more.setAmount(1);
                        drops.add(more);
                    });
        }
        if (lv >= 30) { // 고기가 익어서 나온다
            for (int i = 0; i < drops.size(); i++) {
                Material cooked = COOKED.get(drops.get(i).getType());
                if (cooked != null) drops.set(i, drops.get(i).withType(cooked));
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        activeUntil.remove(e.getPlayer().getUniqueId()); // 쿨타임은 남긴다 (재접속으로 초기화되지 않게)
    }
}
