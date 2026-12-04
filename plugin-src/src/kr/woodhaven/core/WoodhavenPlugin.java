package kr.woodhaven.core;

import java.io.File;
import java.util.List;

import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

public final class WoodhavenPlugin extends JavaPlugin {
    private NargasPreview nargasPreview;

    private NamespacedKey shopKey;
    ShopManager shops;

    ShopManager shops() {
        return shops;
    }

    /** 상인 NPC 의 상점 id 가 들어 있는 PDC 키 */
    NamespacedKey shopKey() {
        return shopKey;
    }
    private StructurePaster paster;

    /** 구조물 설치 (Boss 가 아직 안 지어진 경기장을 지을 때 쓴다) */
    StructurePaster paster() {
        return paster;
    }
    private SkillManager skills;
    private WeaponSkills weapons;
    private Guns guns;
    private Recipes recipes;
    private TeleportGrants tpGrants;
    private SpawnProtection protectionRef;
    private Scarecrow scarecrow;
    private CookingPot pot;
    private Sprinkler sprinkler;
    private CropManager crops;
    private PackServer pack;
    private ItemBrowser browser;
    /** 의뢰 게시판·마을 목표 (ShopManager 의 게시판 NPC 가 연다) */
    Quests quests;
    /** 소환 보스 시제품 (제단 NPC 가 연다) */
    Boss boss;
    /** Shift+F 서버 메뉴, /숙련도 창 */
    Menu menu;
    HuntWorld hunt;
    /** 수렵 섬(hunt_reborn) 동물 · 포획총과 제작대 · 포획한 동물 탑승 */
    HuntLife huntLife;
    HuntGear huntGear;
    Mounts mounts;
    /** 도감 (/도감) */
    Dex dex;
    /** 수렵 섬 이동 화면 (/수렵), 지형 보호·월광석 광맥 */
    HuntNav huntNav;
    HuntMine huntMine;
    HuntFloors huntFloors;
    private SkillsGui skillsGui;

    @Override
    public void onEnable() {
        shopKey = new NamespacedKey(this, "shop");
        if (!new File(getDataFolder(), "shops.yml").exists()) {
            saveResource("shops.yml", false);
        }
        new File(getDataFolder(), "structures").mkdirs();
        saveDefaultConfig();
        // 인벤토리 세이브: 죽어도 아이템·경험치를 잃지 않게 (모든 월드: 오버월드·네더·엔드)
        if (getConfig().getBoolean("keep-inventory", true)) {
            for (org.bukkit.World w : getServer().getWorlds()) {
                w.setGameRule(org.bukkit.GameRule.KEEP_INVENTORY, true);
            }
        }
        // 권한 플러그인이 없으니, 모두에게 열어 줄 Essentials 명령 권한의 기본값을 바꾼다 (/sethome, /home 등)
        for (String perm : getConfig().getStringList("player-permissions")) {
            org.bukkit.permissions.Permission pm = getServer().getPluginManager().getPermission(perm);
            if (pm == null) {
                pm = new org.bukkit.permissions.Permission(perm);
                getServer().getPluginManager().addPermission(pm);
            }
            pm.setDefault(org.bukkit.permissions.PermissionDefault.TRUE);
        }
        CustomItems.init(this); // 상점이 커스텀 아이템을 참조하므로 먼저
        LampOptions.init(this);
        recipes = new Recipes(this);
        recipes.register(); // 상점의 레시피 아이템이 조합법을 참조하므로 상점보다 먼저
        getServer().getPluginManager().registerEvents(recipes, this); // /reload 뒤 조합법 다시 넣기
        shops = new ShopManager(this, shopKey);
        shops.load();
        PlacedTracker placed = new PlacedTracker(this);
        paster = new StructurePaster(this, shops, placed);
        skills = new SkillManager(this, placed);
        crops = new CropManager(this);
        crops.skills = skills;
        LampEffects lamps = new LampEffects(this, placed);
        ToolEnchants toolEnchants = new ToolEnchants(this, placed);
        quests = new Quests(this, shops);
        quests.plaza = new PlazaStages(this, paster);
        getServer().getScheduler().runTaskLater(this, quests::bootStages, 100); // 월드·상인이 다 올라온 뒤
        crops.lamps = lamps;
        skills.crops = crops;
        if (getConfig().getBoolean("protection.enabled", true)) {
            SpawnProtection protection = new SpawnProtection(getConfig().getConfigurationSection("protection"));
            getServer().getPluginManager().registerEvents(protection, this);
            skills.protection = protection;
            protectionRef = protection;
            crops.protection = protection;
            lamps.protection = protection;
            toolEnchants.protection = protection;
            quests.protection = protection;
        }
        var pm = getServer().getPluginManager();
        pm.registerEvents(shops, this);
        pm.registerEvents(skills, this);
        weapons = new WeaponSkills(this, skills);
        skills.weapons = weapons;
        pm.registerEvents(weapons, this);
        pm.registerEvents(weapons.fx, this);
        guns = new Guns(this, skills);
        Hunting hunting = new Hunting(this, skills);
        guns.hunting = hunting;
        guns.protection = protectionRef;
        guns.lamps = lamps;
        pm.registerEvents(guns, this);
        pm.registerEvents(hunting, this);
        tpGrants = new TeleportGrants(this);
        pm.registerEvents(tpGrants, this);
        getServer().getScheduler().runTaskTimer(this, guns::tick, 1, 1);
        Stackables stackables = new Stackables();
        pm.registerEvents(stackables, this);
        getServer().getScheduler().runTaskTimer(this, () -> stackables.tick(getServer()), 10, 10); // 빈·우유 양동이 64개 겹치기
        // 곡괭이 숙련도 50(만렙)이면 곡괭이를 든 동안 성급함 II (1초마다 3초씩 갱신)
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (org.bukkit.entity.Player pl : getServer().getOnlinePlayers()) {
                if (!pl.getInventory().getItemInMainHand().getType().name().endsWith("_PICKAXE")) continue;
                if (skills.level(pl, SkillType.PICKAXE) < 50) continue;
                var cur = pl.getPotionEffect(org.bukkit.potion.PotionEffectType.HASTE);
                if (cur != null && cur.getAmplifier() >= 1 && cur.getDuration() > 40) continue; // 더 센 성급함이 있으면 그대로
                pl.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.HASTE, 60, 1, true, false, true));
            }
        }, 20, 20);
        pm.registerEvents(crops, this);
        pm.registerEvents(lamps, this);
        pm.registerEvents(new ItemEffects(this), this);
        browser = new ItemBrowser();
        pm.registerEvents(browser, this);
        MoneyBoard money = new MoneyBoard(this);
        pm.registerEvents(money, this);
        money.start();
        EnchantEffects.load(getLogger());
        pm.registerEvents(new EnchantEffects(this), this);
        pm.registerEvents(toolEnchants, this);
        pm.registerEvents(quests, this);
        boss = new Boss(this);
        pm.registerEvents(boss, this);
        pm.registerEvents(boss.progress, this);
        pm.registerEvents(boss.enhance, this);
        pm.registerEvents(boss.img, this);
        pm.registerEvents(boss.tables, this);
        scarecrow = new Scarecrow(this);
        scarecrow.protection = protectionRef;
        pm.registerEvents(scarecrow, this);
        pm.registerEvents(new Cooking(this), this);
        pot = new CookingPot(this);
        pot.protection = protectionRef;
        pm.registerEvents(pot, this);
        sprinkler = new Sprinkler(this, crops);
        sprinkler.protection = protectionRef;
        pm.registerEvents(sprinkler, this);
        pm.registerEvents(new Trash(), this);
        hunt = new HuntWorld(this);
        pm.registerEvents(hunt, this);
        huntLife = new HuntLife(this);
        huntGear = new HuntGear(this, huntLife);
        mounts = new Mounts(this, huntGear);
        dex = new Dex(this);
        huntNav = new HuntNav(this);
        huntMine = new HuntMine(this);
        huntFloors = new HuntFloors(this);
        pm.registerEvents(huntNav, this);
        pm.registerEvents(huntMine, this);
        pm.registerEvents(huntFloors, this);
        getServer().getPluginManager().registerEvents(dex, this);
        pm.registerEvents(huntLife, this);
        pm.registerEvents(huntGear, this);
        pm.registerEvents(mounts, this);
        getServer().getScheduler().runTaskTimer(this, huntLife::tick, 40, 10);
        getServer().getScheduler().runTaskTimer(this, huntLife::animate, 41, 2);
        getServer().getScheduler().runTaskTimer(this, mounts::tick, 1, 1);
        skillsGui = new SkillsGui(this, skills);
        pm.registerEvents(skillsGui, this);
        menu = new Menu(this, skills);
        pm.registerEvents(menu, this);
        pm.registerEvents(new UtilityEnchants(this), this);
        pm.registerEvents(new WeaponEnchants(this), this);
        pm.registerEvents(new ArmorEnchants(this), this);
        crops.start();
        if (getConfig().getBoolean("item-clear.enabled", true)) {
            new ItemCleaner(this, getConfig().getInt("item-clear.interval-seconds", 60)).start();
        }
        pack = new PackServer(this, getConfig().getInt("resourcepack.port", 25566),
                getConfig().getString("resourcepack.host", ""));
        if (pack.start()) {
            pm.registerEvents(pack, this);
        }
        scarecrow.start();
        pot.start();
        sprinkler.start();
        hunt.start();
        getLogger().info("Loaded " + shops.shopIds().size() + " shops: " + shops.shopIds() + ", custom items "
                + CustomItems.DEFS.size() + ", crops loaded " + crops.loadedCount());
    }

    @Override
    public void onDisable() {
        if (pack != null) pack.stop();
        if (mounts != null) mounts.shutdown();
        if (huntLife != null) huntLife.shutdown();
        if (scarecrow != null) scarecrow.shutdown();
        if (pot != null) pot.shutdown();
        if (weapons != null) weapons.shutdown();
        if (tpGrants != null) tpGrants.shutdown();
        if (quests != null) quests.shutdown();
        if (boss != null) boss.shutdown();
    }

    private final java.util.Set<java.util.UUID> searching = new java.util.HashSet<>();

    /** /상점: config 의 teleports.shop 좌표로. /야생: 마을에서 멀리 떨어진 평평하고 마른 땅을 무작위로 찾아서 */
    void teleport(Player p, String name) {
        org.bukkit.World w = getServer().getWorld(getConfig().getString("protection.world", "woodhaven"));
        if (w == null) {
            p.sendMessage("§c월드를 찾을 수 없습니다.");
            return;
        }
        if (name.equals("shop")) {
            java.util.List<Double> c = getConfig().getDoubleList("teleports.shop");
            if (c.size() < 3) {
                p.sendMessage("§c이동할 곳이 설정되어 있지 않습니다.");
                return;
            }
            float yaw = c.size() > 3 ? c.get(3).floatValue() : p.getLocation().getYaw();
            p.teleport(new org.bukkit.Location(w, c.get(0), c.get(1), c.get(2), yaw, 0));
            p.sendMessage("§a상점가로 이동했습니다.");
            return;
        }
        if (!searching.add(p.getUniqueId())) {
            p.sendMessage("§7이미 땅을 찾는 중입니다...");
            return;
        }
        p.sendMessage("§7마을에서 멀리 떨어진 좋은 땅을 찾는 중...");
        findWild(p, w, 0);
    }

    private void findWild(Player p, org.bukkit.World w, int tries) {
        if (!p.isOnline()) {
            searching.remove(p.getUniqueId());
            return;
        }
        if (tries >= 25) {
            searching.remove(p.getUniqueId());
            p.sendMessage("§c알맞은 땅을 찾지 못했습니다. 다시 시도해 주세요.");
            return;
        }
        org.bukkit.Location center = w.getSpawnLocation();
        int min = getConfig().getInt("teleports.wild.min-distance", 1000);
        int max = getConfig().getInt("teleports.wild.max-distance", 2000);
        java.util.concurrent.ThreadLocalRandom rnd = java.util.concurrent.ThreadLocalRandom.current();
        double ang = rnd.nextDouble(Math.PI * 2), dist = rnd.nextDouble(min, max);
        int x = center.getBlockX() + (int) (Math.cos(ang) * dist);
        int z = center.getBlockZ() + (int) (Math.sin(ang) * dist);
        w.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> {
            org.bukkit.block.Block top = w.getHighestBlockAt(x, z, org.bukkit.HeightMap.MOTION_BLOCKING_NO_LEAVES);
            String biome = top.getBiome().getKey().getKey();
            boolean dry = top.getType().isSolid() && !org.bukkit.Tag.LEAVES.isTagged(top.getType())
                    && top.getType() != org.bukkit.Material.ICE && !biome.contains("ocean") && !biome.contains("river")
                    && !biome.contains("swamp") && top.getY() >= w.getSeaLevel() && top.getY() < 120;
            // 한 청크 안의 네 귀퉁이 높이 차가 3칸 이하면 평평한 땅으로 본다
            int lo = top.getY(), hi = top.getY();
            for (int[] d : new int[][]{{-6, -6}, {6, -6}, {-6, 6}, {6, 6}}) {
                int h = w.getHighestBlockYAt(x + d[0], z + d[1], org.bukkit.HeightMap.MOTION_BLOCKING_NO_LEAVES);
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
            }
            if (!dry || hi - lo > 3) {
                findWild(p, w, tries + 1);
                return;
            }
            searching.remove(p.getUniqueId());
            float yaw = (float) Math.toDegrees(Math.atan2(x - center.getX(), center.getZ() - z));
            p.teleport(new org.bukkit.Location(w, x + 0.5, top.getY() + 1, z + 0.5, yaw, 0));
            p.sendMessage(String.format("§a야생으로 이동했습니다! §f(%d, %d) §7마을까지 약 %d칸, 지금 바라보는 쪽이 마을입니다.",
                    x, z, (int) dist));
        });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equals("shop") || command.getName().equals("wild")) {
            if (sender instanceof Player p) {
                teleport(p, command.getName());
            }
            return true;
        }
        if (command.getName().equals("workbench")) {
            if (sender instanceof Player p) p.openWorkbench(null, true); // 제작대 블록 없이도 열린다
            return true;
        }
        if (command.getName().equals("repair")) {
            if (!(sender instanceof Player p)) return true;
            int n = 0;
            var inv = p.getInventory();
            // 갑옷, 손(양손), 인벤토리 전체의 내구도 아이템을 채운다. 총은 내구도 막대가 탄약 표시라서 제외
            for (int i = 0; i < inv.getSize(); i++) {
                org.bukkit.inventory.ItemStack it = inv.getItem(i);
                if (it == null || it.isEmpty() || Guns.isGun(CustomItems.idOf(it))) continue;
                if (!(it.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable d) || d.getDamage() == 0) continue;
                d.setDamage(0);
                it.setItemMeta(d);
                inv.setItem(i, it);
                n++;
            }
            if (n == 0) {
                p.sendMessage(net.kyori.adventure.text.Component.text("수리할 아이템이 없어요 (갑옷·도구·무기가 모두 멀쩡해요. 총은 수리되지 않아요)", net.kyori.adventure.text.format.NamedTextColor.YELLOW));
            } else {
                p.sendMessage(net.kyori.adventure.text.Component.text("갑옷·도구·무기 " + n + "개의 내구도를 모두 채웠어요 (총 제외)", net.kyori.adventure.text.format.NamedTextColor.GREEN));
                p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_ANVIL_USE, 0.8f, 1.2f);
            }
            return true;
        }
        if (command.getName().equals("sell")) {
            if (!(sender instanceof Player p)) return true;
            String mode = args.length == 0 ? "" : args[0].toLowerCase();
            switch (mode) {
                case "hand", "손" -> shops.sellCommand(p, "hand");
                case "blocks", "block", "블록" -> shops.sellCommand(p, "blocks");
                case "all", "inventory", "inv", "전체" -> shops.sellCommand(p, "all");
                default -> p.sendMessage(net.kyori.adventure.text.Component.text(
                        "/sell hand = 손에 든 것, /sell blocks = 블록만, /sell all = 팔 수 있는 모든 것 (상점 판매가 기준)", net.kyori.adventure.text.format.NamedTextColor.YELLOW));
            }
            return true;
        }
        if (command.getName().equals("giveup")) {
            if (sender instanceof Player p) boss.giveUp(p);
            return true;
        }
        if (command.getName().equals("trash")) {
            // 주인 없는 상자 창: 닫으면 안에 넣은 것은 그대로 사라진다 (닫을 때 몇 개를 버렸는지 알려 준다)
            if (sender instanceof Player p) Trash.open(p);
            return true;
        }
        if (command.getName().equals("huntnav")) {
            if (sender instanceof Player p) {
                if (HuntNav.inHunt(p)) huntNav.open(p);
                else p.sendMessage(net.kyori.adventure.text.Component.text("수렵 섬 안에서 쓸 수 있어요 (광장 배를 타고 가요)", net.kyori.adventure.text.format.NamedTextColor.RED));
            }
            return true;
        }
        if (command.getName().equals("dex")) {
            if (sender instanceof Player p) dex.open(p);
            return true;
        }
        if (command.getName().equals("menu")) {
            if (sender instanceof Player p) menu.open(p);
            return true;
        }
        if (command.getName().equals("quest") || command.getName().equals("village")) {
            if (sender instanceof Player p) {
                if (command.getName().equals("quest")) quests.openBoard(p);
                else quests.openVillage(p);
            }
            return true;
        }
        if (command.getName().equals("skills")) {
            if (sender instanceof Player p) {
                skillsGui.open(p);
            }
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage("/wh build <이름> | npc <상점> | removenpc | shop <상점> | give <아이템> [개수] | items | level <숙련도> <레벨> | tpallow/tpdeny <플레이어> | tplist | reload");
            return true;
        }
        switch (args[0]) {
            case "reload" -> {
                shops.load();
                sender.sendMessage("상점 " + shops.shopIds().size() + "개를 다시 불러왔습니다.");
            }
            case "build" -> {
                if (args.length < 2) {
                    sender.sendMessage("사용법: /wh build <구조물 이름> confirm");
                    return true;
                }
                // 구조물 범위를 통째로 비우고 설계도대로 다시 깔기 때문에, 그 안에서 직접 고친 것이 모두 사라진다
                if (args.length < 3 || !args[2].equals("confirm")) {
                    sender.sendMessage("주의: 이 명령은 '" + args[1] + "' 범위 전체를 설계도대로 덮어씁니다. "
                            + "직접 고친 건물 외관도 사라집니다. 정말 하려면: /wh build " + args[1] + " confirm");
                    return true;
                }
                File f = new File(getDataFolder(), "structures/" + args[1] + ".json");
                if (!f.exists()) {
                    sender.sendMessage("구조물 파일이 없습니다: " + f.getPath());
                    return true;
                }
                int[] off = new int[3]; // 선택: confirm 뒤에 dx dy dz (같은 구조물을 다른 곳에 복사)
                try {
                    for (int i = 0; i < 3 && args.length > 3 + i; i++) off[i] = Integer.parseInt(args[3 + i]);
                } catch (NumberFormatException ex) {
                    sender.sendMessage("사용법: /wh build <이름> confirm [dx dy dz]");
                    return true;
                }
                try {
                    sender.sendMessage(paster.paste(f, off[0], off[1], off[2]));
                } catch (Exception e) {
                    getLogger().severe("Structure paste failed: " + e);
                    e.printStackTrace();
                    sender.sendMessage("설치 실패: " + e.getMessage());
                }
            }
            case "npc" -> {
                if (!(sender instanceof Player p) || args.length < 2) {
                    sender.sendMessage("게임 안에서: /wh npc <상점> (상점: " + shops.shopIds() + ")");
                    return true;
                }
                if (args[1].equals(ShopManager.BOARD_ID)) { // 의뢰 게시판 NPC
                    shops.spawnBoard(p.getLocation());
                    sender.sendMessage("의뢰 게시판을 소환했습니다. 우클릭하면 의뢰 창이 열립니다.");
                    return true;
                }
                if (!shops.shopIds().contains(args[1])) {
                    sender.sendMessage("없는 상점입니다: " + shops.shopIds() + " 또는 board(의뢰 게시판)");
                    return true;
                }
                shops.spawnKeeper(args[1], p.getLocation());
                sender.sendMessage("상인을 소환했습니다.");
            }
            case "quest" -> { // 시험·관리: /wh quest reset <닉네임>  (오늘 의뢰를 지우고 새로 뽑게 한다)
                if (args.length >= 3 && args[1].equals("reset")) {
                    org.bukkit.OfflinePlayer t = getServer().getOfflinePlayer(args[2]);
                    quests.reset(t);
                    sender.sendMessage(args[2] + " 의 의뢰 기록을 지웠습니다 (다음에 열 때 새로 뽑힘).");
                } else if (args.length >= 2 && args[1].equals("rewards")) {
                    for (String line : quests.rewardTable()) sender.sendMessage(line);
                } else {
                    sender.sendMessage("/wh quest reset <닉네임> | rewards");
                }
            }
            case "village" -> { // 시험·관리: /wh village reset | almost | status | quest | complete | stage <2~4> | repair
                if (args.length >= 2 && args[1].equals("reset")) {
                    quests.resetVillage();
                    sender.sendMessage("마을 목표를 처음부터 다시 시작합니다 (이미 지어진 광장 단계는 그대로).");
                } else if (args.length >= 2 && args[1].equals("almost")) {
                    quests.almostDone();
                    sender.sendMessage("모든 자원을 목표보다 1 모자란 상태로 만들었습니다. 작게 기부하면 바로 완성됩니다.");
                } else if (args.length >= 2 && args[1].equals("status")) {
                    sender.sendMessage(quests.villageLine());
                    for (String line : quests.stageStatus()) sender.sendMessage(line);
                } else if (args.length >= 2 && args[1].equals("quest")) { // 의뢰 1건 완료분 기여만 흉내 낸다
                    quests.helpVillage(null);
                    sender.sendMessage(quests.villageLine());
                } else if (args.length >= 2 && args[1].equals("complete")) {
                    sender.sendMessage(quests.completeNow() ? "지금 목표를 달성 처리했습니다." : "남은 목표가 없습니다.");
                } else if (args.length >= 3 && args[1].equals("stage")) {
                    // 진행 기록은 그대로 두고 그 단계 구조물만 연출과 함께 짓는다 (시험용, 광장을 덮어씀)
                    if (!quests.previewStage(parseIntOr(args[2], -1))) {
                        sender.sendMessage("짓지 못했습니다: 2~4 단계만, 설계도가 있어야 하고, 다른 단계를 짓는 중이 아니어야 합니다.");
                    }
                } else if (args.length >= 2 && args[1].equals("repair")) {
                    sender.sendMessage("광장 단계 빠진 블록 " + quests.repairStages() + "개를 채웠습니다.");
                } else {
                    sender.sendMessage("/wh village reset | almost | status | quest | complete | stage <2~4> | repair");
                }
            }
            case "hunt" -> hunt.command(sender, args);
            case "hl" -> { // 수렵 섬 동물: /wh hl status | reload | gun | floorlv <단계>  (gun: 포획총 지급, floorlv: 광산 해금용 최고 강화 기록, 시험용)
                String sub = args.length > 1 ? args[1] : "status";
                if (sub.equals("reload")) {
                    huntLife.shutdown(); // 나와 있는 동물을 치우고 새 좌표로 다시 채운다
                    sender.sendMessage("서식지 " + huntLife.load() + "곳, 이동 지점 " + huntNav.load() + "곳, 광맥 " + huntMine.load() + "칸, 광산 문 "
                            + huntFloors.load() + "곳을 다시 읽었습니다");
                }
                else if (sub.equals("floorlv") && sender instanceof Player p && args.length > 2) {
                    int lv = parseIntOr(args[2], -1);
                    if (lv < 0) {
                        sender.sendMessage("/wh hl floorlv <0 이상 강화 단계>");
                        return true;
                    }
                    huntFloors.setBest(p, lv);
                    sender.sendMessage("광산 해금용 최고 강화 기록을 +" + args[2] + " 로 정했습니다 (들고 있는 총이 더 높으면 그쪽을 따릅니다)");
                }
                else if (sub.equals("gun") && sender instanceof Player p) p.getInventory().addItem(huntGear.newGun(), CustomItems.create("capture_dart", 64),
                        huntGear.newHunterGun(), CustomItems.create("hunter_ammo", 64), CustomItems.create("moonstone", 32));
                else if (sub.equals("mounttest")) mounts.selftest(sender);
                else if (sub.equals("dex")) sender.sendMessage("도감 항목: " + dex.stats());
                else if (sub.equals("dexdump")) dex.dump();
                else sender.sendMessage(huntLife.status());
            }
            case "boss" -> { // 시험·관리
                if (args.length >= 2 && args[1].equals("force") && sender instanceof Player p) {
                    boss.force(p, args.length >= 3 ? args[2] : null, args.length >= 4 ? parseIntOr(args[3], 1) : 1);
                } else if (args.length >= 2 && args[1].equals("slab") && sender instanceof Player p) {
                    boss.slab.open(p); // 나르가스 도전 석판 (기록)
                } else if (args.length >= 3 && args[1].equals("pat")) {
                    sender.sendMessage((sender instanceof Player adm && boss.runPattern(adm, args[2])) ? "패턴을 썼습니다: " + args[2]
                            : "쓸 수 없습니다 (보스전 중이고 경기장 안에 사람이 있어야 하며 이름은 " + Boss.PATTERN_NAMES + ")");
                } else if (args.length >= 3 && args[1].equals("model") && args[2].equals("ignis") && sender instanceof Player p) {
                    boss.previewIgnis(p); // 불 보스 모델 미리보기 (60초, 연출이 번갈아 나온다)
                } else if (args.length >= 2 && args[1].equals("props")) {
                    boss.progress.ensureProps();
                    sender.sendMessage("제작대 모델을 다시 세웠습니다 (이미 있으면 그대로).");
                } else if (args.length >= 3 && args[1].equals("setenh") && sender instanceof Player p) {
                    int lv = Math.max(0, Math.min(Enhance.MAX, parseIntOr(args[2], 0)));
                    boolean arm = args.length >= 4 && args[3].equals("armor");
                    int n = boss.enhance.adminSet(p, lv, arm);
                    sender.sendMessage(n == 0 ? (arm ? "입고 있는 방어구가 없습니다" : "강화할 수 있는 무기·총을 손에 들어 주세요")
                            : (arm ? "방어구 " + n + "개를 +" + Math.min(lv, Enhance.ARMOR_MAX) + "로 맞췄습니다" : "손에 든 장비를 +" + lv + "로 맞췄습니다"));
                } else if (args.length >= 2 && args[1].equals("enhance") && sender instanceof Player p) {
                    boss.enhance.open(p);
                } else if (args.length >= 3 && args[1].equals("stone") && sender instanceof Player p) {
                    int st = parseIntOr(args[2], 1);
                    if (st < 1 || st > 3) sender.sendMessage("강화석은 1~3단계입니다");
                    else {
                        boss.progress.giveCustom(p, Enhance.stoneId(st), args.length >= 4 ? parseIntOr(args[3], 1) : 1);
                        sender.sendMessage("강화석 [" + st + "단계]을 받았습니다");
                    }
                } else if (args.length >= 2 && args[1].equals("keytable") && sender instanceof Player p) {
                    boss.progress.openKeyTable(p);
                } else if (args.length >= 4 && args[1].equals("key") && sender instanceof Player p) {
                    String kid = BossProgress.keyId(args[2], parseIntOr(args[3], 1));
                    if (!CustomItems.exists(kid)) sender.sendMessage("그런 열쇠가 없습니다: " + kid);
                    else {
                        boss.progress.giveCustom(p, kid, args.length >= 5 ? parseIntOr(args[4], 1) : 1);
                        sender.sendMessage("열쇠를 받았습니다: " + kid);
                    }
                } else if (args.length >= 5 && args[1].equals("grant")) {
                    Player target = getServer().getPlayerExact(args[2]);
                    Boss.Def gd = Boss.DEFS.get(args[3]);
                    if (target == null || gd == null) sender.sendMessage("사용법: /wh boss grant <닉네임> <root_guardian|frost_giant|moon_witch> <1|2|3>");
                    else {
                        boss.progress.markCleared(target, gd.id(), parseIntOr(args[4], 1));
                        sender.sendMessage(target.getName() + " 님에게 " + gd.name() + " 클리어 기록을 줬습니다 (단계 " + args[4] + ")");
                    }
                } else if (args.length >= 2 && args[1].equals("stop")) {
                    sender.sendMessage(boss.stop() ? "보스전을 중단했습니다." : "진행 중인 보스전이 없습니다.");
                } else if (args.length >= 2 && args[1].equals("open") && sender instanceof Player p) {
                    if (boss.arenas().isEmpty()) sender.sendMessage("등록된 경기장이 없습니다 (config.yml boss.arenas).");
                    else boss.openSelect(p, boss.arenas().get(0));
                } else if (args.length >= 2 && args[1].equals("list")) {
                    for (Boss.Arena a : boss.arenas()) {
                        sender.sendMessage(a.boss + " @ " + a.worldName + " 입구 제단 " + a.ax + "," + a.ay + "," + a.az
                                + " · 전투 섬 중심 " + a.cx + "," + a.cy + "," + a.cz + " 반지름 " + a.radius);
                    }
                    if (boss.arenas().isEmpty()) sender.sendMessage("등록된 경기장이 없습니다 (config.yml boss.arenas).");
                } else {
                    sender.sendMessage("/wh boss list | open (보스 고르는 창) | force [root_guardian|frost_giant|moon_witch] [1|2|3] (열쇠 없이 시작, 단계 선택) | keytable | props | enhance | stone <1~3> [개수] | key <보스> <단계> [개수] | grant <닉네임> <보스> <단계> | pat <패턴> (진행 중 보스가 패턴 즉시 사용) | stop");
                }
            }
            case "income" -> { // 수익 기록: /wh income [분] (기본 30분)
                int minutes = 30;
                if (args.length >= 2) {
                    try {
                        minutes = Math.max(1, Integer.parseInt(args[1]));
                    } catch (NumberFormatException ignored) { }
                }
                for (String line : IncomeLog.summary(this, minutes)) sender.sendMessage(line);
            }
            case "removenpc" -> {
                if (!(sender instanceof Player p)) {
                    return true;
                }
                int n = 0;
                List<Entity> near = p.getNearbyEntities(3, 3, 3);
                for (Entity e : near) {
                    if (e instanceof Villager v && v.getPersistentDataContainer().has(shopKey, PersistentDataType.STRING)) {
                        v.remove();
                        n++;
                    }
                }
                sender.sendMessage("상인 " + n + "명을 제거했습니다.");
            }
            case "fx" -> { // 무기 스킬 이펙트 모델 미리보기 (쿨타임·피해 없음): /wh fx <무기id|all|clear|list>
                if (!(sender instanceof Player p)) return true;
                String which = args.length >= 2 ? args[1] : "list";
                if (which.equals("clear")) {
                    weapons.fx.shutdown();
                    sender.sendMessage("무기 이펙트 표시를 모두 지웠습니다.");
                } else if (which.equals("all")) {
                    long delay = 0;
                    for (String id : WeaponFx.SKILLS) {
                        getServer().getScheduler().runTaskLater(this, () -> {
                            if (p.isOnline()) weapons.fx.preview(p, id);
                        }, delay);
                        delay += 60;
                    }
                    sender.sendMessage("10종을 3초 간격으로 보여 줍니다.");
                } else if (which.equals("list")) {
                    sender.sendMessage("/wh fx <" + String.join("|", WeaponFx.SKILLS) + "|all|clear>  (표시 중 " + weapons.fx.active() + "개)");
                } else if (!weapons.fx.preview(p, which)) {
                    sender.sendMessage("그런 무기 스킬이 없습니다: " + which);
                }
            }
            case "nmodel" -> { // 나르가스 본체 미리보기 (전투·피해 없음): /wh nmodel [clear]
                if (!(sender instanceof Player p)) return true;
                if (nargasPreview == null) nargasPreview = new NargasPreview(this);
                if (args.length >= 2 && args[1].equals("clear")) {
                    nargasPreview.clear();
                    sender.sendMessage("나르가스 미리보기를 모두 지웠습니다.");
                } else {
                    nargasPreview.model(p);
                }
            }
            case "nfx" -> { // 나르가스 연출 모델 미리보기: /wh nfx <이름|all|list|clear>
                if (!(sender instanceof Player p)) return true;
                if (nargasPreview == null) nargasPreview = new NargasPreview(this);
                String which = args.length >= 2 ? args[1] : "list";
                if (which.equals("clear")) {
                    nargasPreview.clear();
                    sender.sendMessage("나르가스 미리보기를 모두 지웠습니다.");
                } else if (which.equals("all")) {
                    nargasPreview.all(p);
                } else if (which.equals("list")) {
                    sender.sendMessage("/wh nfx <" + String.join("|", NargasPreview.names()) + "|all|clear>  (표시 중 " + nargasPreview.active() + "개)");
                } else if (!nargasPreview.fx(p, which)) {
                    sender.sendMessage("그런 연출 모델이 없습니다: " + which);
                }
            }
            case "items" -> {
                if (sender instanceof Player p) browser.open(p, 0);
            }
            case "give" -> {
                if (!(sender instanceof Player p) || args.length < 2 || !CustomItems.exists(args[1])) {
                    sender.sendMessage("게임 안에서: /wh give <아이템> [개수]  (아이템: " + CustomItems.DEFS.keySet() + ")");
                    return true;
                }
                int n = args.length >= 3 ? Integer.parseInt(args[2]) : 1;
                p.getInventory().addItem(CustomItems.create(args[1], n));
            }
            case "shop" -> {
                if (sender instanceof Player p && args.length >= 2 && shops.shopIds().contains(args[1])) {
                    shops.open(p, args[1]);
                }
            }
            case "level" -> { // 테스트용: /wh level <axe|pickaxe|hoe|shovel|fishing|combat> <1~50>
                SkillType t = null;
                try {
                    if (args.length >= 3) t = SkillType.valueOf(args[1].toUpperCase());
                } catch (IllegalArgumentException ignored) {
                }
                if (!(sender instanceof Player p) || t == null || !args[2].matches("[0-9]+")) {
                    sender.sendMessage("게임 안에서: /wh level <axe|pickaxe|hoe|shovel|fishing|combat> <1~" + SkillType.MAX_LEVEL + ">");
                    return true;
                }
                int lv = Math.max(1, Math.min(SkillType.MAX_LEVEL, Integer.parseInt(args[2])));
                skills.setLevel(p, t, lv);
                sender.sendMessage(t.tool + " 숙련도를 Lv." + lv + "로 맞췄습니다. " + t.skill + ": " + t.describe(lv));
            }
            case "tpallow", "tpdeny" -> { // 좌표 이동(/tppos)만 허락하거나 거두기
                if (args.length < 2) {
                    sender.sendMessage("사용법: /wh " + args[0] + " <플레이어>");
                    return true;
                }
                org.bukkit.OfflinePlayer target = getServer().getOfflinePlayerIfCached(args[1]);
                if (target == null) {
                    sender.sendMessage("서버에 한 번이라도 들어온 플레이어만 됩니다: " + args[1]);
                    return true;
                }
                boolean allow = args[0].equals("tpallow");
                tpGrants.set(target, allow);
                sender.sendMessage(args[1] + (allow
                        ? ": 좌표 이동(/tppos x y z)을 허락했습니다. OP는 필요 없습니다. 미니맵 순간이동 명령을 /tppos {x} {y} {z} 로 바꾸게 하세요."
                        : ": 좌표 이동 허락을 거뒀습니다."));
            }
            case "crafttest" -> { // 관리자 점검: 모든 우드헤이븐 조합법이 서버에서 결과를 내는지
                for (String line : recipes.selfTest(getServer().getWorlds().get(0))) sender.sendMessage(line);
            }
            case "menutest" -> { // 관리자 점검: 메뉴의 인벤토리 숨기기 장치가 이 서버에서 동작하는지
                for (String line : FakeInventory.selfTest()) sender.sendMessage(line);
            }
            case "enchtest" -> { // 관리자 점검: 전용 인챈트가 제대로 등록되고 마법부여대/램프로 나뉘어 있는지
                for (String line : LampEnchants.selfTest()) sender.sendMessage(line);
            }
            case "tplist" -> {
                List<String> names = tpGrants.all().stream()
                        .map(id -> java.util.Objects.requireNonNullElse(getServer().getOfflinePlayer(id).getName(), id.toString()))
                        .toList();
                sender.sendMessage("좌표 이동 허락: " + (names.isEmpty() ? "(없음)" : String.join(", ", names)));
            }
            default -> sender.sendMessage("알 수 없는 명령입니다.");
        }
        return true;
    }

    private static int parseIntOr(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
