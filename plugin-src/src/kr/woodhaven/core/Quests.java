package kr.woodhaven.core;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import com.earth2me.essentials.api.Economy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * 의뢰 게시판과 마을 공동 목표 (업데이트 제안서 2단계의 첫 시범 구현).
 *
 * 의뢰: 개인별로 3개를 보여 주고, 완료하면 그 자리에 새 의뢰가 바로 나온다 (하루 완료 개수 제한 없음).
 *       한국시간 자정에 목록을 새로 뽑는다. 연속 접속 보너스·미완료 페널티 없음.
 *       납품(가진 물건을 내고 보상)과 선택형 전투(야생에서 몬스터 처치). 하루 한 번 무료로 하나를 바꿀 수 있다.
 *       납품 보상은 상점 가격으로 계산해서 "사서 바로 납품"하는 것이 이득이 되지 않는다 (구매가보다 항상 낮다).
 * 마을 목표: 돈·원목·돌을 함께 기부. 한 사람은 필요량의 40%까지만. 마감을 넘겨도 진행은 사라지지 않고 이월된다.
 *            의뢰를 하나 완료할 때마다 각 자원이 필요량의 2%씩 채워진다 (기부 상한과 별도, 새 돈이 생기지 않음).
 *            완성하면 접속 이력이 있는 모든 사람에게 조합법 1종을 열고 (오프라인이면 다음 접속 때),
 *            광장이 다음 단계로 발전한다 (PlazaStages).
 * 저장: plugins/WoodhavenCore/quests.json. 돈·물건이 오가는 처리는 상태 저장에 성공한 뒤에만 확정한다.
 */
final class Quests implements Listener {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final int OFFER = 3, CAP_PERCENT = 40, QUEST_PERCENT = 2;
    private static final long REWARD_CAP = 4800;

    // ------------------------------------------------------------ 의뢰 목록

    /** raw/rawPer: 만들어서 내는 품목의 재료(납품 1개당 rawPer 개). 재료를 사서 가공해 납품하는 길도 이득이 되지 않게 보상을 제한한다 */
    record Tpl(String id, String label, Material icon, Material item, EntityType mob, int amount, long fixedReward,
               Material raw, int rawPer) {
        boolean kill() {
            return mob != null;
        }
    }

    private static Tpl give(String id, String label, Material item, int n) {
        return new Tpl(id, label, item, item, null, n, 0, null, 0);
    }

    private static Tpl craft(String id, String label, Material item, int n, Material raw, int rawPer) {
        return new Tpl(id, label, item, item, null, n, 0, raw, rawPer);
    }

    private static Tpl kill(String id, String label, Material icon, EntityType mob, int n, long reward) {
        return new Tpl(id, label, icon, null, mob, n, reward, null, 0);
    }

    static final List<Tpl> POOL = List.of(
            give("salmon", "연어", Material.SALMON, 8), give("cod", "대구", Material.COD, 12),
            give("wheat", "밀", Material.WHEAT, 48), give("carrot", "당근", Material.CARROT, 32),
            give("potato", "감자", Material.POTATO, 32), give("beetroot", "비트", Material.BEETROOT, 32),
            give("melon_slice", "수박 조각", Material.MELON_SLICE, 48), give("pumpkin", "호박", Material.PUMPKIN, 12),
            give("melon", "수박", Material.MELON, 6), give("sugar_cane", "사탕수수", Material.SUGAR_CANE, 32),
            give("oak_log", "참나무 원목", Material.OAK_LOG, 24), give("spruce_log", "가문비나무 원목", Material.SPRUCE_LOG, 24),
            give("birch_log", "자작나무 원목", Material.BIRCH_LOG, 24), give("cobblestone", "조약돌", Material.COBBLESTONE, 128),
            give("coal", "석탄", Material.COAL, 24), craft("bread", "빵", Material.BREAD, 12, Material.WHEAT, 3),
            craft("baked_potato", "구운 감자", Material.BAKED_POTATO, 16, Material.POTATO, 1),
            craft("cooked_salmon", "구운 연어", Material.COOKED_SALMON, 8, Material.SALMON, 1),
            kill("zombie", "좀비", Material.ZOMBIE_HEAD, EntityType.ZOMBIE, 15, 3300),
            kill("skeleton", "스켈레톤", Material.SKELETON_SKULL, EntityType.SKELETON, 12, 3600),
            kill("spider", "거미", Material.SPIDER_EYE, EntityType.SPIDER, 10, 3300),
            kill("creeper", "크리퍼", Material.CREEPER_HEAD, EntityType.CREEPER, 8, 4200));

    private static final Map<String, Tpl> BY_ID = new HashMap<>();

    static {
        for (Tpl t : POOL) BY_ID.put(t.id(), t);
    }

    // ------------------------------------------------------------ 마을 목표 목록

    /** 목표 i 를 달성하면 광장이 i+2 단계가 된다 (PlazaStages.FILES[i]). desc: 그 단계에 생기는 것 */
    record Goal(String name, long money, long logs, long stone, String recipe, String desc) {}

    static final List<Goal> GOALS = List.of(
            new Goal("광장 2단계: 성장한 광장", 60_000, 256, 256, "corn_bread",
                    "북쪽 상점 2층 증축 · 바퀴살 바닥 · 남쪽 석조 정문 · 게시판"),
            new Goal("광장 3단계: 번성한 무역항", 90_000, 384, 384, "veggie_stew",
                    "서·동쪽 상점 증축 · 2단 분수 · 등대 · 잔교 · 항구 창고 · 크레인"),
            new Goal("광장 4단계: 우드헤이븐 중심항", 130_000, 512, 512, "strawberry_cake",
                    "어부·사냥꾼 증축 · 꽃나무 화단 · 깃발 줄 · 정문 지붕 · 범선"));

    // ------------------------------------------------------------ 저장 데이터 (Gson)

    static final class QState {
        String id;
        int progress;
        boolean done;
    }

    static final class PlayerQ {
        String day = "";
        List<QState> list = new ArrayList<>();
        boolean rerolled;
        /** 오늘 완료한 의뢰 수 (보여 주기용, 제한 없음) */
        int doneToday;
    }

    static final class Village {
        int goal;
        int completed;
        Map<String, Long> total = new HashMap<>();
        /** 닉네임이 아니라 UUID → 자원 → 기부량 */
        Map<String, Map<String, Long>> mine = new HashMap<>();
        /** 아직 못 받은 완성 보상: UUID → 조합법 id 목록 (오래 접속하지 않아도 여러 목표의 보상이 서로 덮어쓰이지 않게) */
        Map<String, List<String>> pending = new HashMap<>();
        /** 광장에 다 지어진 단계 수 (goal 보다 작으면 아직 짓는 중이거나 도중에 꺼진 것) */
        int built;
    }

    static final class Data {
        Map<String, PlayerQ> players = new HashMap<>();
        Village village = new Village();
    }

    // ------------------------------------------------------------ 창

    private static final class BoardHolder implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final class VillageHolder implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private final WoodhavenPlugin plugin;
    private final ShopManager shops;
    SpawnProtection protection;
    PlazaStages plaza;
    private final File file;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private Data data = new Data();
    private boolean dirty;

    Quests(WoodhavenPlugin plugin, ShopManager shops) {
        this.plugin = plugin;
        this.shops = shops;
        this.file = new File(plugin.getDataFolder(), "quests.json");
        load();
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (dirty) saveNow();
        }, 600, 600);
    }

    // ------------------------------------------------------------ 저장·불러오기

    private void load() {
        if (!file.exists()) return;
        try {
            Data d = gson.fromJson(Files.readString(file.toPath(), StandardCharsets.UTF_8), Data.class);
            if (d != null) data = d;
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().severe("quests.json 을 읽지 못해 새로 시작합니다 (원본은 .broken 으로 보관): " + e);
            File broken = new File(file.getParentFile(), "quests.json.broken-" + System.currentTimeMillis());
            if (!file.renameTo(broken)) plugin.getLogger().severe("원본을 옮기지 못했습니다: " + broken);
        }
    }

    /** 임시 파일에 쓰고 바꿔치기: 쓰는 도중 꺼져도 예전 파일이 남는다. 성공해야 true */
    boolean saveNow() {
        dirty = true; // 실패하면 주기 저장·종료 저장이 다시 시도하도록 (성공해야 false)
        try {
            file.getParentFile().mkdirs();
            File tmp = new File(file.getParentFile(), "quests.json.tmp");
            Files.writeString(tmp.toPath(), gson.toJson(data), StandardCharsets.UTF_8);
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            dirty = false;
            return true;
        } catch (IOException e) {
            plugin.getLogger().severe("quests.json 저장 실패: " + e);
            return false;
        }
    }

    void shutdown() {
        if (dirty) saveNow();
    }

    // ------------------------------------------------------------ 의뢰 뽑기

    private static String today() {
        return LocalDate.now(KST).toString();
    }

    /** 지금 상점에서 가격이 있는 납품 품목 + 전투 의뢰 */
    private List<Tpl> available() {
        List<Tpl> out = new ArrayList<>();
        for (Tpl t : POOL) {
            if (t.kill() || shops.priceRange(t.item())[1] > 0) out.add(t);
        }
        return out;
    }

    /** 납품 보상: 파는 값의 1.8배, 단 어디서든 사는 값의 95%를 넘지 않는다 (사서 납품하면 이득이 되지 않게). 상한 있음 */
    private long rewardOf(Tpl t) {
        if (t.kill()) return t.fixedReward();
        long[] pr = shops.priceRange(t.item()); // {가장 싼 구매가(0=못 삼), 가장 높은 판매가}
        double per = pr[1] * 1.8;
        if (pr[0] > 0) per = Math.min(per, pr[0] * 0.95);
        if (t.raw() != null) { // 가공품: 재료를 사서 만들어 내는 비용보다도 낮게
            long[] rp = shops.priceRange(t.raw());
            if (rp[0] > 0) per = Math.min(per, rp[0] * t.rawPer() * 0.95);
        }
        per = Math.max(per, pr[1]);
        return Math.min(REWARD_CAP, Math.round(per * t.amount()));
    }

    private PlayerQ today(Player p) {
        PlayerQ pq = data.players.computeIfAbsent(p.getUniqueId().toString(), k -> new PlayerQ());
        String day = today();
        if (!day.equals(pq.day)) {
            pq.day = day;
            pq.rerolled = false;
            pq.doneToday = 0;
            pq.list = new ArrayList<>();
            List<Tpl> pool = new ArrayList<>(available());
            Collections.shuffle(pool, new Random(p.getUniqueId().getMostSignificantBits() ^ day.hashCode()));
            int kills = 0;
            for (Tpl t : pool) {
                if (pq.list.size() >= OFFER) break;
                if (t.kill() && kills >= 1) continue; // 전투는 선택형: 하루에 하나만
                if (t.kill()) kills++;
                QState s = new QState();
                s.id = t.id();
                pq.list.add(s);
            }
            dirty = true;
        }
        refill(pq, null);
        return pq;
    }

    /** 완료한 자리에 새 의뢰를 넣는다. 지금 보이는 의뢰·방금 끝낸 의뢰(except)와 겹치지 않게, 전투는 한 번에 하나만 */
    private void refill(PlayerQ pq, String except) {
        List<String> showing = new ArrayList<>();
        boolean kill = false;
        for (QState s : pq.list) {
            if (s.done) continue;
            showing.add(s.id);
            Tpl t = BY_ID.get(s.id);
            if (t != null && t.kill()) kill = true;
        }
        Random rng = new Random();
        for (QState s : pq.list) {
            if (!s.done) continue;
            List<Tpl> cand = new ArrayList<>();
            for (Tpl t : available()) {
                if (!showing.contains(t.id()) && !t.id().equals(except) && !(t.kill() && kill)) cand.add(t);
            }
            if (cand.isEmpty()) continue;
            Tpl pick = cand.get(rng.nextInt(cand.size()));
            s.id = pick.id();
            s.progress = 0;
            s.done = false;
            showing.add(pick.id());
            if (pick.kill()) kill = true;
            dirty = true;
        }
    }

    // ------------------------------------------------------------ 창 만들기

    private static ItemStack icon(Material m, String name, NamedTextColor color, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
        List<Component> lines = new ArrayList<>();
        for (String l : lore) {
            NamedTextColor c = NamedTextColor.GRAY;
            if (l.startsWith("!")) { c = NamedTextColor.YELLOW; l = l.substring(1); }
            else if (l.startsWith("+")) { c = NamedTextColor.GREEN; l = l.substring(1); }
            else if (l.startsWith("-")) { c = NamedTextColor.RED; l = l.substring(1); }
            lines.add(Component.text(l, c).decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lines);
        it.setItemMeta(meta);
        return it;
    }

    private static ItemStack pane() {
        return icon(Material.GRAY_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY);
    }

    private static String bar(long have, long target) {
        int filled = target <= 0 ? 10 : (int) Math.min(10, have * 10 / target);
        return "■".repeat(filled) + "□".repeat(10 - filled);
    }

    private static String num(long v) {
        return String.format("%,d", v);
    }

    private static String timeLeft() {
        ZonedDateTime now = ZonedDateTime.now(KST);
        Duration d = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay(KST));
        return d.toHours() + "시간 " + (d.toMinutes() % 60) + "분";
    }

    private int count(Player p, java.util.function.Predicate<ItemStack> match) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it != null && !it.isEmpty() && !it.hasItemMeta() && match.test(it)) n += it.getAmount();
        }
        return n;
    }

    /** 조건에 맞는 평범한 아이템을 정확히 amount 개 뺀다. 뺀 것을 돌려줘서 실패하면 되돌릴 수 있게 한다 */
    private List<ItemStack> take(Player p, int amount, java.util.function.Predicate<ItemStack> match) {
        List<ItemStack> taken = new ArrayList<>();
        var inv = p.getInventory();
        int left = amount;
        for (int i = 0; i < inv.getStorageContents().length && left > 0; i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || it.isEmpty() || it.hasItemMeta() || !match.test(it)) continue;
            int n = Math.min(left, it.getAmount());
            ItemStack part = it.clone();
            part.setAmount(n);
            taken.add(part);
            if (n == it.getAmount()) inv.setItem(i, null);
            else {
                it.setAmount(it.getAmount() - n);
                inv.setItem(i, it);
            }
            left -= n;
        }
        if (left > 0) { // 일어나면 안 되지만 부족하면 전부 되돌리고 실패
            giveBack(p, taken);
            return null;
        }
        return taken;
    }

    private static void giveBack(Player p, List<ItemStack> items) {
        for (ItemStack it : items) {
            p.getInventory().addItem(it).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
        }
    }

    void openBoard(Player p) {
        PlayerQ pq = today(p);
        BoardHolder h = new BoardHolder();
        Inventory inv = Bukkit.createInventory(h, 27, Component.text("의뢰 게시판", NamedTextColor.DARK_GREEN));
        h.inv = inv;
        for (int i = 0; i < 27; i++) inv.setItem(i, pane());
        int[] slots = {10, 12, 14};
        for (int i = 0; i < pq.list.size() && i < slots.length; i++) inv.setItem(slots[i], questIcon(p, pq, i));
        Goal g = goal();
        inv.setItem(16, g == null
                ? icon(Material.BELL, "마을 목표", NamedTextColor.GOLD, "+모든 마을 목표를 달성했습니다!")
                : icon(Material.BELL, "마을 목표", NamedTextColor.GOLD, g.name(), "!" + progressText(g),
                        "+의뢰를 하나 완료할 때마다 각 자원 +" + QUEST_PERCENT + "%", "", "클릭해서 기부하기"));
        inv.setItem(22, icon(Material.CLOCK, "오늘 " + pq.doneToday + "개 완료", NamedTextColor.YELLOW,
                "완료하면 그 자리에 새 의뢰가 바로 나와요 (횟수 제한 없음)",
                "목록을 새로 뽑기까지 " + timeLeft() + " (한국시간 자정)",
                pq.rerolled ? "-오늘의 무료 교체를 사용했어요" : "+무료 교체 가능: 의뢰를 우클릭"));
        p.openInventory(inv);
    }

    private ItemStack questIcon(Player p, PlayerQ pq, int idx) {
        QState s = pq.list.get(idx);
        Tpl t = BY_ID.get(s.id);
        if (t == null) return icon(Material.BARRIER, "사라진 의뢰", NamedTextColor.RED, "우클릭하면 다른 의뢰로 바꿀 수 있어요");
        if (s.done) return icon(Material.LIME_STAINED_GLASS_PANE, "완료: " + title(t), NamedTextColor.GREEN, "+보상을 받았습니다");
        long reward = rewardOf(t);
        List<String> lore = new ArrayList<>();
        if (t.kill()) {
            lore.add("스폰 보호 구역 밖에서 잡은 것만 셉니다");
            lore.add("!진행: " + s.progress + "/" + t.amount());
            lore.add(s.progress >= t.amount() ? "+클릭해서 보상 받기" : "-아직 목표를 채우지 못했어요");
        } else {
            int have = count(p, it -> it.getType() == t.item());
            lore.add("가방에 있는 " + t.label() + "을(를) 냅니다");
            lore.add("!가진 수: " + have + "/" + t.amount());
            lore.add(have >= t.amount() ? "+클릭해서 납품하고 보상 받기" : "-아직 모자랍니다");
        }
        lore.add("");
        lore.add("!보상: +" + num(reward) + "원");
        lore.add(pq.rerolled ? "-무료 교체를 이미 썼어요" : "우클릭: 다른 의뢰로 교체 (하루 1번)");
        return icon(t.icon(), title(t), NamedTextColor.WHITE, lore.toArray(String[]::new));
    }

    private static String title(Tpl t) {
        return t.kill() ? t.label() + " " + t.amount() + "마리 처치" : t.label() + " " + t.amount() + "개 납품";
    }

    // ------------------------------------------------------------ 의뢰 동작

    private void claim(Player p, int idx) {
        PlayerQ pq = today(p);
        if (idx >= pq.list.size()) return;
        QState s = pq.list.get(idx);
        Tpl t = BY_ID.get(s.id);
        if (t == null || s.done) return;
        List<ItemStack> taken = List.of();
        if (t.kill()) {
            if (s.progress < t.amount()) {
                msg(p, "아직 목표를 채우지 못했어요 (" + s.progress + "/" + t.amount() + ")", NamedTextColor.RED);
                return;
            }
        } else {
            if (count(p, it -> it.getType() == t.item()) < t.amount()) {
                msg(p, t.label() + "이(가) 모자랍니다", NamedTextColor.RED);
                return;
            }
            taken = take(p, t.amount(), it -> it.getType() == t.item());
            if (taken == null) {
                msg(p, "납품에 실패했어요. 가방을 다시 확인해 주세요", NamedTextColor.RED);
                return;
            }
        }
        long reward = rewardOf(t);
        s.done = true;
        if (!saveNow()) { // 완료 기록을 먼저 저장: 저장이 안 되면 지급 없이 취소해서, 재시작으로 다시 받는 일이 없게 한다
            s.done = false;
            giveBack(p, taken);
            msg(p, "저장에 실패해 의뢰를 취소했어요. 잠시 뒤 다시 시도해 주세요", NamedTextColor.RED);
            return;
        }
        try {
            Economy.add(p.getUniqueId(), BigDecimal.valueOf(reward));
        } catch (Exception e) {
            s.done = false;
            saveNow();
            giveBack(p, taken);
            msg(p, "보상 지급에 실패해 납품을 취소했어요: " + e.getMessage(), NamedTextColor.RED);
            return;
        }
        IncomeLog.record(plugin, p, "의뢰", BigDecimal.valueOf(reward));
        pq.doneToday++;
        refill(pq, t.id());
        saveNow();
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
        msg(p, "의뢰 완료! +" + num(reward) + "원", NamedTextColor.GREEN);
        helpVillage(p);
    }

    /** 의뢰 완료분: 지금 마을 목표의 각 자원을 필요량의 QUEST_PERCENT% 씩 채운다 (기부 상한과 별도). p 가 null 이면 관리 시험 */
    void helpVillage(Player p) {
        Goal g = goal();
        if (g == null) return;
        Village v = data.village;
        for (String res : List.of("money", "log", "stone")) {
            long target = target(g, res);
            long add = Math.min((target * QUEST_PERCENT + 99) / 100, target - have(res));
            if (add > 0) v.total.merge(res, add, Long::sum);
        }
        saveNow();
        if (p != null) {
            msg(p, "마을 목표에도 보탬이 됐어요: 각 자원 +" + QUEST_PERCENT + "% (" + progressText(g) + ")", NamedTextColor.GOLD);
        }
        if (have("money") >= g.money() && have("log") >= g.logs() && have("stone") >= g.stone()) complete(g);
    }

    private void reroll(Player p, int idx) {
        PlayerQ pq = today(p);
        if (idx >= pq.list.size()) return;
        QState s = pq.list.get(idx);
        if (s.done) {
            msg(p, "이미 완료한 의뢰는 바꿀 수 없어요", NamedTextColor.RED);
            return;
        }
        if (pq.rerolled) {
            msg(p, "오늘의 무료 교체를 이미 썼어요", NamedTextColor.RED);
            return;
        }
        boolean otherKill = false;
        List<String> have = new ArrayList<>();
        for (int i = 0; i < pq.list.size(); i++) {
            have.add(pq.list.get(i).id);
            Tpl o = BY_ID.get(pq.list.get(i).id);
            if (i != idx && o != null && o.kill()) otherKill = true;
        }
        List<Tpl> cand = new ArrayList<>();
        for (Tpl t : available()) {
            if (!have.contains(t.id()) && !(t.kill() && otherKill)) cand.add(t);
        }
        if (cand.isEmpty()) {
            msg(p, "바꿀 수 있는 의뢰가 없어요", NamedTextColor.RED);
            return;
        }
        Tpl pick = cand.get(new Random().nextInt(cand.size()));
        s.id = pick.id();
        s.progress = 0;
        pq.rerolled = true;
        dirty = true;
        msg(p, "의뢰를 바꿨어요: " + title(pick), NamedTextColor.YELLOW);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        Player p = e.getEntity().getKiller();
        if (p == null) return;
        if (protection != null && protection.inside(e.getEntity().getLocation().getBlock())) return; // 광장 안은 안 센다
        PlayerQ pq = today(p);
        for (QState s : pq.list) {
            Tpl t = BY_ID.get(s.id);
            if (s.done || t == null || !t.kill() || t.mob() != e.getEntityType() || s.progress >= t.amount()) continue;
            s.progress++;
            dirty = true;
            if (s.progress == t.amount()) {
                p.sendActionBar(Component.text("의뢰 목표 달성! /의뢰 에서 보상을 받으세요", NamedTextColor.GREEN));
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
            } else if (s.progress % 5 == 0) {
                p.sendActionBar(Component.text(t.label() + " 처치 " + s.progress + "/" + t.amount(), NamedTextColor.GRAY));
            }
        }
    }

    // ------------------------------------------------------------ 마을 목표

    private Goal goal() {
        return data.village.goal < GOALS.size() ? GOALS.get(data.village.goal) : null;
    }

    private long target(Goal g, String res) {
        return switch (res) {
            case "money" -> g.money();
            case "log" -> g.logs();
            default -> g.stone();
        };
    }

    private long have(String res) {
        return data.village.total.getOrDefault(res, 0L);
    }

    private long mine(UUID id, String res) {
        return data.village.mine.getOrDefault(id.toString(), Map.of()).getOrDefault(res, 0L);
    }

    private static long cap(long target) {
        return (target * CAP_PERCENT + 99) / 100;
    }

    /** 단위가 다른 자원을 한 줄로 합치지 않고, 가장 부족한 자원 기준으로 보여 준다 (그 자원이 다 차야 완성되므로) */
    private String progressText(Goal g) {
        double worst = Math.min(1.0, Math.min((double) have("money") / g.money(),
                Math.min((double) have("log") / g.logs(), (double) have("stone") / g.stone())));
        return "진행 " + Math.round(worst * 100) + "% (가장 부족한 자원 기준)";
    }

    void openVillage(Player p) {
        VillageHolder h = new VillageHolder();
        Inventory inv = Bukkit.createInventory(h, 27, Component.text("마을 목표", NamedTextColor.GOLD));
        h.inv = inv;
        for (int i = 0; i < 27; i++) inv.setItem(i, pane());
        Goal g = goal();
        if (g == null) {
            inv.setItem(13, icon(Material.NETHER_STAR, "모든 마을 목표를 달성했습니다!", NamedTextColor.GOLD, "다음 목표는 새 업데이트에서 열립니다"));
        } else {
            CustomItems.RecipeInfo info = CustomItems.RECIPES.get(g.recipe());
            inv.setItem(4, icon(Material.BELL, g.name(), NamedTextColor.GOLD,
                    "+완성하면 광장이 발전합니다: " + g.desc(),
                    "완성하면 모두에게 조합법을 엽니다: " + (info == null ? g.recipe() : info.name()),
                    "한 사람이 필요량의 " + CAP_PERCENT + "%까지만 기부할 수 있어요",
                    "의뢰를 하나 완료할 때마다 각 자원이 " + QUEST_PERCENT + "%씩 채워져요 (상한과 별도)",
                    "마감은 이번 주 일요일이지만, 못 채워도 진행은 사라지지 않고 이어집니다"));
            inv.setItem(11, resIcon(p, g, "money", Material.GOLD_INGOT, "돈", "원", "클릭 +1,000원 / Shift +5,000원"));
            inv.setItem(13, resIcon(p, g, "log", Material.OAK_LOG, "원목 (아무 종류)", "개", "클릭 +16개 / Shift +64개"));
            inv.setItem(15, resIcon(p, g, "stone", Material.COBBLESTONE, "돌 (조약돌·돌)", "개", "클릭 +32개 / Shift +128개"));
        }
        inv.setItem(22, icon(Material.ARROW, "의뢰 게시판으로", NamedTextColor.WHITE));
        p.openInventory(inv);
    }

    private ItemStack resIcon(Player p, Goal g, String res, Material m, String label, String unit, String hint) {
        long target = target(g, res), have = have(res), mine = mine(p.getUniqueId(), res), cap = cap(target);
        boolean full = have >= target;
        return icon(m, label + "  " + num(Math.min(have, target)) + " / " + num(target) + unit, full ? NamedTextColor.GREEN : NamedTextColor.YELLOW,
                bar(have, target), "내 기부: " + num(mine) + " / " + num(cap) + unit + " (상한)",
                full ? "+이 자원은 다 모였어요" : (mine >= cap ? "-내 기부 상한에 도달했어요" : "!" + hint));
    }

    private void donate(Player p, String res, boolean big) {
        Goal g = goal();
        if (g == null) return;
        long target = target(g, res), have = have(res), mine = mine(p.getUniqueId(), res);
        long step = switch (res) {
            case "money" -> big ? 5000 : 1000;
            case "log" -> big ? 64 : 16;
            default -> big ? 128 : 32;
        };
        long amount = Math.min(step, Math.min(target - have, cap(target) - mine));
        if (amount <= 0) {
            msg(p, target - have <= 0 ? "이 자원은 이미 다 모였어요" : "내 기부 상한(" + CAP_PERCENT + "%)에 도달했어요", NamedTextColor.YELLOW);
            return;
        }
        List<ItemStack> taken = List.of();
        UUID id = p.getUniqueId();
        if (res.equals("money")) {
            try {
                if (Economy.getMoneyExact(id).compareTo(BigDecimal.valueOf(amount)) < 0) {
                    msg(p, "돈이 모자랍니다", NamedTextColor.RED);
                    return;
                }
                Economy.subtract(id, BigDecimal.valueOf(amount));
            } catch (Exception e) {
                msg(p, "기부에 실패했어요: " + e.getMessage(), NamedTextColor.RED);
                return;
            }
        } else {
            java.util.function.Predicate<ItemStack> match = res.equals("log")
                    ? it -> Tag.LOGS.isTagged(it.getType())
                    : it -> it.getType() == Material.COBBLESTONE || it.getType() == Material.STONE;
            amount = Math.min(amount, count(p, match));
            if (amount <= 0) {
                msg(p, res.equals("log") ? "기부할 원목이 없어요" : "기부할 돌이 없어요", NamedTextColor.RED);
                return;
            }
            taken = take(p, (int) amount, match);
            if (taken == null) {
                msg(p, "기부에 실패했어요. 가방을 다시 확인해 주세요", NamedTextColor.RED);
                return;
            }
        }
        // 상태를 바꾸고 저장까지 성공해야 확정. 저장이 안 되면 돈·물건을 돌려주고 취소한다
        Village v = data.village;
        v.total.merge(res, amount, Long::sum);
        v.mine.computeIfAbsent(id.toString(), k -> new HashMap<>()).merge(res, amount, Long::sum);
        if (!saveNow()) {
            v.total.merge(res, -amount, Long::sum);
            v.mine.get(id.toString()).merge(res, -amount, Long::sum);
            if (res.equals("money")) {
                try {
                    Economy.add(id, BigDecimal.valueOf(amount));
                } catch (Exception e) {
                    plugin.getLogger().severe("기부 롤백 환불 실패 " + p.getName() + " " + amount + ": " + e);
                }
            } else {
                giveBack(p, taken);
            }
            msg(p, "저장에 실패해 기부를 취소하고 돌려드렸어요", NamedTextColor.RED);
            return;
        }
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.8f, 1.2f);
        msg(p, "기부했어요: " + num(amount) + (res.equals("money") ? "원" : "개"), NamedTextColor.GREEN);
        if (have("money") >= g.money() && have("log") >= g.logs() && have("stone") >= g.stone()) complete(g);
    }

    private void complete(Goal g) {
        Village v = data.village;
        for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
            if (op.hasPlayedBefore()) v.pending.computeIfAbsent(op.getUniqueId().toString(), k -> new ArrayList<>()).add(g.recipe());
        }
        v.goal++;
        v.completed++;
        v.total.clear();
        v.mine.clear();
        saveNow();
        Bukkit.broadcast(Component.text("[마을] ", NamedTextColor.GOLD)
                .append(Component.text("'" + g.name() + "' 목표를 모두 함께 달성했습니다!", NamedTextColor.WHITE)));
        for (Player online : Bukkit.getOnlinePlayers()) applyPending(online);
        syncStages(true);
    }

    // ------------------------------------------------------------ 광장 발전

    /** 달성한 목표 수만큼 광장 단계를 맞춘다. 아직 안 지은 단계를 하나씩 (animate 면 연출과 함께) 짓는다 */
    void syncStages(boolean animate) {
        if (plaza == null || plaza.building()) return; // 짓는 중이면 끝난 뒤 콜백이 이어서 맞춘다
        Village v = data.village;
        int target = Math.min(v.goal, PlazaStages.FILES.length);
        if (v.built >= target) return;
        int idx = v.built;
        if (animate) {
            plaza.celebrate(idx, stageTitle(idx), () -> {
                data.village.built = Math.max(data.village.built, idx + 1);
                saveNow();
                syncStages(true);
            });
        } else if (plaza.pasteNow(idx)) {
            v.built = idx + 1;
            saveNow();
            syncStages(false);
        }
    }

    private static String stageTitle(int idx) {
        String n = GOALS.get(idx).name();
        return n.substring(n.indexOf(':') + 1).trim();
    }

    /** 서버를 켤 때: 못 다 지은 단계는 바로 짓고, 다 지은 단계는 빠진 블록·상인을 채운다 */
    void bootStages() {
        if (plaza == null || plaza.building()) return;
        Goal g = goal(); // 자원이 다 찼는데 달성 처리 전에 꺼졌다면 지금 달성
        if (g != null && have("money") >= g.money() && have("log") >= g.logs() && have("stone") >= g.stone()) {
            complete(g);
            return; // complete 가 연출과 함께 짓는다
        }
        syncStages(false);
        int fixed = plaza.repair(data.village.built);
        plugin.getLogger().info("광장 단계 확인: " + (data.village.built + 1) + "단계, 빠진 블록 " + fixed + "개 채움");
    }

    /** 관리: /wh village stage <2~4> — 진행 기록은 바꾸지 않고 그 단계를 연출과 함께 지어 본다 (시험용) */
    boolean previewStage(int stage) {
        if (plaza == null || stage < 2 || stage - 2 >= GOALS.size()) return false;
        return plaza.celebrate(stage - 2, stageTitle(stage - 2), null);
    }

    int repairStages() {
        return plaza == null ? 0 : plaza.repair(data.village.built);
    }

    List<String> stageStatus() {
        return plaza == null ? List.of("광장 단계 기능 꺼짐") : plaza.status(data.village.goal, data.village.built);
    }

    private void applyPending(Player p) {
        List<String> list = data.village.pending.get(p.getUniqueId().toString());
        if (list == null || list.isEmpty()) return;
        for (String rid : new ArrayList<>(list)) {
            NamespacedKey key = new NamespacedKey(plugin, rid);
            CustomItems.RecipeInfo info = CustomItems.RECIPES.get(rid);
            if (plugin.getServer().getRecipe(key) == null || info == null) {
                plugin.getLogger().warning("마을 보상 조합법을 찾을 수 없음: " + rid);
                continue; // 대기 목록에 남겨 두고 나중에 다시 시도
            }
            list.remove(rid);
            if (!Recipes.learned(p, key)) Recipes.learn(p, key);
            p.showTitle(Title.title(Component.text("마을 목표 달성!", NamedTextColor.GOLD),
                    Component.text("새 조합법: " + info.name(), NamedTextColor.YELLOW)));
            msg(p, "마을 보상으로 조합법 '" + info.name() + "'을(를) 배웠습니다. 제작대에서 만들 수 있어요", NamedTextColor.GOLD);
        }
        if (list.isEmpty()) data.village.pending.remove(p.getUniqueId().toString());
        saveNow();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) applyPending(p);
        }, 60);
    }

    // ------------------------------------------------------------ 클릭

    private static boolean ours(InventoryHolder h) {
        return h instanceof BoardHolder || h instanceof VillageHolder;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        InventoryHolder holder = e.getView().getTopInventory().getHolder();
        if (!ours(holder)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory() || !(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();
        if (holder instanceof BoardHolder) {
            int idx = slot == 10 ? 0 : slot == 12 ? 1 : slot == 14 ? 2 : -1;
            if (idx >= 0) {
                if (e.isRightClick()) reroll(p, idx);
                else claim(p, idx);
                reopen(p, true);
            } else if (slot == 16) {
                reopen(p, false);
            }
        } else if (holder instanceof VillageHolder) {
            switch (slot) {
                case 11 -> { donate(p, "money", e.isShiftClick()); reopen(p, false); }
                case 13 -> { donate(p, "log", e.isShiftClick()); reopen(p, false); }
                case 15 -> { donate(p, "stone", e.isShiftClick()); reopen(p, false); }
                case 22 -> reopen(p, true);
                default -> { }
            }
        }
    }

    /** 클릭 처리가 끝난 다음 틱에 창을 다시 연다 (board=true 면 의뢰 창, false 면 마을 창) */
    private void reopen(Player p, boolean board) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            if (board) openBoard(p);
            else openVillage(p);
        });
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (ours(e.getView().getTopInventory().getHolder())) e.setCancelled(true);
    }

    // ------------------------------------------------------------ 관리자

    void reset(OfflinePlayer target) {
        data.players.remove(target.getUniqueId().toString());
        saveNow();
    }

    /** 목표 진행을 처음부터. 광장에 이미 지어진 단계 기록(built)은 남긴다 (월드의 건물은 그대로이므로) */
    void resetVillage() {
        int built = data.village.built;
        data.village = new Village();
        data.village.built = built;
        saveNow();
    }

    /** 점검: 납품 의뢰마다 개당 구매가·판매가·보상과, 사서 납품했을 때 손익(항상 0 이하여야 함) */
    List<String> rewardTable() {
        List<String> out = new ArrayList<>();
        int bad = 0;
        for (Tpl t : POOL) {
            if (t.kill()) {
                out.add(t.label() + " " + t.amount() + "마리: 보상 " + num(rewardOf(t)) + "원");
                continue;
            }
            long[] pr = shops.priceRange(t.item());
            long reward = rewardOf(t), sellTotal = pr[1] * t.amount(), buyTotal = pr[0] * t.amount();
            String line = t.label() + " " + t.amount() + "개: 판매 " + pr[1] + " / 구매 " + (pr[0] == 0 ? "불가" : pr[0])
                    + " → 보상 " + num(reward) + "원 (팔면 " + num(sellTotal) + "원)";
            if (pr[1] == 0) line += "  [판매가 없어 의뢰에서 제외]";
            else if (pr[0] > 0 && reward > buyTotal) { line += "  §c사서 납품하면 이득!"; bad++; }
            else if (t.raw() != null) {
                long[] rp = shops.priceRange(t.raw());
                if (rp[0] > 0 && reward > rp[0] * (long) t.rawPer() * t.amount()) {
                    line += "  §c재료를 사서 만들어 내면 이득!";
                    bad++;
                }
            }
            out.add(line);
        }
        out.add(bad == 0 ? "§a점검 통과: 사서 납품해서 이득 보는 의뢰가 없습니다" : "§c문제 " + bad + "건");
        return out;
    }

    /** 관리: 지금 목표를 바로 달성시킨다 (조합법 보상·광장 건설까지 실제와 같게) */
    boolean completeNow() {
        Goal g = goal();
        if (g == null) return false;
        complete(g);
        return true;
    }

    /** 관리: 지금 목표의 자원별 진행 */
    String villageLine() {
        Goal g = goal();
        if (g == null) return "모든 목표 달성";
        return g.name() + ": 돈 " + num(have("money")) + "/" + num(g.money()) + ", 원목 " + have("log") + "/" + g.logs()
                + ", 돌 " + have("stone") + "/" + g.stone() + " (" + progressText(g) + ")";
    }

    /** 시험용: 각 자원을 목표보다 1 모자란 상태로 만든다 (작게 기부하면 바로 완성) */
    void almostDone() {
        Goal g = goal();
        if (g == null) return;
        data.village.total.put("money", g.money() - 1);
        data.village.total.put("log", g.logs() - 1);
        data.village.total.put("stone", g.stone() - 1);
        saveNow();
    }

    private static void msg(Player p, String text, NamedTextColor color) {
        p.sendMessage(Component.text("[의뢰] ", NamedTextColor.DARK_GREEN).append(Component.text(text, color)));
    }
}
