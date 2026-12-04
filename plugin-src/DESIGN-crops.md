# Design review request: custom crops, food, weapons, recipes (WoodhavenCore, Paper 1.21.10)

Context: 2-player survival server, existing plugin in src/kr/woodhaven/core (shops in won via EssentialsX,
proficiency skills incl. hoe "harvest" skill, spawn protection). Clients are vanilla 1.21.10 (+ optional client mods).

## Resource pack
- Plugin runs a tiny com.sun.net.httpserver on port 25566 serving plugins/WoodhavenCore/pack.zip (SHA-1 computed at
  startup). On PlayerJoinEvent: url = "http://" + player.getVirtualHost().getHostString() + ":25566/pack.zip",
  player.setResourcePack(uuid, url, sha1, prompt, false). Players connect via localhost or a Hamachi 25.x address.
- 1.21.4+ item model definitions: assets/woodhaven/items/<id>.json -> models/item/<id>.json (item/generated or
  item/handheld). Crop stage models: models/block/<crop>_stage<n>.json with parent minecraft:block/crop.

## Custom items
- Each custom item = vanilla base Material + item_model woodhaven:<id> (ItemMeta#setItemModel) + custom name/lore +
  PDC string woodhaven:item=<id>. Seeds base WHEAT_SEEDS, produce base APPLE/BEETROOT/BAKED_POTATO/SWEET_BERRIES,
  dishes base BEETROOT_SOUP/MUSHROOM_STEW/BREAD/etc (vanilla food values), strawberry cake base CAKE (placeable).
- Generic guards: custom items cannot be placed as blocks (except the cake), cannot plant vanilla crops,
  cannot be used as vanilla crafting ingredients (PrepareItemCraftEvent: if any ingredient has the PDC and the
  recipe key is not ours -> null result).

## Custom crops (5: tomato, cabbage, corn, onion, strawberry), 4 stages
- Plant: right-click top of vanilla FARMLAND with custom seed, block above must be air. Limit 64 custom crops per
  chunk (counted from an in-memory index chunkKey -> crops, built from EntitiesLoadEvent/EntitiesUnloadEvent).
- Visual + data: one ItemDisplay entity per crop at block center, persistent, item = PAPER with stage item_model,
  PDC: crop id, planted game time (World#getGameTime). No block placed in the crop cell.
- Growth: repeating task every 100 ticks over indexed crops: stage = min(3, (gameTime - planted) / stageTicks);
  update item when stage changes. Bone meal = planted -= stageTicks. If block below is not farmland -> drop seed,
  remove. Growth catches up after chunk reload because it is computed from game time.
- Interaction: no hitbox, so on PlayerInteractEvent (LEFT/RIGHT click air/block) ray-trace the player's eye ray
  against BoundingBoxes of crops in nearby chunks (closer than the vanilla hit block). Left click: break (mature ->
  produce + seeds, else 1 seed). Right click mature: harvest and replant. Right click with bone meal: grow.
  Cancel the event when a crop was hit. Protect: cancel trampling of farmland under a crop, cancel BlockPlace into
  a crop cell, farmland break pops the crop. Spawn protection region respected.
- Hoe skill harvests custom crops in radius too. Grass/fern breaking: 4% chance to drop a random custom seed.

## Food, weapons, recipes
- Dishes: PlayerItemConsumeEvent adds short potion effects by PDC id.
- Weapons (5): base iron sword/axe with attribute modifiers (ATTACK_DAMAGE, ATTACK_SPEED, ENTITY_INTERACTION_RANGE,
  ATTACK_KNOCKBACK, BLOCK_BREAK_SPEED). Effects: heal 2 HP on kill; slowness 2s on hit.
- Recipes registered with NamespacedKeys (shaped/shapeless/furnace/smoker/campfire using RecipeChoice.ExactChoice
  for custom ingredients). Not auto-discovered; CraftItemEvent -> discoverRecipe.

## Farmer shop
- Shop offers gain optional custom item ids ("woodhaven:tomato_seeds") and a sell mode: clicking a sell offer sells
  every matching item in the inventory (PDC id match for custom, plain vanilla match otherwise) for price/amount
  per unit via EssentialsX Economy.add.

## Questions
1. Paper API pitfalls (ItemDisplay persistence, EntitiesLoadEvent timing, setResourcePack with virtual host, ExactChoice
   matching with PDC/item_model, PrepareItemCraftEvent guard, attribute modifiers replacing defaults)?
2. Exploits/dupes (crop harvest + hoe skill, bone meal, sell loop with shop buy prices, cake placement)?
3. Performance concerns at 64 displays per chunk and the 100-tick task + ray tests?
Keep it concise and prioritized.
