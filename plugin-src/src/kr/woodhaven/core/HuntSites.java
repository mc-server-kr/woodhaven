package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;

import net.kyori.adventure.text.Component;

/**
 * 수렵의 섬 탐험 장소: 초원(연못·시내·숨겨진 샘·목동 쉼터·전망대), 참나무 숲(버려진 오두막·진흙 웅덩이·뿌리 공터·뿌리 동굴),
 * 잿빛 산림(감시탑 폐허·늑대 굴·광물 동굴), 바다(난파선·해저 동굴·상어 선착장). 그리고 스폰 후보·광맥 후보 좌표를 hunt.yml 에 적는다.
 */
final class HuntSites {

    private HuntSites() {}

    private static final List<Map<String, Object>> SITES = new ArrayList<>();
    private static final List<int[]> ORES = new ArrayList<>();

    // ------------------------------------------------------------------ 기본 도구

    static void put(World w, int x, int y, int z, String data) {
        w.getBlockAt(x, y, z).setBlockData(Bukkit.createBlockData(data), false);
    }

    static void air(World w, int x, int y0, int y1, int z) {
        for (int y = y0; y <= y1; y++) {
            Block b = w.getBlockAt(x, y, z);
            if (!b.isEmpty()) b.setType(Material.AIR, false);
        }
    }

    static int g(int x, int z) {
        return HuntGen.heightAt(x, z);
    }

    static void site(String name, String kind, int x, int y, int z) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("kind", kind);
        m.put("x", x);
        m.put("y", y);
        m.put("z", z);
        SITES.add(m);
    }

    static void ore(World w, int x, int y, int z) {
        put(w, x, y, z, "minecraft:amethyst_cluster[facing=up]");
        ORES.add(new int[] {x, y, z});
    }

    static void sign(World w, int x, int y, int z, String data, String... lines) {
        put(w, x, y, z, data);
        if (w.getBlockAt(x, y, z).getState() instanceof Sign sg) {
            var side = sg.getSide(Side.FRONT);
            for (int i = 0; i < lines.length && i < 4; i++) side.line(i, Component.text(lines[i]));
            sg.update(true, false);
        }
    }

    static double h01(int x, int z, int s) {
        return HuntGen.hash(x, z, s);
    }

    // ------------------------------------------------------------------ 물

    /** 연못: 둘레 가장 낮은 땅 바로 아래까지 물을 채운다 */
    static void pond(World w, int cx, int cz, int r, int depth) {
        int low = 999;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++)
            if (dx * dx + dz * dz <= r * r) low = Math.min(low, g(cx + dx, cz + dz));
        int level = low - 1;
        for (int dx = -r - 1; dx <= r + 1; dx++) for (int dz = -r - 1; dz <= r + 1; dz++) {
            int d2 = dx * dx + dz * dz;
            int x = cx + dx, z = cz + dz, h = g(x, z);
            if (d2 <= r * r) {
                air(w, x, level + 1, h + 6, z);
                for (int y = level; y > level - depth; y--) put(w, x, y, z, "minecraft:water[level=0]");
                put(w, x, level - depth, z, d2 > (r - 1) * (r - 1) ? "minecraft:sand" : "minecraft:clay");
            } else if (d2 <= (r + 1) * (r + 1) && h <= level + 1) {
                put(w, x, h, z, "minecraft:sand");
            }
        }
    }

    /** 시내: 폭 3, 땅 한 칸 아래에 물 */
    static void stream(World w, int x1, int z1, int x2, int z2) {
        int n = (int) Math.max(Math.abs(x2 - x1), Math.abs(z2 - z1));
        for (int i = 0; i <= n; i++) {
            int cx = x1 + (x2 - x1) * i / n, cz = z1 + (z2 - z1) * i / n;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                int x = cx + dx, z = cz + dz, h = g(x, z);
                air(w, x, h, h + 4, z);
                put(w, x, h - 1, z, "minecraft:water[level=0]");
                put(w, x, h - 2, z, "minecraft:sand");
            }
        }
    }

    // ------------------------------------------------------------------ 건물과 장식

    static void hut(World w, int cx, int cz, boolean ruin) {
        int y = g(cx, cz);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            air(w, cx + dx, y + 1, y + 7, cz + dz);
            put(w, cx + dx, y, cz + dz, ruin ? "minecraft:mossy_cobblestone" : "minecraft:spruce_planks");
        }
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            boolean edge = Math.abs(dx) == 3 || Math.abs(dz) == 3;
            boolean corner = Math.abs(dx) == 3 && Math.abs(dz) == 3;
            if (!edge) continue;
            for (int k = 1; k <= 3; k++) {
                if (ruin && h01(cx + dx, cz + dz + k, 21) < 0.35) continue;
                boolean door = dz == 3 && dx == 0 && k <= 2;
                if (door) continue;
                put(w, cx + dx, y + k, cz + dz, corner ? "minecraft:spruce_log[axis=y]"
                        : (k == 2 && !ruin && (dx == -3 || dx == 3)) ? "minecraft:glass_pane" : ruin && k == 1 ? "minecraft:mossy_stone_bricks" : "minecraft:spruce_planks");
            }
        }
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            if (ruin && h01(cx + dx, cz + dz, 22) < 0.45) continue;
            if (Math.abs(dz) == 4 || Math.abs(dx) == 4 || (Math.abs(dz) <= 3 && Math.abs(dx) <= 3))
                put(w, cx + dx, y + 4, cz + dz, "minecraft:spruce_slab[type=bottom]");
        }
        put(w, cx - 2, y + 1, cz - 2, "minecraft:barrel[facing=up]");
        put(w, cx + 2, y + 1, cz - 2, "minecraft:hay_block");
        put(w, cx, y + 1, cz, ruin ? "minecraft:cobweb" : "minecraft:campfire[lit=true]");
        if (ruin) put(w, cx + 1, y + 1, cz - 2, "minecraft:cobweb");
    }

    private static void mud(World w, int cx, int cz) {
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            double d = Math.sqrt(dx * dx + dz * dz) + (h01(cx + dx, cz + dz, 23) - 0.5) * 1.5;
            if (d > 4) continue;
            int x = cx + dx, z = cz + dz, h = g(x, z);
            air(w, x, h + 1, h + 4, z);
            put(w, x, h, z, "minecraft:mud");
            if (d < 2.5) put(w, x, h - 1, z, "minecraft:mud");
            else if (h01(x, z, 24) < 0.3) put(w, x, h + 1, z, "minecraft:brown_mushroom");
        }
    }

    private static void fallenLog(World w, int x, int z, boolean alongX) {
        for (int i = 0; i < 6; i++) {
            int px = alongX ? x + i : x, pz = alongX ? z : z + i;
            int h = g(px, pz);
            put(w, px, h + 1, pz, "minecraft:oak_log[axis=" + (alongX ? "x" : "z") + "]");
        }
    }

    private static void mossPile(World w, int cx, int cz) {
        for (int i = 0; i < 9; i++) {
            int bx = cx + (int) ((h01(cx, cz + i, 25) - 0.5) * 8), bz = cz + (int) ((h01(cx + i, cz, 26) - 0.5) * 8);
            int r = 1 + (int) (h01(bx, bz, 27) * 2);
            int y = g(bx, bz);
            for (int dx = -r; dx <= r; dx++) for (int dy = 0; dy <= r; dy++) for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dy * dy + dz * dz > r * r + 1) continue;
                put(w, bx + dx, y + 1 + dy, bz + dz, h01(bx + dx, bz + dz + dy, 28) < 0.55 ? "minecraft:mossy_cobblestone" : "minecraft:cobblestone");
            }
        }
    }

    /** 큰 나무 뿌리 공터 */
    private static void giantTree(World w, int cx, int cz) {
        int y = g(cx, cz);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            for (int i = 1; i <= 22; i++) put(w, cx + dx, y + i, cz + dz, "minecraft:dark_oak_log[axis=y]");
        for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) for (int dy = 0; dy <= 4; dy++) {
            double d = Math.sqrt(dx * dx + dz * dz + (dy - 1.5) * (dy - 1.5) * 2);
            if (d > 7 - dy * 0.4 || h01(cx + dx, cz + dz + dy, 29) < 0.12) continue;
            Block b = w.getBlockAt(cx + dx, y + 18 + dy, cz + dz);
            if (b.isEmpty()) b.setBlockData(Bukkit.createBlockData("minecraft:dark_oak_leaves[persistent=true]"), false);
        }
        for (int[] dir : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            for (int i = 2; i <= 6; i++) {
                int rx = cx + dir[0] * i, rz = cz + dir[1] * i;
                int h = g(rx, rz);
                put(w, rx, h + 1, rz, "minecraft:dark_oak_log[axis=" + (dir[0] != 0 ? "x" : "z") + "]");
                if (i <= 4) put(w, rx, h + 2, rz, "minecraft:dark_oak_log[axis=" + (dir[0] != 0 ? "x" : "z") + "]");
            }
        }
    }

    private static void tower(World w, int cx, int cz) {
        int y = g(cx, cz);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            air(w, cx + dx, y + 1, y + 16, cz + dz);
            put(w, cx + dx, y, cz + dz, "minecraft:stone_bricks");
        }
        for (int k = 1; k <= 13; k++) {
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
                if (Math.abs(dx) != 3 && Math.abs(dz) != 3) continue;
                boolean door = dz == 3 && dx == 0 && k <= 2;
                if (door) continue;
                double hole = h01(cx + dx, cz + dz + k, 30);
                if (k >= 9 && hole < (k - 8) * 0.14) continue;
                if (hole < 0.06) continue;
                put(w, cx + dx, y + k, cz + dz, hole < 0.4 ? "minecraft:mossy_stone_bricks" : hole < 0.5 ? "minecraft:cracked_stone_bricks" : "minecraft:stone_bricks");
            }
            if (k == 7) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
                if (h01(cx + dx, cz + dz, 31) > 0.2) put(w, cx + dx, y + 7, cz + dz, "minecraft:spruce_planks");
        }
        for (int k = 1; k <= 7; k++) put(w, cx - 2, y + k, cz - 3 + 1, "minecraft:ladder[facing=south]");
        put(w, cx, y + 1, cz + 1, "minecraft:cobweb");
        put(w, cx - 2, y + 8, cz - 2, "minecraft:lantern[hanging=false]");
    }

    static void lookout(World w, int cx, int cz) {
        int best = -1, bx = cx, bz = cz;
        for (int dx = -24; dx <= 24; dx += 3) for (int dz = -24; dz <= 24; dz += 3) {
            int h = g(cx + dx, cz + dz);
            if (h > best) { best = h; bx = cx + dx; bz = cz + dz; }
        }
        int y = best;
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            air(w, bx + dx, y + 1, y + 8, bz + dz);
            put(w, bx + dx, y, bz + dz, "minecraft:spruce_planks");
            if (Math.abs(dx) == 3 || Math.abs(dz) == 3) put(w, bx + dx, y + 1, bz + dz, "minecraft:spruce_fence");
        }
        for (int dx : new int[] {-3, 3}) for (int dz : new int[] {-3, 3}) put(w, bx + dx, y + 2, bz + dz, "minecraft:lantern[hanging=false]");
        for (int k = 1; k <= 5; k++) put(w, bx, y + k, bz, "minecraft:spruce_fence");
        put(w, bx + 1, y + 5, bz, "minecraft:red_wool");
        put(w, bx + 2, y + 5, bz, "minecraft:red_wool");
        site("meadow_lookout", "lookout", bx, y + 1, bz);
    }

    private static void grotto(World w, int cx, int cz) {
        pond(w, cx, cz, 4, 3);
        int y = g(cx, cz);
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6;
            int x = cx + (int) Math.round(6 * Math.cos(a)), z = cz + (int) Math.round(6 * Math.sin(a));
            int h = g(x, z);
            put(w, x, h, z, "minecraft:moss_block");
            put(w, x, h + 1, z, i % 3 == 0 ? "minecraft:flowering_azalea" : "minecraft:moss_carpet");
            if (i % 4 == 0) { put(w, x, h + 1, z, "minecraft:mossy_cobblestone"); put(w, x, h + 2, z, "minecraft:mossy_cobblestone"); }
        }
        put(w, cx, y, cz, "minecraft:water[level=0]");
    }

    // ------------------------------------------------------------------ 굴 (지표에서 내려가는 계단 + 방 + 옆길)

    private static void descent(World w, int sx, int sz, int dx, int dz, String name, boolean withOre, boolean bones) {
        int y0 = g(sx, sz);
        int px = -dz, pz = dx; // 옆 방향
        String face = dx > 0 ? "east" : dx < 0 ? "west" : dz > 0 ? "south" : "north";
        // 입구 아치
        for (int off = -2; off <= 2; off++) for (int k = 0; k <= 4; k++) {
            boolean frame = Math.abs(off) == 2 || k == 4;
            if (frame) put(w, sx + px * off, y0 + k, sz + pz * off, "minecraft:stone_bricks");
        }
        // 내려가는 계단 12칸, 폭 3, 높이 4
        for (int i = 0; i < 12; i++) {
            int cx = sx + dx * i, cz = sz + dz * i, y = y0 - i;
            for (int off = -1; off <= 1; off++) {
                int x = cx + px * off, z = cz + pz * off;
                air(w, x, y + 1, y + 4, z);
                put(w, x, y, z, "minecraft:cobblestone_stairs[facing=" + face + ",half=bottom]");
            }
            if (i % 4 == 2) {
                put(w, cx + px * 2, y + 2, cz + pz * 2, "minecraft:lantern[hanging=false]");
                put(w, cx + px * 2, y + 1, cz + pz * 2, "minecraft:stone_bricks");
            }
        }
        // 방 11 x 11 x 5
        int rx = sx + dx * 18, rz = sz + dz * 18, ry = y0 - 12;
        for (int a = -5; a <= 5; a++) for (int b = -5; b <= 5; b++) {
            int x = rx + dx * a + px * b, z = rz + dz * a + pz * b;
            if (Math.abs(a) + Math.abs(b) > 8) continue;
            air(w, x, ry + 1, ry + 5, z);
            put(w, x, ry, z, h01(x, z, 32) < 0.3 ? "minecraft:mossy_cobblestone" : "minecraft:stone");
        }
        // 입구 방향 통로가 방과 만나도록 계단 끝과 방 사이를 잇는다
        for (int i = 12; i < 14; i++) for (int off = -1; off <= 1; off++) {
            int x = sx + dx * i + px * off, z = sz + dz * i + pz * off;
            air(w, x, ry + 1, ry + 4, z);
            put(w, x, ry, z, "minecraft:stone");
        }
        for (int a = 12; a < 14; a++) {
            for (int off = -1; off <= 1; off++) {
                int x = sx + dx * a + px * off, z = sz + dz * a + pz * off;
                air(w, x, ry + 1, ry + 4, z);
                put(w, x, ry, z, "minecraft:stone");
            }
        }
        put(w, rx, ry + 1, rz, bones ? "minecraft:hay_block" : "minecraft:campfire[lit=false]");
        if (bones) { put(w, rx + dx * 2, ry + 1, rz + dz * 2, "minecraft:bone_block[axis=y]"); put(w, rx - px * 2, ry + 1, rz - pz * 2, "minecraft:bone_block[axis=x]"); }
        put(w, rx + px * 4, ry + 4, rz + pz * 4, "minecraft:lantern[hanging=true]");
        // 옆길 8칸
        for (int i = 1; i <= 8; i++) for (int off = -1; off <= 1; off++) {
            int x = rx + px * (4 + i), z = rz + pz * (4 + i);
            int xx = x + dx * off, zz = z + dz * off;
            air(w, xx, ry + 1, ry + 3, zz);
            put(w, xx, ry, zz, "minecraft:stone");
        }
        if (withOre) ore(w, rx + px * 12, ry + 1, rz + pz * 12);
        if (withOre) put(w, rx + px * 12, ry + 2, rz + pz * 12, "minecraft:amethyst_block");
        site(name, bones ? "wolf_den" : "cave", sx, y0 + 1, sz);
    }

    // ------------------------------------------------------------------ 바다

    private static int seabed(int x, int z) {
        return g(x, z);
    }

    private static void wreck(World w, int cx, int cz, int len, boolean big) {
        int y = seabed(cx, cz);
        for (int dx = -len; dx <= len; dx++) {
            int hw = Math.abs(dx) > len - 2 ? 1 : (big ? 3 : 2);
            for (int dz = -hw; dz <= hw; dz++) {
                int x = cx + dx, z = cz + dz;
                int yy = seabed(x, z) + 1;
                double r = h01(x, z, 33);
                if (r < 0.22) continue;
                put(w, x, yy, z, "minecraft:dark_oak_planks");
                if (Math.abs(dz) == hw && r > 0.35) put(w, x, yy + 1, z, "minecraft:dark_oak_planks");
                if (Math.abs(dz) == hw && r > 0.6) put(w, x, yy + 2, z, "minecraft:spruce_fence");
            }
        }
        int my = seabed(cx + 1, cz) + 2;
        for (int k = 0; k < (big ? 11 : 5); k++) put(w, cx + 1, my + k, cz, "minecraft:spruce_log[axis=y]");
        if (big) for (int k = 0; k < 7; k++) put(w, cx + 2 + k, my + 7, cz, "minecraft:spruce_log[axis=x]");
        put(w, cx - 2, seabed(cx - 2, cz) + 2, cz, "minecraft:barrel[facing=up]");
        put(w, cx + 3, seabed(cx + 3, cz) + 2, cz + 1, "minecraft:tube_coral_block");
    }

    /** 해저 바위 아치: 양쪽이 뚫린 동굴 (한쪽이 막히지 않아 상어가 돌아 나갈 수 있다) */
    private static void seaCave(World w, int cx, int cz) {
        int base = seabed(cx, cz);
        BlockMix mix = new BlockMix();
        for (int dx = -16; dx <= 16; dx++) for (int dz = -9; dz <= 9; dz++) {
            double d = Math.sqrt((dx / 16.0) * (dx / 16.0) + (dz / 9.0) * (dz / 9.0));
            if (d > 1) continue;
            int top = base + 3 + (int) ((1 - d) * 16);
            for (int y = seabed(cx + dx, cz + dz) + 1; y <= top; y++) {
                // 터널: 가운데 폭 9, 높이 8 (바닥에서 1~8)
                boolean tunnel = Math.abs(dz) <= 4 && y <= base + 8 && y >= base + 1;
                if (tunnel) put(w, cx + dx, y, cz + dz, "minecraft:water[level=0]");
                else put(w, cx + dx, y, cz + dz, mix.pick(cx + dx, y, cz + dz));
            }
        }
        // 바닥 평탄 + 빛
        for (int dx = -16; dx <= 16; dx++) for (int dz = -4; dz <= 4; dz++) put(w, cx + dx, base, cz + dz, "minecraft:gravel");
        for (int i = -12; i <= 12; i += 8) put(w, cx + i, base + 8, cz + 4, "minecraft:sea_lantern");
        ore(w, cx, base + 1, cz + 4);
        site("sea_cave", "sea_cave", cx, base + 4, cz);
    }

    private static final class BlockMix {
        String pick(int x, int y, int z) {
            double r = HuntGen.hash(x + y * 3, z, 34);
            return r < 0.5 ? "minecraft:stone" : r < 0.7 ? "minecraft:andesite" : r < 0.85 ? "minecraft:tuff" : r < 0.93 ? "minecraft:mossy_cobblestone" : "minecraft:tube_coral_block";
        }
    }

    private static void sharkDock(World w, int fromX, int z) {
        int wx = fromX;
        while (g(wx, z) >= HuntGen.SEA - 1 && wx < fromX + 200) wx++;
        for (int x = wx - 6; x <= wx + 16; x++) for (int dz = -1; dz <= 1; dz++) {
            air(w, x, 65, 69, z + dz);
            put(w, x, 64, z + dz, "minecraft:spruce_planks");
            if (x % 4 == 0 && Math.abs(dz) == 1) {
                int y = 63;
                while (y > 20 && !w.getBlockAt(x, y, z + dz).getType().isSolid()) { put(w, x, y, z + dz, "minecraft:stripped_spruce_log[axis=y]"); y--; }
                put(w, x, 65, z + dz, "minecraft:spruce_fence");
                put(w, x, 66, z + dz, "minecraft:lantern[hanging=false]");
            }
        }
        sign(w, wx + 2, 65, z, "minecraft:spruce_sign[rotation=4]", "푸른 이빨 해역", "배를 타고 나가면", "상어가 삽니다", "");
        for (var e : w.getNearbyEntities(new Location(w, wx + 10.5, 63, z), 12, 6, 12)) if (e.getType() == EntityType.OAK_BOAT) e.remove();
        for (int i = 0; i < 2; i++) {
            Location l = new Location(w, wx + 10.5, 63.2, z - 2.5 + i * 5, 90f, 0f);
            w.spawnEntity(l, EntityType.OAK_BOAT);
        }
        site("shark_dock", "dock", wx, 65, z);
    }

    // ------------------------------------------------------------------ 전체

    /** 한 틱에 한 단계씩 실행해서 서버 감시(워치독)에 걸리지 않게 한다 */
    static void buildAsync(WoodhavenPlugin plugin, World w, YamlConfiguration cfg, java.util.function.Consumer<String> done) {
        SITES.clear();
        ORES.clear();
        List<Runnable> steps = new ArrayList<>();
        steps.addAll(HuntMeadow.steps(w));
        steps.add(() -> {
        });
        steps.add(() -> {
            grotto(w, -380, 40);
            site("hidden_spring", "rare_spot", -380, g(-380, 40) + 1, 40);
            descent(w, -345, 15, 0, 1, "meadow_cave", true, false);
        });
        steps.add(() -> {
            hut(w, 55, 70, true);
            site("hunter_cabin_ruin", "hut", 55, g(55, 70) + 1, 70);
            for (int[] m : new int[][] {{-20, 90}, {60, -10}, {100, 110}}) { mud(w, m[0], m[1]); site("mud_pit", "mud", m[0], g(m[0], m[1]) + 1, m[1]); }
            giantTree(w, 10, 30);
            site("root_clearing", "rare_spot", 10, g(10, 30) + 1, 36);
            fallenLog(w, 64, 80, true);
            fallenLog(w, -25, 98, false);
            fallenLog(w, 95, 100, true);
            mossPile(w, -30, -90);
            site("moss_pile", "ruin", -30, g(-30, -90) + 1, -90);
        });
        steps.add(() -> {
            descent(w, -70, 60, 1, 0, "root_cave_1", true, false);
            descent(w, 90, -70, 0, -1, "root_cave_2", true, false);
        });
        steps.add(() -> {
            tower(w, -300, -200);
            site("watchtower_ruin", "ruin", -300, g(-300, -200) + 1, -200);
            descent(w, -380, -300, 1, 0, "wolf_den_1", true, true);
        });
        steps.add(() -> {
            descent(w, -210, -330, -1, 0, "wolf_den_2", true, true);
            descent(w, -330, -130, 0, 1, "wolf_den_3", true, true);
            descent(w, -250, -270, 0, -1, "mine_cave", true, false);
        });
        steps.add(() -> {
            for (int[] c : new int[][] {{255, -330}, {185, -300}, {290, -300}}) {
                int h = g(c[0], c[1]);
                ore(w, c[0], h + 1, c[1]);
                site("cliff_ore", "ore", c[0], h + 1, c[1]);
            }
        });
        steps.add(() -> {
            int[] wr = findDeep(250, 150, 22);
            wreck(w, wr[0], wr[1], 8, true);
            site("big_wreck", "wreck", wr[0], seabed(wr[0], wr[1]) + 2, wr[1]);
        });
        steps.add(() -> {
            int[] w2 = findDeep(250, -20, 18);
            wreck(w, w2[0], w2[1], 4, false);
            site("small_wreck_1", "wreck", w2[0], seabed(w2[0], w2[1]) + 2, w2[1]);
            int[] w3 = findDeep(80, 390, 18);
            wreck(w, w3[0], w3[1], 4, false);
            site("small_wreck_2", "wreck", w3[0], seabed(w3[0], w3[1]) + 2, w3[1]);
        });
        steps.add(() -> {
            int[] c1 = findDeep(330, 250, 24);
            seaCave(w, c1[0], c1[1]);
        });
        steps.add(() -> {
            int[] c2 = findDeep(-40, 410, 24);
            seaCave(w, c2[0], c2[1]);
        });
        steps.add(() -> sharkDock(w, 140, 90));
        steps.add(() -> {
            cfg.set("sites", SITES);
            List<List<Integer>> ol = new ArrayList<>();
            for (int[] o : ORES) ol.add(List.of(o[0], o[1], o[2]));
            cfg.set("ore_candidates", ol);
            spawns(w, cfg);
        });
        runSteps(plugin, steps, 0, () -> done.accept("탐험 장소 " + SITES.size() + "곳, 광맥 후보 " + ORES.size() + "곳, 스폰 후보를 hunt.yml 에 적었습니다"));
    }

    private static void runSteps(WoodhavenPlugin plugin, List<Runnable> steps, int i, Runnable done) {
        if (i >= steps.size()) { done.run(); return; }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            try {
                steps.get(i).run();
            } catch (Exception ex) {
                plugin.getLogger().warning("수렵 장소 단계 " + i + " 실패: " + ex);
            }
            runSteps(plugin, steps, i + 1, done);
        }, 20L);
    }

    private static int[] findDeep(int x, int z, int minDepth) {
        for (int r = 0; r <= 200; r += 8) {
            for (int dx = -r; dx <= r; dx += 8) for (int dz = -r; dz <= r; dz += 8) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                int px = x + dx, pz = z + dz;
                if (Math.abs(px) > 470 || Math.abs(pz) > 470) continue;
                boolean ok = true;
                for (int a = -16; a <= 16 && ok; a += 8) for (int b = -9; b <= 9 && ok; b += 9) {
                    int h = g(px + a, pz + b);
                    if (HuntGen.SEA - 1 - h < minDepth || h < 20) ok = false;
                }
                if (ok) return new int[] {px, pz};
            }
        }
        return new int[] {x, z};
    }

    // ------------------------------------------------------------------ 스폰 후보

    private static void spawns(World w, YamlConfiguration cfg) {
        Map<String, Object> all = new LinkedHashMap<>();
        all.put("deer", landSpawns("meadow", new int[][] {{-330, 150}, {-260, 110}, {-370, 70}, {-250, 15}, {-330, -20}, {-200, 175}}, 4, 10));
        all.put("boar", landSpawns("forest", new int[][] {{-60, 50}, {30, -60}, {100, 20}, {-20, 130}, {60, 100}}, 3, 8));
        all.put("wolf", landSpawns("grey", new int[][] {{-380, -300}, {-210, -330}, {-330, -130}, {-250, -230}}, 4, 8));
        all.put("eagle", eagleSpawns());
        all.put("shark", waterSpawns());
        cfg.set("spawns", all);
    }

    private static List<Map<String, Object>> landSpawns(String habitat, int[][] centers, int per, int cap) {
        List<Map<String, Object>> out = new ArrayList<>();
        int n = 0;
        for (int[] c : centers) {
            n++;
            int got = 0;
            for (int i = 0; i < 40 && got < per; i++) {
                int x = c[0] + (int) ((h01(c[0] + i, c[1], 50) - 0.5) * 30), z = c[1] + (int) ((h01(c[0], c[1] + i, 51) - 0.5) * 30);
                HuntGen.Terr t = HuntGen.terrain(x, z);
                int h = t.h();
                int slope = Math.max(Math.abs(h - g(x + 2, z)), Math.abs(h - g(x, z + 2)));
                if (h < HuntGen.SEA + 3 || slope > 2 || t.pad() || HuntGen.pathDist(x, z) < 8) continue;
                boolean blocked = false;
                for (int[] k : HuntGen.KEEP) if (Math.abs(x - k[0]) <= k[2] && Math.abs(z - k[1]) <= k[2]) blocked = true;
                if (blocked && !habitat.equals("grey")) continue;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("habitat", habitat + "_" + n);
                m.put("x", x);
                m.put("y", h + 1);
                m.put("z", z);
                m.put("mode", "ground");
                m.put("range", 24);
                m.put("respawn_seconds", 300);
                m.put("rare_allowed", got == 0);
                out.add(m);
                got++;
            }
        }
        return out;
    }

    private static List<Map<String, Object>> eagleSpawns() {
        List<Map<String, Object>> out = new ArrayList<>();
        int[][] pts = {{153, -335}, {232, -373}, {204, -320}, {270, -250}, {255, -395}};
        int n = 0;
        for (int[] c : pts) {
            n++;
            for (int i = 0; i < 2; i++) {
                int x = c[0] + i * 4, z = c[1] + i * 3;
                int h = g(x, z);
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("habitat", "cliff_" + n);
                m.put("x", x);
                m.put("y", h + 1);
                m.put("z", z);
                m.put("mode", "perch");
                m.put("range", 30);
                m.put("respawn_seconds", 420);
                m.put("rare_allowed", i == 0);
                out.add(m);
            }
        }
        return out;
    }

    private static List<Map<String, Object>> waterSpawns() {
        List<Map<String, Object>> out = new ArrayList<>();
        int[][] zones = {{240, 60}, {250, 260}, {60, 380}, {-90, 395}};
        int n = 0;
        for (int[] z0 : zones) {
            n++;
            int got = 0;
            for (int i = 0; i < 80 && got < 5; i++) {
                int x = z0[0] + (int) ((h01(z0[0] + i, z0[1], 52) - 0.5) * 120), z = z0[1] + (int) ((h01(z0[0], z0[1] + i, 53) - 0.5) * 120);
                if (Math.abs(x) > 470 || Math.abs(z) > 470) continue;
                int h = g(x, z);
                int depth = HuntGen.SEA - 1 - h;
                if (depth < 12 || depth > 45) continue;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("habitat", "sea_" + n);
                m.put("x", x);
                m.put("y", h + Math.max(4, depth / 2));
                m.put("z", z);
                m.put("mode", "water");
                m.put("range", 40);
                m.put("respawn_seconds", 360);
                m.put("rare_allowed", got == 0);
                m.put("depth", depth);
                out.add(m);
                got++;
            }
        }
        return out;
    }
}
