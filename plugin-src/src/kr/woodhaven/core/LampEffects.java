package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** 생활 램프·전투 램프: 사용(옵션 부여)과 각 옵션의 효과. */
final class LampEffects implements Listener {

    private static final Set<EntityType> BOSSES = Set.of(EntityType.ENDER_DRAGON, EntityType.WITHER,
            EntityType.WARDEN, EntityType.ELDER_GUARDIAN);
    private static final Map<EntityType, String> KILL_OPTS = Map.of();
    private static final Map<Material, Material> SEEDS = Map.of(Material.WHEAT, Material.WHEAT_SEEDS,
            Material.CARROTS, Material.CARROT, Material.POTATOES, Material.POTATO,
            Material.BEETROOTS, Material.BEETROOT_SEEDS, Material.NETHER_WART, Material.NETHER_WART);

    private final WoodhavenPlugin plugin;
    private final PlacedTracker placed;
    SpawnProtection protection;
    /** 크리티컬 중첩: 플레이어 → 각 중첩이 끝나는 시각 */
    private final Map<UUID, List<Long>> critStacks = new HashMap<>();

    LampEffects(WoodhavenPlugin plugin, PlacedTracker placed) {
        this.plugin = plugin;
        this.placed = placed;
    }

    private static double[] life(Player p, String id) {
        return LampOptions.read(p.getInventory().getItemInMainHand(), false).get(id);
    }

    private static boolean chance(double percent) {
        return ThreadLocalRandom.current().nextDouble() * 100 < percent;
    }

    /** 동시 채굴로 같이 캐지 않는 블록: 다시 못 얻는 것, 포털 틀, 단단한 블록 */
    private static final Set<Material> AREA_SKIP = java.util.EnumSet.of(Material.SPAWNER, Material.TRIAL_SPAWNER,
            Material.VAULT, Material.BUDDING_AMETHYST, Material.OBSIDIAN, Material.CRYING_OBSIDIAN,
            Material.RESPAWN_ANCHOR, Material.REINFORCED_DEEPSLATE);

    /**
     * 동시 채굴 대상인가: 곡괭이 블록이면서, 든 도구로 제대로 드롭되고, 상자·화로 같은 블록 엔티티가 아니며,
     * 흑요석급으로 단단하지 않은 것 (낮은 등급 곡괭이로 고대 잔해·다이아가 드롭 없이 사라지던 문제)
     */
    private static boolean areaOk(Player p, ItemStack tool, Block x) {
        Material m = x.getType();
        float hard = m.getHardness();
        return Tag.MINEABLE_PICKAXE.isTagged(m) && hard >= 0 && hard < 10 && !AREA_SKIP.contains(m)
                && !(x.getState(false) instanceof org.bukkit.block.TileState)
                && x.isPreferredTool(tool) && !x.getDrops(tool, p).isEmpty();
    }

    private boolean wild(Player p, Block b) {
        return protection == null || !protection.inside(b);
    }

    // ------------------------------------------------------------ 램프 사용

    /** 램프를 오른손에, 대상 아이템을 왼손에 들고 우클릭 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        ItemStack lamp = p.getInventory().getItemInMainHand();
        String id = CustomItems.idOf(lamp);
        if (!"life_lamp".equals(id) && !"combat_lamp".equals(id)) return;
        e.setCancelled(true);
        boolean combat = id.equals("combat_lamp");
        ItemStack target = p.getInventory().getItemInOffHand();
        if (target.isEmpty()) {
            p.sendMessage(Component.text("옵션을 붙일 아이템을 왼손(F키)에 들고 램프를 우클릭하세요", NamedTextColor.YELLOW));
            return;
        }
        List<LampOptions.Opt> pool = LampOptions.eligible(target, combat);
        if (pool.isEmpty() && !LampEnchants.supports(target, combat)) {
            p.sendMessage(Component.text(combat ? "전투 램프는 무기·총·활·방어구에만 쓸 수 있습니다"
                    : "생활 램프는 곡괭이·도끼·삽·괭이·낚싯대에만 쓸 수 있습니다", NamedTextColor.RED));
            return;
        }
        // 램프 한 번 = 옵션 1개(다시 쓰면 바뀜) + 그 도구에 맞는 특수 인챈트 1개(이미 가진 것은 제외, 쌓임)
        int[] level = new int[1];
        LampEnchants.Def got = LampEnchants.give(target, combat, level);
        Map<String, double[]> rolled = pool.isEmpty() ? Map.of() : LampOptions.roll(pool);
        if (got == null && rolled.isEmpty()) {
            p.sendMessage(Component.text("이 아이템에는 붙일 수 있는 특수 인챈트가 모두 붙어 있습니다", NamedTextColor.YELLOW));
            return;
        }
        if (!rolled.isEmpty()) LampOptions.write(target, combat, rolled);
        p.getInventory().setItemInOffHand(target);
        if (p.getGameMode() != GameMode.CREATIVE) lamp.setAmount(lamp.getAmount() - 1);
        NamedTextColor tint = combat ? NamedTextColor.RED : NamedTextColor.GREEN;
        if (got != null) {
            p.sendMessage(Component.text("특수 인챈트: ", tint).append(Ench.get(got.id()).displayName(level[0])));
        } else {
            p.sendMessage(Component.text("붙일 수 있는 특수 인챈트는 이미 모두 붙어 있어 옵션만 바뀝니다", NamedTextColor.GRAY));
        }
        rolled.forEach((oid, v) -> p.sendMessage(Component.text((combat ? "전투" : "생활") + " 옵션: ", tint)
                .append(Component.text(LampOptions.describe(oid, v), NamedTextColor.WHITE))));
        p.playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1f, 1.2f);
        p.getWorld().spawnParticle(Particle.ENCHANT, p.getLocation().add(0, 1.5, 0), 40, 0.5, 0.5, 0.5, 0.5);
    }

    // ------------------------------------------------------------ 생활: 사냥, 경험치

    @EventHandler(priority = EventPriority.HIGH)
    public void onKill(EntityDeathEvent e) {
        Player p = e.getEntity().getKiller();
        if (p == null || e.getDrops().isEmpty()) return;
        String opt = e.getEntity() instanceof Enemy ? "kill_monster" : KILL_OPTS.get(e.getEntityType());
        double[] v = opt == null ? null : life(p, opt);
        if (v == null && "kill_monster".equals(opt)) { // 몬스터 전리품은 이제 전투램프 무기 옵션 (예전 생활 옵션도 그대로 유효)
            double c = LampOptions.sum(p, "kill_monster", 0);
            if (c > 0) v = new double[]{c, Math.max(1, LampOptions.max(p, "kill_monster", 1))};
        }
        if (v != null && chance(v[0])) {
            // 몹이 주운 장비·인챈트된 물건이 복사되지 않도록 평범한 겹쳐지는 전리품만
            List<ItemStack> loot = e.getDrops().stream()
                    .filter(it -> !it.hasItemMeta() && it.getMaxStackSize() > 1).toList();
            if (loot.isEmpty()) return;
            ItemStack extra = loot.get(ThreadLocalRandom.current().nextInt(loot.size())).clone();
            extra.setAmount((int) v[1]);
            e.getDrops().add(extra);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExp(PlayerExpChangeEvent e) {
        double[] v = life(e.getPlayer(), "xp_bonus");
        if (v != null && e.getAmount() > 0 && chance(v[0])) e.setAmount(e.getAmount() + (int) v[1]);
    }

    // ------------------------------------------------------------ 생활: 블록 드롭

    private static boolean matureCrop(org.bukkit.block.BlockState s) {
        return SEEDS.containsKey(s.getType()) && s.getBlockData() instanceof Ageable a && a.getAge() == a.getMaximumAge();
    }

    /** 특산 작물 수확에서도 쓰는 공통 처리: 뼛가루·작물·씨앗 추가 */
    void cropBonus(Player p, org.bukkit.Location at, ItemStack produce, ItemStack seed) {
        double[] v = life(p, "harvest_bonemeal");
        if (v != null && chance(v[0])) EnchantEffects.give(p, at, new ItemStack(Material.BONE_MEAL, (int) v[1]));
        v = life(p, "hoe_special");
        if (v != null && chance(v[0])) {
            String[] crops = {"tomato", "cabbage", "corn", "onion", "strawberry", "pepper", "garlic", "blueberry", "rice"};
            EnchantEffects.give(p, at, CustomItems.create(crops[ThreadLocalRandom.current().nextInt(crops.length)], (int) v[1]));
        }
        v = life(p, "hoe_xp");
        if (v != null && chance(v[0])) p.giveExp((int) v[1]);
        v = life(p, "hoe_golden");
        if (v != null && produce != null && chance(v[0])) {
            ItemStack x = produce.clone();
            EnchantEffects.give(p, at, x);
            if (seed != null) EnchantEffects.give(p, at, seed.clone());
        }
        v = life(p, "hoe_crop");
        if (v != null && produce != null && chance(v[0])) {
            ItemStack x = produce.clone();
            x.setAmount((int) v[1]);
            EnchantEffects.give(p, at, x);
        }
        v = life(p, "hoe_seed");
        if (v != null && seed != null && chance(v[0])) {
            ItemStack x = seed.clone();
            x.setAmount((int) v[1]);
            EnchantEffects.give(p, at, x);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent e) {
        Player p = e.getPlayer();
        ItemStack tool = p.getInventory().getItemInMainHand();
        var state = e.getBlockState();
        List<Item> items = e.getItems();
        org.bukkit.Location at = e.getBlock().getLocation().add(0.5, 0.3, 0.5);
        boolean silk = tool.containsEnchantment(Enchantment.SILK_TOUCH);

        if (matureCrop(state) && !items.isEmpty()) {
            Material seedType = SEEDS.get(state.getType());
            ItemStack produce = null;
            for (Item it : items) {
                if (it.getItemStack().getType() != seedType) produce = it.getItemStack();
            }
            if (produce == null) produce = items.get(0).getItemStack();
            cropBonus(p, at, produce, new ItemStack(seedType));
        }
        if (life(p, "pick_smelt") != null && !silk) {
            for (Item it : items) {
                Material smelted = EnchantEffects.SMELT.get(it.getItemStack().getType());
                if (smelted != null && CustomItems.idOf(it.getItemStack()) == null) {
                    it.setItemStack(new ItemStack(smelted, it.getItemStack().getAmount()));
                }
            }
        }
        double[] fl = life(p, "shovel_flint");
        if (fl != null && state.getType() == Material.GRAVEL && !placed.isPlaced(e.getBlock()) && chance(fl[0])) {
            EnchantEffects.give(p, at, new ItemStack(Material.FLINT, (int) fl[1]));
        }
        double[] lx = life(p, "axe_extra");
        if (lx != null && Tag.LOGS.isTagged(state.getType()) && !placed.isPlaced(e.getBlock()) && chance(lx[0])) {
            EnchantEffects.give(p, at, new ItemStack(state.getType(), (int) lx[1]));
        }
        if (life(p, "shovel_glass") != null && (state.getType() == Material.SAND || state.getType() == Material.RED_SAND)) {
            for (Item it : items) {
                if (it.getItemStack().getType() == Material.SAND || it.getItemStack().getType() == Material.RED_SAND) {
                    it.setItemStack(new ItemStack(Material.GLASS, it.getItemStack().getAmount()));
                }
            }
        }
    }

    // ------------------------------------------------------------ 생활: 동시 채굴, 보너스 광물

    // SkillManager(MONITOR)가 '놓은 블록' 표시를 지우기 전에 읽어야 하므로 HIGHEST
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        if (BreakGuard.ACTIVE.contains(p.getUniqueId())) return;
        Block b = e.getBlock();
        Material type = b.getType();
        ItemStack tool = p.getInventory().getItemInMainHand();

        double[] haste = life(p, "tool_haste");
        if (haste != null) p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, (int) haste[0] * 20, 0, true, false, true));
        List<Block> extra = new ArrayList<>();
        double[] area = life(p, "pick_area");
        if (area != null && Tag.MINEABLE_PICKAXE.isTagged(type) && !p.isSneaking() && wild(p, b)) {
            extra.add(b.getRelative(BlockFace.UP));
            extra.add(b.getRelative(BlockFace.DOWN));
            if (area[0] >= 1) { // 상·하·좌·우: 바라보는 방향 기준 좌우
                BlockFace f = p.getFacing();
                BlockFace side = (f == BlockFace.NORTH || f == BlockFace.SOUTH) ? BlockFace.EAST : BlockFace.NORTH;
                extra.add(b.getRelative(side));
                extra.add(b.getRelative(side.getOppositeFace()));
            }
            extra.removeIf(x -> !areaOk(p, tool, x));
        }
        double[] up = life(p, "axe_up");
        if (up != null && Tag.LOGS.isTagged(type) && !placed.isPlaced(b) && wild(p, b)) {
            for (int i = 1; i <= (int) up[0]; i++) {
                Block x = b.getRelative(0, i, 0);
                if (!Tag.LOGS.isTagged(x.getType()) || placed.isPlaced(x)) break;
                extra.add(x);
            }
        }
        if (extra.isEmpty()) return;
        Material held = tool.getType();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            BreakGuard.ACTIVE.add(p.getUniqueId());
            try {
                for (Block x : extra) {
                    if (p.getInventory().getItemInMainHand().getType() != held) break; // 도구가 부서짐
                    if (Tag.LOGS.isTagged(x.getType()) || areaOk(p, p.getInventory().getItemInMainHand(), x)) p.breakBlock(x);
                }
            } finally {
                BreakGuard.ACTIVE.remove(p.getUniqueId());
            }
        });
    }

    // ------------------------------------------------------------ 낚시

    @EventHandler(ignoreCancelled = true)
    public void onFish(org.bukkit.event.player.PlayerFishEvent e) {
        Player p = e.getPlayer();
        if (e.getState() == org.bukkit.event.player.PlayerFishEvent.State.FISHING) {
            double[] v = life(p, "rod_fast");
            if (v != null) {
                var hook = e.getHook();
                double k = 1 - v[0] / 100;
                hook.setMinWaitTime(Math.max(20, (int) (hook.getMinWaitTime() * k)));
                hook.setMaxWaitTime(Math.max(hook.getMinWaitTime() + 20, (int) (hook.getMaxWaitTime() * k)));
            }
        } else if (e.getState() == org.bukkit.event.player.PlayerFishEvent.State.CAUGHT_FISH
                && e.getCaught() instanceof Item caught) {
            if (EnchantEffects.level(p.getInventory().getItemInMainHand(), EnchantEffects.MAGNET) > 0) { // 자석 낚싯대: 낚은 것이 바로 인벤토리로
                ItemStack got = caught.getItemStack().clone();
                caught.remove();
                p.getInventory().addItem(got).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
            }
            double[] v = life(p, "rod_extra");
            if (v != null && chance(v[0]) && caught.getItemStack().getMaxStackSize() > 1) {
                ItemStack x = caught.getItemStack().clone();
                x.setAmount((int) v[1]);
                EnchantEffects.give(p, p.getLocation(), x);
            }
        }
    }

    // ------------------------------------------------------------ 전투

    private double critStackBonus(Player p, double perStack) {
        List<Long> s = critStacks.get(p.getUniqueId());
        if (s == null) return 0;
        long now = System.currentTimeMillis();
        s.removeIf(t -> t < now);
        return s.size() * perStack;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        if (WeaponSkills.DEALING) return; // 무기 스킬 피해에는 램프 옵션이 붙지 않는다 (광역에 겹치지 않게)
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity)) return;
        double dmg = e.getDamage() + LampOptions.sum(p, "attack", 0);
        double max = p.getAttribute(Attribute.MAX_HEALTH).getValue();
        // 체력 n% 이하일 때 공격력: 장비마다 따로 판정
        for (ItemStack it : gear(p)) {
            double[] v = LampOptions.read(it, true).get("low_hp_attack");
            if (v != null && p.getHealth() / max * 100 <= v[0]) dmg += v[1];
        }
        double critChance = LampOptions.sum(p, "crit_chance", 0);
        if (critChance > 0 && chance(critChance)) {
            double stackPer = LampOptions.max(p, "crit_stack", 1);
            double bonus = LampOptions.sum(p, "crit_damage", 0) + critStackBonus(p, stackPer);
            dmg *= 1.5 + bonus / 100;
            p.getWorld().spawnParticle(Particle.CRIT, e.getEntity().getLocation().add(0, 1, 0), 15, 0.3, 0.4, 0.3, 0.2);
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 1.3f);
            double secs = LampOptions.max(p, "crit_stack", 0);
            if (secs > 0) {
                List<Long> s = critStacks.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>());
                s.add(System.currentTimeMillis() + (long) (secs * 1000));
                while (s.size() > 5) s.remove(0);
            }
        }
        e.setDamage(dmg);
    }

    /**
     * 총알 한 번(대상 하나)에 전투 램프 옵션을 적용한 피해. 총알은 WeaponSkills.DEALING 으로 쏘기 때문에 위 onAttack 이 건너뛰므로 여기서 직접 계산한다.
     * scale: 연사가 빠른 총일수록 작게 (1.0 = 검 한 번과 같은 값). 고정 수치(공격력, 흡혈 등)와 즉사 확률에 곱한다.
     */
    double gunDamage(Player p, double dmg, LivingEntity target, double scale) {
        dmg += LampOptions.sum(p, "attack", 0) * scale;
        double max = p.getAttribute(Attribute.MAX_HEALTH).getValue();
        for (ItemStack it : gear(p)) {
            double[] v = LampOptions.read(it, true).get("low_hp_attack");
            if (v != null && p.getHealth() / max * 100 <= v[0]) dmg += v[1] * scale;
        }
        double critChance = LampOptions.sum(p, "crit_chance", 0);
        if (critChance > 0 && chance(critChance)) {
            double stackPer = LampOptions.max(p, "crit_stack", 1);
            double bonus = LampOptions.sum(p, "crit_damage", 0) + critStackBonus(p, stackPer);
            dmg *= 1.5 + bonus / 100;
            p.getWorld().spawnParticle(Particle.CRIT, target.getLocation().add(0, 1, 0), 15, 0.3, 0.4, 0.3, 0.2);
            double secs = LampOptions.max(p, "crit_stack", 0);
            if (secs > 0) {
                List<Long> s = critStacks.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>());
                s.add(System.currentTimeMillis() + (long) (secs * 1000));
                while (s.size() > 5) s.remove(0);
            }
        }
        return dmg;
    }

    /** 총알이 맞은 뒤: 흡혈과 즉사(체력 낮은 대상 처치). dealt = 실제로 깎인 체력 */
    void gunAfter(Player p, LivingEntity target, double dealt, double scale) {
        if (dealt <= 0) return;
        double heal = LampOptions.sum(p, "lifesteal", 0) * scale;
        if (heal > 0) {
            double max = p.getAttribute(Attribute.MAX_HEALTH).getValue();
            p.setHealth(Math.min(max, p.getHealth() + heal));
        }
        double[] ex = LampOptions.read(p.getInventory().getItemInMainHand(), true).get("execute");
        if (ex != null && !BOSSES.contains(target.getType()) && !(target instanceof Player) && chance(ex[0] * scale)) {
            double tmax = target.getAttribute(Attribute.MAX_HEALTH).getValue();
            if (target.getHealth() > 0 && target.getHealth() <= tmax * ex[1] / 100) {
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (target.isValid() && !target.isDead()) {
                        target.getWorld().spawnParticle(Particle.SWEEP_ATTACK, target.getLocation().add(0, 1, 0), 3);
                        Ench.hurt(p, target, target.getHealth() + 100);
                    }
                });
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAttackAfter(EntityDamageByEntityEvent e) {
        if (WeaponSkills.DEALING) return;
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity target)) return;
        if (e.getFinalDamage() <= 0) return;
        double heal = LampOptions.sum(p, "lifesteal", 0);
        if (heal > 0) {
            double max = p.getAttribute(Attribute.MAX_HEALTH).getValue();
            p.setHealth(Math.min(max, p.getHealth() + heal));
        }
        double[] ex = LampOptions.read(p.getInventory().getItemInMainHand(), true).get("execute");
        if (ex != null && !BOSSES.contains(target.getType()) && !(target instanceof Player) && chance(ex[0])) {
            double tmax = target.getAttribute(Attribute.MAX_HEALTH).getValue();
            double after = target.getHealth() - e.getFinalDamage();
            if (after > 0 && after <= tmax * ex[1] / 100) {
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (target.isValid() && !target.isDead()) {
                        target.getWorld().spawnParticle(Particle.SWEEP_ATTACK, target.getLocation().add(0, 1, 0), 3);
                        target.damage(target.getHealth() + 100, p); // 즉시 처치
                    }
                });
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDefend(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.VOID || e.getCause() == EntityDamageEvent.DamageCause.KILL) return;
        double dodge = LampOptions.sum(p, "dodge", 0);
        if (dodge > 0 && e instanceof EntityDamageByEntityEvent && chance(dodge)) {
            e.setCancelled(true);
            p.sendActionBar(Component.text("회피!", NamedTextColor.AQUA));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_NODAMAGE, 1f, 1.5f);
            return;
        }
        double sat = LampOptions.sum(p, "armor_saturation", 0);
        if (sat > 0 && chance(sat)) p.addPotionEffect(new PotionEffect(PotionEffectType.SATURATION, 20, 0));
    }

    private static ItemStack[] gear(Player p) {
        var inv = p.getInventory();
        return new ItemStack[]{inv.getItemInMainHand(), inv.getHelmet(), inv.getChestplate(), inv.getLeggings(),
                inv.getBoots()};
    }
}
