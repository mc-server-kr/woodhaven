package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Allay;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowman;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * 총: 좌클릭 발사(즉발 판정, 돌격소총은 3점사), 우클릭을 누르고 있으면 조준(견착 모델, 탄 퍼짐 감소, 저격총은 화면 확대).
 * 탄창은 아이템 PDC, 내구도 막대로 남은 탄 표시. F 재장전, Shift+F 매의 눈. 플레이어·주민·펫은 맞지 않는다.
 * 허공 좌클릭은 누르고 있어도 한 번만 오기 때문에(클라이언트 동작) 연사 대신 점사로 만든다.
 * 소리는 리소스팩 키(woodhaven:gun.*) — sounds.json 에서 바닐라 소리를 섞어 쓰고, 나중에 파일만 바꾸면 된다.
 */
final class Guns implements Listener {

    record Gun(String id, String name, String ammo, double damage, double headMult, int interval, int mag,
               int reload, double spread, double adsSpread, double range, int pellets, int pierce,
               double knockback, float recoil, double animalMult, boolean scope, String lore) {}

    static final Map<String, Gun> GUNS = new LinkedHashMap<>();
    /** 탄약 id → 이름 */
    static final Map<String, String> AMMO = new LinkedHashMap<>();

    static {
        AMMO.put("pistol_ammo", "권총탄");
        AMMO.put("rifle_ammo", "소총탄");
        AMMO.put("shotgun_shell", "산탄");
        AMMO.put("hunter_ammo", "사냥꾼의 탄환");
        gun(new Gun("pistol", "권총", "pistol_ammo", 6, 1.75, 4, 12, 30, 1.6, 0.6, 48, 1, 0, 0, 1.5f, 1,
                false, "가볍고 빠른 권총. 빠르게 클릭하면 빠르게 쏜다"));
        gun(new Gun("revolver", "리볼버", "pistol_ammo", 12, 2.0, 12, 6, 50, 0.9, 0.3, 60, 1, 0, 0.2, 4f, 1,
                false, "한 방이 묵직하다. 헤드샷 피해 2배"));
        gun(new Gun("assault_rifle", "돌격소총", "rifle_ammo", 5, 1.5, 2, 30, 45, 3.2, 1.0, 64, 1, 0, 0, 0.9f, 1,
                false, "클릭 한 번에 3점사"));
        gun(new Gun("shotgun", "산탄총", "shotgun_shell", 3, 1.25, 16, 6, 50, 8.5, 6.0, 20, 8, 0, 0.55, 5f, 1,
                false, "가까이서 8발이 퍼진다. 맞으면 밀려남"));
        gun(new Gun("sniper", "저격총", "rifle_ammo", 24, 2.5, 30, 5, 60, 4.0, 0, 160, 1, 3, 0.3, 6f, 1,
                true, "우클릭으로 조준경. 적 3마리까지 관통, 헤드샷 2.5배"));
        gun(new Gun("hunting_rifle", "사냥용 소총", "rifle_ammo", 10, 1.75, 16, 8, 50, 0.7, 0.2, 96, 1, 0, 0.2, 3f, 2,
                false, "동물에게 피해 2배, 잡으면 고기 추가"));
        // 수렵 섬 전용: 수렵 강화대에서 월광석으로 강화한다 (HuntGear). 일반 강화대 강화석은 쓰지 않는다
        gun(new Gun("hunter_gun", "사냥꾼의 총", "hunter_ammo", 9, 1.75, 14, 6, 45, 0.6, 0.15, 110, 1, 1, 0.25, 3f, 2.5,
                false, "수렵 섬 사냥총. 동물에게 피해 2.5배, 한 마리 관통. 수렵 강화대에서 월광석으로 강화"));
    }

    private static void gun(Gun g) {
        GUNS.put(g.id(), g);
    }

    static boolean isGun(String id) {
        return id != null && GUNS.containsKey(id);
    }

    private final WoodhavenPlugin plugin;
    private final SkillManager skills;
    Hunting hunting;
    /** 전투 램프 옵션을 총알에도 적용 (WoodhavenPlugin 이 넣는다) */
    LampEffects lamps;
    SpawnProtection protection;
    private final NamespacedKey ammoKey, uidKey;
    /** 마지막으로 방아쇠(우클릭)가 들어온 틱. 클라이언트는 누르고 있으면 4틱마다 보낸다 */
    private final Map<UUID, Integer> trigger = new HashMap<>();
    private final Map<UUID, Integer> nextShot = new HashMap<>();
    /** 재장전: 끝나는 틱, 슬롯, 총 uid */
    private record Reload(int endTick, int slot, String uid) {}
    private final Map<UUID, Reload> reloading = new HashMap<>();

    Guns(WoodhavenPlugin plugin, SkillManager skills) {
        this.plugin = plugin;
        this.skills = skills;
        ammoKey = new NamespacedKey(plugin, "gun_ammo");
        uidKey = new NamespacedKey(plugin, "gun_uid");
    }

    /** CustomItems.create 에서 총을 만들 때: 탄창 가득, 내구도 막대 = 탄, 재장전 쿨타임 묶음 */
    static void decorate(ItemMeta meta, Gun g, NamespacedKey ammoKey) {
        meta.getPersistentDataContainer().set(ammoKey, PersistentDataType.INTEGER, g.mag());
        if (meta instanceof Damageable d) {
            d.setMaxDamage(g.mag() + 1);
            d.setDamage(0);
        }
        var cd = meta.getUseCooldown();
        cd.setCooldownSeconds(0.05f);
        cd.setCooldownGroup(new NamespacedKey("woodhaven", "gun_" + g.id()));
        meta.setUseCooldown(cd);
        meta.setEnchantmentGlintOverride(false);
    }

    static List<Component> lore(Gun g) {
        List<Component> l = new ArrayList<>();
        l.add(Component.text(g.lore(), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        String dmg = g.pellets() > 1 ? (int) g.damage() + " x " + g.pellets() : String.valueOf((int) g.damage());
        l.add(Component.text("피해 " + dmg + "  ·  탄창 " + g.mag() + "  ·  " + AMMO.get(g.ammo()),
                NamedTextColor.DARK_AQUA).decoration(TextDecoration.ITALIC, false));
        l.add(Component.text("좌클릭 발사 · 우클릭(누르고 있기) 조준 · F 재장전 · Shift+F 매의 눈", NamedTextColor.DARK_GRAY)
                .decoration(TextDecoration.ITALIC, false));
        return l;
    }

    // ------------------------------------------------------------ 탄창

    private int ammo(ItemStack item) {
        return item.getItemMeta().getPersistentDataContainer().getOrDefault(ammoKey, PersistentDataType.INTEGER, 0);
    }

    private void setAmmo(ItemStack item, Gun g, int n) {
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(ammoKey, PersistentDataType.INTEGER, n);
        if (meta instanceof Damageable d) {
            d.setMaxDamage(g.mag() + 1);
            d.setDamage(g.mag() - n);
        }
        item.setItemMeta(meta);
    }

    private String uid(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String u = pdc.get(uidKey, PersistentDataType.STRING);
        if (u == null) { // 제작대로 만든 총은 모두 같은 틀이라 처음 쓸 때 고유 번호를 준다
            u = UUID.randomUUID().toString();
            pdc.set(uidKey, PersistentDataType.STRING, u);
            item.setItemMeta(meta);
        }
        return u;
    }

    private static int countAmmo(Player p, String ammo) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (ammo.equals(CustomItems.idOf(it))) n += it.getAmount();
        }
        return n;
    }

    private static int takeAmmo(Player p, String ammo, int want) {
        int got = 0;
        ItemStack[] inv = p.getInventory().getStorageContents();
        for (ItemStack it : inv) {
            if (got >= want) break;
            if (!ammo.equals(CustomItems.idOf(it))) continue;
            int take = Math.min(want - got, it.getAmount());
            it.setAmount(it.getAmount() - take);
            got += take;
        }
        return got;
    }

    private void hud(Player p, Gun g, int ammo) {
        int bars = Math.min(g.mag(), 30);
        int filled = (int) Math.round(ammo / (double) g.mag() * bars);
        Component c = Component.text(g.name() + "  ", NamedTextColor.GOLD)
                .append(Component.text("▮".repeat(filled), NamedTextColor.YELLOW))
                .append(Component.text("▮".repeat(bars - filled), NamedTextColor.DARK_GRAY))
                .append(Component.text("  " + ammo + " / " + g.mag(), NamedTextColor.WHITE))
                .append(Component.text("   " + AMMO.get(g.ammo()) + " " + countAmmo(p, g.ammo()), NamedTextColor.GRAY));
        if (hunting != null && hunting.hawkEye(p)) c = c.append(Component.text("   매의 눈", NamedTextColor.GREEN));
        p.sendActionBar(c);
    }

    private void sound(Location at, String key, float vol, float pitch) {
        at.getWorld().playSound(at, "woodhaven:" + key, SoundCategory.PLAYERS, vol, pitch);
    }

    // ------------------------------------------------------------ 입력

    private Gun held(Player p) {
        String id = CustomItems.idOf(p.getInventory().getItemInMainHand());
        return id == null ? null : GUNS.get(id);
    }

    /** 우클릭: 조준. 클라이언트가 누르고 있는 동안 4틱마다 보내므로 마지막 신호 뒤 5틱까지 조준 상태 */
    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        Player p = e.getPlayer();
        Gun g = held(p);
        if (g == null) return;
        int now = plugin.getServer().getCurrentTick();
        if (a == Action.LEFT_CLICK_AIR || a == Action.LEFT_CLICK_BLOCK) { // 좌클릭: 발사 (블록은 부수지 않음)
            e.setCancelled(true);
            tryFire(p, g, now);
            return;
        }
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        Block b = e.getClickedBlock();
        // 상자·문 같은 블록은 웅크리지 않았을 때 원래대로 연다
        if (b != null && b.getType().isInteractable() && !p.isSneaking()) return;
        e.setCancelled(true);
        trigger.put(p.getUniqueId(), now);
    }

    /**
     * 몹·NPC 를 보고 우클릭해도 조준: 시선이 엔티티에 걸리면 클라이언트는 허공 우클릭 대신 엔티티 우클릭을 보내서
     * 견착이 풀렸다 (수렵 섬의 4배 크기 동물은 화면을 크게 차지해 조준할 때 거의 항상). 취소하지 않으므로 상인 창 등은 그대로 열린다
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onUseEntity(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || held(e.getPlayer()) == null) return;
        trigger.put(e.getPlayer().getUniqueId(), plugin.getServer().getCurrentTick());
    }

    /** 몹을 보고 좌클릭하면 근접 공격 대신 발사 */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onMelee(org.bukkit.event.entity.EntityDamageByEntityEvent e) {
        if (WeaponSkills.DEALING || !(e.getDamager() instanceof Player p)
                || e.getCause() != org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        Gun g = held(p);
        if (g == null) return;
        e.setCancelled(true);
        tryFire(p, g, plugin.getServer().getCurrentTick());
    }

    /** F 재장전, Shift+F 매의 눈 */
    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        Gun g = held(p);
        if (g == null) return;
        e.setCancelled(true);
        if (p.isSneaking() && hunting != null) {
            hunting.activate(p);
            return;
        }
        startReload(p, g, p.getInventory().getItemInMainHand());
    }

    private boolean aiming(Player p) {
        Integer t = trigger.get(p.getUniqueId());
        return t != null && plugin.getServer().getCurrentTick() - t <= 5;
    }

    /** 조준 중이면 견착 모델(커스텀 모델 데이터 "aim")로 바꾼다. items json 에서 손 흔들림 없이 바뀐다 */
    private static void setAimModel(ItemStack item, boolean aim) {
        ItemMeta meta = item.getItemMeta();
        var cmd = meta.getCustomModelDataComponent();
        List<String> want = aim ? List.of("aim") : List.of();
        if (cmd.getStrings().equals(want)) return;
        cmd.setStrings(want);
        meta.setCustomModelDataComponent(cmd);
        item.setItemMeta(meta);
    }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent e) {
        Player p = e.getPlayer();
        reloading.remove(p.getUniqueId()); // 다른 칸으로 바꾸면 재장전 취소
        burst.remove(p.getUniqueId());
        trigger.remove(p.getUniqueId());
        clearScope(p);
        ItemStack prev = p.getInventory().getItem(e.getPreviousSlot());
        if (isGun(CustomItems.idOf(prev))) setAimModel(prev, false);
        scopeView(p, false);
        ItemStack next = p.getInventory().getItem(e.getNewSlot());
        String id = CustomItems.idOf(next);
        if (isGun(id)) {
            Gun g = GUNS.get(id);
            plugin.getServer().getScheduler().runTask(plugin, () -> hud(p, g, ammo(next)));
        }
    }

    /** 총은 활이 바탕이라 우클릭을 길게 눌러 놓았다 떼도 화살이 나가거나 소모되지 않게 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onBowShoot(org.bukkit.event.entity.EntityShootBowEvent e) {
        if (!isGun(CustomItems.idOf(e.getBow()))) return;
        e.setCancelled(true);
        e.setConsumeItem(false);
    }

    /** 내구도 막대는 탄 표시라서 수선(경험치로 회복)이 건드리지 않게 */
    @EventHandler(ignoreCancelled = true)
    public void onMend(org.bukkit.event.player.PlayerItemMendEvent e) {
        if (isGun(CustomItems.idOf(e.getItem()))) e.setCancelled(true);
    }

    /** 총은 활이 바탕이라 돼지를 탈 때 닳지 않게 */
    @EventHandler(ignoreCancelled = true)
    public void onDamageItem(PlayerItemDamageEvent e) {
        if (isGun(CustomItems.idOf(e.getItem()))) e.setCancelled(true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        // 탄약 조합법은 배울 필요 없이 모두에게
        for (String a : AMMO.keySet()) e.getPlayer().discoverRecipe(new NamespacedKey(plugin, a));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        trigger.remove(id);
        nextShot.remove(id);
        reloading.remove(id);
        burst.remove(id);
        burstUid.remove(id);
        scoped.remove(id);
        clearScope(e.getPlayer());
        if (aimDirty.remove(id)) clearAimModels(e.getPlayer()); // 조준 중 나가도 총에 조준 모델이 남지 않게
    }

    /** 매 틱: 점사 이어 쏘기, 재장전 완료, 조준 모델·저격 확대 */
    void tick() {
        int now = plugin.getServer().getCurrentTick();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            Gun g = held(p);
            Reload r = reloading.get(id);
            if (r != null && now >= r.endTick()) finishReload(p, r);
            ItemStack hand = p.getInventory().getItemInMainHand();
            // 점사는 시작한 그 총에서만 이어진다 (버리거나 바꿔 들면 끝)
            if (burst.containsKey(id) && (g == null || !uid(hand).equals(burstUid.get(id)))) burst.remove(id);
            boolean aim = g != null && aiming(p) && !reloading.containsKey(id);
            if (!aim) {
                scopeView(p, false);
                clearScope(p);
                if (aimDirty.remove(id)) clearAimModels(p);
            }
            if (g == null) continue;
            int left = burst.getOrDefault(id, 0);
            if (left > 0 && now >= nextShot.getOrDefault(id, 0)) {
                burst.put(id, left - 1);
                shoot(p, g, now);
            }
            if (aim) {
                setAimModel(hand, true);
                aimDirty.add(id);
            }
            scopeView(p, g.scope() && aim);
            Integer amp = ZOOM.get(g.id());
            if (amp != null && aim) { // 줌: 구속 효과로 시야가 좁아진다 (설정 > 접근성 > FOV 효과가 켜져 있어야 함)
                PotionEffect cur = p.getPotionEffect(PotionEffectType.SLOWNESS);
                if (cur == null || zoomed.contains(id) && zoomEffect(cur)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 4, amp, false, false, false));
                    zoomed.add(id);
                }
            }
        }
    }

    /** 점사를 시작한 총 (uid) */
    private final Map<UUID, String> burstUid = new HashMap<>();
    /** 조준 모델을 씌운 적이 있는 플레이어: 조준이 끝나면 가진 총을 모두 원래 모델로 */
    private final Set<UUID> aimDirty = new HashSet<>();
    /** 줌용 구속을 우리가 건 플레이어 (다른 출처의 구속은 건드리지 않는다) */
    private final Set<UUID> zoomed = new HashSet<>();

    private static void clearAimModels(Player p) {
        for (ItemStack it : p.getInventory().getContents()) {
            if (it != null && isGun(CustomItems.idOf(it))) setAimModel(it, false);
        }
        ItemStack cursor = p.getItemOnCursor();
        if (isGun(CustomItems.idOf(cursor))) {
            setAimModel(cursor, false);
            p.setItemOnCursor(cursor);
        }
    }

    /** 조준 중 Q로 버린 총도 원래 모델로 */
    @EventHandler(ignoreCancelled = true)
    public void onDrop(org.bukkit.event.player.PlayerDropItemEvent e) {
        ItemStack it = e.getItemDrop().getItemStack();
        if (!isGun(CustomItems.idOf(it))) return;
        setAimModel(it, false);
        e.getItemDrop().setItemStack(it);
        burst.remove(e.getPlayer().getUniqueId());
    }

    /** 조준 줌 세기 (구속 단계): 저격총 약 2배, 사냥용 소총 약 1.6배, 돌격소총 약 1.3배 */
    private static final Map<String, Integer> ZOOM = Map.of("sniper", 6, "hunting_rifle", 4, "assault_rifle", 2, "hunter_gun", 4);

    private static boolean zoomEffect(PotionEffect e) {
        return ZOOM.containsValue(e.getAmplifier()) && e.getDuration() <= 4 && !e.hasParticles() && !e.hasIcon();
    }
    /** 조준경 화면 (리소스팩 글꼴 woodhaven:scope 의 한 글자가 화면 전체를 덮는다) */
    private static final Component SCOPE = Component.text("")
            .font(net.kyori.adventure.key.Key.key("woodhaven", "scope"))
            .shadowColor(net.kyori.adventure.text.format.ShadowColor.none()); // 글자 그림자가 겹쳐 선이 두 줄로 보이지 않게
    private static final net.kyori.adventure.title.Title.Times SCOPE_TIMES = net.kyori.adventure.title.Title.Times.times(
            java.time.Duration.ZERO, java.time.Duration.ofMillis(250), java.time.Duration.ZERO);
    private final Set<UUID> scoped = new HashSet<>();

    private void scopeView(Player p, boolean on) {
        if (on) {
            scoped.add(p.getUniqueId());
            p.showTitle(net.kyori.adventure.title.Title.title(SCOPE, Component.empty(), SCOPE_TIMES));
        } else if (scoped.remove(p.getUniqueId())) {
            p.clearTitle();
        }
    }

    /** 조준용으로 우리가 건 짧은 구속만 지운다 (몬스터·물약·다른 플러그인의 구속은 그대로) */
    private void clearScope(Player p) {
        if (!zoomed.remove(p.getUniqueId())) return;
        PotionEffect cur = p.getPotionEffect(PotionEffectType.SLOWNESS);
        if (cur != null && zoomEffect(cur)) {
            p.removePotionEffect(PotionEffectType.SLOWNESS);
        }
    }

    // ------------------------------------------------------------ 재장전

    private void startReload(Player p, Gun g, ItemStack item) {
        UUID id = p.getUniqueId();
        if (reloading.containsKey(id)) return;
        if (ammo(item) >= g.mag()) {
            hud(p, g, ammo(item));
            return;
        }
        if (countAmmo(p, g.ammo()) == 0) {
            p.sendActionBar(Component.text(AMMO.get(g.ammo()) + "이 없습니다 (대장장이에게 사거나 제작대에서 만드세요)",
                    NamedTextColor.RED));
            sound(p.getLocation(), "gun.empty", 0.8f, 1f);
            return;
        }
        int ticks = g.reload();
        if (hunting != null && hunting.hawkEye(p)) ticks /= 2;
        reloading.put(id, new Reload(plugin.getServer().getCurrentTick() + ticks, p.getInventory().getHeldItemSlot(),
                uid(item)));
        p.setCooldown(new NamespacedKey("woodhaven", "gun_" + g.id()), ticks); // 칸에 쿨타임 그림자
        sound(p.getLocation(), "gun." + g.id() + ".reload", 1f, 1f);
        p.sendActionBar(Component.text("재장전 중...", NamedTextColor.YELLOW));
    }

    private void finishReload(Player p, Reload r) {
        reloading.remove(p.getUniqueId());
        ItemStack item = p.getInventory().getItemInMainHand();
        Gun g = held(p);
        if (g == null || p.getInventory().getHeldItemSlot() != r.slot() || !r.uid().equals(uid(item))) return;
        int need = g.mag() - ammo(item);
        int got = takeAmmo(p, g.ammo(), need);
        setAmmo(item, g, ammo(item) + got);
        sound(p.getLocation(), "gun." + g.id() + ".reload_done", 1f, 1f);
        hud(p, g, ammo(item));
    }

    // ------------------------------------------------------------ 발사

    /** 돌격소총: 클릭 한 번에 몇 발 */
    private static final Map<String, Integer> BURST = Map.of("assault_rifle", 3);
    /** 점사로 남은 발 수 */
    private final Map<UUID, Integer> burst = new HashMap<>();

    private void tryFire(Player p, Gun g, int now) {
        UUID id = p.getUniqueId();
        if (burst.getOrDefault(id, 0) > 0) return;
        if (now < nextShot.getOrDefault(id, 0) || reloading.containsKey(id)) return;
        int n = BURST.getOrDefault(g.id(), 1);
        if (n > 1) {
            burst.put(id, n - 1);
            burstUid.put(id, uid(p.getInventory().getItemInMainHand()));
        }
        shoot(p, g, now);
        if (n > 1) nextShot.put(id, now + g.interval()); // 점사 사이 간격, 끝나면 shoot 이 다음 클릭 간격을 정한다
    }

    private void shoot(Player p, Gun g, int now) {
        UUID id = p.getUniqueId();
        if (reloading.containsKey(id)) {
            burst.remove(id);
            return;
        }
        ItemStack item = p.getInventory().getItemInMainHand();
        int left = ammo(item);
        boolean hawk = hunting != null && hunting.hawkEye(p);
        if (left <= 0) {
            burst.remove(id);
            nextShot.put(id, now + 10);
            sound(p.getLocation(), "gun.empty", 0.8f, 1f);
            startReload(p, g, item);
            return;
        }
        // 점사 중에는 짧게, 마지막 발 뒤에는 클릭 사이 간격을 더 둔다
        nextShot.put(id, now + (burst.getOrDefault(id, 0) > 0 ? g.interval() : Math.max(g.interval(), BURST.containsKey(g.id()) ? 6 : 0)));
        if (!hawk) setAmmo(item, g, left - 1); // 매의 눈: 탄을 쓰지 않는다
        fire(p, g, hawk);
        hud(p, g, hawk ? left : left - 1);
        if (!hawk && left - 1 == 0) startReload(p, g, item);
    }

    /** 맞힐 수 있는 대상: 몬스터와 (길들이지 않은) 동물, 보스전의 보스·정령, 플레이어. 주민·펫·골렘·갑옷 거치대는 제외 */
    private boolean target(Player p, Entity e) {
        if (!(e instanceof LivingEntity le) || e == p || !le.isValid() || le.isDead()) return false;
        if (plugin.boss != null && plugin.boss.isFightTarget(e)) return true; // 보스 몸은 철 골렘이라 아래 제외 목록에 걸린다
        if (e instanceof Player tp) return tp.getGameMode() != org.bukkit.GameMode.SPECTATOR; // 플레이어도 총에 맞는다 (서버 PvP 설정과 상관없이 총만)
        if (e instanceof Villager || e instanceof WanderingTrader || e instanceof ArmorStand
                || e instanceof IronGolem || e instanceof Snowman || e instanceof Allay) return false;
        if (e instanceof Tameable t && t.isTamed()) return false;
        if (!(e instanceof Enemy) && protection != null && !protection.mayModify(p, e.getLocation().getBlock())) {
            return false; // 마을 보호 구역의 동물
        }
        return e instanceof Enemy || e instanceof Animals || e instanceof org.bukkit.entity.WaterMob
                || e instanceof org.bukkit.entity.Ambient;
    }

    private void fire(Player p, Gun g, boolean hawk) {
        World w = p.getWorld();
        Location eye = p.getEyeLocation();
        Vector look = eye.getDirection();
        int hl = skills.level(p, SkillType.HUNTING);
        boolean master = hawk && SkillType.maxed(hl);
        boolean aim = aiming(p);
        double spread = hawk ? 0 : (aim ? g.adsSpread() : g.spread());
        double mult = (1 + hl * 0.006) * (hawk ? (master ? 1.5 : 1.25) : 1) * Enhance.damageMult(p.getInventory().getItemInMainHand());
        int pierce = g.pierce() + (master ? 2 : 0);

        // 총구 위치: 눈에서 조금 앞·오른쪽·아래
        Vector right = look.clone().crossProduct(new Vector(0, 1, 0));
        if (right.lengthSquared() < 1e-4) right = new Vector(1, 0, 0);
        right.normalize();
        Location muzzle = eye.clone().add(look.clone().multiply(0.9)).add(right.clone().multiply(0.28)).add(0, -0.22, 0);
        w.spawnParticle(Particle.SMALL_FLAME, muzzle, 3, 0.03, 0.03, 0.03, 0.01);
        w.spawnParticle(Particle.SMOKE, muzzle, g.pellets() > 1 ? 6 : 3, 0.05, 0.05, 0.05, 0.02);
        w.spawnParticle(Particle.CRIT, muzzle, 2, 0.02, 0.02, 0.02, 0.05);
        // 들리는 거리는 리소스팩 sounds.json 의 attenuation_distance 로 총마다 정한다
        float var = 0.96f + ThreadLocalRandom.current().nextFloat() * 0.08f;
        sound(muzzle, "gun." + g.id() + ".fire", 1f, var);  // 총성
        sound(muzzle, "gun." + g.id() + ".body", 1f, var);  // 묵직한 저음
        sound(muzzle, "gun." + g.id() + ".tail", 1f, 1f);   // 멀리 퍼지는 메아리

        Map<LivingEntity, Double> dealt = new LinkedHashMap<>();
        Map<LivingEntity, Boolean> head = new HashMap<>();
        for (int i = 0; i < g.pellets(); i++) {
            Vector dir = spread(look, spread);
            trace(p, g, w, eye, dir, muzzle, pierce, mult, dealt, head);
        }
        for (Map.Entry<LivingEntity, Double> en : dealt.entrySet()) {
            LivingEntity t = en.getKey();
            double dmg = en.getValue();
            boolean huntAnimal = plugin.huntLife != null && plugin.huntLife.speciesOf(t) != null; // 수렵 섬 멧돼지(호글린)·독수리(팬텀)는 몸이 적대 몹이지만 동물로 친다
            if (g.animalMult() != 1 && (!(t instanceof Enemy) || huntAnimal)) dmg *= g.animalMult();
            // 전투 램프 옵션: 총알은 WeaponSkills.DEALING 으로 쏘므로 램프 쪽이 건너뛴다 → 여기서 직접 적용 (연사가 빠른 총은 고정 수치를 줄여서)
            double lampScale = Math.max(0.15, Math.min(1.0, g.interval() / 12.0));
            if (lamps != null) dmg = lamps.gunDamage(p, dmg, t, lampScale);
            t.setNoDamageTicks(0); // 총알은 연사라 무적 시간을 무시
            double before = t.getHealth();
            WeaponSkills.DEALING = true; // 램프·근접 무기 패시브가 총알마다 붙지 않게
            // 서버 PvP 가 꺼져 있어도 총알은 플레이어를 맞힌다: 이 한 번의 피해 동안만 월드 PvP 를 켠다
            boolean oldPvp = w.getPVP();
            if (t instanceof Player) w.setPVP(true);
            try {
                t.damage(dmg, p);
            } finally {
                WeaponSkills.DEALING = false;
                if (t instanceof Player) w.setPVP(oldPvp);
            }
            if (lamps != null) lamps.gunAfter(p, t, Math.max(0, before - t.getHealth()), lampScale);
            WeaponEnchants.gunHit(p, p.getInventory().getItemInMainHand(), t, lampScale);
            if (g.knockback() > 0 && t.isValid()) {
                Vector kb = t.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                if (kb.lengthSquared() > 1e-4) t.setVelocity(t.getVelocity().add(kb.normalize().multiply(g.knockback()).setY(0.2)));
            }
            if (Boolean.TRUE.equals(head.get(t))) {
                p.playSound(p.getLocation(), "woodhaven:gun.headshot", SoundCategory.PLAYERS, 1f, 1f);
                w.spawnParticle(Particle.CRIT, t.getEyeLocation(), 14, 0.15, 0.15, 0.15, 0.25);
            }
            boolean hurt = t.isDead() || t.getHealth() < before;
            if (hunting != null && hurt && !(t instanceof Player)) hunting.rangedHit(p, t, p.getLocation().distance(t.getLocation()), g.id());
        }
        // 반동: 시야가 위로 튄다 (조준 중엔 절반)
        float kick = g.recoil() * (aim ? 0.5f : 1f) * (hawk ? 0.5f : 1f);
        float yawJitter = (ThreadLocalRandom.current().nextFloat() - 0.5f) * kick * 0.4f;
        Location l = p.getLocation();
        p.setRotation(l.getYaw() + yawJitter, Math.max(-90, l.getPitch() - kick));
    }

    private static Vector spread(Vector look, double deg) {
        if (deg <= 0) return look.clone();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double rad = Math.toRadians(deg);
        // 원뿔 안 무작위 방향
        Vector a = look.clone().crossProduct(Math.abs(look.getY()) > 0.9 ? new Vector(1, 0, 0) : new Vector(0, 1, 0)).normalize();
        Vector b = look.clone().crossProduct(a).normalize();
        double ang = r.nextDouble(Math.PI * 2), off = Math.tan(rad) * Math.sqrt(r.nextDouble());
        return look.clone().add(a.multiply(Math.cos(ang) * off)).add(b.multiply(Math.sin(ang) * off)).normalize();
    }

    /** 한 발: 블록에 막히거나 관통 수를 다 쓸 때까지. 맞힌 피해는 dealt 에 모은다 (산탄 여러 발 합산) */
    private void trace(Player p, Gun g, World w, Location eye, Vector dir, Location muzzle, int pierce, double mult,
                       Map<LivingEntity, Double> dealt, Map<LivingEntity, Boolean> head) {
        Set<UUID> passed = new HashSet<>();
        Location from = eye.clone();
        double travelled = 0, range = g.range();
        Location end = null;
        for (int hits = 0; hits <= pierce; ) {
            double left = range - travelled;
            if (left <= 0.1) break;
            RayTraceResult r = w.rayTrace(from, dir, left, FluidCollisionMode.NEVER, true, 0.12,
                    e -> !passed.contains(e.getUniqueId()) && target(p, e));
            if (r == null) {
                end = from.clone().add(dir.clone().multiply(left));
                break;
            }
            Location at = r.getHitPosition().toLocation(w);
            travelled += at.distance(from);
            if (r.getHitEntity() instanceof LivingEntity t) {
                passed.add(t.getUniqueId());
                double dist = eye.distance(at);
                // 사거리 60% 넘으면 끝에서 절반까지 줄어든다
                double fall = dist <= range * 0.6 ? 1 : 1 - 0.5 * (dist - range * 0.6) / (range * 0.4);
                boolean hs = (plugin.boss != null && plugin.boss.alwaysHeadshot(t)) || (t.getHeight() > 0.9 && at.getY() >= t.getEyeLocation().getY() - 0.28);
                double dmg = g.damage() * mult * fall * (hs ? g.headMult() : 1);
                dealt.merge(t, dmg, Double::sum);
                if (hs) head.put(t, true);
                w.spawnParticle(Particle.DAMAGE_INDICATOR, at, 2, 0.05, 0.05, 0.05, 0.05);
                hits++;
                from = at.clone().add(dir.clone().multiply(0.3));
                end = at;
                if (hits > pierce) break;
                continue;
            }
            // 블록에 맞음: 파편과 먼지
            end = at;
            Block b = r.getHitBlock();
            if (b != null) {
                w.spawnParticle(Particle.BLOCK, at, 6, 0.05, 0.05, 0.05, 0.1, b.getBlockData());
                w.spawnParticle(Particle.SMOKE, at, 2, 0.02, 0.02, 0.02, 0.01);
                sound(at, "gun.impact", 0.6f, 1f);
            }
            break;
        }
        if (end != null) tracer(w, muzzle, end, g.pellets() > 1);
    }

    private static final Particle.DustOptions TRACER = new Particle.DustOptions(Color.fromRGB(255, 226, 150), 0.45f);

    private static void tracer(World w, Location from, Location to, boolean thin) {
        Vector d = to.toVector().subtract(from.toVector());
        double len = d.length();
        if (len < 0.5) return;
        d.normalize();
        double step = thin ? 1.2 : 0.6;
        for (double s = 0.6; s < len; s += step) {
            w.spawnParticle(Particle.DUST, from.clone().add(d.clone().multiply(s)), 1, 0, 0, 0, 0, TRACER);
        }
    }
}
