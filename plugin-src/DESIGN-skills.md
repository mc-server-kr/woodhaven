# Design review request: tool proficiency system (WoodhavenCore Paper plugin)

Context: Paper 1.21.10 server, 2 players, survival building focus. Plugin source: src/kr/woodhaven/core/
(WoodhavenPlugin.java, ShopManager.java, StructurePaster.java). Built with plain javac (build.sh), no Gradle.
EssentialsX handles money (won). Goal: per-player proficiency per tool type, levels 1-20, active skills that
scale with level. Should feel "more convenient but still hands-on", not trivialize play.

## Planned implementation
- New SkillType enum: AXE, PICKAXE, HOE, SHOVEL, FISHING. Tool detection by Material name suffix
  (_AXE, _PICKAXE, _HOE, _SHOVEL, FISHING_ROD).
- XP stored as DOUBLE in Player PersistentDataContainer (key woodhavencore:xp_<skill>). Level curve:
  need(l) = 50 + 25*(l-1)^1.5 per level, ~14.7k total to reach 20.
- XP sources: logs 1, ores (coal 2, iron 3, gold 5, lapis 4, redstone 2, diamond/emerald 10, copper 1),
  stone/deepslate 0.1, mature crops 1, shovel-mineable 0.5, fish 5 (treasure 10).
- Anti-farm: player-placed logs/ores tracked in Chunk PDC (INTEGER_ARRAY of packed local x/y/z), added on
  BlockPlaceEvent, removed on break. Placed blocks give no XP and are never included in tree-fell / vein BFS
  (so log houses next to trees are safe).
- Active skill: sneak + right-click with tool (PlayerInteractEvent main hand) -> cancel the interaction
  (prevents stripping/tilling/path) and activate if off cooldown.
  - Axe "tree fell": arms for 10s; next natural log broken -> BFS 26-neighbour over Tag.LOGS (natural only),
    max 16..160 blocks, block.breakNaturally(tool, true, true) + item.damage(1, player) per block, stop if tool breaks.
  - Pickaxe "vein": same as axe for *_ORE (deepslate variant treated as same family), max 4..32.
  - Hoe "harvest": immediate, radius 1..5 around player (y-1..y+1), mature Ageable crops: drops minus one seed,
    reset age 0 (replant).
  - Shovel "level ground": buff 5..20s, each shovel-mineable break also breaks 3x3 plane perpendicular to view.
  - Fishing "big catch": buff 15..60s, on FISHING state set hook wait time lower; on CAUGHT_FISH 50% double catch.
- Cooldowns lerp from lvl1 to lvl20 (e.g. axe 90s -> 20s). In-memory map, reset on restart (acceptable).
- Passive: BlockDropItemEvent, chance level*1% to duplicate one dropped item for logs/ores/crops; fishing double
  catch chance level*1.5%.
- Feedback: action bar on XP gain (throttled), title + sound on level up. Command /숙련도 shows levels/progress.

## Questions
1. Any Paper API pitfalls here (breakNaturally inside BlockBreakEvent, BlockDropItemEvent for extra breaks,
   damage(int, LivingEntity), FishHook wait time API, Unicode command name in plugin.yml)?
2. Exploits or griefing risks I'm missing (e.g. XP farms, silk-touch ore placement, crop farms, shovel on sand)?
3. Is Chunk PDC placed-block tracking reasonable, or is there a simpler robust approach?
4. Anything that would make this feel like a chore or unbalance the won economy?
Keep the answer concise and prioritized.
