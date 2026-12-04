package kr.woodhaven.core;

import java.io.File;
import java.io.FileReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.entity.Villager;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Python 설계 스크립트가 만든 구조물 JSON을 월드에 설치한다.
 * 순서: 위쪽 비우기(나무 등) → 바닥 아래 메우기(연못, 빈 공간) → 블록 → 표지판 → 상인 → 스폰.
 * pasteAnimated 는 블록을 여러 틱에 나눠 아래층부터 쌓는다 (광장 발전 연출).
 * "npc_mode": "listed" 이면 범위 안 상인 중 이 구조물이 다시 세우는 상점의 상인만 지운다 (다른 상인·게시판은 그대로).
 * "labels": 떠 있는 큰 글자 간판(TextDisplay) [{pos, text, sub, color, scale}]. 설치할 때 같은 "label_group" 의
 *           옛 간판을 범위(+12칸) 안에서 모두 지우고 새로 세운다 (단계마다 간판 전체를 다시 세운다).
 */
final class StructurePaster {

    private final WoodhavenPlugin plugin;
    private final ShopManager shops;
    private final PlacedTracker placedTracker;

    StructurePaster(WoodhavenPlugin plugin, ShopManager shops, PlacedTracker placedTracker) {
        this.plugin = plugin;
        this.shops = shops;
        this.placedTracker = placedTracker;
    }

    private static int[] ints(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        int[] out = new int[a.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = a.get(i).getAsInt();
        }
        return out;
    }

    /** 읽어 들인 설계도 한 개 (기준점은 옮긴 뒤 값) */
    static final class Plan {
        final JsonObject j;
        final World world;
        final int[] o;
        final List<BlockData> palette = new ArrayList<>();
        final JsonArray blocks;

        Plan(JsonObject j, World world, int[] o) {
            this.j = j;
            this.world = world;
            this.o = o;
            for (JsonElement p : j.getAsJsonArray("palette")) {
                palette.add(Bukkit.createBlockData(p.getAsString()));
            }
            this.blocks = j.getAsJsonArray("blocks");
        }

        Block block(int[] b) {
            return world.getBlockAt(o[0] + b[0], o[1] + b[1], o[2] + b[2]);
        }

        String name() {
            return j.get("name").getAsString();
        }
    }

    Plan load(File file, int dx, int dy, int dz) throws Exception {
        JsonObject j;
        try (FileReader r = new FileReader(file, StandardCharsets.UTF_8)) {
            j = JsonParser.parseReader(r).getAsJsonObject();
        }
        World world = Bukkit.getWorld(j.get("world").getAsString());
        if (world == null) {
            throw new IllegalStateException("world not found: " + j.get("world").getAsString());
        }
        int[] o = ints(j.get("origin"));
        o[0] += dx;
        o[1] += dy;
        o[2] += dz;
        return new Plan(j, world, o);
    }

    String paste(File file) throws Exception {
        return paste(file, 0, 0, 0);
    }

    /** 설계도의 기준점을 (dx, dy, dz) 만큼 옮겨서 깐다 (같은 던전을 여러 곳에 복사할 때) */
    String paste(File file, int dx, int dy, int dz) throws Exception {
        Plan plan = load(file, dx, dy, dz);
        int[] cf = clearAndFill(plan);
        for (JsonElement e : plan.blocks) {
            place(plan, e);
        }
        return finish(plan, plan.blocks.size(), cf[0], cf[1]);
    }

    /**
     * 비우기·메우기는 바로 하고, 블록은 설계도 순서대로 약 ticks 틱에 나눠 놓는다. 블록을 놓을 때마다 onPlace,
     * 다 놓으면 표지판·상인을 세우고 done(결과 문장). 서버가 도중에 꺼지면 남은 블록은 놓이지 않는다 (호출한 쪽이 다시 설치해야 함)
     */
    void pasteAnimated(File file, int ticks, Consumer<Block> onPlace, Consumer<String> done) throws Exception {
        Plan plan = load(file, 0, 0, 0);
        int[] cf = clearAndFill(plan);
        int perTick = Math.max(1, (plan.blocks.size() + ticks - 1) / ticks);
        new BukkitRunnable() {
            int i;

            @Override
            public void run() {
                try {
                    for (int n = 0; n < perTick && i < plan.blocks.size(); n++, i++) {
                        Block b = place(plan, plan.blocks.get(i));
                        if (onPlace != null) onPlace.accept(b);
                    }
                    if (i >= plan.blocks.size()) {
                        cancel();
                        done.accept(finish(plan, plan.blocks.size(), cf[0], cf[1]));
                    }
                } catch (RuntimeException e) {
                    cancel();
                    plugin.getLogger().severe("구조물 차례 설치 실패 (" + plan.name() + "): " + e);
                    done.accept(null);
                }
            }
        }.runTaskTimer(plugin, 1, 1);
    }

    private int[] clearAndFill(Plan plan) {
        World world = plan.world;
        int[] o = plan.o;
        JsonObject j = plan.j;
        int cleared = 0, filled = 0;
        for (JsonElement box : j.getAsJsonArray("clear")) {
            int[] b = ints(box);
            for (int x = b[0]; x <= b[3]; x++) {
                for (int y = b[1]; y <= b[4]; y++) {
                    for (int z = b[2]; z <= b[5]; z++) {
                        Block blk = world.getBlockAt(o[0] + x, o[1] + y, o[2] + z);
                        if (!blk.getType().isAir()) {
                            blk.setType(Material.AIR, false);
                            cleared++;
                        }
                    }
                }
            }
        }

        // 메우기: 상자마다 top 높이부터 아래로, 빈 칸·물·풀 같은 것을 단단한 땅이 나올 때까지 채운다
        for (JsonElement fe : j.has("fills") ? j.getAsJsonArray("fills") : new JsonArray()) {
            JsonObject fill = fe.getAsJsonObject();
            int[] b = ints(fill.get("box")); // minX, minZ, maxX, maxZ
            int top = fill.get("top").getAsInt(), depth = fill.get("depth").getAsInt();
            BlockData body = Bukkit.createBlockData(fill.get("block").getAsString());
            BlockData surface = fill.has("surface") ? Bukkit.createBlockData(fill.get("surface").getAsString()) : body;
            for (int x = b[0]; x <= b[2]; x++) {
                for (int z = b[1]; z <= b[3]; z++) {
                    for (int y = top; y > top - depth; y--) {
                        Block blk = world.getBlockAt(o[0] + x, o[1] + y, o[2] + z);
                        if (!(blk.getType().isAir() || blk.isLiquid() || blk.isReplaceable()
                                || org.bukkit.Tag.LEAVES.isTagged(blk.getType()))) {
                            break;
                        }
                        blk.setBlockData(y == top ? surface : body, false);
                        filled++;
                    }
                }
            }
        }
        return new int[]{cleared, filled};
    }

    private Block place(Plan plan, JsonElement e) {
        int[] b = ints(e);
        Block blk = plan.block(b);
        BlockData data = plan.palette.get(b[3]);
        // 물은 물리 갱신을 켜야 바로 흐른다 (분수 기둥 위 물이 쏟아지도록)
        blk.setBlockData(data, data.getMaterial() == Material.WATER);
        if (PlacedTracker.tracked(blk.getType())) {
            placedTracker.mark(blk); // 구조물의 원목은 나무 쓰러뜨리기 대상이 아님
        }
        return blk;
    }

    /** 표지판 글을 다시 쓴다 (설치 마지막 단계, 복구할 때도 쓴다) */
    void writeSigns(Plan plan) {
        for (JsonElement e : plan.j.getAsJsonArray("signs")) {
            JsonObject s = e.getAsJsonObject();
            int[] p = ints(s.get("pos"));
            if (plan.block(p).getState() instanceof Sign sign) {
                JsonArray lines = s.getAsJsonArray("lines");
                // 서 있는 표지판·매단 간판은 뒤에서도 보이므로 양면에 같은 글을 쓴다 (벽 표지판은 앞면만 보임)
                boolean both = !(sign.getBlockData() instanceof org.bukkit.block.data.type.WallSign);
                for (int i = 0; i < lines.size() && i < 4; i++) {
                    sign.getSide(Side.FRONT).line(i, Component.text(lines.get(i).getAsString()));
                    if (both) sign.getSide(Side.BACK).line(i, Component.text(lines.get(i).getAsString()));
                }
                sign.setWaxed(true);
                sign.update(true, false);
            }
        }
    }

    // ------------------------------------------------------------ 떠 있는 글자 간판

    private NamespacedKey labelKey() {
        return new NamespacedKey(plugin, "label");
    }

    static boolean hasLabels(Plan plan) {
        return plan.j.has("labels");
    }

    private static String labelGroup(Plan plan) {
        return plan.j.has("label_group") ? plan.j.get("label_group").getAsString() : "plaza";
    }

    /** 간판을 찾고 지울 범위: 구조물 범위보다 12칸 넓게 (앞 단계 간판이 조금 밖에 있어도 지우도록) */
    org.bukkit.util.BoundingBox labelBox(Plan plan) {
        int[] bb = ints(plan.j.get("bounds"));
        int[] o = plan.o;
        return new org.bukkit.util.BoundingBox(o[0] + bb[0] - 12, o[1] + bb[1] - 4, o[2] + bb[2] - 12,
                o[0] + bb[3] + 13, o[1] + bb[4] + 12, o[2] + bb[5] + 13);
    }

    int countLabels(Plan plan) {
        String group = labelGroup(plan);
        return plan.world.getNearbyEntities(labelBox(plan), en -> en instanceof TextDisplay
                && group.equals(en.getPersistentDataContainer().get(labelKey(), PersistentDataType.STRING))).size();
    }

    int expectedLabels(Plan plan) {
        return hasLabels(plan) ? plan.j.getAsJsonArray("labels").size() : 0;
    }

    /** 같은 무리의 옛 간판을 지우고 설계도의 간판을 새로 세운다 (엔티티가 올라온 청크에서 부를 것) */
    void replaceLabels(Plan plan) {
        String group = labelGroup(plan);
        plan.world.getNearbyEntities(labelBox(plan), en -> en instanceof TextDisplay
                && group.equals(en.getPersistentDataContainer().get(labelKey(), PersistentDataType.STRING)))
                .forEach(Entity::remove);
        for (JsonElement e : plan.j.getAsJsonArray("labels")) {
            JsonObject l = e.getAsJsonObject();
            JsonArray p = l.getAsJsonArray("pos");
            Location loc = new Location(plan.world, plan.o[0] + p.get(0).getAsDouble(), plan.o[1] + p.get(1).getAsDouble(),
                    plan.o[2] + p.get(2).getAsDouble());
            TextColor color = TextColor.fromHexString(l.has("color") ? l.get("color").getAsString() : "#FFD34D");
            Component text = Component.text(l.get("text").getAsString(), color, TextDecoration.BOLD);
            if (l.has("sub")) {
                text = text.append(Component.newline()).append(Component.text(l.get("sub").getAsString(), NamedTextColor.WHITE));
            }
            final Component shown = text;
            float scale = l.has("scale") ? l.get("scale").getAsFloat() : 1.6f;
            plan.world.spawn(loc, TextDisplay.class, td -> {
                td.text(shown);
                td.setBillboard(Display.Billboard.CENTER);
                td.setAlignment(TextDisplay.TextAlignment.CENTER);
                td.setBackgroundColor(Color.fromARGB(110, 20, 14, 8));
                td.setShadowed(true);
                td.setViewRange(1.5f);
                td.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                        new Vector3f(scale, scale, scale), new AxisAngle4f()));
                td.setPersistent(true);
                td.getPersistentDataContainer().set(labelKey(), PersistentDataType.STRING, group);
            });
        }
    }

    /** 설계도의 상인 목록 [{shop, pos, yaw}] */
    static List<JsonObject> npcs(Plan plan) {
        List<JsonObject> out = new ArrayList<>();
        for (JsonElement e : plan.j.getAsJsonArray("npcs")) out.add(e.getAsJsonObject());
        return out;
    }

    Location npcLocation(Plan plan, JsonObject n) {
        int[] p = ints(n.get("pos"));
        return new Location(plan.world, plan.o[0] + p[0] + 0.5, plan.o[1] + p[1], plan.o[2] + p[2] + 0.5,
                n.get("yaw").getAsFloat(), 0);
    }

    void spawnNpc(Plan plan, JsonObject n) {
        shops.spawnKeeper(n.get("shop").getAsString(), npcLocation(plan, n));
    }

    /**
     * box 에 걸친 청크를 불러 두고, 그 청크들의 엔티티가 모두 올라오면 task 를 실행한다 (이미 올라와 있으면 바로).
     * 10초 안에 안 올라오면 그대로 실행한다. 기다리는 동안 청크가 내려가지 않게 플러그인 티켓을 건다
     */
    void whenEntitiesLoaded(World world, org.bukkit.util.BoundingBox box, Runnable task) {
        List<org.bukkit.Chunk> chunks = new ArrayList<>();
        for (int cx = (int) Math.floor(box.getMinX()) >> 4; cx <= (int) Math.floor(box.getMaxX()) >> 4; cx++) {
            for (int cz = (int) Math.floor(box.getMinZ()) >> 4; cz <= (int) Math.floor(box.getMaxZ()) >> 4; cz++) {
                org.bukkit.Chunk c = world.getChunkAt(cx, cz);
                c.addPluginChunkTicket(plugin);
                chunks.add(c);
            }
        }
        Runnable run = () -> {
            try {
                task.run();
            } finally {
                for (org.bukkit.Chunk c : chunks) c.removePluginChunkTicket(plugin);
            }
        };
        if (chunks.stream().allMatch(org.bukkit.Chunk::isEntitiesLoaded)) {
            run.run();
            return;
        }
        new BukkitRunnable() {
            int waited;

            @Override
            public void run() {
                waited += 5;
                if (chunks.stream().allMatch(org.bukkit.Chunk::isEntitiesLoaded) || waited >= 200) {
                    if (waited >= 200) plugin.getLogger().warning("엔티티가 다 올라오지 않았지만 상인 정리를 진행합니다");
                    cancel();
                    run.run();
                }
            }
        }.runTaskTimer(plugin, 5, 5);
    }

    private String finish(Plan plan, int placed, int cleared, int filled) {
        World world = plan.world;
        int[] o = plan.o;
        JsonObject j = plan.j;
        writeSigns(plan);

        // 같은 구조물을 다시 설치해도 상인이 겹치지 않도록 기존 상인을 먼저 지운다
        int[] bb = ints(j.get("bounds"));
        Location c1 = new Location(world, o[0] + bb[0], o[1] + bb[1], o[2] + bb[2]);
        Location c2 = new Location(world, o[0] + bb[3] + 1, o[1] + bb[4] + 1, o[2] + bb[5] + 1);
        org.bukkit.util.BoundingBox box = org.bukkit.util.BoundingBox.of(c1, c2);
        boolean listed = j.has("npc_mode") && j.get("npc_mode").getAsString().equals("listed");
        Set<String> mine = new HashSet<>();
        for (JsonObject n : npcs(plan)) mine.add(n.get("shop").getAsString());
        int npcs = npcs(plan).size();
        // 청크의 엔티티는 블록보다 늦게 따로 올라온다: 다 올라온 뒤에 지워야 옛 상인을 놓치지 않는다 (놓치면 상인이 둘)
        whenEntitiesLoaded(world, box, () -> {
            world.getNearbyEntities(box, en -> en instanceof Villager).forEach(en -> {
                var pdc = en.getPersistentDataContainer();
                if (listed) {
                    String shop = pdc.get(plugin.shopKey(), PersistentDataType.STRING);
                    if (shop != null && mine.contains(shop)) en.remove();
                } else if (pdc.getKeys().stream().anyMatch(k -> k.getNamespace().equals("woodhavencore"))) {
                    en.remove();
                }
            });
            for (JsonObject n : npcs(plan)) spawnNpc(plan, n);
        });
        if (hasLabels(plan)) whenEntitiesLoaded(world, labelBox(plan), () -> replaceLabels(plan));

        int trees = 0;
        if (j.has("trees")) {
            for (JsonElement e : j.getAsJsonArray("trees")) {
                JsonArray t = e.getAsJsonArray();
                Location loc = new Location(world, o[0] + t.get(0).getAsInt(), o[1] + t.get(1).getAsInt(),
                        o[2] + t.get(2).getAsInt());
                if (world.generateTree(loc, org.bukkit.TreeType.valueOf(t.get(3).getAsString()))) {
                    trees++;
                }
            }
        }

        String spawnMsg = "";
        if (j.has("spawn")) {
            int[] s = ints(j.get("spawn"));
            world.setSpawnLocation(o[0] + s[0], o[1] + s[1], o[2] + s[2]);
            spawnMsg = " / 스폰 " + (o[0] + s[0]) + ", " + (o[1] + s[1]) + ", " + (o[2] + s[2]);
        }
        String msg = plan.name() + " 설치 완료: 블록 " + placed + ", 비움 " + cleared
                + ", 메움 " + filled + ", 나무 " + trees + ", 상인 " + npcs + spawnMsg;
        plugin.getLogger().info(msg);
        return msg;
    }
}
