package kr.woodhaven.core;

import java.util.Set;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;

/**
 * 땅에 떨어진 아이템 정기 청소 (렉 방지). 모든 월드(오버월드·네더·엔드)에서 interval 초마다 지우고,
 * 지우기 전 10·5·4·3·2·1초에 채팅으로 알린다. 수명이 무한인 아이템(장식용)은 남긴다.
 */
final class ItemCleaner {

    private static final Set<Integer> WARN_AT = Set.of(10, 5, 4, 3, 2, 1);

    private final WoodhavenPlugin plugin;
    private final int interval;
    private int left;

    ItemCleaner(WoodhavenPlugin plugin, int intervalSec) {
        this.plugin = plugin;
        this.interval = Math.max(15, intervalSec);
        this.left = this.interval;
    }

    void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20, 20);
    }

    private void tick() {
        left--;
        if (WARN_AT.contains(left)) {
            broadcast(Component.text("[청소] ", NamedTextColor.GOLD)
                    .append(Component.text(left + "초 뒤 땅에 떨어진 아이템이 사라집니다", NamedTextColor.YELLOW)),
                    left <= 3 ? Sound.BLOCK_NOTE_BLOCK_HAT : null);
        }
        if (left > 0) return;
        left = interval;
        int removed = 0;
        for (World w : plugin.getServer().getWorlds()) {
            for (Item it : w.getEntitiesByClass(Item.class)) {
                if (it.isUnlimitedLifetime()) continue;
                it.remove();
                removed++;
            }
        }
        broadcast(Component.text("[청소] ", NamedTextColor.GOLD)
                .append(Component.text("떨어진 아이템 " + removed + "개를 치웠습니다", NamedTextColor.GRAY)), null);
    }

    private void broadcast(Component msg, Sound sound) {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            p.sendMessage(msg);
            if (sound != null) p.playSound(p.getLocation(), sound, 0.6f, 1.2f);
        }
    }
}
