package kr.woodhaven.core;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * 요리 등급(★1~3)과 요리 숙련도.
 * 등급: 아이템 PDC "grade"(2, 3)에 저장한다. ★1은 키를 달지 않아서 예전에 만든 요리와 그대로 합쳐진다.
 *   - 재료에 황금 작물이 들어가면 ★2, 두 개 이상이면 ★3 (작업대 제작. 결과가 미리 보이므로 확률 없음)
 *   - 솥(CookingPot)에서는 거기에 타이밍 성공과 숙련도 확률로 한 단계 더 오를 수 있다
 *   - 효과 지속 시간 x1 / x1.5 / x2, 상점 판매가 x1 / x1.5 / x2.5
 * 숙련도: 요리를 만들 때마다 오른다 (Lv.1~50, 도구가 없어 SkillType 과 따로 저장). 레벨 보상은 solChance/doubleChance/saveChance.
 */
final class Cooking implements Listener {

    static final int MAX_LEVEL = 50;
    private static NamespacedKey GRADE, XP;
    private static final String[] STARS = {"", "", "★★", "★★★"};

    Cooking(WoodhavenPlugin plugin) {
        GRADE = new NamespacedKey(plugin, "grade");
        XP = new NamespacedKey(plugin, "cooking_xp");
    }

    // ------------------------------------------------------------ 등급

    static boolean isDish(String id) {
        if (id == null) return false;
        CustomItems.RecipeInfo info = CustomItems.RECIPES.get(id);
        return (info != null && !info.weapon()) || id.equals("grilled_corn");
    }

    static int gradeOf(ItemStack it) {
        if (it == null || it.isEmpty() || !it.hasItemMeta()) return 1;
        Integer g = it.getItemMeta().getPersistentDataContainer().get(GRADE, PersistentDataType.INTEGER);
        return g == null ? 1 : Math.max(1, Math.min(3, g));
    }

    static double durationMult(int g) {
        return g >= 3 ? 2.0 : g == 2 ? 1.5 : 1.0;
    }

    static double priceMult(ItemStack it) {
        int g = gradeOf(it);
        return g >= 3 ? 2.5 : g == 2 ? 1.5 : 1.0;
    }

    /** 등급을 붙인 복사본 (1이면 그대로) */
    static ItemStack withGrade(ItemStack it, int g) {
        if (g <= 1 || it == null) return it;
        ItemStack out = it.clone();
        ItemMeta meta = out.getItemMeta();
        meta.getPersistentDataContainer().set(GRADE, PersistentDataType.INTEGER, g);
        Component name = meta.displayName() != null ? meta.displayName() : Component.text(out.getType().name());
        meta.displayName(name.append(Component.text(" " + STARS[g], NamedTextColor.YELLOW)).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = meta.lore() == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(meta.lore());
        lore.add(Component.text("요리 등급 " + STARS[g] + " (효과 지속 x" + durationMult(g) + ")", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        out.setItemMeta(meta);
        return out;
    }

    /** 재료 중 황금 작물 개수 */
    static int goldCount(ItemStack[] matrix) {
        int n = 0;
        for (ItemStack it : matrix) {
            String id = CustomItems.idOf(it);
            if (id != null && id.startsWith("gold_")) n++;
        }
        return n;
    }

    static int gradeFromGold(int gold) {
        return gold >= 2 ? 3 : gold == 1 ? 2 : 1;
    }

    // ------------------------------------------------------------ 숙련도

    static double need(int level) {
        return 40 + 3 * Math.pow(level - 1, 1.6);
    }

    static double xp(Player p) {
        return p.getPersistentDataContainer().getOrDefault(XP, PersistentDataType.DOUBLE, 0.0);
    }

    static int levelOf(double xp) {
        int level = 1;
        while (level < MAX_LEVEL && xp >= need(level)) {
            xp -= need(level);
            level++;
        }
        return level;
    }

    static int level(Player p) {
        return levelOf(xp(p));
    }

    static void addXp(Player p, double amount) {
        double before = xp(p);
        int lv0 = levelOf(before);
        p.getPersistentDataContainer().set(XP, PersistentDataType.DOUBLE, before + amount);
        int lv1 = levelOf(before + amount);
        if (lv1 > lv0) {
            p.sendMessage(Component.text("[요리] 요리 숙련도 Lv." + lv1 + " 달성! " + perk(lv1), NamedTextColor.GOLD));
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
        }
    }

    /** 레벨마다 조금씩: 솥에서 등급이 한 단계 더 오를 확률 */
    static double upgradeChance(int level) {
        return level * 0.006;
    }

    /** Lv.20 부터: 한 번에 두 배로 나올 확률 */
    static double doubleChance(int level) {
        return level >= 20 ? level * 0.003 : 0;
    }

    /** Lv.30 부터: 재료를 쓰지 않을 확률 */
    static double saveChance(int level) {
        return level >= 30 ? 0.10 : 0;
    }

    static String perk(int level) {
        if (level == 20) return "(새 기능: 가끔 두 배로 나와요)";
        if (level == 30) return "(새 기능: 가끔 재료를 아껴요)";
        return "(등급이 오를 확률 +" + String.format("%.1f", upgradeChance(level) * 100) + "%)";
    }

    static String summary(Player p) {
        int lv = level(p);
        double x = xp(p);
        double base = 0;
        for (int l = 1; l < lv; l++) base += need(l);
        String next = lv >= MAX_LEVEL ? "만렙" : String.format("%.0f / %.0f", x - base, need(lv));
        return "요리 숙련도 Lv." + lv + " (" + next + ")";
    }

    // ------------------------------------------------------------ 작업대 제작

    /** 작업대에서 만들 때: 황금 작물이 들어간 만큼 등급을 미리 붙인다 (확률 없음, 결과 칸에 보이는 그대로 나온다) */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPrepare(PrepareItemCraftEvent e) {
        ItemStack res = e.getInventory().getResult();
        if (res == null || !isDish(CustomItems.idOf(res))) return;
        int g = gradeFromGold(goldCount(e.getInventory().getMatrix()));
        if (g > 1) e.getInventory().setResult(withGrade(res, g));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        ItemStack cur = e.getCurrentItem();
        if (cur == null || !isDish(CustomItems.idOf(cur))) return;
        // 황금 재료가 든 채 Shift 클릭으로 한꺼번에 만들면 칸마다 재료가 달라져 등급이 어긋난다: 하나씩만
        if (e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY && goldCount(e.getInventory().getMatrix()) > 0) {
            e.setCancelled(true);
            if (e.getWhoClicked() instanceof Player p) {
                p.sendActionBar(Component.text("황금 재료가 든 요리는 Shift 클릭 말고 하나씩 만들어 주세요", NamedTextColor.RED));
            }
            return;
        }
        if (e.getWhoClicked() instanceof Player p) addXp(p, 3);
    }

    static boolean chance(double p) {
        return ThreadLocalRandom.current().nextDouble() < p;
    }
}
