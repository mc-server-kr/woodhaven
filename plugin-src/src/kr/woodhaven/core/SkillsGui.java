package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * 숙련도 창 (/숙련도): 도구마다 한 칸 세로줄.
 * 1줄 레벨·경험치·레벨별 보상 / 2줄 자동 발동 켜기(Lv.30) / 3줄 특화 선택(Lv.40) / 4줄 칭호(Lv.50) / 5줄 도구 이름 색(Lv.50).
 * 메뉴(Shift+F)에는 숙련도 버튼이 없고, 이 창은 /숙련도 로 연다.
 */
final class SkillsGui implements Listener {

    private static final SkillType[] COLUMNS = {null, SkillType.AXE, SkillType.PICKAXE, SkillType.HOE, SkillType.SHOVEL,
            SkillType.FISHING, null, SkillType.COMBAT, SkillType.HUNTING};
    private static final Map<SkillType, Material> TOOL_ICON = new EnumMap<>(SkillType.class);

    static {
        TOOL_ICON.put(SkillType.AXE, Material.IRON_AXE);
        TOOL_ICON.put(SkillType.PICKAXE, Material.IRON_PICKAXE);
        TOOL_ICON.put(SkillType.HOE, Material.IRON_HOE);
        TOOL_ICON.put(SkillType.SHOVEL, Material.IRON_SHOVEL);
        TOOL_ICON.put(SkillType.FISHING, Material.FISHING_ROD);
        TOOL_ICON.put(SkillType.COMBAT, Material.IRON_SWORD);
        TOOL_ICON.put(SkillType.HUNTING, Material.BOW);
    }

    private static final class Holder implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private final WoodhavenPlugin plugin;
    private final SkillManager sm;

    SkillsGui(WoodhavenPlugin plugin, SkillManager sm) {
        this.plugin = plugin;
        this.sm = sm;
    }

    void open(Player p) {
        Holder h = new Holder();
        Inventory inv = Bukkit.createInventory(h, 54, Component.text("숙련도", NamedTextColor.GOLD));
        h.inv = inv;
        for (int i = 0; i < 54; i++) inv.setItem(i, Gui.pane(Material.BLACK_STAINED_GLASS_PANE));
        inv.setItem(4, Gui.icon(Material.BOOK, "숙련도", NamedTextColor.GOLD,
                "도구를 들고 Shift+우클릭으로 스킬을 씁니다",
                "레벨이 오르면 새 기능이 열려요. 쓰기 싫은 기능은 그대로 꺼 둘 수 있습니다",
                "Lv.1~30은 쓰는 기능, Lv.31~50은 특화와 꾸미기예요",
                "전투는 몬스터, 사냥은 동물 사냥과 원거리 명중으로 오릅니다"));
        inv.setItem(8, Gui.icon(Material.BARRIER, "닫기", NamedTextColor.GRAY));
        for (int col = 0; col < 9; col++) {
            SkillType t = COLUMNS[col];
            if (t == null) continue;
            inv.setItem(9 + col, info(p, t));
            if (!t.life()) continue;
            inv.setItem(18 + col, autoIcon(p, t));
            inv.setItem(27 + col, specIcon(p, t));
            inv.setItem(36 + col, titleIcon(p, t));
            inv.setItem(45 + col, colorIcon(p, t));
        }
        p.openInventory(inv);
    }

    // ------------------------------------------------------------ 칸 그리기

    private ItemStack info(Player p, SkillType t) {
        int lv = sm.level(p, t);
        double xp = sm.xp(p, t);
        List<String> lore = new ArrayList<>();
        lore.add(lv >= SkillType.MAX_LEVEL ? "+MAX" : Gui.bar(SkillType.progress(xp), SkillType.need(lv)) + "  "
                + (int) SkillType.progress(xp) + " / " + (int) SkillType.need(lv));
        lore.add("!" + t.skill + ": " + t.describe(lv));
        String spec = sm.spec(p, t);
        if (!spec.isEmpty()) {
            lore.add("특화 적용: 지속 " + sm.durationOf(p, t, lv) + "초, 쿨타임 " + sm.cooldownOf(p, t, lv) / 1000 + "초");
        }
        lore.add("");
        if (t.life()) {
            String[] perks = t.perks();
            for (int i = 0; i < perks.length; i++) {
                int need = i == 0 ? 1 : i * 10;
                lore.add((lv >= need ? "+✔ " : "· ") + perks[i]);
            }
        } else {
            lore.add(t == SkillType.COMBAT ? "커스텀 무기를 들고 Shift+우클릭" : "활·석궁은 Shift+좌클릭, 총은 Shift+F");
            lore.add("만렙(Lv.50): " + t.mastery);
        }
        return Gui.icon(TOOL_ICON.get(t), t.tool + "  Lv." + lv, lv >= SkillType.MAX_LEVEL ? NamedTextColor.GOLD : NamedTextColor.YELLOW,
                lore.toArray(String[]::new));
    }

    private ItemStack autoIcon(Player p, SkillType t) {
        int lv = sm.level(p, t);
        if (!t.autoCapable()) {
            return Gui.icon(Material.GRAY_DYE, "자동 발동 없음", NamedTextColor.GRAY,
                    t.tool + " 스킬은 켜 두면 일정 시간 직접 쓰는 방식이에요");
        }
        if (lv < SkillType.AUTO_LEVEL) {
            return Gui.icon(Material.GRAY_DYE, "자동 발동 (Lv." + SkillType.AUTO_LEVEL + "에 열림)", NamedTextColor.DARK_GRAY,
                    "지금 Lv." + lv);
        }
        boolean on = sm.autoEnabled(p, t);
        return Gui.model(Material.LEVER, on ? "menu_auto_on" : "menu_auto_off", "자동 발동: " + (on ? "켜짐" : "꺼짐"),
                on ? NamedTextColor.GREEN : NamedTextColor.RED,
                "켜면 Shift+우클릭 없이 " + t.skill + "이(가) 항상 발동해요",
                t == SkillType.FISHING ? "" : "웅크리면 한 칸만 캡니다 (건축할 때 편해요)",
                t == SkillType.FISHING ? "" : "추가로 캐는 블록은 내구도가 닳지 않습니다",
                "!클릭: " + (on ? "끄기" : "켜기"));
    }

    private ItemStack specIcon(Player p, SkillType t) {
        int lv = sm.level(p, t);
        if (lv < SkillType.SPEC_LEVEL) {
            return Gui.icon(Material.GRAY_DYE, "특화 (Lv." + SkillType.SPEC_LEVEL + "에 열림)", NamedTextColor.DARK_GRAY, "지금 Lv." + lv);
        }
        String s = sm.spec(p, t);
        String now = s.equals("dur") ? "지속형" : s.equals("cd") ? "신속형" : "선택 안 함";
        return Gui.icon(Material.CLOCK, "특화: " + now, NamedTextColor.AQUA,
                "지속형: 스킬 지속 시간 +50%",
                "신속형: 스킬 쿨타임 -30%",
                "!클릭: 지속형 → 신속형 → 선택 안 함 순서로 바뀝니다");
    }

    private ItemStack titleIcon(Player p, SkillType t) {
        int lv = sm.level(p, t);
        if (lv < SkillType.COSMETIC_LEVEL) {
            return Gui.icon(Material.GRAY_DYE, "칭호 (Lv." + SkillType.COSMETIC_LEVEL + "에 열림)", NamedTextColor.DARK_GRAY, "지금 Lv." + lv);
        }
        boolean wearing = sm.titleTool(p) == t;
        return Gui.icon(Material.NAME_TAG, "칭호 '" + t.tool + " 달인': " + (wearing ? "착용 중" : "미착용"),
                wearing ? NamedTextColor.GOLD : NamedTextColor.YELLOW,
                "접속자 목록(Tab)의 이름 뒤에 붙습니다. 칭호는 하나만 달 수 있어요",
                "!클릭: " + (wearing ? "벗기" : "착용"));
    }

    private ItemStack colorIcon(Player p, SkillType t) {
        int lv = sm.level(p, t);
        if (lv < SkillType.COSMETIC_LEVEL) {
            return Gui.icon(Material.GRAY_DYE, "도구 이름 색 (Lv." + SkillType.COSMETIC_LEVEL + "에 열림)", NamedTextColor.DARK_GRAY, "지금 Lv." + lv);
        }
        return Gui.icon(Material.GLOW_INK_SAC, "도구 이름 색 입히기", NamedTextColor.LIGHT_PURPLE,
                "손에 든 " + t.tool + " 도구의 이름에 색을 입힙니다",
                "누를 때마다 금색 → 하늘색 → 초록 → 보라 → 빨강 → 흰색으로 바뀌어요",
                "!클릭: 손에 " + t.tool + " 도구를 들고 누르세요");
    }

    // ------------------------------------------------------------ 클릭

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory() || !(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot(), row = slot / 9, col = slot % 9;
        if (slot == 8) {
            plugin.getServer().getScheduler().runTask(plugin, () -> p.closeInventory());
            return;
        }
        SkillType t = COLUMNS[col];
        if (t == null || !t.life() || row < 2) return;
        int lv = sm.level(p, t);
        boolean changed = false;
        switch (row) {
            case 2 -> {
                if (!t.autoCapable() || lv < SkillType.AUTO_LEVEL) {
                    msg(p, "Lv." + SkillType.AUTO_LEVEL + " 이상에서 켤 수 있는 기능이에요", NamedTextColor.YELLOW);
                } else {
                    boolean on = !sm.autoEnabled(p, t);
                    sm.setAuto(p, t, on);
                    msg(p, t.tool + " 자동 발동을 " + (on ? "켰어요" : "껐어요"), on ? NamedTextColor.GREEN : NamedTextColor.GRAY);
                    changed = true;
                }
            }
            case 3 -> {
                if (lv < SkillType.SPEC_LEVEL) {
                    msg(p, "Lv." + SkillType.SPEC_LEVEL + " 이상에서 고를 수 있어요", NamedTextColor.YELLOW);
                } else {
                    String next = switch (sm.spec(p, t)) {
                        case "" -> "dur";
                        case "dur" -> "cd";
                        default -> "";
                    };
                    sm.setSpec(p, t, next);
                    msg(p, t.tool + " 특화: " + (next.equals("dur") ? "지속형" : next.equals("cd") ? "신속형" : "선택 안 함"), NamedTextColor.AQUA);
                    changed = true;
                }
            }
            case 4 -> {
                if (lv < SkillType.COSMETIC_LEVEL) {
                    msg(p, "Lv." + SkillType.COSMETIC_LEVEL + " 이상에서 달 수 있어요", NamedTextColor.YELLOW);
                } else {
                    boolean wearing = sm.titleTool(p) == t;
                    sm.setTitleTool(p, wearing ? null : t);
                    msg(p, wearing ? "칭호를 벗었어요" : "칭호 '" + t.tool + " 달인'을 달았어요", NamedTextColor.GOLD);
                    changed = true;
                }
            }
            case 5 -> {
                if (lv < SkillType.COSMETIC_LEVEL) {
                    msg(p, "Lv." + SkillType.COSMETIC_LEVEL + " 이상에서 쓸 수 있어요", NamedTextColor.YELLOW);
                } else {
                    String color = sm.cycleToolColor(p, t);
                    if (color == null) msg(p, "손에 " + t.tool + " 도구를 들고 눌러 주세요", NamedTextColor.RED);
                    else if (color.startsWith("!")) msg(p, color.substring(1), NamedTextColor.RED);
                    else {
                        msg(p, "도구 이름 색: " + color, NamedTextColor.LIGHT_PURPLE);
                        changed = true;
                    }
                }
            }
            default -> { }
        }
        if (changed) {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.3f);
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (p.isOnline()) open(p);
            });
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    private static void msg(Player p, String text, NamedTextColor color) {
        p.sendMessage(Component.text("[숙련도] ", NamedTextColor.GOLD).append(Component.text(text, color)));
    }
}
