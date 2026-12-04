package kr.woodhaven.core;

import java.math.BigDecimal;

import com.earth2me.essentials.api.Economy;

import io.papermc.paper.scoreboard.numbers.NumberFormat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

/** 화면 오른쪽 사이드바에 소지금을 띄운다 (2초마다 갱신). 플레이어마다 따로 스코어보드를 쓴다. */
final class MoneyBoard implements Listener {

    private static final String OBJ = "woodhaven";

    private final WoodhavenPlugin plugin;

    MoneyBoard(WoodhavenPlugin plugin) {
        this.plugin = plugin;
    }

    void start() {
        plugin.getServer().getOnlinePlayers().forEach(this::setup);
        plugin.getServer().getScheduler().runTaskTimer(plugin,
                () -> plugin.getServer().getOnlinePlayers().forEach(this::update), 40, 40);
    }

    private void setup(Player p) {
        Scoreboard sb = plugin.getServer().getScoreboardManager().getNewScoreboard();
        Objective o = sb.registerNewObjective(OBJ, Criteria.DUMMY,
                Component.text("우드헤이븐", NamedTextColor.GREEN).decoration(TextDecoration.BOLD, true));
        o.setDisplaySlot(DisplaySlot.SIDEBAR);
        o.numberFormat(NumberFormat.blank()); // 오른쪽 빨간 숫자 숨기기
        p.setScoreboard(sb);
        update(p);
    }

    private void update(Player p) {
        Objective o = p.getScoreboard().getObjective(OBJ);
        if (o == null) return;
        BigDecimal money;
        try {
            money = Economy.getMoneyExact(p.getUniqueId());
        } catch (Exception e) {
            money = BigDecimal.ZERO;
        }
        var score = o.getScore("money");
        score.setScore(0);
        score.customName(Component.text("소지금 ", NamedTextColor.GRAY)
                .append(Component.text(ShopManager.won(money), NamedTextColor.GOLD)));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        setup(e.getPlayer());
    }
}
