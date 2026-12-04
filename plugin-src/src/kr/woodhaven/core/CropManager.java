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
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.MoistureChangeEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * 커스텀 작물. 보통 밭(FARMLAND) 위 칸에 블록 없이 ItemDisplay 하나로 표현한다.
 * 데이터(작물 종류, 심은 게임 시각, 현재 단계)는 그 엔티티의 PDC에 있고, 성장은 게임 시각으로 계산한다.
 * 청크마다 최대 64개. 클릭은 플레이어 시선 광선과 작물 상자를 직접 비교해서 처리한다.
 */
final class CropManager implements Listener {

    record Crop(String id, long stageTicks, int minDrop, int maxDrop) {}

    static final int MAX_STAGE = 3;
    static final int PER_CHUNK = 64;
    private static final double[] HEIGHT = {0.3, 0.5, 0.75, 0.95};

    static final Map<String, Crop> CROPS = Map.ofEntries(
            Map.entry("tomato", new Crop("tomato", 2400, 2, 4)),       // 다 자라는 데 약 6분 (단계 3번 x 2분)
            Map.entry("cabbage", new Crop("cabbage", 3200, 1, 1)),     // 약 8분, 한 통
            Map.entry("corn", new Crop("corn", 2400, 1, 3)),           // 약 6분
            Map.entry("onion", new Crop("onion", 2000, 1, 3)),         // 약 5분
            Map.entry("strawberry", new Crop("strawberry", 3200, 2, 4)), // 약 8분
            Map.entry("pepper", new Crop("pepper", 2600, 2, 4)),       // 약 6.5분
            Map.entry("garlic", new Crop("garlic", 2200, 1, 3)),       // 약 5.5분
            Map.entry("blueberry", new Crop("blueberry", 3000, 3, 5)), // 약 7.5분
            Map.entry("rice", new Crop("rice", 3000, 2, 4)));          // 약 7.5분

    /** 황금 품종이 섞여 나올 확률: 기본 3%, 괭이 숙련 1레벨마다 +0.1% (Lv.50 에서 약 8%) */
    private static double goldChance(int hoeLevel) {
        return 0.03 + Math.min(50, hoeLevel) * 0.001;
    }

    private static final int WATER_MAX = 30;

    private final WoodhavenPlugin plugin;
    private final NamespacedKey kCrop, kPlanted, kStage, kWater;
    /** (월드, 청크) → 그 청크에 로드된 작물 */
    /** 작물이 보이는 거리 (기본 64블록 x 이 값 = 약 22블록). 큰 밭에서 그려야 할 작물 수를 줄인다 */
    private static final float VIEW_RANGE = 0.35f;

    private final Map<String, Map<UUID, ItemDisplay>> index = new HashMap<>();
    SkillManager skills;
    LampEffects lamps;
    SpawnProtection protection;

    CropManager(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        kCrop = new NamespacedKey(plugin, "crop");
        kPlanted = new NamespacedKey(plugin, "planted");
        kStage = new NamespacedKey(plugin, "stage");
        kWater = new NamespacedKey(plugin, "water");
    }

    void start() {
        for (World w : plugin.getServer().getWorlds()) {
            for (ItemDisplay d : w.getEntitiesByClass(ItemDisplay.class)) {
                register(d);
            }
        }
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 100, 100);
    }

    // ------------------------------------------------------------ 색인

    private static String chunkKey(World w, int cx, int cz) {
        return w.getUID() + ":" + cx + ":" + cz;
    }

    private static String chunkKey(Location l) {
        return chunkKey(l.getWorld(), l.getBlockX() >> 4, l.getBlockZ() >> 4);
    }

    private boolean isCrop(Entity e) {
        return e instanceof ItemDisplay && e.getPersistentDataContainer().has(kCrop, PersistentDataType.STRING);
    }

    private void register(ItemDisplay d) {
        if (isCrop(d)) {
            d.setViewRange(VIEW_RANGE); // 먼 작물은 그리지 않는다 (이미 심은 것에도 적용)
            index.computeIfAbsent(chunkKey(d.getLocation()), k -> new HashMap<>()).put(d.getUniqueId(), d);
        }
    }

    private void unregister(ItemDisplay d) {
        Map<UUID, ItemDisplay> m = index.get(chunkKey(d.getLocation()));
        if (m != null) {
            m.remove(d.getUniqueId());
            if (m.isEmpty()) index.remove(chunkKey(d.getLocation()));
        }
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) {
            if (en instanceof ItemDisplay d) register(d);
        }
    }

    @EventHandler
    public void onEntitiesUnload(EntitiesUnloadEvent e) {
        for (Entity en : e.getEntities()) {
            if (en instanceof ItemDisplay d && isCrop(d)) unregister(d); // 색인에서만 빼고 작물은 그대로 둔다
        }
    }

    private List<ItemDisplay> near(Location l, int radiusChunks) {
        List<ItemDisplay> out = new ArrayList<>();
        int cx = l.getBlockX() >> 4, cz = l.getBlockZ() >> 4;
        for (int dx = -radiusChunks; dx <= radiusChunks; dx++) {
            for (int dz = -radiusChunks; dz <= radiusChunks; dz++) {
                Map<UUID, ItemDisplay> m = index.get(chunkKey(l.getWorld(), cx + dx, cz + dz));
                if (m != null) out.addAll(m.values());
            }
        }
        return out;
    }

    private ItemDisplay cropAt(Block cell) {
        for (ItemDisplay d : near(cell.getLocation(), 0)) {
            if (d.isValid() && d.getLocation().getBlock().equals(cell)) return d;
        }
        return null;
    }

    // ------------------------------------------------------------ 상태

    private String cropId(ItemDisplay d) {
        return d.getPersistentDataContainer().get(kCrop, PersistentDataType.STRING);
    }

    private int storedStage(ItemDisplay d) {
        return d.getPersistentDataContainer().getOrDefault(kStage, PersistentDataType.INTEGER, 0);
    }

    private int computeStage(ItemDisplay d) {
        Crop c = CROPS.get(cropId(d));
        long planted = d.getPersistentDataContainer().getOrDefault(kPlanted, PersistentDataType.LONG, 0L);
        long age = d.getWorld().getGameTime() - planted;
        return (int) Math.max(0, Math.min(MAX_STAGE, age / c.stageTicks()));
    }

    private static ItemStack stageItem(String crop, int stage) {
        ItemStack it = new ItemStack(Material.PAPER);
        ItemMeta meta = it.getItemMeta();
        meta.setItemModel(new NamespacedKey("woodhaven", crop + "_stage" + stage));
        it.setItemMeta(meta);
        return it;
    }

    private void setStage(ItemDisplay d, int stage) {
        d.getPersistentDataContainer().set(kStage, PersistentDataType.INTEGER, stage);
        d.setItemStack(stageItem(cropId(d), stage));
    }

    private static boolean supported(Block cell) {
        return cell.getRelative(BlockFace.DOWN).getType() == Material.FARMLAND && cell.getType().isAir();
    }

    private void tick() {
        for (Map<UUID, ItemDisplay> m : new ArrayList<>(index.values())) {
            for (ItemDisplay d : new ArrayList<>(m.values())) {
                if (!d.isValid()) {
                    m.remove(d.getUniqueId());
                    continue;
                }
                Block cell = d.getLocation().getBlock();
                if (!supported(cell)) {
                    pop(d);
                    continue;
                }
                int s = computeStage(d);
                if (s != storedStage(d)) setStage(d, s);
            }
        }
    }

    /** 받침이 사라진 작물: 씨앗 하나만 남기고 없앤다 */
    private void pop(ItemDisplay d) {
        if (!d.isValid()) return; // 이미 수확·제거된 작물 (씨앗 중복 방지)
        String id = cropId(d);
        Location at = d.getLocation();
        unregister(d);
        d.remove();
        at.getWorld().dropItemNaturally(at, CustomItems.create(id + "_seeds", 1));
    }

    // ------------------------------------------------------------ 심기 / 수확

    private boolean plant(Player p, Block farmland, String crop) {
        Block cell = farmland.getRelative(BlockFace.UP);
        if (!cell.getType().isAir() || cropAt(cell) != null) return false;
        if (protection != null && !protection.mayModify(p, cell)) {
            p.sendActionBar(Component.text("스폰 광장은 보호 구역입니다", NamedTextColor.RED));
            return false;
        }
        // 청크당 개수 제한은 없다 (예전에는 64개)
        Location loc = cell.getLocation().add(0.5, 0.5, 0.5);
        ItemDisplay d = cell.getWorld().spawn(loc, ItemDisplay.class, e -> {
            PersistentDataContainer pdc = e.getPersistentDataContainer();
            pdc.set(kCrop, PersistentDataType.STRING, crop);
            pdc.set(kPlanted, PersistentDataType.LONG, cell.getWorld().getGameTime());
            pdc.set(kStage, PersistentDataType.INTEGER, 0);
            e.setItemStack(stageItem(crop, 0));
            e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            e.setBillboard(Display.Billboard.FIXED);
            e.setPersistent(true);
            e.setViewRange(VIEW_RANGE);
            e.setShadowRadius(0);
        });
        register(d);
        cell.getWorld().playSound(loc, Sound.ITEM_CROP_PLANT, 1f, 1f);
        return true;
    }

    /**
     * 작물 하나를 수확한다 (손 수확과 괭이 스킬이 함께 쓰는 유일한 경로).
     * replant=true면 씨앗 하나를 써서 다시 심고, false면 작물을 없앤다. 받은 괭이 경험치를 돌려준다.
     */
    double harvest(Player p, ItemDisplay d, boolean replant) {
        if (!d.isValid()) return 0;
        Block cell = d.getLocation().getBlock();
        if (protection != null && !protection.mayModify(p, cell)) return 0;
        if (!supported(cell)) {
            pop(d);
            return 0;
        }
        String id = cropId(d);
        Crop c = CROPS.get(id);
        boolean mature = computeStage(d) >= MAX_STAGE;
        if (replant && !mature) return 0;
        // 보상보다 먼저 상태를 바꾼다
        if (replant) {
            d.getPersistentDataContainer().set(kPlanted, PersistentDataType.LONG, d.getWorld().getGameTime());
            setStage(d, 0);
        } else {
            unregister(d);
            d.remove();
        }
        Location at = cell.getLocation().add(0.5, 0.3, 0.5);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        ItemStack tool = p.getInventory().getItemInMainHand();
        if (mature) {
            int produce = r.nextInt(c.minDrop(), c.maxDrop() + 1) + EnchantEffects.bountifulExtra(tool); // 풍요
            EnchantEffects.give(p, at, CustomItems.create(id, produce)); // 자석이면 바로 인벤토리로
            int hoeLv = skills != null ? skills.level(p, SkillType.HOE) : 1;
            if (r.nextDouble() < goldChance(hoeLv)) { // 황금 품종이 하나 섞여 나온다
                EnchantEffects.give(p, at, CustomItems.create("gold_" + id, 1));
                at.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, at.clone().add(0, 0.5, 0), 12, 0.2, 0.3, 0.2, 0.1);
                p.sendActionBar(Component.text("황금 " + CustomItems.DEFS.get(id).name() + "을(를) 얻었어요!", NamedTextColor.GOLD));
            }
            if (hoeLv >= 30 && r.nextDouble() < 0.10) { // 괭이 Lv.30: 가끔 이웃 작물이 자란다
                for (ItemDisplay nb : near(at, 0)) {
                    Block c2 = nb.getLocation().getBlock();
                    if (nb.isValid() && !nb.equals(d) && Math.abs(c2.getX() - cell.getX()) <= 1 && Math.abs(c2.getZ() - cell.getZ()) <= 1 && grow(nb)) break;
                }
            }
            // 다시 심지 않아도 다시 자라는 수확(우클릭·괭이 스킬)은 씨앗이 나오지 않는다. 부숴서 캘 때만 씨앗이 나온다
            if (lamps != null) lamps.cropBonus(p, at, CustomItems.create(id, 1), replant ? null : CustomItems.create(id + "_seeds", 1));
            int seeds = replant ? 0 : r.nextInt(1, 3);
            if (seeds > 0) EnchantEffects.give(p, at, CustomItems.create(id + "_seeds", seeds));
            at.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, at, 4, 0.2, 0.2, 0.2);
        } else {
            EnchantEffects.give(p, at, CustomItems.create(id + "_seeds", 1));
        }
        at.getWorld().playSound(at, Sound.BLOCK_CROP_BREAK, 1f, 1f);
        return mature ? 2 : 0;
    }

    /** 괭이 스킬: 반경 안의 다 자란 커스텀 작물을 수확하고 다시 심는다. 경험치 합계 반환 */
    double harvestArea(Player p, Block center, int r) {
        double xp = 0;
        for (ItemDisplay d : near(center.getLocation(), 1)) {
            Block cell = d.getLocation().getBlock();
            if (Math.abs(cell.getX() - center.getX()) <= r && Math.abs(cell.getZ() - center.getZ()) <= r
                    && Math.abs(cell.getY() - center.getY()) <= 1) {
                xp += harvest(p, d, true);
            }
        }
        return xp;
    }

    private boolean grow(ItemDisplay d) {
        int s = computeStage(d);
        if (s >= MAX_STAGE) return false;
        Crop c = CROPS.get(cropId(d));
        // 다음 단계 시작 시각이 되도록 심은 시각을 앞당긴다 (현재 시각 기준이라 누적되지 않음)
        long now = d.getWorld().getGameTime();
        d.getPersistentDataContainer().set(kPlanted, PersistentDataType.LONG, now - (s + 1) * c.stageTicks());
        setStage(d, s + 1);
        d.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, d.getLocation(), 8, 0.3, 0.3, 0.3);
        return true;
    }

    // ------------------------------------------------------------ 클릭 처리

    /** 플레이어 시선이 가리키는 작물 (블록보다 가까울 때만) */
    private ItemDisplay targeted(Player p) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection();
        double reach = 4.5;
        RayTraceResult blockHit = p.rayTraceBlocks(reach);
        double limit = blockHit == null ? reach : blockHit.getHitPosition().distance(eye.toVector());
        ItemDisplay best = null;
        double bestDist = Double.MAX_VALUE;
        for (ItemDisplay d : near(eye, 1)) {
            if (!d.isValid()) continue;
            Block cell = d.getLocation().getBlock();
            double h = HEIGHT[Math.min(MAX_STAGE, storedStage(d))];
            BoundingBox box = new BoundingBox(cell.getX() + 0.15, cell.getY(), cell.getZ() + 0.15,
                    cell.getX() + 0.85, cell.getY() + h, cell.getZ() + 0.85);
            RayTraceResult hit = box.rayTrace(eye.toVector(), dir, reach);
            if (hit == null) continue;
            double dist = hit.getHitPosition().distance(eye.toVector());
            if (dist <= limit + 0.05 && dist < bestDist) {
                best = d;
                bestDist = dist;
            }
        }
        return best;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() == Action.PHYSICAL) return;
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        String handId = CustomItems.idOf(hand);
        boolean right = e.getAction() == Action.RIGHT_CLICK_BLOCK || e.getAction() == Action.RIGHT_CLICK_AIR;

        // 씨앗 심기 (바닐라 밀 심기는 막는다)
        if (right && handId != null && handId.endsWith("_seeds")) {
            e.setCancelled(true);
            Block b = e.getClickedBlock();
            if (b != null && b.getType() == Material.FARMLAND && e.getBlockFace() == BlockFace.UP
                    && plant(p, b, handId.substring(0, handId.length() - "_seeds".length()))
                    && p.getGameMode() != GameMode.CREATIVE) {
                hand.setAmount(hand.getAmount() - 1);
            }
            return;
        }
        if (right && ("watering_can".equals(handId) || "watering_can_2".equals(handId) || "watering_can_3".equals(handId))) {
            e.setCancelled(true);
            water(p, hand);
            return;
        }
        if (right && "compost".equals(handId)) {
            e.setCancelled(true);
            ItemDisplay t = targeted(p);
            if (t == null) {
                p.sendActionBar(Component.text("퇴비는 작물을 보고 우클릭해서 써요", NamedTextColor.GRAY));
            } else if (protection != null && !protection.mayModify(p, t.getLocation().getBlock())) {
                p.sendActionBar(Component.text("스폰 광장은 보호 구역입니다", NamedTextColor.RED));
            } else if (grow(t)) {
                if (p.getGameMode() != GameMode.CREATIVE) hand.setAmount(hand.getAmount() - 1);
                p.playSound(t.getLocation(), Sound.ITEM_BONE_MEAL_USE, 1f, 1f);
            } else {
                p.sendActionBar(Component.text("이미 다 자랐어요", NamedTextColor.GRAY));
            }
            return;
        }
        // 도구 스킬(웅크리고 우클릭)이 먼저: 괭이 스킬이 작물도 함께 수확한다
        if (right && p.isSneaking() && SkillType.ofTool(hand.getType()) != null) return;

        ItemDisplay d = targeted(p);
        if (d == null) return;
        e.setCancelled(true);
        if (protection != null && !protection.mayModify(p, d.getLocation().getBlock())) {
            p.sendActionBar(Component.text("스폰 광장은 보호 구역입니다", NamedTextColor.RED));
            return;
        }
        if (!right) { // 좌클릭: 부수기
            double xp = harvest(p, d, false);
            if (xp > 0 && skills != null) skills.addXp(p, SkillType.HOE, xp);
        } else if (hand.getType() == Material.BONE_MEAL && handId == null) {
            if (grow(d) && p.getGameMode() != GameMode.CREATIVE) hand.setAmount(hand.getAmount() - 1);
        } else { // 우클릭: 다 자랐으면 수확하고 다시 심기
            double xp = harvest(p, d, true);
            if (xp > 0 && skills != null) skills.addXp(p, SkillType.HOE, xp);
        }
    }

    /** 물뿌리개: 물 블록을 보고 우클릭하면 채우고, 그 밖에는 조준한 곳 둘레 농지에 물을 준다 */
    private void water(Player p, ItemStack can) {
        ItemMeta meta = can.getItemMeta();
        int left = meta.getPersistentDataContainer().getOrDefault(kWater, PersistentDataType.INTEGER, 0);
        RayTraceResult hit = p.rayTraceBlocks(5, org.bukkit.FluidCollisionMode.ALWAYS);
        Block target = hit == null ? null : hit.getHitBlock();
        if (target != null && target.getType() == Material.WATER) {
            setWater(can, WATER_MAX);
            p.playSound(p.getLocation(), Sound.ITEM_BUCKET_FILL, 1f, 1.2f);
            p.sendActionBar(Component.text("물을 가득 채웠어요 (" + WATER_MAX + "/" + WATER_MAX + ")", NamedTextColor.AQUA));
            return;
        }
        if (left <= 0) {
            p.sendActionBar(Component.text("물이 없어요. 물 블록에 우클릭해서 채우세요", NamedTextColor.RED));
            return;
        }
        Location center = target != null ? target.getLocation().add(0.5, 1, 0.5) : p.getLocation();
        int r = switch (CustomItems.idOf(can)) {
            case "watering_can_3" -> 2;
            case "watering_can_2" -> 1;
            default -> 1;
        };
        if (target != null && target.getRelative(BlockFace.DOWN).getType() == Material.FARMLAND)
            center = target.getLocation();
        int n = irrigate(center, r, -1, p);
        if (n == 0) {
            p.sendActionBar(Component.text("물을 줄 농지가 없어요", NamedTextColor.GRAY));
            return;
        }
        setWater(can, left - 1);
        center.getWorld().spawnParticle(Particle.FALLING_WATER, center.clone().add(0, 1, 0), 40, r + 0.3, 0.3, r + 0.3, 0);
        center.getWorld().playSound(center, Sound.WEATHER_RAIN, 1f, 1.4f);
        p.sendActionBar(Component.text("농지 " + n + "칸에 물을 줬어요 (물 " + (left - 1) + "/" + WATER_MAX + ")", NamedTextColor.AQUA));
    }

    /** 스프링클러(단계 0: 3x3, 1: 5x5, 2: 7x7, 가운데 제외): 그 칸들의 농지와 작물에 물을 준다 */
    int waterShape(Location center, int tier) {
        return irrigate(center, tier + 1, tier, null);
    }

    private int irrigate(Location center, int radius, int sprinklerTier, Player player) {
        Block origin = center.getBlock().getRelative(BlockFace.DOWN);
        int fields = 0;
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                int distance = Math.abs(x) + Math.abs(z);
                if (sprinklerTier >= 0 && distance == 0) continue;
                Block soil = origin.getRelative(x, 0, z);
                if (!(soil.getBlockData() instanceof org.bukkit.block.data.type.Farmland farmland)) continue;
                if (player != null && protection != null && !protection.mayModify(player, soil)) continue;
                farmland.setMoisture(farmland.getMaximumMoisture());
                soil.setBlockData(farmland, false);
                ItemDisplay crop = cropAt(soil.getRelative(BlockFace.UP));
                if (crop != null) waterCrop(crop);
                fields++;
            }
        }
        return fields;
    }
    /** 스프링클러: 중심 둘레 반경 r 칸(가로)의 작물에 물을 준다. 물을 먹은 작물 수를 돌려준다 */
    int waterArea(Location center, int r) {
        int n = 0;
        for (ItemDisplay d : near(center, 1)) {
            if (!d.isValid()) continue;
            Block cell = d.getLocation().getBlock();
            if (Math.abs(cell.getX() - center.getBlockX()) > r || Math.abs(cell.getZ() - center.getBlockZ()) > r
                    || Math.abs(cell.getY() - center.getBlockY()) > 2) continue;
            if (waterCrop(d)) n++;
        }
        return n;
    }

    /** 물을 줘도 작물 성장 속도는 바뀌지 않는다(농지 수분만 채운다) */
    private boolean waterCrop(ItemDisplay d) {
        return false;
    }

    private void setWater(ItemStack can, int amount) {
        ItemMeta meta = can.getItemMeta();
        meta.getPersistentDataContainer().set(kWater, PersistentDataType.INTEGER, amount);
        List<Component> lore = new ArrayList<>();
        for (String l : CustomItems.DEFS.get(CustomItems.idOf(can)).lore()) {
            lore.add(Component.text(l, NamedTextColor.GRAY).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        }
        lore.add(Component.text("물 " + amount + "/" + WATER_MAX, NamedTextColor.AQUA).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        meta.lore(lore);
        can.setItemMeta(meta);
    }

    // ------------------------------------------------------------ 밭 보호

    private boolean cropAbove(Block farmland) {
        return farmland.getType() == Material.FARMLAND && cropAt(farmland.getRelative(BlockFace.UP)) != null;
    }

    /** 농지가 마르는 속도를 늦춘다: 마르는 쪽 수분 변화를 config farm.dry-block-chance(기본 0.98) 확률로 막는다 */
    @EventHandler(ignoreCancelled = true)
    public void onFarmlandDry(MoistureChangeEvent e) {
        if (!(e.getBlock().getBlockData() instanceof org.bukkit.block.data.type.Farmland now)) return;
        if (!(e.getNewState().getBlockData() instanceof org.bukkit.block.data.type.Farmland next)) return;
        if (next.getMoisture() >= now.getMoisture()) return;
        double block = plugin.getConfig().getDouble("farm.dry-block-chance", 0.98);
        if (java.util.concurrent.ThreadLocalRandom.current().nextDouble() < block) e.setCancelled(true);
    }

    /** 밭은 밟거나 뛰어내려도 흙으로 돌아가지 않는다 (작물이 있든 없든, 서버 전체) */
    @EventHandler(ignoreCancelled = true)
    public void onTrample(PlayerInteractEvent e) {
        if (e.getAction() == Action.PHYSICAL && e.getClickedBlock() != null && e.getClickedBlock().getType() == Material.FARMLAND) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityTrample(EntityChangeBlockEvent e) {
        if (e.getBlock().getType() == Material.FARMLAND && e.getTo() == Material.DIRT) e.setCancelled(true); // 몹이 밟을 때
        else if (cropAbove(e.getBlock())) e.setCancelled(true);
    }

    /** 물 곁이나 비가 와도 밭이 젖지 않는다 (마른 흙 모양 그대로). 새로 갈면 이미 마른 상태로 시작한다 */
    @EventHandler(ignoreCancelled = true)
    public void onMoisten(org.bukkit.event.block.MoistureChangeEvent e) {
        if (e.getBlock().getBlockData() instanceof org.bukkit.block.data.type.Farmland cur
                && e.getNewState().getBlockData() instanceof org.bukkit.block.data.type.Farmland next
                && next.getMoisture() > cur.getMoisture()) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDryOut(BlockFadeEvent e) { // 작물이 있는 밭은 물이 없어도 흙으로 돌아가지 않는다 (바닐라와 같음)
        if (cropAbove(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlaceIntoCrop(BlockPlaceEvent e) {
        if (cropAt(e.getBlockPlaced()) != null) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFarmlandBreak(BlockBreakEvent e) {
        if (e.getBlock().getType() == Material.FARMLAND) {
            ItemDisplay d = cropAt(e.getBlock().getRelative(BlockFace.UP));
            if (d != null) plugin.getServer().getScheduler().runTask(plugin, () -> pop(d));
        }
    }

    /** 풀·고사리를 서바이벌에서 베면 4% 확률로 특산 씨앗 */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGrass(BlockBreakEvent e) {
        Material m = e.getBlock().getType();
        if (e.getPlayer().getGameMode() != GameMode.SURVIVAL) return;
        if (m != Material.SHORT_GRASS && m != Material.TALL_GRASS && m != Material.FERN && m != Material.LARGE_FERN) {
            return;
        }
        if (ThreadLocalRandom.current().nextDouble() < 0.04) {
            List<String> ids = List.of("tomato", "cabbage", "corn", "onion", "strawberry"); // 새 작물 4종 씨앗은 상점에서만
            String id = ids.get(ThreadLocalRandom.current().nextInt(ids.size()));
            e.getBlock().getWorld().dropItemNaturally(e.getBlock().getLocation().add(0.5, 0.3, 0.5),
                    CustomItems.create(id + "_seeds", 1));
        }
    }

    int loadedCount() {
        Set<UUID> all = new HashSet<>();
        index.values().forEach(m -> all.addAll(m.keySet()));
        return all.size();
    }
}
