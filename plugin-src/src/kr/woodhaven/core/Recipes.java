package kr.woodhaven.core;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.CampfireRecipe;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.SmokingRecipe;

/**
 * 우드헤이븐 조합법. 상점에서 파는 레시피 아이템(지식의 책)을 우클릭해 배운 것만 제작대에서 만들 수 있다
 * (ItemEffects.onPrepare가 막는다). 굽기(구운 옥수수)는 배울 필요 없다.
 * 레시피 키 = 결과 아이템 id. 커스텀 재료는 항상 CustomItems.create로 만든 것과 정확히 같아야 한다 (ExactChoice).
 */
final class Recipes implements org.bukkit.event.Listener {

    private final WoodhavenPlugin plugin;
    /** 등록한 조합법 전부: /reload(데이터팩 다시 읽기) 때 서버가 지우므로 다시 넣는다 */
    private final java.util.List<Recipe> added = new java.util.ArrayList<>();

    /** 배울 필요 없는 조합법 (농사 도구와 솥) */
    private static final java.util.Set<String> FREE = java.util.Set.of("compost", "watering_can", "watering_can_2", "watering_can_3", "cooking_pot", "sprinkler", "sprinkler_2", "sprinkler_3");

    private static NamespacedKey LEARNED, MIGRATED;

    Recipes(WoodhavenPlugin plugin) {
        this.plugin = plugin;
        CustomItems.recipeNamespace = plugin.getName().toLowerCase();
        LEARNED = new NamespacedKey(plugin, "learned_recipes");
        MIGRATED = new NamespacedKey(plugin, "recipes_migrated");
    }

    // 레시피북에는 모든 조합법이 보이지만(어떻게 만드는지 미리 볼 수 있게), 만들려면 설계도·요리책으로 '배워야' 한다.
    // 배운 목록은 바닐라 해금과 따로 플레이어 데이터에 저장한다. 탄약은 배울 필요 없다.

    private static java.util.Set<String> learnedSet(org.bukkit.entity.Player p) {
        String s = p.getPersistentDataContainer().get(LEARNED, org.bukkit.persistence.PersistentDataType.STRING);
        java.util.Set<String> set = new java.util.LinkedHashSet<>();
        if (s != null && !s.isEmpty()) set.addAll(java.util.Arrays.asList(s.split(",")));
        return set;
    }

    static boolean learned(org.bukkit.entity.Player p, NamespacedKey key) {
        return Guns.AMMO.containsKey(key.getKey()) || FREE.contains(key.getKey()) || learnedSet(p).contains(key.getKey());
    }

    static void learn(org.bukkit.entity.Player p, NamespacedKey key) {
        java.util.Set<String> set = learnedSet(p);
        set.add(key.getKey());
        p.getPersistentDataContainer().set(LEARNED, org.bukkit.persistence.PersistentDataType.STRING, String.join(",", set));
        p.discoverRecipe(key);
    }

    /** 접속하면 모든 조합법을 레시피북에 보여 준다. 처음 한 번은 이미 바닐라 방식으로 배워 둔 것을 '배운 목록'으로 옮긴다 */
    @org.bukkit.event.EventHandler
    public void onJoinRecipes(org.bukkit.event.player.PlayerJoinEvent e) {
        org.bukkit.entity.Player p = e.getPlayer();
        var pdc = p.getPersistentDataContainer();
        java.util.List<NamespacedKey> keys = new java.util.ArrayList<>();
        for (Recipe r : added) {
            if (r instanceof org.bukkit.Keyed k) keys.add(k.getKey());
        }
        if (!pdc.has(MIGRATED, org.bukkit.persistence.PersistentDataType.BYTE)) {
            java.util.Set<String> set = learnedSet(p);
            for (NamespacedKey k : keys) if (p.hasDiscoveredRecipe(k)) set.add(k.getKey());
            pdc.set(LEARNED, org.bukkit.persistence.PersistentDataType.STRING, String.join(",", set));
            pdc.set(MIGRATED, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
        }
        p.discoverRecipes(keys);
    }

    private NamespacedKey key(String id) {
        return new NamespacedKey(plugin, id);
    }

    private static RecipeChoice custom(String id) {
        // 작물은 황금 품종도 같은 재료로 쓴다 (요리 등급이 오른다)
        if (CustomItems.DEFS.containsKey("gold_" + id)) {
            return new RecipeChoice.ExactChoice(CustomItems.create(id, 1), CustomItems.create("gold_" + id, 1));
        }
        return new RecipeChoice.ExactChoice(CustomItems.create(id, 1));
    }

    private void add(Recipe r, String id, boolean weapon) {
        addTracked(r);
        CustomItems.RECIPES.put(id, new CustomItems.RecipeInfo(CustomItems.DEFS.get(id).name(), weapon));
    }

    /** 모양 없는 요리. 재료: Material 또는 커스텀 id 문자열 */
    private void dish(String id, int count, Object... ingredients) {
        ShapelessRecipe r = new ShapelessRecipe(key(id), CustomItems.create(id, count));
        for (Object o : ingredients) {
            if (o instanceof Material m) r.addIngredient(m);
            else r.addIngredient(custom((String) o));
        }
        add(r, id, false);
    }

    /** 모양 있는 조합. pairs = 글자, 재료(Material 또는 커스텀 id) 반복 */
    private void shaped(String id, boolean weapon, String[] shape, Object... pairs) {
        ShapedRecipe r = new ShapedRecipe(key(id), CustomItems.create(id, 1));
        r.shape(shape);
        for (int i = 0; i < pairs.length; i += 2) {
            char c = (Character) pairs[i];
            if (pairs[i + 1] instanceof Material m) r.setIngredient(c, m);
            else if ("#planks".equals(pairs[i + 1])) r.setIngredient(c, new RecipeChoice.MaterialChoice(org.bukkit.Tag.PLANKS));
            else r.setIngredient(c, custom((String) pairs[i + 1]));
        }
        add(r, id, weapon);
    }

    private void ammo(String id, int count, Material... ingredients) {
        ShapelessRecipe r = new ShapelessRecipe(key(id), CustomItems.create(id, count));
        for (Material m : ingredients) r.addIngredient(m);
        addTracked(r); // 레시피 책은 만들지 않는다 (상점에서 팔지 않음)
    }

    /** 관리자 점검: 각 조합법의 재료를 모양대로 놓았을 때 서버가 결과를 내는지 (배움 여부와 상관없이) */
    java.util.List<String> selfTest(org.bukkit.World world) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (Recipe r : added) {
            org.bukkit.inventory.ItemStack[] m = new org.bukkit.inventory.ItemStack[9];
            if (r instanceof ShapedRecipe sr) {
                String[] shape = sr.getShape();
                for (int y = 0; y < shape.length; y++) {
                    for (int x = 0; x < shape[y].length(); x++) {
                        RecipeChoice c = sr.getChoiceMap().get(shape[y].charAt(x));
                        if (c != null) m[y * 3 + x] = sample(c);
                    }
                }
            } else if (r instanceof ShapelessRecipe sl) {
                int i = 0;
                for (RecipeChoice c : sl.getChoiceList()) m[i++] = sample(c);
            } else {
                continue;
            }
            org.bukkit.inventory.ItemStack res = plugin.getServer().craftItem(m.clone(), world);
            String id = ((org.bukkit.Keyed) r).getKey().getKey();
            out.add((res != null && !res.getType().isAir() ? "OK   " : "FAIL ") + id + " -> " + (res == null ? "null" : res.getType()));
        }
        return out;
    }

    private static org.bukkit.inventory.ItemStack sample(RecipeChoice c) {
        if (c instanceof RecipeChoice.MaterialChoice mc) return new org.bukkit.inventory.ItemStack(mc.getChoices().get(0));
        if (c instanceof RecipeChoice.ExactChoice ec) return ec.getChoices().get(0).clone();
        return null;
    }

    private void addTracked(Recipe r) {
        plugin.getServer().addRecipe(r);
        added.add(r);
    }

    /** /reload 로 데이터팩을 다시 읽으면 플러그인 조합법이 사라진다 → 빠진 것만 다시 넣고, 접속자에게 배운 것을 다시 알려 준다 */
    @org.bukkit.event.EventHandler
    public void onResourcesReloaded(io.papermc.paper.event.server.ServerResourcesReloadedEvent e) {
        int n = 0;
        for (Recipe r : added) {
            NamespacedKey k = ((org.bukkit.Keyed) r).getKey();
            if (plugin.getServer().getRecipe(k) == null) {
                plugin.getServer().addRecipe(r, false);
                n++;
            }
        }
        if (n > 0) {
            plugin.getServer().updateRecipes();
            plugin.getLogger().info("Re-registered " + n + " recipes after resource reload");
        }
    }

    void register() {
        // ---- 요리
        dish("tomato_soup", 1, Material.BOWL, "tomato", "tomato", "tomato");
        dish("onion_soup", 1, Material.BOWL, "onion", "onion", Material.BROWN_MUSHROOM);
        dish("cabbage_roll", 2, "cabbage", "onion", Material.COOKED_PORKCHOP);
        dish("veggie_stew", 1, Material.BOWL, Material.CARROT, Material.POTATO, "onion", "cabbage");
        dish("tomato_pasta", 1, Material.BOWL, Material.WHEAT, Material.WHEAT, "tomato", "tomato", "onion");
        dish("corn_chowder", 1, Material.BOWL, "corn", "corn", Material.MILK_BUCKET);
        dish("fish_platter", 1, Material.COOKED_COD, Material.COOKED_SALMON, "cabbage", "tomato");
        dish("strawberry_toast", 2, Material.BREAD, "strawberry", "strawberry", Material.SUGAR);
        dish("onion_pie", 1, "onion", "onion", Material.EGG, Material.WHEAT);
        dish("strawberry_milk", 1, Material.GLASS_BOTTLE, Material.MILK_BUCKET, "strawberry", "strawberry",
                Material.SUGAR);
        dish("honey_corn", 1, "grilled_corn", Material.HONEY_BOTTLE);
        // ---- 새 요리 (고추·마늘·블루베리·쌀)
        dish("spicy_stew", 1, Material.BOWL, "pepper", "pepper", "onion", "tomato");
        dish("garlic_rice", 1, Material.BOWL, "rice", "rice", "garlic", Material.EGG);
        dish("blueberry_pie", 1, "blueberry", "blueberry", "blueberry", Material.WHEAT, Material.EGG, Material.SUGAR);
        dish("rice_ball", 2, "rice", "rice", "rice", Material.COOKED_COD);
        dish("curry_rice", 1, Material.BOWL, "rice", "pepper", "onion", "tomato", Material.COOKED_CHICKEN);
        dish("garlic_bread", 2, Material.BREAD, "garlic", "garlic", Material.MILK_BUCKET);
        dish("blueberry_smoothie", 1, Material.GLASS_BOTTLE, Material.MILK_BUCKET, "blueberry", "blueberry", Material.SUGAR);
        dish("pepper_chicken", 1, Material.COOKED_CHICKEN, "pepper", "pepper", "garlic");
        dish("rice_porridge", 1, Material.BOWL, "rice", "rice", Material.EGG);
        dish("blueberry_pancake", 2, Material.WHEAT, Material.WHEAT, Material.EGG, "blueberry", Material.MILK_BUCKET);
        shaped("corn_bread", false, new String[]{"CCC"}, 'C', "corn");
        shaped("strawberry_cake", false, new String[]{"MMM", "SES", "WWW"},
                'M', Material.MILK_BUCKET, 'S', "strawberry", 'E', Material.EGG, 'W', Material.WHEAT);

        // ---- 농사 도구 (배울 필요 없음)
        ShapelessRecipe compost = new ShapelessRecipe(key("compost"), CustomItems.create("compost", 2));
        compost.addIngredient(Material.BONE_MEAL);
        compost.addIngredient(Material.SHORT_GRASS);
        compost.addIngredient(Material.ROTTEN_FLESH);
        addTracked(compost);
        ShapedRecipe can = new ShapedRecipe(key("watering_can"), CustomItems.create("watering_can", 1));
        can.shape("I  ", "IBI", " I ");
        can.setIngredient('I', Material.IRON_INGOT);
        can.setIngredient('B', Material.BUCKET);
        addTracked(can);
        shaped("watering_can_2", false, new String[]{"G  ", "GBG", " G "},
                'G', Material.GOLD_INGOT, 'B', Material.BUCKET);
        shaped("watering_can_3", false, new String[]{"D  ", "DBD", " D "},
                'D', Material.DIAMOND, 'B', Material.BUCKET);
        ShapelessRecipe spr = new ShapelessRecipe(key("sprinkler"), CustomItems.create("sprinkler", 1));
        spr.addIngredient(Material.COPPER_INGOT);
        spr.addIngredient(Material.IRON_INGOT);
        spr.addIngredient(Material.IRON_INGOT);
        spr.addIngredient(Material.REDSTONE);
        addTracked(spr);
        ShapelessRecipe spr2 = new ShapelessRecipe(key("sprinkler_2"), CustomItems.create("sprinkler_2", 1));
        spr2.addIngredient(custom("sprinkler"));
        spr2.addIngredient(Material.GOLD_INGOT);
        spr2.addIngredient(Material.GOLD_INGOT);
        spr2.addIngredient(Material.QUARTZ);
        spr2.addIngredient(Material.QUARTZ);
        addTracked(spr2);
        ShapelessRecipe spr3 = new ShapelessRecipe(key("sprinkler_3"), CustomItems.create("sprinkler_3", 1));
        spr3.addIngredient(custom("sprinkler_2"));
        spr3.addIngredient(Material.DIAMOND);
        spr3.addIngredient(Material.DIAMOND);
        spr3.addIngredient(Material.GOLD_INGOT);
        spr3.addIngredient(Material.AMETHYST_SHARD);
        addTracked(spr3);
        ShapedRecipe pot = new ShapedRecipe(key("cooking_pot"), CustomItems.create("cooking_pot", 1));
        pot.shape("I I", "ICI", "LLL");
        pot.setIngredient('I', Material.IRON_INGOT);
        pot.setIngredient('C', Material.CAULDRON);
        pot.setIngredient('L', Material.CAMPFIRE);
        addTracked(pot);

        // ---- 굽기 (배울 필요 없음)
        RecipeChoice corn = custom("corn");
        var server = plugin.getServer();
        addTracked(new FurnaceRecipe(key("grilled_corn_furnace"), CustomItems.create("grilled_corn", 1), corn, 0.35f, 200));
        addTracked(new SmokingRecipe(key("grilled_corn_smoker"), CustomItems.create("grilled_corn", 1), corn, 0.35f, 100));
        addTracked(new CampfireRecipe(key("grilled_corn_campfire"), CustomItems.create("grilled_corn", 1), corn, 0.35f, 600));

        // ---- 무기
        shaped("forest_sword", true, new String[]{"M", "I", "S"},
                'M', Material.MOSS_BLOCK, 'I', Material.IRON_INGOT, 'S', Material.STICK);
        shaped("woodsman_greataxe", true, new String[]{"III", "IS ", " S "}, 'I', Material.IRON_INGOT, 'S', Material.STICK);
        shaped("lake_harpoon", true, new String[]{"  P", " S ", "S  "}, 'P', Material.PRISMARINE_SHARD, 'S', Material.STICK);
        shaped("smith_hammer", true, new String[]{"III", "III", " S "}, 'I', Material.IRON_INGOT, 'S', Material.STICK);
        shaped("frost_dagger", true, new String[]{"  P", " I ", "S  "},
                'P', Material.PACKED_ICE, 'I', Material.IRON_INGOT, 'S', Material.STICK);
        shaped("moonlight_rapier", true, new String[]{"  A", " A ", "S  "}, 'A', Material.AMETHYST_SHARD, 'S', Material.STICK);
        shaped("wolf_machete", true, new String[]{" I", " I", "BS"},
                'I', Material.IRON_INGOT, 'B', Material.BONE, 'S', Material.STICK);
        shaped("steel_claymore", true, new String[]{" B ", " B ", "ISI"},
                'B', Material.IRON_BLOCK, 'I', Material.IRON_INGOT, 'S', Material.STICK);
        shaped("shadow_dagger", true, new String[]{"  O", " I ", "S  "},
                'O', Material.OBSIDIAN, 'I', Material.IRON_INGOT, 'S', Material.STICK);
        shaped("storm_harpoon", true, new String[]{"  L", " S ", "S P"},
                'L', Material.LIGHTNING_ROD, 'S', Material.STICK, 'P', Material.PRISMARINE_SHARD);

        // ---- 총 (대장장이의 설계도로 배운다). 판자는 어떤 나무든 된다 ("#planks")
        shaped("pistol", true, new String[]{"III", " GP"}, 'I', Material.IRON_INGOT, 'G', Material.GUNPOWDER,
                'P', "#planks");
        shaped("revolver", true, new String[]{"III", " CG", "  P"}, 'I', Material.IRON_INGOT, 'C', Material.COPPER_INGOT,
                'G', Material.GUNPOWDER, 'P', "#planks");
        shaped("assault_rifle", true, new String[]{"IIB", "PGR", " I "}, 'I', Material.IRON_INGOT, 'B', Material.IRON_BLOCK,
                'P', "#planks", 'G', Material.GUNPOWDER, 'R', Material.REDSTONE);
        shaped("shotgun", true, new String[]{"II ", "PGI", "PP "}, 'I', Material.IRON_INGOT, 'G', Material.GUNPOWDER,
                'P', "#planks");
        shaped("sniper", true, new String[]{"SAS", "IBI", "PG "}, 'S', Material.SPYGLASS, 'A', Material.AMETHYST_SHARD,
                'I', Material.IRON_INGOT, 'B', Material.IRON_BLOCK, 'P', "#planks", 'G', Material.GUNPOWDER);
        shaped("hunting_rifle", true, new String[]{"III", "LGP", "P  "}, 'I', Material.IRON_INGOT, 'L', Material.LEATHER,
                'G', Material.GUNPOWDER, 'P', "#planks");
        // ---- 탄약 (배울 필요 없음: 접속하면 모두 알게 된다, Guns.onJoin)
        ammo("pistol_ammo", 8, Material.IRON_NUGGET, Material.IRON_NUGGET, Material.GUNPOWDER);
        ammo("rifle_ammo", 6, Material.COPPER_INGOT, Material.IRON_NUGGET, Material.GUNPOWDER);
        ammo("shotgun_shell", 4, Material.PAPER, Material.IRON_NUGGET, Material.IRON_NUGGET, Material.GUNPOWDER);
    }
}
