package kr.woodhaven.core;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.bukkit.entity.Player;

/**
 * 수익 기록 (제안서 1단계 "평소 수익 기록"): 상점 판매·의뢰 보상 같은 돈이 들어온 순간을 income_log.csv 에 쌓는다.
 * 형식: 시각(ms),UUID,닉네임,출처,금액. /wh income [분] 으로 최근 합계를 본다. 돈을 쓰는 것(구매·기부)은 기록하지 않는다.
 */
final class IncomeLog {

    private IncomeLog() {
    }

    private static Path file(WoodhavenPlugin plugin) {
        return plugin.getDataFolder().toPath().resolve("income_log.csv");
    }

    static void record(WoodhavenPlugin plugin, Player p, String source, BigDecimal amount) {
        String line = System.currentTimeMillis() + "," + p.getUniqueId() + "," + p.getName() + "," + source + ","
                + amount.toPlainString() + "\n";
        try {
            Files.createDirectories(file(plugin).getParent());
            Files.writeString(file(plugin), line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            plugin.getLogger().warning("income log failed: " + e.getMessage());
        }
    }

    /** 최근 minutes 분 동안 플레이어별·출처별 합계 */
    static List<String> summary(WoodhavenPlugin plugin, int minutes) {
        List<String> out = new ArrayList<>();
        Path f = file(plugin);
        if (!Files.exists(f)) {
            out.add("아직 수익 기록이 없습니다.");
            return out;
        }
        long since = System.currentTimeMillis() - minutes * 60_000L;
        Map<String, Map<String, BigDecimal>> byPlayer = new TreeMap<>();
        try {
            for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                String[] a = line.split(",", 5);
                if (a.length < 5 || Long.parseLong(a[0]) < since) continue;
                byPlayer.computeIfAbsent(a[2], k -> new TreeMap<>()).merge(a[3], new BigDecimal(a[4]), BigDecimal::add);
            }
        } catch (IOException | RuntimeException e) {
            out.add("기록을 읽지 못했습니다: " + e.getMessage());
            return out;
        }
        out.add("최근 " + minutes + "분 수익:");
        if (byPlayer.isEmpty()) out.add("  (없음)");
        byPlayer.forEach((name, bySource) -> {
            BigDecimal total = bySource.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            StringBuilder sb = new StringBuilder("  " + name + ": " + ShopManager.won(total) + "  (");
            bySource.forEach((s, v) -> sb.append(s).append(' ').append(ShopManager.won(v)).append(", "));
            sb.setLength(sb.length() - 2);
            out.add(sb.append(')').toString());
        });
        return out;
    }
}
