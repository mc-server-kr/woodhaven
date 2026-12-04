package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * 하늘 절벽 구조물: 첫 봉우리를 나선으로 감고 오르는 목조 등반로(5칸 폭), 높이별 독수리 둥지 3곳, 정상 착지대, 샘과 폭포.
 * 등반로는 바위에 묻히면 깎아 내고 허공이면 기둥으로 받친다. 4칸 갈 때마다 한 칸 오른다 (탈것이 오르기 쉬운 완만한 경사).
 */
final class HuntCliff {

    private HuntCliff() {}

    private static void put(World w, int x, int y, int z, String data) {
        w.getBlockAt(x, y, z).setBlockData(Bukkit.createBlockData(data), false);
    }

    private static void clear(World w, int x, int y0, int y1, int z) {
        for (int y = y0; y <= y1; y++) {
            var b = w.getBlockAt(x, y, z);
            if (!b.isEmpty()) b.setType(Material.AIR, false);
        }
    }

    /** 바닥 아래를 기둥으로 받친다 (지면이나 단단한 블록을 만날 때까지, 최대 60칸) */
    private static void post(World w, int x, int y, int z) {
        for (int i = 1; i <= 60; i++) {
            var b = w.getBlockAt(x, y - i, z);
            if (b.getType().isSolid()) return;
            b.setBlockData(Bukkit.createBlockData("minecraft:stripped_spruce_log[axis=y]"), false);
        }
    }

    static String build(World w, YamlConfiguration cfg) {
        int[] p1 = HuntGen.PEAKS[0];
        int sx = 182, sz = -258; // 탐방로 끝 (봉우리 기슭)
        for (int x = sx - 120; x <= sx + 120; x += 16) for (int z = -460; z <= -150; z += 16) w.getChunkAt(x >> 4, z >> 4);

        double r0 = Math.hypot(sx - p1[0], sz - p1[1]);
        double th = Math.atan2(sz - p1[1], sx - p1[0]);
        double r1 = 22;
        int y0 = HuntGen.heightAt(sx, sz) + 1;
        int yTop = HuntGen.heightAt(p1[0], p1[1]) - 3; // 정상 바로 아래 바위턱
        int totalRise = Math.max(20, yTop - y0);
        double len = totalRise * 4.0;
        int lastX = Integer.MIN_VALUE, lastZ = 0, lastY = 0;
        int step = 0;
        List<int[]> nests = new ArrayList<>();
        int[] nestAt = {totalRise / 4, totalRise / 2 + 6, totalRise - 8};
        boolean[] nestDone = new boolean[3];
        int[] top = null;
        for (double s = 0; s <= len; s += 1.0) {
            double r = r0 - (r0 - r1) * (s / len);
            th += 1.0 / Math.max(r, 8);
            int cx = (int) Math.round(p1[0] + r * Math.cos(th));
            int cz = (int) Math.round(p1[1] + r * Math.sin(th));
            int y = y0 + (int) (s / 4.0);
            if (cx == lastX && cz == lastZ) continue;
            // 길 방향 (다음 점이 아닌 접선) 과 수직 방향
            double tx = -Math.sin(th), tz = Math.cos(th);
            double nx = -tz, nz = tx; // 바깥쪽 법선
            for (int off = -2; off <= 2; off++) {
                int x = (int) Math.round(cx + nx * off), z = (int) Math.round(cz + nz * off);
                clear(w, x, y + 1, y + 4, z);
                put(w, x, y, z, Math.abs(off) == 2 ? "minecraft:dark_oak_planks" : "minecraft:spruce_planks");
                if (Math.abs(off) == 2) {
                    put(w, x, y + 1, z, "minecraft:spruce_fence");
                    if (step % 8 == 0) put(w, x, y + 2, z, "minecraft:lantern[hanging=false]");
                }
                if (step % 5 == 0 && Math.abs(off) == 2) post(w, x, y, z);
            }
            if (lastX != Integer.MIN_VALUE && y != lastY) {
                // 한 칸 오르는 곳에 계단
                int x = cx, z = cz;
                put(w, x, y, z, "minecraft:spruce_planks");
            }
            lastX = cx;
            lastZ = cz;
            lastY = y;
            step++;
            // 둥지 바위턱
            int rise = y - y0;
            for (int k = 0; k < 3; k++) {
                if (!nestDone[k] && rise >= nestAt[k]) {
                    nestDone[k] = true;
                    int ox = (int) Math.round(cx + nx * 7), oz = (int) Math.round(cz + nz * 7);
                    if (k == 2) { landing(w, cx, y, cz, nx, nz); top = new int[] {(int) Math.round(cx + nx * 9), y, (int) Math.round(cz + nz * 9)}; }
                    else nest(w, ox, y, oz);
                    nests.add(new int[] {ox, y + 1, oz, k});
                }
            }
        }
        // 샘과 폭포 2곳 (봉우리 비탈에서 시작해 바위 면을 따라 흐른다)
        List<int[]> springs = new ArrayList<>();
        springs.add(waterfall(w, HuntGen.PEAKS[1][0] - 40, HuntGen.PEAKS[1][1] + 25));
        springs.add(waterfall(w, p1[0] - 45, p1[1] + 12));
        springs.add(waterfall(w, HuntGen.PEAKS[1][0] + 38, HuntGen.PEAKS[1][1] + 6));
        springs.add(waterfall(w, HuntGen.PEAKS[2][0] + 30, HuntGen.PEAKS[2][1] + 14));

        List<List<Integer>> nl = new ArrayList<>();
        for (int[] n : nests) nl.add(List.of(n[0], n[1], n[2]));
        cfg.set("cliff.nests", nl);
        cfg.set("cliff.landing", top == null ? List.of() : List.of(top[0], top[1] + 1, top[2]));
        List<List<Integer>> sl = new ArrayList<>();
        for (int[] sp : springs) sl.add(List.of(sp[0], sp[1], sp[2]));
        cfg.set("cliff.springs", sl);
        cfg.set("cliff.trail_start", List.of(sx, y0, sz));
        return "하늘 절벽 등반로 " + step + "칸, 둥지 " + nests.size() + "곳, 샘 " + springs.size() + "곳 (시작 y=" + y0 + " → 정상 y=" + yTop + ")";
    }

    /** 9x9 바위턱에 둥지 (건초 더미) */
    private static void nest(World w, int cx, int y, int cz) {
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
            clear(w, cx + dx, y + 1, y + 6, cz + dz);
            put(w, cx + dx, y, cz + dz, (Math.abs(dx) == 5 || Math.abs(dz) == 5) ? "minecraft:dark_oak_planks" : "minecraft:spruce_planks");
            if (Math.abs(dx) == 5 || Math.abs(dz) == 5) {
                if ((dx + dz) % 2 == 0) put(w, cx + dx, y + 1, cz + dz, "minecraft:spruce_fence");
            }
            if (Math.abs(dx) == 5 && Math.abs(dz) == 5) post(w, cx + dx, y, cz + dz);
        }
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            boolean ring = Math.abs(dx) == 2 || Math.abs(dz) == 2;
            put(w, cx + dx, y + 1, cz + dz, ring ? "minecraft:hay_block[axis=y]" : "minecraft:hay_block[axis=x]");
        }
        put(w, cx, y + 2, cz, "minecraft:white_carpet"); // 알 대신
        for (int i = 3; i <= 5; i++) put(w, cx + i - 3, y + 1, cz + 3, "minecraft:birch_fence");
    }

    /** 정상 착지대 16x16 (난간 없음, 모서리 등불) */
    private static void landing(World w, int cx, int y, int cz, double nx, double nz) {
        int ox = (int) Math.round(cx + nx * 9), oz = (int) Math.round(cz + nz * 9);
        for (int dx = -8; dx <= 7; dx++) for (int dz = -8; dz <= 7; dz++) {
            clear(w, ox + dx, y + 1, y + 10, oz + dz);
            put(w, ox + dx, y, oz + dz, ((dx + dz) & 1) == 0 ? "minecraft:stone_bricks" : "minecraft:smooth_stone");
            if ((dx == -8 || dx == 7) && (dz == -8 || dz == 7)) {
                post(w, ox + dx, y, oz + dz);
                put(w, ox + dx, y + 1, oz + dz, "minecraft:spruce_fence");
                put(w, ox + dx, y + 2, oz + dz, "minecraft:lantern[hanging=false]");
            }
        }
        // 가운데 표시 (독수리 소환 자리)
        for (int dx = -1; dx <= 0; dx++) for (int dz = -1; dz <= 0; dz++) put(w, ox + dx, y, oz + dz, "minecraft:chiseled_stone_bricks");
    }

    /** 폭포: 샘에서 가장 가파르게 내려가는 길을 따라 물길을 파고, 떨어지는 구간은 물 기둥으로 채운다. 끝에 웅덩이 */
    private static int[] waterfall(World w, int x, int z) {
        int cx = x, cz = z;
        int topY = HuntGen.heightAt(cx, cz);
        // 샘 돌담
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
            if (Math.abs(dx) == 1 || Math.abs(dz) == 1) put(w, cx + dx, topY + 1, cz + dz, "minecraft:stone_brick_wall");
        int prevY = topY;
        java.util.Set<Long> seen = new java.util.HashSet<>();
        int flat = 0;
        for (int step = 0; step < 110; step++) {
            seen.add(((long) cx << 32) ^ (cz & 0xffffffffL));
            int y = HuntGen.heightAt(cx, cz);
            if (y <= HuntGen.SEA + 1) break;
            // 이 칸의 물길: 위쪽이 막힌 좁은 수로
            clear(w, cx, y + 1, y + 4, cz);
            for (int yy = y; yy <= Math.max(y, prevY - 1); yy++) put(w, cx, yy, cz, "minecraft:water[level=0]");
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = cx + d[0], nz = cz + d[1];
                if (seen.contains(((long) nx << 32) ^ (nz & 0xffffffffL))) continue;
                for (int yy = y; yy <= Math.max(y + 1, prevY); yy++) {
                    var b = w.getBlockAt(nx, yy, nz);
                    if (b.isEmpty() || b.getType() == Material.WATER) b.setBlockData(Bukkit.createBlockData("minecraft:mossy_cobblestone"), false);
                }
            }
            prevY = y;
            // 가장 낮은 이웃 방향으로
            int bx = cx, bz = cz, by = y;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                int nx = cx + d[0], nz = cz + d[1];
                if (seen.contains(((long) nx << 32) ^ (nz & 0xffffffffL))) continue;
                int ny = HuntGen.heightAt(nx, nz);
                if (ny < by) { by = ny; bx = nx; bz = nz; }
            }
            if (bx == cx && bz == cz) { if (++flat > 3) break; }
            else flat = 0;
            if (bx == cx && bz == cz) { // 평지: 반대로 가장 낮은 이웃으로 한 칸 (같은 높이)
                for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int nx = cx + d[0], nz = cz + d[1];
                    if (seen.contains(((long) nx << 32) ^ (nz & 0xffffffffL))) continue;
                    if (HuntGen.heightAt(nx, nz) <= y) { bx = nx; bz = nz; break; }
                }
                if (bx == cx && bz == cz) break;
            }
            cx = bx;
            cz = bz;
        }
        // 끝 웅덩이 (반지름 4, 깊이 2)
        int py = HuntGen.heightAt(cx, cz);
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            if (dx * dx + dz * dz > 16) continue;
            int gy = HuntGen.heightAt(cx + dx, cz + dz);
            int level = Math.min(py, gy) - 1;
            clear(w, cx + dx, level + 1, gy + 4, cz + dz);
            put(w, cx + dx, level, cz + dz, "minecraft:water[level=0]");
            put(w, cx + dx, level - 1, cz + dz, "minecraft:water[level=0]");
            put(w, cx + dx, level - 2, cz + dz, "minecraft:sand");
        }
        return new int[] {x, topY + 1, z};
    }
}
