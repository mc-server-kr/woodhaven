package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.List;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** 메뉴·숙련도 창이 같이 쓰는 아이콘 도우미. 설명 줄 앞의 "!" 는 노랑, "+" 는 초록, "-" 는 빨강, 없으면 회색 */
final class Gui {

    private Gui() {
    }

    static ItemStack icon(Material m, String name, NamedTextColor color, String... lore) {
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

    /** 리소스팩의 픽셀 아이콘(woodhaven:<modelId>)을 입힌 아이콘. 리소스팩이 없는 클라이언트에는 base 재료 모양으로 보인다 */
    static ItemStack model(Material base, String modelId, String name, NamedTextColor color, String... lore) {
        ItemStack it = icon(base, name, color, lore);
        ItemMeta meta = it.getItemMeta();
        meta.setItemModel(new NamespacedKey("woodhaven", modelId));
        it.setItemMeta(meta);
        return it;
    }

    /**
     * 보이지 않는 클릭 칸용 아이템: 모양이 투명해서(리소스팩 menu_blank) 이미지 메뉴 위에 그려져도 안 보이고,
     * 마우스를 올리면 설명만 나온다. 이 버전은 아이템을 배경 그림 위에 그리기 때문에 꼭 필요하다
     */
    static ItemStack hidden(String name, NamedTextColor color, String... lore) {
        return model(Material.GRAY_STAINED_GLASS_PANE, "menu_blank", name, color, lore);
    }

    /** 이름 없는 칸 채우기 (어두운 단색) */
    static ItemStack pane(Material pane) {
        ItemStack it = new ItemStack(pane);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(" "));
        meta.setHideTooltip(true);
        it.setItemMeta(meta);
        return it;
    }

    static String bar(double have, double target) {
        int filled = target <= 0 ? 10 : (int) Math.min(10, Math.floor(have * 10 / target));
        return "■".repeat(filled) + "□".repeat(10 - filled);
    }
}
