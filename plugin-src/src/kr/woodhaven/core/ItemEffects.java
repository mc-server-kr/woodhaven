package kr.woodhaven.core;

import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** 요리 효과, 무기 효과, 커스텀 아이템이 바닐라 용도로 새는 것을 막는 가드. */
final class ItemEffects implements Listener {

    private static final Map<String, List<PotionEffect>> FOOD = Map.ofEntries(
            Map.entry("tomato_soup", List.of(new PotionEffect(PotionEffectType.REGENERATION, 20 * 8, 0))),
            Map.entry("onion_soup", List.of(new PotionEffect(PotionEffectType.HASTE, 20 * 60, 0))),
            Map.entry("cabbage_roll", List.of(new PotionEffect(PotionEffectType.RESISTANCE, 20 * 30, 0))),
            Map.entry("veggie_stew", List.of(new PotionEffect(PotionEffectType.REGENERATION, 20 * 10, 0))),
            Map.entry("tomato_pasta", List.of(new PotionEffect(PotionEffectType.STRENGTH, 20 * 60, 0))),
            Map.entry("corn_chowder", List.of(new PotionEffect(PotionEffectType.ABSORPTION, 20 * 60, 1))),
            Map.entry("fish_platter", List.of(new PotionEffect(PotionEffectType.WATER_BREATHING, 20 * 180, 0),
                    new PotionEffect(PotionEffectType.DOLPHINS_GRACE, 20 * 60, 0))),
            Map.entry("strawberry_toast", List.of(new PotionEffect(PotionEffectType.SPEED, 20 * 60, 0))),
            Map.entry("onion_pie", List.of(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 20 * 60, 0))),
            Map.entry("strawberry_milk", List.of(new PotionEffect(PotionEffectType.SPEED, 20 * 20, 1))),
            Map.entry("honey_corn", List.of(new PotionEffect(PotionEffectType.REGENERATION, 20 * 5, 1))),
            Map.entry("spicy_stew", List.of(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 20 * 90, 0), new PotionEffect(PotionEffectType.STRENGTH, 20 * 30, 0))),
            Map.entry("garlic_rice", List.of(new PotionEffect(PotionEffectType.HEALTH_BOOST, 20 * 120, 1))),
            Map.entry("blueberry_pie", List.of(new PotionEffect(PotionEffectType.NIGHT_VISION, 20 * 180, 0))),
            Map.entry("rice_ball", List.of(new PotionEffect(PotionEffectType.SPEED, 20 * 30, 0))),
            Map.entry("curry_rice", List.of(new PotionEffect(PotionEffectType.STRENGTH, 20 * 60, 0), new PotionEffect(PotionEffectType.REGENERATION, 20 * 10, 0))),
            Map.entry("garlic_bread", List.of(new PotionEffect(PotionEffectType.JUMP_BOOST, 20 * 60, 1))),
            Map.entry("blueberry_smoothie", List.of(new PotionEffect(PotionEffectType.SPEED, 20 * 30, 1))),
            Map.entry("pepper_chicken", List.of(new PotionEffect(PotionEffectType.STRENGTH, 20 * 90, 0))),
            Map.entry("rice_porridge", List.of(new PotionEffect(PotionEffectType.REGENERATION, 20 * 15, 0), new PotionEffect(PotionEffectType.ABSORPTION, 20 * 60, 0))),
            Map.entry("blueberry_pancake", List.of(new PotionEffect(PotionEffectType.LUCK, 20 * 180, 0))));

    private final Map<java.util.UUID, Long> lastLockedHint = new java.util.HashMap<>();

    private final WoodhavenPlugin plugin;

    ItemEffects(WoodhavenPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean ours(Recipe r) {
        return r instanceof Keyed k && k.getKey().getNamespace().equals(plugin.getName().toLowerCase());
    }

    // ------------------------------------------------------------ 요리

    @EventHandler(ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        String id = CustomItems.idOf(e.getItem());
        List<PotionEffect> fx = id == null ? null : FOOD.get(id); // Map.of는 null 키를 받지 않는다
        if (fx != null) {
            double mult = Cooking.durationMult(Cooking.gradeOf(e.getItem())); // 요리 등급에 따라 지속 시간이 길어진다
            plugin.getServer().getScheduler().runTask(plugin, () -> fx.forEach(f -> e.getPlayer().addPotionEffect(
                    mult == 1.0 ? f : new PotionEffect(f.getType(), (int) (f.getDuration() * mult), f.getAmplifier()))));
        }
    }

    // ------------------------------------------------------------ 무기

    /** 피해량을 바꾸는 무기 (달빛 세검: 밤 +3, 폭풍 작살: 비 올 때 번개 +4) */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHitDamage(EntityDamageByEntityEvent e) {
        if (WeaponSkills.DEALING) return; // 무기 스킬 피해에는 패시브가 붙지 않는다
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity target)) return;
        String id = CustomItems.idOf(p.getInventory().getItemInMainHand());
        if ("moonlight_rapier".equals(id)) {
            long t = p.getWorld().getTime();
            if (t >= 13000 && t <= 23000) e.setDamage(e.getDamage() + 3);
        } else if ("storm_harpoon".equals(id) && p.getWorld().hasStorm()
                && target.getLocation().getBlockY() >= target.getWorld().getHighestBlockYAt(target.getLocation())
                && java.util.concurrent.ThreadLocalRandom.current().nextDouble() < 0.15) {
            target.getWorld().strikeLightningEffect(target.getLocation()); // 겉모습만: 불이 붙거나 블록이 타지 않음
            e.setDamage(e.getDamage() + 4);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (WeaponSkills.DEALING) return;
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity target)) return;
        if (e.getFinalDamage() <= 0) return;
        String id = CustomItems.idOf(p.getInventory().getItemInMainHand());
        if ("frost_dagger".equals(id)) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1));
            target.getWorld().spawnParticle(org.bukkit.Particle.SNOWFLAKE, target.getLocation().add(0, 1, 0),
                    8, 0.3, 0.4, 0.3, 0.01);
        } else if ("wolf_machete".equals(id) && java.util.concurrent.ThreadLocalRandom.current().nextDouble() < 0.25) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 60, 0)); // 출혈
            target.getWorld().spawnParticle(org.bukkit.Particle.DAMAGE_INDICATOR, target.getLocation().add(0, 1, 0),
                    5, 0.3, 0.3, 0.3, 0.05);
        }
    }

    @EventHandler
    public void onKill(EntityDeathEvent e) {
        Player p = e.getEntity().getKiller();
        if (p == null || WeaponSkills.DEALING) return; // 스킬로 잡은 몹: 숲지기 회복이 겹치지 않게
        String id = CustomItems.idOf(p.getInventory().getItemInMainHand());
        if ("forest_sword".equals(id)) {
            double max = p.getAttribute(Attribute.MAX_HEALTH).getValue();
            p.setHealth(Math.min(max, p.getHealth() + 2));
            p.getWorld().spawnParticle(org.bukkit.Particle.HEART, p.getLocation().add(0, 2, 0), 1);
        } else if ("shadow_dagger".equals(id)) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 60, 0));
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 1));
            p.getWorld().spawnParticle(org.bukkit.Particle.LARGE_SMOKE, p.getLocation().add(0, 1, 0), 12, 0.3, 0.5, 0.3, 0.02);
        }
    }

    // ------------------------------------------------------------ 가드

    /** 커스텀 아이템은 블록으로 놓을 수 없다 (딸기 케이크만 예외, 놓으면 보통 케이크) */
    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        String id = CustomItems.idOf(e.getItemInHand());
        if (id != null && !id.equals("strawberry_cake")) e.setCancelled(true);
    }

    /**
     * 설계도·요리책(우드헤이븐 레시피 책) 우클릭: 바닐라 대신 직접 배우게 하고 알려 준다.
     * 이미 배운 것이면 책을 쓰지 않는다. 어디를 보고 눌러도(풀·밭 포함) 된다.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onLearn(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack book = e.getItem();
        String id = CustomItems.idOf(book);
        if (id == null || !id.startsWith("recipe:")) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        String rid = id.substring("recipe:".length());
        CustomItems.RecipeInfo info = CustomItems.RECIPES.get(rid);
        org.bukkit.NamespacedKey key = new org.bukkit.NamespacedKey(plugin, rid);
        if (info == null || plugin.getServer().getRecipe(key) == null) {
            p.sendMessage(Component.text("이 조합법을 서버에서 찾을 수 없습니다. 관리자에게 알려 주세요.", NamedTextColor.RED));
            return;
        }
        String what = (info.weapon() ? "설계도: " : "요리법: ") + info.name();
        if (Recipes.learned(p, key)) {
            p.sendActionBar(Component.text("이미 배운 조합법입니다 (" + info.name() + "). 책은 그대로 둡니다", NamedTextColor.YELLOW));
            p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_NO, 0.7f, 1.2f);
            return;
        }
        Recipes.learn(p, key);
        if (p.getGameMode() != org.bukkit.GameMode.CREATIVE) book.setAmount(book.getAmount() - 1);
        p.showTitle(net.kyori.adventure.title.Title.title(
                Component.text("조합법을 배웠습니다!", NamedTextColor.GOLD),
                Component.text(info.name(), info.weapon() ? NamedTextColor.AQUA : NamedTextColor.YELLOW),
                net.kyori.adventure.title.Title.Times.times(java.time.Duration.ofMillis(200),
                        java.time.Duration.ofMillis(2200), java.time.Duration.ofMillis(500))));
        p.sendMessage(Component.text("[조합법] ", NamedTextColor.GOLD)
                .append(Component.text(what + " 을(를) 배웠습니다. 이제 제작대에서 만들 수 있어요 (레시피북에도 나옵니다).",
                        NamedTextColor.WHITE)));
        p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1f, 1.1f);
        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.6f);
        p.getWorld().spawnParticle(org.bukkit.Particle.ENCHANT, p.getLocation().add(0, 1.2, 0), 50, 0.5, 0.6, 0.5, 0.8);
    }

    /** 빈 양동이로 소·염소의 젖을 짜면, 겹쳐지는 우유 양동이(64개)를 직접 만들어 준다 (기본은 1개짜리라 칸을 차지해서) */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMilk(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        var target = e.getRightClicked();
        if (!(target instanceof org.bukkit.entity.Cow) && !(target instanceof org.bukkit.entity.Goat)) return;
        if (target instanceof org.bukkit.entity.Ageable a && !a.isAdult()) return;
        Player p = e.getPlayer();
        var hand = e.getHand();
        ItemStack bucket = p.getInventory().getItem(hand);
        if (bucket == null || bucket.getType() != Material.BUCKET) return;
        e.setCancelled(true);
        ItemStack milk = new ItemStack(Material.MILK_BUCKET);
        Stackables.fix(milk);
        if (p.getGameMode() != org.bukkit.GameMode.CREATIVE) bucket.setAmount(bucket.getAmount() - 1);
        p.getInventory().addItem(milk).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
        p.playSound(p.getLocation(), target instanceof org.bukkit.entity.Goat
                ? org.bukkit.Sound.ENTITY_GOAT_MILK : org.bukkit.Sound.ENTITY_COW_MILK, 1f, 1f);
    }

    /** 커스텀 수확물로 바닐라 작물(당근 등)을 심는 것을 막는다 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        String id = CustomItems.idOf(e.getItem());
        if (id != null && id.startsWith("recipe:")) return; // 레시피 책은 onLearn 이 처리
        Block b = e.getClickedBlock();
        if (id != null && !id.endsWith("_seeds") && b != null
                && (b.getType() == Material.FARMLAND || b.getType() == Material.GRASS_BLOCK)) {
            e.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        }
    }

    /** 우리 조합법은 레시피를 배운 사람만, 그 밖의 조합법에는 커스텀 아이템을 재료로 쓸 수 없다 */
    @EventHandler
    public void onPrepare(PrepareItemCraftEvent e) {
        if (e.getRecipe() == null) return;
        if (ours(e.getRecipe())) {
            if (e.getView().getPlayer() instanceof Player p && !Recipes.learned(p, ((Keyed) e.getRecipe()).getKey())) {
                e.getInventory().setResult(null);
                long now = System.currentTimeMillis();
                if (now - lastLockedHint.getOrDefault(p.getUniqueId(), 0L) > 3000) {
                    lastLockedHint.put(p.getUniqueId(), now);
                    p.sendActionBar(Component.text("아직 배우지 않은 조합법입니다. 상점에서 레시피를 구해 우클릭으로 배우세요",
                            NamedTextColor.RED));
                }
            }
            return;
        }
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (CustomItems.idOf(it) != null) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        if (!ours(e.getRecipe())) {
            for (ItemStack it : e.getInventory().getMatrix()) {
                if (CustomItems.idOf(it) != null) {
                    e.setCancelled(true);
                    return;
                }
            }
            return;
        }
        // 결과 칸이 미리 계산된 뒤 배운 상태가 바뀌었을 수도 있으니 실제 제작 순간에도 확인
        if (e.getWhoClicked() instanceof Player p && !Recipes.learned(p, ((Keyed) e.getRecipe()).getKey())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent e) {
        if (ours(e.getRecipe())) { // 자동 제작기는 레시피를 배울 수 없으므로 우리 조합법은 만들지 못한다
            e.setCancelled(true);
            return;
        }
        if (e.getBlock().getState() instanceof org.bukkit.block.Crafter c) {
            for (ItemStack it : c.getInventory().getContents()) {
                if (CustomItems.idOf(it) != null) {
                    e.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onPackStatus(PlayerResourcePackStatusEvent e) {
        if (e.getStatus() == PlayerResourcePackStatusEvent.Status.DECLINED
                || e.getStatus() == PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD) {
            e.getPlayer().sendMessage(Component.text(
                    "리소스팩을 받지 않으면 특산 작물이 보이지 않고 아이템이 기본 모양으로 보입니다. "
                            + "서버 목록에서 이 서버를 선택 → 편집 → 서버 리소스팩: 사용 으로 바꾼 뒤 다시 접속하세요.",
                    NamedTextColor.YELLOW));
        }
    }
}
