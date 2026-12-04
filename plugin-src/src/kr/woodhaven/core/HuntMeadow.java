package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import static kr.woodhaven.core.HuntSites.air;
import static kr.woodhaven.core.HuntSites.g;
import static kr.woodhaven.core.HuntSites.h01;
import static kr.woodhaven.core.HuntSites.put;
import static kr.woodhaven.core.HuntSites.site;

/**
 * 바람 초원(사슴 서식지): 입구 아치, 바위 위에서 떨어지는 폭포와 연못, 시내와 나무다리, 연꽃 연못과 선착장,
 * 목장 울타리와 목동 쉼터, 건초 더미, 참나무 무리, 갈림길 이정표, 전망대.
 * 좌표는 초원 중심 (-278, 98) 기준. 모두 HuntGen 높이로 y 를 구하므로 어떤 지형에도 맞는다.
 */
final class HuntMeadow {

    private HuntMeadow() {}

    static final int POND_X = -330, POND_Z = 92;
    static final int LILY_X = -250, LILY_Z = 168;

    static List<Runnable> steps(World w) {
        List<Runnable> st = new ArrayList<>();
        st.add(() -> entrance(w));
        st.add(() -> waterfallPond(w));
        st.add(() -> streamAndBridge(w));
        st.add(() -> lilyPond(w));
        st.add(() -> ranch(w));
        st.add(() -> {
            for (int[] r : new int[][] {{-360, 20}, {-215, 40}, {-380, 160}, {-190, 130}, {-345, 70}}) rock(w, r[0], r[1]);
        });
        st.add(() -> {
            signpost(w, -278, 98);
            HuntSites.lookout(w, -300, 5);
        });
        return st;
    }

    // ------------------------------------------------------------------ 입구

    private static void entrance(World w) {
        int cx = -332, cz = 200;
        int y = g(cx, cz);
        for (int dx : new int[] {-6, 6}) {
            int gy = g(cx + dx, cz);
            for (int k = 0; k <= 7; k++) put(w, cx + dx, gy + k, cz, "minecraft:spruce_log[axis=y]");
            put(w, cx + dx, gy + 8, cz, "minecraft:lantern[hanging=false]");
            for (int z : new int[] {cz - 1, cz + 1}) put(w, cx + dx, gy, z, "minecraft:cobblestone_wall");
        }
        int by = y + 7;
        for (int dx = -7; dx <= 7; dx++) {
            put(w, cx + dx, by, cz, "minecraft:spruce_log[axis=x]");
            if (Math.abs(dx) <= 4 && Math.abs(dx) % 2 == 0) put(w, cx + dx, by - 1, cz, "minecraft:spruce_fence");
        }
        for (int dx = -6; dx <= 6; dx++) put(w, cx + dx, by + 1, cz, "minecraft:spruce_slab[type=bottom]");
        HuntSites.sign(w, cx - 1, by - 1, cz + 1, "minecraft:spruce_wall_sign[facing=south]", "바람 초원", "사슴이 사는 곳", "", "");
        HuntSites.sign(w, cx + 1, by - 1, cz + 1, "minecraft:spruce_wall_sign[facing=south]", "←  연못과 폭포", "목장  →", "", "");
        site("meadow_gate", "gate", cx, y + 1, cz);
    }

    // ------------------------------------------------------------------ 폭포 연못

    private static void waterfallPond(World w) {
        int px = POND_X, pz = POND_Z, r = 11;
        HuntSites.pond(w, px, pz, r, 3);
        int low = 999;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++)
            if (dx * dx + dz * dz <= r * r) low = Math.min(low, g(px + dx, pz + dz));
        int waterY = low - 1;
        // 북쪽 바위 언덕: 위에서 물이 떨어진다
        int mz = pz - r - 6;
        int topY = waterY + 8;
        for (int dx = -6; dx <= 6; dx++) for (int dz = -5; dz <= 5; dz++) {
            double hh = 8.5 - Math.abs(dz) * 1.25 - Math.abs(dx) * 0.55 + (h01(px + dx, mz + dz, 61) - 0.5) * 2.2;
            if (hh < 0.5) continue;
            int x = px + dx, z = mz + dz;
            int gy = g(x, z);
            int top = waterY + (int) hh;
            for (int y = Math.min(gy, top) - 1; y <= top; y++) {
                double n = h01(x + y * 5, z, 62);
                put(w, x, y, z, y == top && n < 0.5 ? "minecraft:moss_block"
                        : n < 0.5 ? "minecraft:stone" : n < 0.72 ? "minecraft:andesite" : n < 0.88 ? "minecraft:mossy_cobblestone" : "minecraft:tuff");
            }
            air(w, x, top + 1, top + 6, z);
        }
        // 정상 샘: 돌로 둘러싼 물웅덩이, 앞쪽(연못 쪽)이 열려서 떨어진다
        int sx = px, sz = mz + 4;
        put(w, sx, topY, sz, "minecraft:water[level=0]");
        put(w, sx, topY, sz + 1, "minecraft:water[level=0]");
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 1; dz++) {
            if (Math.abs(dx) == 2 || dz == -2) put(w, sx + dx, topY + 1, sz + dz, "minecraft:stone_brick_wall");
        }
        // 폭포 기둥 (연못까지)
        for (int y = topY; y > waterY; y--) {
            put(w, sx, y, sz + 2, "minecraft:water[level=0]");
            put(w, sx - 1, y, sz + 2, "minecraft:mossy_stone_bricks");
            put(w, sx + 1, y, sz + 2, "minecraft:mossy_stone_bricks");
        }
        put(w, sx, topY, sz + 2, "minecraft:water[level=0]");
        // 연못 가장자리 장식
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8;
            int x = px + (int) Math.round((r + 1) * Math.cos(a)), z = pz + (int) Math.round((r + 1) * Math.sin(a));
            int gy = g(x, z);
            if (i % 3 == 0) put(w, x, gy + 1, z, "minecraft:mossy_cobblestone");
            else if (i % 3 == 1) put(w, x, gy + 1, z, "minecraft:sugar_cane[age=0]");
            else put(w, x, gy + 1, z, "minecraft:azure_bluet");
        }
        site("meadow_waterfall_pond", "pond", px, waterY + 1, pz);
    }

    // ------------------------------------------------------------------ 시내와 다리

    private static void streamAndBridge(World w) {
        int[][] pts = {{-319, 101}, {-309, 111}, {-299, 123}, {-288, 134}, {-274, 146}, {-262, 156}, {-255, 160}};
        for (int i = 0; i + 1 < pts.length; i++) {
            HuntSites.stream(w, pts[i][0], pts[i][1], pts[i + 1][0], pts[i + 1][1]);
        }
        site("meadow_stream", "stream", -299, g(-299, 123), 123);
        // 탐방로가 시내를 건너는 곳: 나무다리 (폭 5, 길이 11)
        int bx = -299, bz = 123;
        int deck = g(bx, bz) + 1;
        for (int dz = -5; dz <= 5; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                int x = bx + dx, z = bz + dz;
                air(w, x, deck + 1, deck + 5, z);
                put(w, x, deck, z, "minecraft:spruce_planks");
                if (Math.abs(dx) == 2) put(w, x, deck + 1, z, "minecraft:spruce_fence");
            }
            if (dz % 3 == 0) for (int dx : new int[] {-2, 2}) put(w, bx + dx, deck + 2, bz + dz, "minecraft:lantern[hanging=false]");
        }
        for (int dx = -2; dx <= 2; dx++) for (int dz : new int[] {-6, 6}) put(w, bx + dx, deck - 1, bz + dz, "minecraft:spruce_stairs[facing=" + (dz < 0 ? "south" : "north") + ",half=bottom]");
        site("meadow_bridge", "bridge", bx, deck + 1, bz);
    }

    // ------------------------------------------------------------------ 연꽃 연못

    private static void lilyPond(World w) {
        int cx = LILY_X, cz = LILY_Z, r = 8;
        HuntSites.pond(w, cx, cz, r, 3);
        int low = 999;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++)
            if (dx * dx + dz * dz <= r * r) low = Math.min(low, g(cx + dx, cz + dz));
        int waterY = low - 1;
        for (int dx = -r + 1; dx <= r - 1; dx++) for (int dz = -r + 1; dz <= r - 1; dz++) {
            if (dx * dx + dz * dz > (r - 2) * (r - 2)) continue;
            if (h01(cx + dx, cz + dz, 63) < 0.22) put(w, cx + dx, waterY + 1, cz + dz, "minecraft:lily_pad");
        }
        for (int i = 0; i < 14; i++) {
            double a = i * Math.PI / 7 + 0.3;
            int x = cx + (int) Math.round((r + 1) * Math.cos(a)), z = cz + (int) Math.round((r + 1) * Math.sin(a));
            int gy = g(x, z);
            for (int k = 1; k <= 2 + (i % 2); k++) put(w, x, gy + k, z, "minecraft:sugar_cane[age=0]");
        }
        // 서쪽 나무 선착장
        for (int dx = -r - 3; dx <= -r + 3; dx++) for (int dz = -1; dz <= 1; dz++) {
            put(w, cx + dx, waterY + 1, cz + dz, "minecraft:spruce_planks");
            if (Math.abs(dz) == 1 && dx % 2 == 0) { put(w, cx + dx, waterY + 2, cz + dz, "minecraft:spruce_fence"); }
        }
        site("meadow_lily_pond", "pond", cx, waterY + 1, cz);
    }

    // ------------------------------------------------------------------ 목장

    private static void ranch(World w) {
        HuntSites.hut(w, -215, 178, false);
        site("shepherd_shelter", "hut", -215, g(-215, 178) + 1, 178);
        int cx = -200, cz = 148;
        for (int dx = -9; dx <= 9; dx++) for (int dz = -6; dz <= 6; dz++) {
            boolean edge = Math.abs(dx) == 9 || Math.abs(dz) == 6;
            if (!edge) continue;
            if (dz == 6 && Math.abs(dx) <= 1) { // 문
                put(w, cx + dx, g(cx + dx, cz + dz) + 1, cz + dz, "minecraft:spruce_fence_gate[facing=south,open=false]");
                continue;
            }
            int gy = g(cx + dx, cz + dz);
            air(w, cx + dx, gy + 1, gy + 3, cz + dz);
            put(w, cx + dx, gy + 1, cz + dz, "minecraft:spruce_fence");
            if (Math.abs(dx) == 9 && Math.abs(dz) == 6) put(w, cx + dx, gy + 2, cz + dz, "minecraft:lantern[hanging=false]");
        }
        for (int[] hb : new int[][] {{-6, -4}, {-5, -4}, {6, -4}, {6, -3}, {-7, 3}}) {
            int gy = g(cx + hb[0], cz + hb[1]);
            put(w, cx + hb[0], gy + 1, cz + hb[1], "minecraft:hay_block[axis=y]");
            if (hb[0] == -6) put(w, cx + hb[0], gy + 2, cz + hb[1], "minecraft:hay_block[axis=y]");
        }
        int gy = g(cx, cz - 4);
        put(w, cx, gy + 1, cz - 4, "minecraft:water_cauldron[level=3]");
        put(w, cx + 1, gy + 1, cz - 4, "minecraft:water_cauldron[level=3]");
        put(w, cx - 1, gy + 1, cz - 4, "minecraft:composter[level=4]");
        // 목장 안 풀밭을 평평한 잔디로
        for (int dx = -8; dx <= 8; dx++) for (int dz = -5; dz <= 5; dz++) {
            int gy2 = g(cx + dx, cz + dz);
            if (h01(cx + dx, cz + dz, 64) < 0.15) put(w, cx + dx, gy2 + 1, cz + dz, "minecraft:short_grass");
        }
        // 길가 건초 더미
        for (int[] hp : new int[][] {{-290, 175}, {-268, 128}, {-215, 110}}) {
            int hy = g(hp[0], hp[1]);
            put(w, hp[0], hy + 1, hp[1], "minecraft:hay_block[axis=y]");
            put(w, hp[0] + 1, hy + 1, hp[1], "minecraft:hay_block[axis=x]");
        }
        site("meadow_ranch", "ranch", cx, g(cx, cz) + 1, cz);
    }

    // ------------------------------------------------------------------ 나무 무리, 바위, 이정표

    private static void grove(World w, int cx, int cz, int n) {
        for (int i = 0; i < n; i++) {
            int x = cx + (int) ((h01(cx + i, cz, 65) - 0.5) * 24), z = cz + (int) ((h01(cx, cz + i, 66) - 0.5) * 24);
            if (HuntGen.pathDist(x, z) < 6) continue;
            if (HuntGen.terrain(x, z).h() < HuntGen.SEA + 3) continue;
            oak(w, x, g(x, z) + 1, z, i % 4 == 0);
            if (i % 2 == 0) bush(w, x + 3, g(x + 3, z + 1) + 1, z + 1);
        }
    }

    private static void oak(World w, int x, int y, int z, boolean big) {
        int ht = (big ? 11 : 7) + (int) (h01(x, z, 67) * 4);
        for (int i = 0; i < ht; i++) {
            put(w, x, y + i, z, "minecraft:oak_log[axis=y]");
            if (big) { put(w, x + 1, y + i, z, "minecraft:oak_log[axis=y]"); put(w, x, y + i, z + 1, "minecraft:oak_log[axis=y]"); put(w, x + 1, y + i, z + 1, "minecraft:oak_log[axis=y]"); }
        }
        int rad = big ? 5 : 3;
        for (int dy = -2; dy <= 2; dy++) {
            int rr = dy >= 1 ? rad - 1 : rad;
            if (dy == 2) rr = Math.max(1, rad - 2);
            for (int dx = -rr; dx <= rr; dx++) for (int dz = -rr; dz <= rr; dz++) {
                if (Math.abs(dx) == rr && Math.abs(dz) == rr && h01(x + dx, z + dz + dy, 68) < 0.5) continue;
                Block b = w.getBlockAt(x + dx, y + ht - 1 + dy, z + dz);
                if (b.isEmpty()) b.setBlockData(Bukkit.createBlockData("minecraft:oak_leaves[persistent=true]"), false);
            }
        }
    }

    private static void bush(World w, int x, int y, int z) {
        for (int[] d : new int[][] {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            Block b = w.getBlockAt(x + d[0], y, z + d[1]);
            if (b.isEmpty()) b.setBlockData(Bukkit.createBlockData("minecraft:oak_leaves[persistent=true]"), false);
        }
        put(w, x + 2, y, z, "minecraft:sweet_berry_bush[age=3]");
    }

    private static void rock(World w, int cx, int cz) {
        int y = g(cx, cz);
        for (int i = 0; i < 4; i++) {
            int bx = cx + (int) ((h01(cx + i, cz, 69) - 0.5) * 5), bz = cz + (int) ((h01(cx, cz + i, 70) - 0.5) * 5);
            int r = 1 + (int) (h01(bx, bz, 71) * 2);
            int by = g(bx, bz);
            for (int dx = -r; dx <= r; dx++) for (int dy = 0; dy <= r; dy++) for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dy * dy + dz * dz > r * r + 1) continue;
                put(w, bx + dx, by + 1 + dy, bz + dz, h01(bx + dx, bz + dz + dy, 72) < 0.5 ? "minecraft:mossy_cobblestone" : "minecraft:stone");
            }
            if (i == 0) put(w, bx, by + r + 2, bz, "minecraft:moss_carpet");
        }
        put(w, cx + 2, y + 1, cz, "minecraft:flowering_azalea");
    }

    private static void signpost(World w, int x, int z) {
        int y = g(x, z);
        for (int k = 1; k <= 3; k++) put(w, x, y + k, z, "minecraft:spruce_fence");
        HuntSites.sign(w, x + 1, y + 3, z, "minecraft:spruce_wall_sign[facing=east]", "잿빛 산림", "늑대의 땅 ↑", "", "");
        HuntSites.sign(w, x - 1, y + 3, z, "minecraft:spruce_wall_sign[facing=west]", "참나무 숲", "멧돼지 →", "", "");
        HuntSites.sign(w, x, y + 3, z + 1, "minecraft:spruce_wall_sign[facing=south]", "초원 연못", "← 폭포", "", "");
    }
}
