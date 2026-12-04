"""설계도 미리보기: 블록을 정육면체로 단순화한 등각 렌더 (정면 + 뒷면 2방향)."""
import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt
import numpy as np

COLORS = {
    "spruce_planks": "#7a5a36", "spruce_log": "#3d2b1a", "stripped_spruce_log": "#9c7448",
    "spruce_stairs": "#6b4d2c", "spruce_slab": "#6b4d2c", "spruce_fence": "#5e4326",
    "spruce_trapdoor": "#5a3f22", "spruce_door": "#5a3f22",
    "dark_oak_planks": "#3e2a16", "dark_oak_stairs": "#3a2714", "dark_oak_slab": "#3a2714",
    "birch_planks": "#d8c792",
    "cobblestone": "#8a8a8a", "mossy_cobblestone": "#6f8060", "stone_bricks": "#9a9a9a",
    "mossy_stone_bricks": "#76866a",
    "glass_pane": "#bfe3f0", "lantern": "#ffcc44", "campfire": "#ff7a1a", "barrel": "#8a6238",
    "moss_block": "#5c7d34", "poppy": "#d23030", "oxeye_daisy": "#f4f4f0", "fern": "#4f8a3a",
    "ladder": "#9b7a4a",
    "water": "#3a6fd8", "grass_block": "#6aa84f", "gravel": "#8f8783", "andesite": "#a3a3a3",
    "coarse_dirt": "#6b4f35", "hay_block": "#d9b44a", "spruce_sign": "#7a5a36", "spruce_wall_sign": "#7a5a36",
    "firefly_bush": "#9ccc65", "cornflower": "#4466dd", "lily_of_the_valley": "#ffffff", "azure_bluet": "#e8eef8",
    "dark_oak_log": "#2e2214", "birch_log": "#e0dcc8", "oak_log": "#6b5233", "calcite": "#e6e6e0",
    "deepslate_tile_stairs": "#3a3a40", "deepslate_tile_slab": "#3a3a40", "deepslate_tiles": "#3a3a40",
    "glass": "#cfeaf2", "polished_andesite": "#9da09d", "red_wool": "#b02e26", "white_wool": "#e9ecec",
    "yellow_wool": "#f8c527", "green_wool": "#5e7c16", "red_carpet": "#b02e26", "white_carpet": "#e9ecec",
    "yellow_carpet": "#f8c527", "green_carpet": "#5e7c16", "light_blue_carpet": "#3ab3da",
    "brown_carpet": "#835432", "red_wall_banner": "#b02e26", "yellow_wall_banner": "#f8c527",
    "green_wall_banner": "#5e7c16", "blue_wall_banner": "#3c44aa", "birch_planks": "#d8c792",
    "dark_oak_log": "#2e2214", "stripped_dark_oak_log": "#4a3324", "bookshelf": "#8a6238",
    "iron_bars": "#8c8c8c", "lava_cauldron": "#ff6a00", "water_cauldron": "#3a6fd8", "anvil": "#444444",
    "cherry_log": "#5c2a35", "pale_oak_log": "#c9c2bb", "tuff_bricks": "#6d6e66", "stonecutter": "#7d7d7d",
    "loom": "#a88b5e", "lectern": "#8a6238", "chiseled_bookshelf": "#8a6238", "blast_furnace": "#505050",
    "grindstone": "#8c8c8c", "composter": "#7a5a36", "allium": "#b878e0", "flowering_azalea": "#7a9a3a",
}
THIN = {"glass_pane", "spruce_fence", "spruce_trapdoor", "lantern", "poppy", "oxeye_daisy", "fern", "ladder",
        "spruce_sign", "spruce_wall_sign", "water", "firefly_bush", "cornflower", "lily_of_the_valley", "azure_bluet"}


def render(b, path):
    path.parent.mkdir(exist_ok=True)
    xs, ys, zs = zip(*b.b)
    x0, y0, z0 = min(xs), min(ys), min(zs)
    shape = (max(xs) - x0 + 1, max(zs) - z0 + 1, max(ys) - y0 + 1)
    filled = np.zeros(shape, bool)
    colors = np.zeros(shape + (4,))
    for (x, y, z), (bid, _) in b.b.items():
        i = (x - x0, z - z0, y - y0)
        rgb = matplotlib.colors.to_rgb(COLORS.get(bid, "#ff00ff"))
        filled[i] = True
        colors[i] = (*rgb, 0.55 if bid in THIN else 1.0)
    fig = plt.figure(figsize=(14, 7))
    # 정면(북쪽, -z)이 보이는 각도와 뒤쪽(남동)에서 보는 각도
    for k, azim in enumerate((-125, 55)):
        ax = fig.add_subplot(1, 2, k + 1, projection="3d")
        ax.voxels(filled, facecolors=colors, edgecolor=(0, 0, 0, 0.15), linewidth=0.3)
        ax.set_box_aspect(shape)
        ax.view_init(elev=22, azim=azim)
        ax.set_axis_off()
        ax.set_title(("정면 (북쪽)" if k == 0 else "뒷면 (남동쪽)"), fontname="Malgun Gothic")
    fig.suptitle(b.title, fontname="Malgun Gothic", fontsize=15)
    fig.tight_layout()
    fig.savefig(path, dpi=90)
    plt.close(fig)
