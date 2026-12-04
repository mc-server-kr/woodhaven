package kr.woodhaven.core;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * 광장 발전: 마을 목표를 하나 달성할 때마다 structures/plaza_stage{2,3,4}.json 을 차례로 짓는다 (1단계는 지금 광장).
 * 설계도는 woodhaven-schematics/plaza_stages.py 가 만든다.
 *
 * 지을 때: 방송 → 아래층부터 블록이 쌓이며 구름 입자·소리 → 다 지으면 폭죽과 제목.
 * 서버를 켤 때: 달성했는데 아직 다 못 지은 단계(도중에 꺼진 경우 포함)는 통째로 다시 짓고,
 *              다 지은 단계는 빠진 블록(공기·물이 된 자리)만 채우고 없어진 상인만 다시 세운다.
 *              일부러 다른 블록으로 바꾼 자리는 건드리지 않는다.
 */
final class PlazaStages {

    static final String[] FILES = {"plaza_stage2", "plaza_stage3", "plaza_stage4"};

    private final WoodhavenPlugin plugin;
    private final StructurePaster paster;
    private final Random rng = new Random();
    /** 지금 차례로 짓고 있는 단계 (겹쳐 짓지 않게) */
    private boolean building;

    PlazaStages(WoodhavenPlugin plugin, StructurePaster paster) {
        this.plugin = plugin;
        this.paster = paster;
    }

    private File file(int idx) {
        return new File(plugin.getDataFolder(), "structures/" + FILES[idx] + ".json");
    }

    boolean building() {
        return building;
    }

    boolean exists(int idx) {
        return idx >= 0 && idx < FILES.length && file(idx).exists();
    }

    /**
     * idx 번째 단계를 연출과 함께 짓는다 (idx 0 = 2단계). 다 지으면 onBuilt 를 부른다 (실패하면 부르지 않음).
     * 이미 다른 단계를 짓는 중이면 false.
     */
    boolean celebrate(int idx, String title, Runnable onBuilt) {
        if (!exists(idx)) {
            plugin.getLogger().warning("광장 단계 설계도가 없습니다: " + FILES[idx]);
            return false;
        }
        if (building) return false;
        building = true;
        Location center = center();
        Bukkit.broadcast(Component.text("[마을] ", NamedTextColor.GOLD)
                .append(Component.text("광장이 " + (idx + 2) + "단계로 발전합니다: " + title, NamedTextColor.YELLOW)));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 1f, 0.8f);
            p.showTitle(Title.title(Component.text("광장 " + (idx + 2) + "단계", NamedTextColor.GOLD),
                    Component.text(title + " — 공사 시작!", NamedTextColor.YELLOW)));
        }
        int[] count = {0};
        try {
            paster.pasteAnimated(file(idx), 200, b -> { // 약 10초에 걸쳐 아래층부터
                if (++count[0] % 12 != 0 || b.getType().isAir()) return;
                Location l = b.getLocation().add(0.5, 0.6, 0.5);
                b.getWorld().spawnParticle(Particle.CLOUD, l, 3, 0.3, 0.3, 0.3, 0.02);
                if (count[0] % 96 == 0) {
                    b.getWorld().playSound(l, Sound.BLOCK_WOOD_PLACE, 0.8f, 0.9f + rng.nextFloat() * 0.3f);
                    b.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, l, 6, 0.6, 0.6, 0.6, 0);
                }
            }, msg -> {
                building = false;
                if (msg == null) return;
                if (onBuilt != null) onBuilt.run();
                finale(center, idx, title);
            });
        } catch (Exception e) {
            building = false;
            plugin.getLogger().severe("광장 단계 건설 실패 " + FILES[idx] + ": " + e);
            return false;
        }
        return true;
    }

    private Location center() {
        org.bukkit.World w = Bukkit.getWorld("woodhaven");
        return w == null ? null : new Location(w, 2006 + 14.5, 63 + 2, 436 + 29.5); // 분수 중심
    }

    private void finale(Location center, int idx, String title) {
        Bukkit.broadcast(Component.text("[마을] ", NamedTextColor.GOLD)
                .append(Component.text("광장 " + (idx + 2) + "단계 '" + title + "' 완공! 모두 수고하셨습니다", NamedTextColor.WHITE)));
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            p.showTitle(Title.title(Component.text("광장 " + (idx + 2) + "단계 완공!", NamedTextColor.GOLD),
                    Component.text(title, NamedTextColor.YELLOW)));
        }
        if (center == null) return;
        center.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, center.clone().add(0, 3, 0), 200, 4, 3, 4, 0.4);
        Color[] colors = {Color.RED, Color.WHITE, Color.YELLOW, Color.ORANGE, Color.AQUA};
        for (int i = 0; i < 8; i++) {
            int delay = i * 6;
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                double a = rng.nextDouble() * Math.PI * 2, r = 6 + rng.nextDouble() * 6;
                Location l = center.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r);
                Firework fw = l.getWorld().spawn(l, Firework.class);
                FireworkMeta meta = fw.getFireworkMeta();
                meta.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE)
                        .withColor(colors[rng.nextInt(colors.length)], colors[rng.nextInt(colors.length)])
                        .withFade(Color.WHITE).trail(true).flicker(rng.nextBoolean()).build());
                meta.setPower(1);
                fw.setFireworkMeta(meta);
            }, delay);
        }
    }

    /** 단계 하나를 연출 없이 바로 짓는다 (켤 때 못 다 지은 단계) */
    boolean pasteNow(int idx) {
        try {
            plugin.getLogger().info(paster.paste(file(idx)));
            return true;
        } catch (Exception e) {
            plugin.getLogger().severe("광장 단계 설치 실패 " + FILES[idx] + ": " + e);
            return false;
        }
    }

    /**
     * 다 지은 단계(0..built-1)의 빠진 블록을 채운다. 뒤 단계가 같은 자리를 바꾸면 뒤 단계 기준.
     * 공기로 바뀌는 자리(헐린 옛 건물)는 확인하지 않는다. 고친 블록 수를 돌려준다
     */
    int repair(int built) {
        Map<Long, Object[]> expect = new HashMap<>(); // 위치 → {Plan, BlockData}
        StructurePaster.Plan[] plans = new StructurePaster.Plan[built];
        for (int i = 0; i < built && i < FILES.length; i++) {
            if (!exists(i)) continue;
            try {
                plans[i] = paster.load(file(i), 0, 0, 0);
            } catch (Exception e) {
                plugin.getLogger().severe("광장 단계 읽기 실패 " + FILES[i] + ": " + e);
                continue;
            }
            StructurePaster.Plan plan = plans[i];
            for (JsonElement e : plan.blocks) {
                var a = e.getAsJsonArray();
                int x = plan.o[0] + a.get(0).getAsInt(), y = plan.o[1] + a.get(1).getAsInt(), z = plan.o[2] + a.get(2).getAsInt();
                expect.put(key(x, y, z), new Object[]{plan, plan.palette.get(a.get(3).getAsInt())});
            }
        }
        int fixed = 0;
        java.util.Set<StructurePaster.Plan> touched = new java.util.HashSet<>();
        for (Map.Entry<Long, Object[]> en : expect.entrySet()) {
            StructurePaster.Plan plan = (StructurePaster.Plan) en.getValue()[0];
            BlockData want = (BlockData) en.getValue()[1];
            if (want.getMaterial().isAir()) continue;
            long k = en.getKey();
            Block b = plan.world.getBlockAt(unX(k), unY(k), unZ(k));
            Material cur = b.getType();
            if (cur == want.getMaterial()) continue;
            if (!(cur.isAir() || b.isLiquid() || b.isReplaceable())) {
                continue; // 다른 블록으로 바뀐 자리는 일부러 고친 것일 수 있다
            }
            b.setBlockData(want, want.getMaterial() == Material.WATER);
            touched.add(plan);
            fixed++;
        }
        for (StructurePaster.Plan plan : touched) paster.writeSigns(plan);
        // 상인: 단계가 지나며 상점이 옮겨 가므로 상점마다 가장 나중 단계의 자리만 본다.
        // 그 자리 2칸 안에 그 상점 상인이 없으면 세우고, 둘 이상이면 하나만 남긴다 (엔티티가 다 올라온 뒤)
        Map<String, Object[]> last = new java.util.LinkedHashMap<>(); // 상점 → {Plan, 상인 JSON}
        for (StructurePaster.Plan plan : plans) {
            if (plan == null) continue;
            for (JsonObject n : StructurePaster.npcs(plan)) last.put(n.get("shop").getAsString(), new Object[]{plan, n});
        }
        for (Object[] pn : last.values()) {
            StructurePaster.Plan plan = (StructurePaster.Plan) pn[0];
            JsonObject n = (JsonObject) pn[1];
            {
                Location l = paster.npcLocation(plan, n);
                String shop = n.get("shop").getAsString();
                paster.whenEntitiesLoaded(l.getWorld(), org.bukkit.util.BoundingBox.of(l, 3, 3, 3), () -> {
                    var found = new java.util.ArrayList<>(l.getWorld().getNearbyEntities(l, 2, 2, 2, en -> en instanceof Villager v
                            && shop.equals(v.getPersistentDataContainer().get(plugin.shopKey(), PersistentDataType.STRING))));
                    if (found.isEmpty()) {
                        paster.spawnNpc(plan, n);
                        plugin.getLogger().info("광장 상인 다시 세움: " + shop);
                    }
                    for (int i = 1; i < found.size(); i++) {
                        found.get(i).remove();
                        plugin.getLogger().info("광장 상인 중복 정리: " + shop);
                    }
                });
            }
        }
        // 떠 있는 간판: 가장 나중 단계 설계도의 간판 수와 다르면 모두 다시 세운다
        StructurePaster.Plan lastLabels = null;
        for (StructurePaster.Plan plan : plans) if (plan != null && StructurePaster.hasLabels(plan)) lastLabels = plan;
        if (lastLabels != null) {
            StructurePaster.Plan lp = lastLabels;
            paster.whenEntitiesLoaded(lp.world, paster.labelBox(lp), () -> {
                if (paster.countLabels(lp) != paster.expectedLabels(lp)) {
                    paster.replaceLabels(lp);
                    plugin.getLogger().info("광장 간판을 다시 세웠습니다");
                }
            });
        }
        return fixed;
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    private static int unX(long k) {
        return (int) (k >> 38);
    }

    private static int unZ(long k) {
        return (int) (k << 26 >> 38);
    }

    private static int unY(long k) {
        return (int) (k << 52 >> 52);
    }

    List<String> status(int achieved, int built) {
        return List.of("광장 단계: 목표 달성 " + achieved + "개 → " + (achieved + 1) + "단계, 지어진 단계 " + (built + 1)
                + "단계까지", "설계도: " + String.join(", ", java.util.Arrays.stream(FILES).map(f ->
                f + (new File(plugin.getDataFolder(), "structures/" + f + ".json").exists() ? "" : "(없음)")).toList()));
    }
}
