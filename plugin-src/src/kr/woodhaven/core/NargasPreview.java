package kr.woodhaven.core;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

/**
 * 나르가스 모델·연출 미리보기 (전투·쿨타임·피해 없음). /wh nmodel [clear], /wh nfx <이름|all|list|clear>.
 * 게임에서 앞(+Z/-Z) 방향, 크기, 밝기, 발광을 눈으로 확인하는 용도이다. 보스전 코드와 연결되어 있지 않다.
 */
final class NargasPreview {

    private final WoodhavenPlugin plugin;
    private final NargasFx fx;
    private final List<UUID> sink = new ArrayList<>();
    private NargasModel model;
    private BukkitTask modelTask;
    private BukkitTask allTask;

    NargasPreview(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        this.fx = new NargasFx(plugin);
    }

    static List<String> names() {
        List<String> l = new ArrayList<>(NargasFxParts.ANCHOR.keySet());
        java.util.Collections.sort(l);
        return l;
    }

    int active() {
        int n = 0;
        for (UUID id : sink) {
            Entity e = Bukkit.getEntity(id);
            if (e != null && e.isValid()) n++;
        }
        return n + (model != null ? 1 : 0);
    }

    void clear() {
        if (allTask != null) allTask.cancel();
        allTask = null;
        if (modelTask != null) modelTask.cancel();
        modelTask = null;
        if (model != null) model.remove();
        model = null;
        for (UUID id : sink) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
        }
        sink.clear();
    }

    /** 보스 본체: 플레이어 앞 12칸에서 플레이어를 바라보게 세우고, 35초 동안 연출(시전·포효·웅크림·지느러미 점등)을 차례로 보여 준다 */
    void model(Player p) {
        clear();
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-4) dir = new Vector(0, 0, 1);
        dir.normalize();
        Location at = p.getLocation().clone().add(dir.clone().multiply(12));
        at.setYaw(p.getLocation().getYaw() + 180f); // 모델 앞(-Z)이 플레이어 쪽을 향한다 (가정: 게임에서 확인)
        at.setPitch(0);
        model = new NargasModel(p.getWorld(), at);
        final int[] tick = {0};
        modelTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (model == null || !p.isOnline()) {
                clear();
                return;
            }
            int t = tick[0];
            if (t == 60) model.cast(30);
            if (t == 120) model.roar(30);
            if (t == 180) model.windup(20);
            if (t == 200) model.setFins(1);
            if (t == 230) model.setFins(2);
            if (t == 260) model.setFins(3);
            if (t == 290) model.setFins(4);
            if (t == 340) model.setFins(0);
            model.update(at);
            tick[0] += 2;
            if (t > 700) clear();
        }, 0L, 2L);
        p.sendMessage("나르가스 모델을 12칸 앞에 세웠습니다 (35초). 시전·포효·점등 순서로 움직여요. /wh nmodel clear 로 지웁니다.");
    }

    /** 연출 모델 하나를 플레이어 앞에 세운다 (직선형은 플레이어 앞쪽으로 뻗도록 +Z 를 바라보는 쪽으로) */
    boolean fx(Player p, String name) {
        if (!NargasFx.exists(name)) return false;
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-4) dir = new Vector(0, 0, 1);
        dir.normalize();
        float yaw = NargasFx.yawFor(dir);
        Location at = p.getLocation().clone().add(dir.clone().multiply(5));
        if (name.equals("cannon_beam") || name.equals("reflect_beam")) { // 마디를 이어 붙인다 (+Z 로 6칸씩)
            for (int i = 0; i < 4; i++) fx.spawn(sink, at.clone().add(dir.clone().multiply(6 * i)), yaw, name);
        } else {
            fx.spawn(sink, at, yaw, name);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (UUID id : new ArrayList<>(sink)) {
                Entity e = Bukkit.getEntity(id);
                if (e == null || !e.isValid()) sink.remove(id);
            }
        }, 20L * 20);
        return true;
    }

    /** 모두 3초 간격으로 한 개씩 (앞 모델은 지우고 다음을 세운다) */
    void all(Player p) {
        clear();
        List<String> names = names();
        final int[] i = {0};
        allTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (UUID id : sink) {
                Entity e = Bukkit.getEntity(id);
                if (e != null) e.remove();
            }
            sink.clear();
            if (!p.isOnline() || i[0] >= names.size()) {
                if (allTask != null) allTask.cancel();
                allTask = null;
                return;
            }
            String n = names.get(i[0]++);
            fx(p, n);
            p.sendActionBar(net.kyori.adventure.text.Component.text("nfx " + n + " (" + i[0] + "/" + names.size() + ")"));
        }, 0L, 60L);
        p.sendMessage("연출 모델 " + names.size() + "개를 3초 간격으로 보여 줍니다. /wh nfx clear 로 멈춥니다.");
    }
}
