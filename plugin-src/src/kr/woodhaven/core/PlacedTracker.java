package kr.woodhaven.core;

import java.util.Arrays;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * 플레이어가 직접 놓은 원목/광석/호박·수박 위치를 청크 PDC에 기록한다.
 * 놓은 블록은 숙련도 경험치를 주지 않고, 나무 쓰러뜨리기/광맥 캐기에도 포함되지 않는다
 * (통나무로 지은 집이 나무와 붙어 있어도 안전).
 */
final class PlacedTracker {

    private final NamespacedKey key;

    PlacedTracker(WoodhavenPlugin plugin) {
        this.key = new NamespacedKey(plugin, "placed");
    }

    static boolean tracked(Material m) {
        return Tag.LOGS.isTagged(m) || SkillManager.isOre(m) || m == Material.PUMPKIN || m == Material.MELON;
    }

    private static int pack(Block b) {
        return ((b.getY() + 2048) << 8) | ((b.getX() & 15) << 4) | (b.getZ() & 15);
    }

    private int[] read(PersistentDataContainer pdc) {
        int[] a = pdc.get(key, PersistentDataType.INTEGER_ARRAY);
        return a == null ? new int[0] : a;
    }

    boolean isPlaced(Block b) {
        int p = pack(b);
        for (int v : read(b.getChunk().getPersistentDataContainer())) {
            if (v == p) return true;
        }
        return false;
    }

    void mark(Block b) {
        PersistentDataContainer pdc = b.getChunk().getPersistentDataContainer();
        int[] a = read(pdc);
        int p = pack(b);
        for (int v : a) {
            if (v == p) return;
        }
        int[] n = Arrays.copyOf(a, a.length + 1);
        n[a.length] = p;
        pdc.set(key, PersistentDataType.INTEGER_ARRAY, n);
    }

    /** 피스톤이 블록들을 밀거나 당기면 '놓은 블록' 표시도 함께 옮긴다 */
    void move(java.util.List<Block> blocks, org.bukkit.block.BlockFace dir) {
        java.util.List<Block> moved = new java.util.ArrayList<>();
        for (Block b : blocks) { // 먼저 모두 지운 뒤 새 위치에 표시 (겹치는 위치 대비)
            if (tracked(b.getType()) && unmark(b)) moved.add(b);
        }
        for (Block b : moved) {
            mark(b.getRelative(dir));
        }
    }

    /** 기록이 있었으면 지우고 true */
    boolean unmark(Block b) {
        PersistentDataContainer pdc = b.getChunk().getPersistentDataContainer();
        int[] a = read(pdc);
        int p = pack(b);
        for (int i = 0; i < a.length; i++) {
            if (a[i] == p) {
                int[] n = new int[a.length - 1];
                System.arraycopy(a, 0, n, 0, i);
                System.arraycopy(a, i + 1, n, i, a.length - i - 1);
                pdc.set(key, PersistentDataType.INTEGER_ARRAY, n);
                return true;
            }
        }
        return false;
    }
}
