package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * 포획총과 사냥 제작대.
 * 포획총(capture_gun): 우클릭으로 포획 그물(capture_dart)를 쏜다. 수렵 섬 동물의 체력이 임계 이하일 때 맞히면 확률로 포획되고,
 * 그 동물을 부르는 휘슬(mount_whistle)이 나온다 (Mounts 가 태운다). 강화 단계(+0~+20)마다 사거리·확률(+11~ 는 희귀 포획 배율)·그물 피해가 오른다.
 * 포획하면 바로 휘슬이 아니라 포획 스크롤(capture_scroll)이 나오고, 우클릭하면 SCROLL_CHANCE 로 휘슬이 된다 (실패하면 스크롤만 사라짐).
 * 포획총 제작대(capture_table): 포획총·그물 제작. 포획총 강화대(hunt_upgrade_table): 손에 든 포획총·사냥꾼의 총을 사냥 강화석(수렵 제작대에서 월광석 20개 → 1개)으로 강화.
 * 강화(+0~+20)는 확률(UP_CHANCE)이고 실패하면 강화석만 사라진다. +7~+10 을 노리다 실패하면 DROP_CHANCE 로 한 단계 내려간다(+6 아래로는 안 내려감).
 */
final class HuntGear implements Listener {

    static final int MAX_LEVEL = 20;
    /** 다음 단계로 올릴 때 드는 재료 (index = 목표 단계 - 1), "id:개수" — id 가 커스텀 아이템이 아니면 바닐라 재료 */
    /** 포획총 강화 (index = 목표 단계 - 1): 사냥 강화석(월광석 20개로 만든다), 한 번 누를 때마다(성공·실패 상관없이) 내는 개수 */
    private static final String[][] UPGRADE_COST = {
            {"hunt_stone:1"}, {"hunt_stone:1"}, {"hunt_stone:1"}, {"hunt_stone:1"}, {"hunt_stone:1"},
            {"hunt_stone:1"}, {"hunt_stone:1"}, {"hunt_stone:1"}, {"hunt_stone:2"}, {"hunt_stone:2"},
            {"hunt_stone:2"}, {"hunt_stone:3"}, {"hunt_stone:3"}, {"hunt_stone:3"}, {"hunt_stone:3"},
            {"hunt_stone:4"}, {"hunt_stone:4"}, {"hunt_stone:5"}, {"hunt_stone:5"}, {"hunt_stone:6"},
    };
    /** 강화 성공 확률 (index = 목표 단계 - 1, 두 총 같음). 연속 실패 한 번마다 PITY 만큼 오르고 성공하면 초기화 */
    private static final double[] UP_CHANCE = {1.0, 0.90, 0.80, 0.70, 0.60, 0.50, 0.35, 0.25, 0.18, 0.12,
            0.15, 0.14, 0.13, 0.12, 0.11, 0.10, 0.09, 0.08, 0.07, 0.06};
    static final double PITY = 0.01;
    /** +7~+10 을 노리다 실패하면 이 확률로 한 단계 내려간다. 단 DROP_FLOOR 아래로는 내려가지 않는다 (파괴 없음).
     *  +11~+20 은 확률이 낮고 비싼 대신 내려가지 않는다 (내려가게 하면 기대 비용이 수십만 개로 터진다) */
    static final int DROP_FROM = 7, DROP_TO = 10, DROP_FLOOR = 6;
    static final double DROP_CHANCE = 0.30;
    private static final String[] GUN_COST = {"IRON_INGOT:6", "LEATHER:3", "STRING:2"};
    /** 사냥꾼의 총: 만들기, 단계별 강화 재료 (사냥 강화석만, 사냥해도 재료는 나오지 않는다). 피해 배율은 Enhance.gunBonus(단계) 그대로 */
    private static final String[] HUNTER_COST = {"IRON_INGOT:8", "LEATHER:4", "STRING:3"};
    private static final String[][] HUNTER_UP = { // 사냥꾼의 총 강화: 사냥 강화석, 한 번 누를 때마다
            {"hunt_stone:1"}, {"hunt_stone:1"}, {"hunt_stone:1"}, {"hunt_stone:1"}, {"hunt_stone:1"},
            {"hunt_stone:1"}, {"hunt_stone:1"}, {"hunt_stone:2"}, {"hunt_stone:2"}, {"hunt_stone:3"},
            {"hunt_stone:3"}, {"hunt_stone:3"}, {"hunt_stone:3"}, {"hunt_stone:4"}, {"hunt_stone:4"},
            {"hunt_stone:5"}, {"hunt_stone:5"}, {"hunt_stone:6"}, {"hunt_stone:6"}, {"hunt_stone:7"},
    };
    private static final String[] AMMO_COST = {"IRON_NUGGET:2", "GUNPOWDER:1"};
    private static final int AMMO_PER_CRAFT = 6;
    private static final String[] DART_COST = {"IRON_NUGGET:4", "FEATHER:2"};
    private static final int DARTS_PER_CRAFT = 8;

    private final WoodhavenPlugin plugin;
    private final HuntLife life;
    final NamespacedKey levelKey, failsKey, mountSpecies, mountRare, mountUid;
    private final Map<UUID, Long> nextShot = new HashMap<>(), nextScroll = new HashMap<>();

    HuntGear(WoodhavenPlugin plugin, HuntLife life) {
        this.plugin = plugin;
        this.life = life;
        levelKey = new NamespacedKey(plugin, "cap_level");
        failsKey = new NamespacedKey(plugin, "hunt_up_fails");
        mountSpecies = new NamespacedKey(plugin, "mount_species");
        mountRare = new NamespacedKey(plugin, "mount_rare");
        mountUid = new NamespacedKey(plugin, "mount_uid");
        addRecipes();
    }

    private void addRecipes() {
        NamespacedKey k1 = new NamespacedKey(plugin, "capture_table"), k2 = new NamespacedKey(plugin, "hunt_upgrade_table");
        Bukkit.removeRecipe(k1);
        Bukkit.removeRecipe(k2);
        ShapedRecipe r1 = new ShapedRecipe(k1, CustomItems.create("capture_table", 1));
        r1.shape("LIL", "PCP", "PPP");
        r1.setIngredient('L', Material.LEATHER);
        r1.setIngredient('I', Material.IRON_INGOT);
        r1.setIngredient('C', Material.CRAFTING_TABLE);
        r1.setIngredient('P', new RecipeChoice.MaterialChoice(Tag.PLANKS));
        Bukkit.addRecipe(r1);
        ShapedRecipe r2 = new ShapedRecipe(k2, CustomItems.create("hunt_upgrade_table", 1));
        r2.shape("IMI", "SGS", "SSS");
        r2.setIngredient('I', Material.IRON_INGOT);
        r2.setIngredient('M', new RecipeChoice.ExactChoice(CustomItems.create("moonstone", 1)));
        r2.setIngredient('G', Material.GRINDSTONE);
        r2.setIngredient('S', Material.COBBLESTONE);
        Bukkit.addRecipe(r2);
    }

    // ------------------------------------------------------------ 포획총 능력치

    int level(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return 0;
        return it.getItemMeta().getPersistentDataContainer().getOrDefault(levelKey, PersistentDataType.INTEGER, 0);
    }

    /** 총(포획총·사냥꾼의 총)의 연속 강화 실패 횟수 */
    private int fails(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return 0;
        return it.getItemMeta().getPersistentDataContainer().getOrDefault(failsKey, PersistentDataType.INTEGER, 0);
    }

    /** 목표 단계 target 으로 올릴 성공 확률 (연속 실패 보정 포함) */
    private double upChance(ItemStack it, int target) {
        return Math.min(1.0, UP_CHANCE[target - 1] + PITY * fails(it));
    }

    /** 강화 버튼 설명: 성공 확률, 실패하면 어떻게 되는지 */
    private List<String> chanceLines(ItemStack hand, int target) {
        List<String> l = new ArrayList<>();
        l.add("!성공 확률 " + pct(upChance(hand, target)) + "%" + (fails(hand) > 0 ? " (연속 실패 " + fails(hand) + "번 보정 포함)" : ""));
        if (upChance(hand, target) < 1.0) {
            l.add(target >= DROP_FROM && target <= DROP_TO && target - 2 >= DROP_FLOOR
                    ? "-실패하면 강화석이 사라지고 " + pct(DROP_CHANCE) + "% 확률로 +" + (target - 2) + "(으)로 내려가요"
                    : "-실패하면 강화석만 사라져요 (단계는 그대로)");
        }
        return l;
    }

    /** +10 까지 3칸씩, +11~+20 은 1.5칸씩 (+20 = 73칸) */
    static double range(int lv) {
        return 28 + 3 * Math.min(lv, 10) + 1.5 * Math.max(0, lv - 10);
    }

    /** 체력을 다 깎았을 때의 포획 확률 (+10 이면 100%). 실제 확률 = 깎인 체력 비율 x 이 값 x 희귀 배율 */
    static double chance(int lv) {
        return Math.min(1.0, 0.60 + 0.04 * lv);
    }

    /** 희귀 개체 포획 배율: +10 까지 절반, +11~+20 은 2.5%p씩 올라 +20 = 75% */
    static double rareMult(int lv) {
        return 0.5 + 0.025 * Math.max(0, Math.min(lv, MAX_LEVEL) - 10);
    }

    static double captureChance(int lv, double hpRatio, boolean rare) {
        return Math.max(0, 1 - hpRatio) * chance(lv) * (rare ? rareMult(lv) : 1);
    }

    /** 포획 스크롤을 썼을 때 휘슬을 얻을 확률 (모든 동물·희귀 같음). 실패하면 스크롤만 사라진다 */
    static final double SCROLL_CHANCE = 0.5;

    static double dartDamage(int lv) {
        return 2 + 0.6 * lv;
    }

    /** 한 발 쏘면 3초 뒤에 다시 (강화해도 그대로) */
    static long cooldownMs(int lv) {
        return 3000;
    }

    private void applyGunMeta(ItemStack it, int lv) {
        ItemMeta meta = it.getItemMeta();
        meta.getPersistentDataContainer().set(levelKey, PersistentDataType.INTEGER, lv);
        meta.displayName(Component.text("포획총 (그물총)" + (lv > 0 ? " +" + lv : ""), NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        for (String s : new String[] {
                "우클릭으로 포획 그물를 쏜다 (그물 필요)",
                "깎인 체력만큼 포획 확률이 오른다 (다 깎으면 최대 " + pct(chance(lv)) + "%, 희귀는 그 " + pct(rareMult(lv)) + "%)",
                "사거리 " + (int) range(lv) + "칸 · 그물 피해 " + String.format("%.1f", dartDamage(lv)) + " · 재장전 " + String.format("%.1f", cooldownMs(lv) / 1000.0) + "초",
                "포획하면 포획 스크롤이 나온다 (우클릭하면 " + pct(SCROLL_CHANCE) + "% 확률로 그 동물을 타는 휘슬)",
                "왼손에 들고 있으면 내 공격으로 수렵 동물이 죽지 않고 체력 1이 남는다",
                "수렵 강화대에서 사냥 강화석으로 강화 (+" + MAX_LEVEL + "까지)"}) {
            lore.add(Component.text(s, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        it.setItemMeta(meta);
    }

    private static String pct(double v) {
        return String.valueOf(Math.round(v * 100));
    }

    /** 사냥꾼의 총 이름·설명을 단계에 맞춘다 (탄창·모양은 Guns 가 만든 그대로) */
    private static void applyHunterMeta(ItemStack it, int lv) {
        ItemMeta meta = it.getItemMeta();
        Enhance.writeLevel(meta, lv);
        meta.displayName(Component.text("사냥꾼의 총" + (lv > 0 ? " +" + lv : ""), NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>(Guns.lore(Guns.GUNS.get("hunter_gun")));
        lore.add(Component.text("강화 +" + lv + " · 피해 +" + Math.round(Enhance.gunBonus(lv) * 100) + "% (수렵 강화대에서 사냥 강화석으로, +" + MAX_LEVEL + "까지)",
                NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        it.setItemMeta(meta);
    }

    ItemStack newHunterGun() {
        ItemStack it = CustomItems.create("hunter_gun", 1);
        applyHunterMeta(it, 0);
        return it;
    }

    ItemStack newGun() {
        ItemStack it = CustomItems.create("capture_gun", 1);
        applyGunMeta(it, 0);
        return it;
    }

    // ------------------------------------------------------------ 발사

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack hand = e.getPlayer().getInventory().getItemInMainHand();
        String id = CustomItems.idOf(hand);
        if ("capture_scroll".equals(id)) {
            e.setCancelled(true);
            Object[] sc = scrollOf(hand);
            if (sc != null) openScroll(e.getPlayer(), (HuntLife.Species) sc[0], (Boolean) sc[1]);
            return;
        }
        if (!"capture_gun".equals(id)) return;
        e.setCancelled(true);
        fire(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUseEntity(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (!"capture_gun".equals(CustomItems.idOf(e.getPlayer().getInventory().getItemInMainHand()))) return;
        e.setCancelled(true);
        fire(e.getPlayer());
    }

    private void fire(Player p) {
        long now = System.currentTimeMillis();
        ItemStack gun = p.getInventory().getItemInMainHand();
        int lv = level(gun);
        if (now < nextShot.getOrDefault(p.getUniqueId(), 0L)) return;
        if (p.getGameMode() != GameMode.CREATIVE && !take(p, "capture_dart", 1)) {
            p.sendActionBar(Component.text("포획 그물가 없어요 (포획총 제작대에서 만들어요)", NamedTextColor.RED));
            nextShot.put(p.getUniqueId(), now + 400);
            return;
        }
        nextShot.put(p.getUniqueId(), now + cooldownMs(lv));
        World w = p.getWorld();
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection();
        double range = range(lv);
        RayTraceResult hit = w.rayTrace(eye, dir, range, FluidCollisionMode.NEVER, true, 0.35,
                en -> en instanceof LivingEntity && en != p && !(en instanceof Player) && !plugin.mounts.isMount(en));
        Location end = hit == null ? eye.clone().add(dir.clone().multiply(range)) : hit.getHitPosition().toLocation(w);
        firePose(p);
        Location muzzle = eye.clone().add(dir.clone().multiply(1.3)).add(dir.clone().crossProduct(new Vector(0, 1, 0)).normalize().multiply(-0.3)).add(0, -0.25, 0);
        w.spawnParticle(Particle.POOF, muzzle, 8, 0.08, 0.08, 0.08, 0.04);
        w.spawnParticle(Particle.CLOUD, muzzle, 4, 0.05, 0.05, 0.05, 0.02);
        w.playSound(eye, Sound.ITEM_CROSSBOW_SHOOT, 0.9f, 1.4f);
        w.playSound(eye, Sound.ENTITY_FISHING_BOBBER_THROW, 1f, 0.6f);
        p.sendActionBar(Component.text("포획 그물 " + count(p, "capture_dart") + "개 남음", NamedTextColor.YELLOW));
        LivingEntity target = hit != null && hit.getHitEntity() instanceof LivingEntity le ? le : null;
        flyNet(w, muzzle, end, target, () -> land(p, lv, target));
    }

    /** 그물이 동물에게 닿았을 때: 그물 피해를 주고 확률로 포획 (쏜 순간이 아니라 날아가서 닿은 순간에 판정) */
    private void land(Player p, int lv, LivingEntity target) {
        if (target == null || target.isDead() || !target.isValid() || !p.isOnline() || !target.getWorld().equals(p.getWorld())) return;
        World w = target.getWorld();
        HuntLife.Species sp = life.speciesOf(target);
        if (sp == null) {
            target.damage(1, p);
            p.sendActionBar(Component.text("수렵 섬 동물만 포획할 수 있어요", NamedTextColor.GRAY));
            return;
        }
        // 그물 피해로는 죽이지 않는다 (날아가는 사이 손의 총을 바꿔도). HuntLife.onTough 가 TOUGHNESS 로 나누므로 그만큼 곱해 둔다
        double dart = Math.min(dartDamage(lv), Math.max(0, (target.getHealth() - 1) * HuntLife.TOUGHNESS));
        if (dart > 0) target.damage(dart, p);
        if (target.isDead() || !target.isValid()) return;
        double max = target.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue();
        double ratio = target.getHealth() / max;
        boolean rare = life.isRare(target);
        double ch = captureChance(lv, ratio, rare);
        if (ThreadLocalRandom.current().nextDouble() >= ch) {
            w.spawnParticle(Particle.SMOKE, target.getLocation().add(0, 1, 0), 12, 0.4, 0.4, 0.4, 0.02);
            p.sendActionBar(Component.text("포획 실패! " + sp.name + " 체력 " + pct(ratio) + "% · 이번 확률 " + pct(ch) + "% (체력을 더 깎을수록 올라가요)", NamedTextColor.RED));
            return;
        }
        capture(p, target, sp, rare);
    }

    private void capture(Player p, LivingEntity target, HuntLife.Species sp, boolean rare) {
        Location at = target.getLocation();
        World w = at.getWorld();
        w.spawnParticle(Particle.HAPPY_VILLAGER, at.clone().add(0, 1, 0), 30, 0.6, 0.6, 0.6, 0);
        w.spawnParticle(Particle.CLOUD, at.clone().add(0, 0.8, 0), 20, 0.5, 0.4, 0.5, 0.02);
        w.playSound(at, Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
        life.takeAway(target);
        if (plugin.dex != null) plugin.dex.registerAnimal(p, sp, rare);
        for (ItemStack left : p.getInventory().addItem(scroll(sp, rare)).values()) w.dropItemNaturally(p.getLocation(), left);
        p.sendMessage(Component.text((rare ? sp.rareName() : sp.name) + "을(를) 포획했어요! 포획 스크롤을 우클릭하면 " + pct(SCROLL_CHANCE) + "% 확률로 휘슬을 얻어요",
                NamedTextColor.GREEN));
    }

    /** 포획 스크롤: 어떤 동물(희귀 여부)인지 적어 둔다. 그림은 그 동물이 그려진 두루마리(scroll_items.py). 같은 동물끼리는 겹쳐진다 */
    ItemStack scroll(HuntLife.Species sp, boolean rare) {
        ItemStack it = CustomItems.create("capture_scroll", 1);
        ItemMeta meta = it.getItemMeta();
        meta.getPersistentDataContainer().set(mountSpecies, PersistentDataType.STRING, sp.name());
        meta.getPersistentDataContainer().set(mountRare, PersistentDataType.BYTE, (byte) (rare ? 1 : 0));
        meta.setItemModel(new NamespacedKey("woodhaven", "scroll_" + sp.name().toLowerCase() + (rare ? "_s" : "")));
        meta.displayName(Component.text("포획 스크롤: " + (rare ? sp.rareName() : sp.name), rare ? NamedTextColor.GOLD : NamedTextColor.AQUA)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.text("우클릭: 스크롤 창을 열어요", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("사용하기를 누르면 " + pct(SCROLL_CHANCE) + "% 확률로 " + (rare ? sp.rareName() : sp.name) + " 휘슬을 얻어요", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("실패하면 스크롤이 사라져요", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
        it.setItemMeta(meta);
        return it;
    }

    /** 스크롤 창: 어떤 동물의 스크롤인지 기억한다 */
    private static final class ScrollHolder extends Holder {
        final HuntLife.Species sp;
        final boolean rare;

        ScrollHolder(HuntLife.Species sp, boolean rare) {
            super("scroll");
            this.sp = sp;
            this.rare = rare;
        }
    }

    /** 스크롤의 동물·희귀 여부 (스크롤이 아니면 null) */
    private Object[] scrollOf(ItemStack it) {
        if (!"capture_scroll".equals(CustomItems.idOf(it))) return null;
        var pdc = it.getItemMeta().getPersistentDataContainer();
        try {
            return new Object[]{HuntLife.Species.valueOf(pdc.getOrDefault(mountSpecies, PersistentDataType.STRING, "")),
                    pdc.getOrDefault(mountRare, PersistentDataType.BYTE, (byte) 0) == 1};
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /** 가진 같은 스크롤 (주손을 먼저 본다) */
    private ItemStack findScroll(Player p, HuntLife.Species sp, boolean rare) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        Object[] h = scrollOf(hand);
        if (h != null && h[0] == sp && (Boolean) h[1] == rare) return hand;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            Object[] o = scrollOf(it);
            if (o != null && o[0] == sp && (Boolean) o[1] == rare) return it;
        }
        return null;
    }

    private int countScroll(Player p, HuntLife.Species sp, boolean rare) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            Object[] o = scrollOf(it);
            if (o != null && o[0] == sp && (Boolean) o[1] == rare) n += it.getAmount();
        }
        return n;
    }

    /** 손에 든 스크롤을 우클릭하면 여는 창: 가운데 그 동물의 모습, 왼쪽 사용하기, 오른쪽 닫기 */
    private void openScroll(Player p, HuntLife.Species sp, boolean rare) {
        String name = rare ? sp.rareName() : sp.name;
        ScrollHolder h = new ScrollHolder(sp, rare);
        Inventory inv = Bukkit.createInventory(h, 27, Component.text("포획 스크롤 · " + name, rare ? NamedTextColor.GOLD : NamedTextColor.DARK_GREEN));
        h.inv = inv;
        for (int i = 0; i < 27; i++) inv.setItem(i, Gui.pane(Material.BROWN_STAINED_GLASS_PANE));
        ItemStack look = new ItemStack(Material.PAPER); // 도감과 같은 동물 머리 모델 (희귀는 이로치 색)
        ItemMeta m = look.getItemMeta();
        m.setItemModel(new NamespacedKey("woodhaven", sp.name().toLowerCase() + (rare ? "_s" : "") + "_m_head"));
        m.displayName(Component.text(name, rare ? NamedTextColor.GOLD : NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
        m.lore(List.of(Component.text("포획 확률 " + pct(SCROLL_CHANCE) + "%", NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false),
                Component.text("가진 스크롤 " + countScroll(p, sp, rare) + "장", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
        look.setItemMeta(m);
        inv.setItem(13, look);
        inv.setItem(11, Gui.icon(Material.LIME_CONCRETE, "사용하기", NamedTextColor.GREEN,
                "스크롤 1장을 써서 " + pct(SCROLL_CHANCE) + "% 확률로 " + name + "을(를) 포획해요", "-실패하면 스크롤만 사라져요"));
        inv.setItem(15, Gui.icon(Material.BARRIER, "닫기", NamedTextColor.GRAY));
        p.openInventory(inv);
    }

    /** 스크롤 한 장을 쓴다: 확률로 휘슬, 아니면 스크롤만 사라진다. 남은 스크롤이 있으면 창을 다시 연다 */
    private void useScroll(Player p, HuntLife.Species sp, boolean rare) {
        long now = System.currentTimeMillis();
        if (now < nextScroll.getOrDefault(p.getUniqueId(), 0L)) return; // 빠른 연타로 두 장이 한꺼번에 쓰이지 않게
        nextScroll.put(p.getUniqueId(), now + 400);
        ItemStack st = findScroll(p, sp, rare);
        String name = rare ? sp.rareName() : sp.name;
        if (st == null) {
            p.sendMessage(Component.text(name + " 스크롤이 없어요", NamedTextColor.RED));
            Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory());
            return;
        }
        st.setAmount(st.getAmount() - 1);
        if (ThreadLocalRandom.current().nextDouble() < SCROLL_CHANCE) {
            ItemStack w = whistle(sp, rare); // 다음 틱에 준다: 빈 주손 칸에 바로 들어가면 같은 클릭에서 Mounts 가 휘슬을 불어 버린다
            Bukkit.getScheduler().runTask(plugin, () -> {
                for (ItemStack left : p.getInventory().addItem(w).values()) p.getWorld().dropItemNaturally(p.getLocation(), left);
            });
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
            p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, p.getLocation().add(0, 1.2, 0), 20, 0.5, 0.5, 0.5, 0);
            p.sendMessage(Component.text(name + "을(를) 포획했어요! (" + pct(SCROLL_CHANCE) + "%) 휘슬을 우클릭하면 불러서 탈 수 있어요", NamedTextColor.GREEN));
        } else {
            p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 0.6f);
            p.getWorld().spawnParticle(Particle.SMOKE, p.getLocation().add(0, 1.2, 0), 15, 0.4, 0.4, 0.4, 0.02);
            p.sendMessage(Component.text(name + "이(가) 스크롤에서 빠져나갔어요… (" + pct(SCROLL_CHANCE) + "% 실패) 스크롤이 사라졌어요", NamedTextColor.RED));
        }
        Bukkit.getScheduler().runTask(plugin, () -> { // 그 사이 창을 닫았거나 다른 창을 열었으면 건드리지 않는다
            if (!(p.getOpenInventory().getTopInventory().getHolder() instanceof ScrollHolder)) return;
            if (countScroll(p, sp, rare) > 0) openScroll(p, sp, rare);
            else p.closeInventory();
        });
    }

    ItemStack whistle(HuntLife.Species sp, boolean rare) {
        ItemStack it = CustomItems.create("mount_whistle", 1);
        ItemMeta meta = it.getItemMeta();
        var pdc = meta.getPersistentDataContainer();
        pdc.set(mountSpecies, PersistentDataType.STRING, sp.name());
        pdc.set(mountRare, PersistentDataType.BYTE, (byte) (rare ? 1 : 0));
        pdc.set(mountUid, PersistentDataType.STRING, UUID.randomUUID().toString());
        meta.setItemModel(new NamespacedKey("woodhaven", "whistle_" + sp.name().toLowerCase())); // 사슴뿔·엄니·송곳니·깃털·소라 휘슬
        meta.displayName(Component.text((rare ? sp.rareName() : sp.name) + " 휘슬", rare ? NamedTextColor.GOLD : NamedTextColor.AQUA)
                .decoration(TextDecoration.ITALIC, false));
        String how = switch (sp) {
            case EAGLE -> "하늘을 난다: 시선 방향으로 앞으로, 스페이스로 상승";
            case SHARK -> "물속을 헤엄친다: 물가에서 불러야 한다";
            case DEER -> "빠르게 달리고 높이 뛴다";
            default -> "땅 위를 달린다, 스페이스로 점프";
        };
        meta.lore(List.of(
                Component.text("우클릭: 불러서 타기 / 다시 우클릭: 돌려보내기", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text(how, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("Shift 가속 · F 로 내리면 돌아간다" + (rare ? " · 희귀 개체: 속도 +20%" : ""), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
        it.setItemMeta(meta);
        return it;
    }

    /** 쏘는 순간 손의 그물총을 반동 자세(리소스팩 capture_gun_fire: 뒤로 밀리고 총구가 들리며 그물이 퍼짐)로 4틱 바꾸고, 팔을 휘두른다 */
    private void firePose(Player p) {
        ItemStack gun = p.getInventory().getItemInMainHand();
        setPose(gun, "fire");
        p.swingMainHand();
        int slot = p.getInventory().getHeldItemSlot();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            ItemStack now = p.getInventory().getItem(slot);
            if (now != null && "capture_gun".equals(CustomItems.idOf(now))) setPose(now, null);
        }, 4L);
    }

    private static void setPose(ItemStack item, String pose) {
        ItemMeta meta = item.getItemMeta();
        var cmd = meta.getCustomModelDataComponent();
        List<String> want = pose == null ? List.of() : List.of(pose);
        if (cmd.getStrings().equals(want)) return;
        cmd.setStrings(want);
        meta.setCustomModelDataComponent(cmd);
        item.setItemMeta(meta);
    }

    /** 그물이 날아가는 속도 (칸/틱, 1.25 = 초당 25칸) */
    private static final double NET_SPEED = 1.25;
    private static final Particle.DustOptions NET_DUST = new Particle.DustOptions(Color.fromRGB(170, 230, 120), 0.9f);

    private static org.bukkit.util.Transformation netShape(float spin, float width, float height) {
        return new org.bukkit.util.Transformation(new org.joml.Vector3f(), new org.joml.Quaternionf().rotateY(spin).rotateX(0.5f),
                new org.joml.Vector3f(width, height, width), new org.joml.Quaternionf());
    }

    /**
     * 쏜 그물이 날아가는 모습: 총구에서 나온 그물이 빙글 돌며 펼쳐지면서 NET_SPEED 로 날아가고(맞힌 동물이 움직이면 따라간다),
     * 닿은 곳에서 넓게 펼쳐졌다 사라진다. 닿는 순간 onLand 를 부른다
     */
    private void flyNet(World w, Location from, Location end, LivingEntity target, Runnable onLand) {
        ItemStack net = new ItemStack(Material.PAPER);
        ItemMeta meta = net.getItemMeta();
        meta.setItemModel(new NamespacedKey("woodhaven", "capture_dart"));
        net.setItemMeta(meta);
        org.bukkit.entity.ItemDisplay d = w.spawn(from, org.bukkit.entity.ItemDisplay.class, e -> {
            e.setItemStack(net);
            e.setPersistent(false);
            e.setTeleportDuration(1);
            e.setInterpolationDuration(1);
            e.setTransformation(netShape(0, 0.6f, 0.4f));
        });
        int maxTicks = (int) Math.ceil(from.distance(end) / NET_SPEED) + 40; // 동물이 도망가도 언젠가는 내려앉는다
        new org.bukkit.scheduler.BukkitRunnable() {
            int t = 0;
            final Location pos = from.clone();
            Location last = end.clone();

            @Override
            public void run() {
                t++;
                if (!d.isValid()) {
                    cancel();
                    return;
                }
                if (target != null && target.isValid() && target.getWorld().equals(w)) last = target.getLocation().add(0, target.getHeight() * 0.6, 0);
                Vector to = last.toVector().subtract(pos.toVector());
                double dist = to.length();
                boolean arrive = dist <= NET_SPEED || t >= maxTicks;
                if (arrive) pos.set(last.getX(), last.getY(), last.getZ());
                else pos.add(to.multiply(NET_SPEED / dist));
                d.teleport(pos);
                d.setInterpolationDelay(0);
                float open = (float) Math.min(1.0, t / 8.0);
                d.setTransformation(netShape(t * 0.8f, 0.6f + 0.7f * open, 0.4f));
                w.spawnParticle(Particle.DUST, pos, 2, 0.08, 0.08, 0.08, 0, NET_DUST);
                if (!arrive) return;
                cancel();
                d.setInterpolationDuration(4);
                d.setTransformation(netShape(t * 0.8f + 1.5f, 2.4f, 0.6f)); // 닿으면 넓게 펼쳐진다
                w.spawnParticle(Particle.CLOUD, pos, 8, 0.5, 0.2, 0.5, 0.01);
                w.playSound(pos, Sound.BLOCK_WOOL_PLACE, 0.9f, 0.7f);
                onLand.run();
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (d.isValid()) d.remove();
                }, 12L);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    // ------------------------------------------------------------ 재료 세기·빼기

    private static boolean matches(ItemStack it, String key) {
        if (it == null || it.isEmpty()) return false;
        String id = CustomItems.idOf(it);
        if (CustomItems.exists(key)) return key.equals(id);
        return id == null && it.getType().name().equals(key);
    }

    static int count(Player p, String key) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) if (matches(it, key)) n += it.getAmount();
        return n;
    }

    static boolean take(Player p, String key, int amount) {
        if (count(p, key) < amount) return false;
        ItemStack[] inv = p.getInventory().getStorageContents();
        for (int i = 0; i < inv.length && amount > 0; i++) {
            if (!matches(inv[i], key)) continue;
            int t = Math.min(amount, inv[i].getAmount());
            inv[i].setAmount(inv[i].getAmount() - t);
            amount -= t;
        }
        p.getInventory().setStorageContents(inv);
        return true;
    }

    private static boolean hasAll(Player p, String[] cost) {
        for (String c : cost) {
            String[] kv = c.split(":");
            if (count(p, kv[0]) < Integer.parseInt(kv[1])) return false;
        }
        return true;
    }

    private static void takeAll(Player p, String[] cost) {
        for (String c : cost) {
            String[] kv = c.split(":");
            take(p, kv[0], Integer.parseInt(kv[1]));
        }
    }

    private static String nameOf(String key) {
        if (CustomItems.exists(key)) return CustomItems.DEFS.get(key).name();
        return switch (key) {
            case "IRON_INGOT" -> "철 주괴";
            case "IRON_NUGGET" -> "철 조각";
            case "STRING" -> "실";
            case "FEATHER" -> "깃털";
            case "LEATHER" -> "가죽";
            case "GUNPOWDER" -> "화약";
            case "GOLD_INGOT" -> "금 주괴";
            case "DIAMOND" -> "다이아몬드";
            default -> key.toLowerCase();
        };
    }

    private static String[] costLines(Player p, String[] cost) {
        String[] out = new String[cost.length];
        for (int i = 0; i < cost.length; i++) {
            String[] kv = cost[i].split(":");
            int have = count(p, kv[0]), need = Integer.parseInt(kv[1]);
            out[i] = (have >= need ? "+" : "-") + nameOf(kv[0]) + " " + have + "/" + need;
        }
        return out;
    }

    // ------------------------------------------------------------ 제작대 화면

    /** 일반 창(리소스팩 없음, 27칸) */
    private static class Holder implements InventoryHolder {
        final String kind;
        Inventory inv;

        Holder(String kind) {
            this.kind = kind;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    /** 그림 창(hunt_ui.py 0xE071 제작대 · 0xE072 강화대 · 0xE073 사냥꾼, 54칸, 아래 소지품 칸은 숨김) */
    private static final class PicHolder extends Holder implements ImgScreen.Holder {
        PicHolder(String kind) {
            super(kind);
        }
    }

    private boolean pic(Player p) {
        return ImgScreen.usable(plugin, p);
    }

    /** 결과 4종 (제작대 카드 순서 = 그림 순서): 포획총, 포획 그물, 사냥꾼의 총, 사냥꾼의 탄환 */
    /** 사냥 강화석 1개 = 월광석 20개 */
    static final int STONE_MOONSTONE = 20;
    private static final String[] STONE_COST = {"moonstone:" + STONE_MOONSTONE};
    /** 5번째(k=4)는 사냥 강화석: 그림 창은 맨 아래 줄 카드(45~53, 아이콘 45 · 재료 47, 줄 어디를 눌러도), 일반 창은 22번 칸 */
    private static final String[][] CRAFT_COSTS = {GUN_COST, DART_COST, HUNTER_COST, AMMO_COST, STONE_COST};
    private static final int STONE_ROW_PIC = 5, STONE_SLOT_PLAIN = 22;

    private ItemStack craftIcon(Player p, int k) {
        List<String> l = new ArrayList<>();
        switch (k) {
            case 0 -> l.add("수렵 섬 동물을 산 채로 잡는 총");
            case 1 -> l.add("포획총에 넣는 그물 " + DARTS_PER_CRAFT + "개");
            case 2 -> {
                l.add("수렵 섬에서 쓰는 사냥총 (동물 피해 2.5배)");
                l.add("사냥꾼의 탄환을 쓴다 · 수렵 강화대에서 사냥 강화석으로 강화");
            }
            case 3 -> l.add("사냥꾼의 총에 넣는 탄환 " + AMMO_PER_CRAFT + "발");
            default -> l.add("수렵 강화대에서 총을 강화하는 재료");
        }
        l.add("!재료:");
        l.addAll(List.of(costLines(p, CRAFT_COSTS[k])));
        l.add(k % 2 == 1 || k == 4 ? "!클릭: 1번 · Shift+클릭: 재료가 되는 만큼" : "!클릭해서 만들기");
        String[] lore = l.toArray(String[]::new);
        return switch (k) {
            case 0 -> Gui.model(Material.CARROT_ON_A_STICK, "capture_gun", "포획총 (그물총)", NamedTextColor.GOLD, lore);
            case 1 -> Gui.model(Material.TRIPWIRE_HOOK, "capture_dart", "포획 그물 x" + DARTS_PER_CRAFT, NamedTextColor.YELLOW, lore);
            case 2 -> Gui.model(Material.BOW, "hunter_gun", "사냥꾼의 총", NamedTextColor.GOLD, lore);
            case 3 -> Gui.model(Material.GOLD_NUGGET, "hunter_ammo", "사냥꾼의 탄환 " + AMMO_PER_CRAFT + "발", NamedTextColor.YELLOW, lore);
            default -> Gui.model(Material.AMETHYST_SHARD, "hunt_stone", "사냥 강화석", NamedTextColor.AQUA, lore);
        };
    }

    /** 재료 칸에 올리는 진짜 아이템 (개수 = 필요한 수, 설명 = 가진 수) */
    private static ItemStack costItem(Player p, String cost) {
        String[] kv = cost.split(":");
        int need = Integer.parseInt(kv[1]), have = count(p, kv[0]);
        ItemStack it = CustomItems.exists(kv[0]) ? CustomItems.create(kv[0], 1) : new ItemStack(Material.valueOf(kv[0]));
        it.setAmount(Math.max(1, Math.min(64, need)));
        ItemMeta m = it.getItemMeta();
        m.displayName(Component.text(nameOf(kv[0]) + " " + need + "개", have >= need ? NamedTextColor.GREEN : NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));
        m.lore(List.of(Component.text("가진 개수 " + have + " / " + need, have >= need ? NamedTextColor.GREEN : NamedTextColor.RED).decoration(TextDecoration.ITALIC, false)));
        it.setItemMeta(m);
        return it;
    }

    private Inventory picInventory(PicHolder h, int glyph, String band) {
        Component title = Component.text("" + (char) (0xE070 + glyph), NamedTextColor.WHITE).font(HUNT_FONT)
                .append(Component.text("", NamedTextColor.WHITE).font(HUNT_FONT))
                .append(Component.text(band, NamedTextColor.GOLD).font(net.kyori.adventure.key.Key.key("minecraft", "default")));
        Inventory inv = Bukkit.createInventory(h, 54, title);
        h.inv = inv;
        ImgScreen.addCommon(inv, false);
        return inv;
    }

    private static final net.kyori.adventure.key.Key HUNT_FONT = net.kyori.adventure.key.Key.key("woodhaven", "hunt_ui");

    /** 수렵 섬 사냥꾼 (야영지 오두막): 사고팔기(월광석 팔기·도구 사기) / 제작. 강화는 수렵 강화대를 설치해서 한다 */
    void openHunter(Player p) {
        ItemStack shop = Gui.model(Material.PRISMARINE_CRYSTALS, "moonstone", "사고팔기", NamedTextColor.AQUA,
                "월광석을 팔아 돈으로 바꾸고", "그물·사냥꾼의 탄환·수렵 제작대·수렵 강화대를 산다", "!클릭해서 열기");
        ItemStack craft = Gui.model(Material.BOW, "hunter_gun", "제작", NamedTextColor.GOLD,
                "사냥꾼의 총·포획총·포획 그물·사냥꾼의 탄환·사냥 강화석 만들기", "!클릭해서 열기");
        ItemStack info = Gui.model(Material.GRINDSTONE, "hunt_upgrade_table", "강화는 수렵 강화대에서", NamedTextColor.GREEN,
                "수렵 강화대를 사거나 만들어 바닥에 설치하고", "강화할 총을 손에 든 채 우클릭하세요", "재료: 사냥 강화석 (수렵 제작대에서 월광석 " + STONE_MOONSTONE + "개로 만들어요)", "확률 강화, +7~+10 은 실패하면 내려갈 수 있어요");
        if (pic(p)) {
            PicHolder h = new PicHolder("hunter");
            Inventory inv = picInventory(h, 3, "가진 월광석 " + count(p, "moonstone") + "개");
            ItemStack[] icons = {shop, craft, info};
            for (int k = 0; k < 3; k++) ImgScreen.card(inv, false, k, ImgScreen.tip(icons[k]), icons[k]);
            p.openInventory(inv);
            return;
        }
        Holder h = new Holder("hunter");
        Inventory inv = Bukkit.createInventory(h, 27, Component.text("수렵 섬 사냥꾼", NamedTextColor.DARK_GREEN));
        h.inv = inv;
        for (int i = 0; i < 27; i++) inv.setItem(i, Gui.pane(Material.BROWN_STAINED_GLASS_PANE));
        inv.setItem(11, shop);
        inv.setItem(13, craft);
        inv.setItem(15, info);
        p.openInventory(inv);
    }

    void openCraft(Player p) {
        if (pic(p)) {
            PicHolder h = new PicHolder("craft");
            Inventory inv = picInventory(h, 1, "가진 월광석 " + count(p, "moonstone") + "개 · 사냥 강화석 " + count(p, "hunt_stone") + "개");
            for (int k = 0; k < 4; k++) {
                ItemStack icon = craftIcon(p, k);
                ImgScreen.card4(inv, k, ImgScreen.tip(icon), icon);
                int row0 = 1 + (k / 2) * 2, col0 = k % 2 == 0 ? 0 : 5;
                String[] cost = CRAFT_COSTS[k];
                for (int i = 0; i < cost.length && i < 3; i++) inv.setItem((row0 + 1) * 9 + col0 + 1 + i, costItem(p, cost[i]));
            }
            ItemStack stone = craftIcon(p, 4), tip = ImgScreen.tip(stone);
            for (int c = 0; c < 9; c++) inv.setItem(STONE_ROW_PIC * 9 + c, tip);
            inv.setItem(STONE_ROW_PIC * 9, stone);
            inv.setItem(STONE_ROW_PIC * 9 + 2, costItem(p, STONE_COST[0]));
            p.openInventory(inv);
            return;
        }
        Holder h = new Holder("craft");
        Inventory inv = Bukkit.createInventory(h, 27, Component.text("수렵 제작대 · 포획총과 사냥꾼의 총", NamedTextColor.DARK_GREEN));
        h.inv = inv;
        for (int i = 0; i < 27; i++) inv.setItem(i, Gui.pane(Material.GREEN_STAINED_GLASS_PANE));
        for (int k = 0; k < 4; k++) inv.setItem(10 + k * 2, craftIcon(p, k));
        inv.setItem(STONE_SLOT_PLAIN, craftIcon(p, 4));
        p.openInventory(inv);
    }

    /** 손에 든 총의 강화 정보: {지금 아이콘, 버튼, 필요한 재료(없으면 null)} */
    private Object[] upgradeView(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        String handId = CustomItems.idOf(hand);
        if ("hunter_gun".equals(handId)) {
            int lv = Enhance.level(hand);
            ItemStack now = Gui.model(Material.BOW, "hunter_gun", "지금: 사냥꾼의 총 +" + lv, NamedTextColor.GOLD,
                    "피해 +" + Math.round(Enhance.gunBonus(lv) * 100) + "% · 동물 피해 2.5배");
            if (lv >= MAX_LEVEL) return new Object[]{now, Gui.icon(Material.NETHER_STAR, "최대 강화", NamedTextColor.LIGHT_PURPLE, "+" + MAX_LEVEL + " 달성"), null, lv};
            List<String> l = new ArrayList<>(List.of("+피해 +" + Math.round(Enhance.gunBonus(lv + 1) * 100) + "%"));
            l.addAll(chanceLines(hand, lv + 1));
            l.add("!재료 (한 번 누를 때마다):");
            l.addAll(List.of(costLines(p, HUNTER_UP[lv])));
            l.add("!클릭해서 강화");
            return new Object[]{now, Gui.icon(Material.ANVIL, "+" + (lv + 1) + " 강화", NamedTextColor.GREEN, l.toArray(String[]::new)), HUNTER_UP[lv], lv};
        }
        if ("capture_gun".equals(handId)) {
            int lv = level(hand);
            ItemStack now = Gui.model(Material.CARROT_ON_A_STICK, "capture_gun", "지금: 포획총 +" + lv, NamedTextColor.GOLD,
                    "최대 포획 확률 " + pct(chance(lv)) + "% (깎인 체력에 비례)",
                    "사거리 " + (int) range(lv) + " · 그물 피해 " + String.format("%.1f", dartDamage(lv)));
            if (lv >= MAX_LEVEL) return new Object[]{now, Gui.icon(Material.NETHER_STAR, "최대 강화", NamedTextColor.LIGHT_PURPLE, "+" + MAX_LEVEL + " 달성"), null, lv};
            int nx = lv + 1;
            List<String> l = new ArrayList<>(List.of("+최대 포획 확률 " + pct(chance(nx)) + "% · 희귀 배율 " + pct(rareMult(nx)) + "%",
                    "+사거리 " + (int) range(nx) + " · 그물 피해 " + String.format("%.1f", dartDamage(nx))));
            l.addAll(chanceLines(hand, nx));
            l.add("!재료 (한 번 누를 때마다):");
            l.addAll(List.of(costLines(p, UPGRADE_COST[lv])));
            l.add("!클릭해서 강화");
            return new Object[]{now, Gui.icon(Material.ANVIL, "+" + nx + " 강화", NamedTextColor.GREEN, l.toArray(String[]::new)), UPGRADE_COST[lv], lv};
        }
        return new Object[]{Gui.icon(Material.BARRIER, "강화할 총을 손에 들고 열어 주세요", NamedTextColor.RED, "포획총 또는 사냥꾼의 총을 주 손에 들어야 해요"), null, null, -1};
    }

    void openUpgrade(Player p) {
        Object[] v = upgradeView(p);
        ItemStack now = (ItemStack) v[0], button = (ItemStack) v[1];
        String[] cost = (String[]) v[2];
        int lv = (Integer) v[3];
        if (pic(p)) {
            PicHolder h = new PicHolder("upgrade");
            String band = lv < 0 ? "총을 손에 들고 열어 주세요" : lv >= MAX_LEVEL ? "+" + MAX_LEVEL + " 최대 강화" : "+" + lv + " → +" + (lv + 1) + " · 성공 " + pct(upChance(p.getInventory().getItemInMainHand(), lv + 1)) + "% · 가진 사냥 강화석 " + count(p, "hunt_stone") + "개";
            Inventory inv = picInventory(h, 2, band);
            ImgScreen.card(inv, false, 0, ImgScreen.tip(now), now);
            if (cost != null) {
                ItemStack need = costItem(p, cost[0]);
                ImgScreen.card(inv, false, 1, ImgScreen.tip(need), need);
            }
            if (button != null) ImgScreen.card(inv, false, 2, ImgScreen.tip(button), button);
            p.openInventory(inv);
            return;
        }
        Holder h = new Holder("upgrade");
        Inventory inv = Bukkit.createInventory(h, 27, Component.text("수렵 강화대 · 포획총과 사냥꾼의 총", NamedTextColor.DARK_AQUA));
        h.inv = inv;
        for (int i = 0; i < 27; i++) inv.setItem(i, Gui.pane(Material.CYAN_STAINED_GLASS_PANE));
        inv.setItem(button == null ? 13 : 11, now);
        if (button != null) inv.setItem(15, button);
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getInventory()) return;
        int slot = e.getRawSlot();
        boolean picture = h instanceof PicHolder;
        if (picture && ImgScreen.close(slot)) {
            Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory());
            return;
        }
        switch (h.kind) {
            case "hunter" -> {
                int k = picture ? ImgScreen.card(slot, false) : slot == 11 ? 0 : slot == 13 ? 1 : -1;
                if (k == 0) Bukkit.getScheduler().runTask(plugin, () -> plugin.shops().open(p, ShopManager.HUNT_ID));
                else if (k == 1) Bukkit.getScheduler().runTask(plugin, () -> openCraft(p));
            }
            case "craft" -> {
                int k = (picture ? slot / 9 == STONE_ROW_PIC : slot == STONE_SLOT_PLAIN) ? 4
                        : picture ? ImgScreen.card4(slot) : (slot >= 10 && slot <= 16 && slot % 2 == 0) ? (slot - 10) / 2 : -1;
                if (k < 0) return;
                if (craft(p, k, e.isShiftClick())) openCraft(p);
            }
            case "upgrade" -> {
                boolean hit = picture ? ImgScreen.card(slot, false) == 2 : slot == 15;
                if (hit) upgrade(p);
            }
            case "scroll" -> {
                ScrollHolder sh = (ScrollHolder) h;
                if (slot == 11 && (e.getClick() == org.bukkit.event.inventory.ClickType.LEFT || e.getClick() == org.bukkit.event.inventory.ClickType.RIGHT)) useScroll(p, sh.sp, sh.rare);
                else if (slot == 15) Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory());
            }
            default -> { }
        }
    }

    /** 제작 k (0 포획총, 1 그물, 2 사냥꾼의 총, 3 탄환, 4 사냥 강화석). 그물·탄환·강화석은 Shift 면 재료가 되는 만큼 */
    private boolean craft(Player p, int k, boolean many) {
        String[] cost = CRAFT_COSTS[k];
        int times = ((k % 2 == 1 || k == 4) && many) ? 64 : 1, made = 0;
        while (made < times && hasAll(p, cost)) {
            takeAll(p, cost);
            made++;
        }
        if (made == 0) {
            p.sendMessage(Component.text("재료가 모자라요", NamedTextColor.RED));
            return false;
        }
        switch (k) {
            case 0 -> give(p, newGun());
            case 1 -> give(p, CustomItems.create("capture_dart", made * DARTS_PER_CRAFT));
            case 2 -> give(p, newHunterGun());
            case 3 -> give(p, CustomItems.create("hunter_ammo", made * AMMO_PER_CRAFT));
            default -> give(p, CustomItems.create("hunt_stone", made));
        }
        p.playSound(p.getLocation(), k % 2 == 0 ? Sound.BLOCK_SMITHING_TABLE_USE : Sound.UI_LOOM_TAKE_RESULT, 1f, 1.1f);
        return true;
    }

    private void upgrade(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        String id = CustomItems.idOf(hand);
        boolean hunter = "hunter_gun".equals(id);
        if (!hunter && !"capture_gun".equals(id)) return;
        int lv = hunter ? Enhance.level(hand) : level(hand);
        if (lv >= MAX_LEVEL) return;
        String[] cost = hunter ? HUNTER_UP[lv] : UPGRADE_COST[lv];
        if (!hasAll(p, cost)) {
            p.sendMessage(Component.text("사냥 강화석이 모자라요 (수렵 제작대에서 월광석 " + STONE_MOONSTONE + "개로 만들어요)", NamedTextColor.RED));
            return;
        }
        takeAll(p, cost);
        int target = lv + 1, f = fails(hand);
        double ch = upChance(hand, target);
        String name = hunter ? "사냥꾼의 총" : "포획총";
        int now;
        if (ThreadLocalRandom.current().nextDouble() < ch) {
            now = target;
            f = 0;
            p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 0.8f, 1.3f);
            p.sendMessage(Component.text(name + "이 +" + target + "(으)로 강화됐어요 (확률 " + pct(ch) + "%)", NamedTextColor.GREEN));
        } else {
            f++;
            boolean drop = target >= DROP_FROM && target <= DROP_TO && lv - 1 >= DROP_FLOOR && ThreadLocalRandom.current().nextDouble() < DROP_CHANCE;
            now = drop ? lv - 1 : lv;
            p.playSound(p.getLocation(), drop ? Sound.BLOCK_ANVIL_DESTROY : Sound.BLOCK_GRINDSTONE_USE, 0.8f, 0.7f);
            p.sendMessage(Component.text("강화 실패… (확률 " + pct(ch) + "%) " + (drop ? name + "이 +" + now + "(으)로 내려갔어요" : "단계는 +" + lv + " 그대로예요")
                    + " · 다음엔 +" + pct(PITY) + "%p", NamedTextColor.RED));
        }
        if (hunter) applyHunterMeta(hand, now);
        else applyGunMeta(hand, now);
        ItemMeta meta = hand.getItemMeta();
        meta.getPersistentDataContainer().set(failsKey, PersistentDataType.INTEGER, f);
        hand.setItemMeta(meta);
        p.getInventory().setItemInMainHand(hand);
        openUpgrade(p);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    private static void give(Player p, ItemStack it) {
        for (ItemStack left : p.getInventory().addItem(it).values()) p.getWorld().dropItemNaturally(p.getLocation(), left);
    }
}
