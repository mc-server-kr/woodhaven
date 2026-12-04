"""NargasPatterns 에 연출 모델 호출을 더한다 (한 번만 실행하는 패치 도구). 기존 파티클·예고·판정은 그대로 두고 모델을 그 위에 얹는다."""
from pathlib import Path

P = Path(__file__).parent / "src" / "kr" / "woodhaven" / "core" / "NargasPatterns.java"
s = P.read_text(encoding="utf-8")
assert "NargasFx nfx" not in s, "이미 적용됨"


def rep(a, b, count=1):
    global s
    assert s.count(a) >= 1, a[:80]
    s = s.replace(a, b, count)


# ---------------------------------------------------------------- 필드·도구
rep("import org.bukkit.entity.Entity;\n", "import org.bukkit.entity.Entity;\nimport org.bukkit.entity.ItemDisplay;\n")
rep("        final Map<UUID, Target> targets = new HashMap<>();\n",
    "        final Map<UUID, Target> targets = new HashMap<>();\n"
    "        // 연출 모델: 보호막, 분신 모델, 심장 주변, 만조 수면, 조수 시계\n"
    "        UUID shieldFx, tideFx, clockRing, clockHand, markFx;\n"
    "        final Map<UUID, NargasModel> decoyModels = new HashMap<>();\n"
    "        final List<UUID> heartFx = new ArrayList<>();\n")
rep("    private final Random random = new Random();\n\n    NargasPatterns(Boss boss, WoodhavenPlugin plugin) {\n        this.boss = boss;\n        this.plugin = plugin;\n    }\n",
    '''    private final Random random = new Random();
    private final NargasFx nfx;
    private static final String[] PEARL_KEY = {"red", "blue", "green", "yellow"};

    NargasPatterns(Boss boss, WoodhavenPlugin plugin) {
        this.boss = boss;
        this.plugin = plugin;
        this.nfx = new NargasFx(plugin);
    }

    // ------------------------------------------------------------ 연출 모델 도구 (모델이 없거나 꺼져 있으면 null: 패턴은 파티클·판정만으로 계속된다)

    /** 연출 모델 하나를 세운다. dir 은 모델 +Z 가 향할 방향(null 이면 그대로) */
    private ItemDisplay mdl(Boss.Fight f, Location at, Vector dir, String model, float mx, float my, float mz) {
        return nfx.spawn(f.fx, at, dir == null ? 0f : NargasFx.yawFor(dir), model, mx, my, mz);
    }

    private void gone(ItemDisplay d, long ticks) {
        if (d == null) return;
        later(ticks, () -> nfx.remove(d));
    }

    private void anim(Boss.Fight f, String kind) {
        if (!(f.model instanceof NargasModel nm)) return;
        switch (kind) {
            case "cast" -> nm.cast(30);
            case "windup" -> nm.windup(20);
            default -> nm.roar(30);
        }
    }

    private static String animOf(String id) {
        return switch (id) {
            case "cannon", "thunder", "cage", "reflect" -> "cast";
            case "summon", "heart" -> "windup";
            default -> "roar";
        };
    }

    private void endShield(Boss.Fight f, boolean broken) {
        State st = f.ng;
        if (st.shieldFx == null) return;
        Entity e = Bukkit.getEntity(st.shieldFx);
        st.shieldFx = null;
        if (!(e instanceof ItemDisplay d)) return;
        if (broken) {
            nfx.swap(d, "shield_break");
            nfx.set(d, "shield_break", 1.35f, 1.35f, 1.35f, 0, 0, 0, 10);
            gone(d, 12);
        } else {
            nfx.remove(d);
        }
    }
''')

# ---------------------------------------------------------------- 1초마다 틱: 지느러미 점등
rep("        if (in.isEmpty()) return;\n        pressureTick(f, b, in);\n",
    "        if (f.model instanceof NargasModel nm) nm.setFins(st.phase == 3 && hp <= 0.10 ? 4 : st.phase);\n"
    "        if (in.isEmpty()) return;\n        pressureTick(f, b, in);\n")
# 안전장치로 보호막이 풀릴 때
rep("            st.shield = false;\n            st.busy = false;\n            for (UUID id : new ArrayList<>(st.targets.keySet())) if (\"pearl\".equals(st.targets.get(id).kind)) dropTarget(f, id);\n            boss.announce(f, \"보호막이 약해져 사라졌습니다\", NamedTextColor.GRAY);",
    "            st.shield = false;\n            st.busy = false;\n            endShield(f, false);\n            for (UUID id : new ArrayList<>(st.targets.keySet())) if (\"pearl\".equals(st.targets.get(id).kind)) dropTarget(f, id);\n            boss.announce(f, \"보호막이 약해져 사라졌습니다\", NamedTextColor.GRAY);")

# 패턴 시작 때 몸 동작
rep("            default -> {\n                return false;\n            }\n        }\n        return true;\n    }\n\n    /** 관리자 시험용",
    "            default -> {\n                return false;\n            }\n        }\n        anim(f, animOf(id));\n        return true;\n    }\n\n    /** 관리자 시험용")

# ---------------------------------------------------------------- 페이즈 전환
rep("        st.heartOn = false;\n        st.clockOn = false;\n        World w = f.center.getWorld();\n        for (UUID id : new ArrayList<>(st.targets.keySet())) dropTarget(f, id);\n",
    "        st.heartOn = false;\n        st.clockOn = false;\n        World w = f.center.getWorld();\n        endShield(f, false);\n        endClock(f);\n        endHeartFx(f);\n        for (UUID id : new ArrayList<>(st.targets.keySet())) dropTarget(f, id);\n"
    "        final Location rip = new Location(w, f.center.getX(), fy(f) + 0.1, f.center.getZ());\n"
    "        final ItemDisplay ripple = mdl(f, rip, null, \"phase_ripple\", 0.2f, 1f, 0.2f);\n"
    "        nfx.set(ripple, \"phase_ripple\", 1f, 1f, 1f, 0, 0, 0, 40);\n"
    "        gone(ripple, 44);\n"
    "        if (to == 3) mdl(f, rip, null, \"altar_crack\", 1f, 1f, 1f); // 3페이즈 동안 제단 균열이 남는다 (전투가 끝나면 지워진다)\n")

# ---------------------------------------------------------------- 수압 포격
rep("        b.lookAt(t.getEyeLocation());\n        final Particle.DustOptions warn = new Particle.DustOptions(BLUE, 1.6f);\n        repeat(f, 0, 5, 6, n -> line(w, from, dir, len, y, warn));\n        later(32, () -> {\n            if (!live(f, b)) return;\n            w.playSound(from, Sound.ENTITY_GUARDIAN_ATTACK, 2f, 0.7f);\n",
    "        b.lookAt(t.getEyeLocation());\n        final Particle.DustOptions warn = new Particle.DustOptions(BLUE, 1.6f);\n        repeat(f, 0, 5, 6, n -> line(w, from, dir, len, y, warn));\n"
    "        final ItemDisplay warnMdl = mdl(f, new Location(w, from.getX(), y, from.getZ()), dir, \"cannon_warning\", 1f, 1f, (float) (len / 24.0));\n"
    "        gone(warnMdl, 32);\n"
    "        later(32, () -> {\n            if (!live(f, b)) return;\n            w.playSound(from, Sound.ENTITY_GUARDIAN_ATTACK, 2f, 0.7f);\n"
    "            Location tip = f.model instanceof NargasModel nm ? nm.anchor(\"trident\", 0f, 12.5f, 0f) : null;\n"
    "            gone(mdl(f, tip != null ? tip : b.getLocation().clone().add(dir.clone().multiply(2.5)).add(0, 3, 0), dir, \"cannon_muzzle\", 1f, 1f, 1f), 8);\n"
    "            for (int i = 0; i * 6 < len; i++) gone(mdl(f, new Location(w, from.getX() + dir.getX() * 6 * i, y + 1.0, from.getZ() + dir.getZ() * 6 * i), dir, \"cannon_beam\", 1f, 1f, 1f), 12);\n"
    "            gone(mdl(f, new Location(w, from.getX() + dir.getX() * len, y, from.getZ() + dir.getZ() * len), null, \"cannon_impact\", 1f, 1f, 1f), 14);\n")

# ---------------------------------------------------------------- 소용돌이
rep("        boss.telegraph(c, 9.0, BLUE, 30);\n        later(30, () -> {\n            if (!live(f, b)) return;\n            w.playSound(c, Sound.ENTITY_ELDER_GUARDIAN_AMBIENT, 2f, 0.5f);\n",
    "        boss.telegraph(c, 9.0, BLUE, 30);\n"
    "        gone(mdl(f, c.clone().add(0, 0.1, 0), null, \"vortex_mark\", 1.5f, 1f, 1.5f), 30);\n"
    "        later(30, () -> {\n            if (!live(f, b)) return;\n            w.playSound(c, Sound.ENTITY_ELDER_GUARDIAN_AMBIENT, 2f, 0.5f);\n"
    "            final ItemDisplay va = mdl(f, c.clone().add(0, 0.2, 0), null, \"vortex_a\", 0.6f, 1f, 0.6f);\n"
    "            final ItemDisplay vb = mdl(f, c.clone().add(0, 0.6, 0), null, \"vortex_b\", 0.6f, 1f, 0.6f);\n"
    "            repeat(f, 0, 2, 13, n -> { // 서로 반대로 돌리며 커진다\n"
    "                float s = 0.6f + 0.9f * Math.min(1f, n / 8f);\n"
    "                nfx.set(va, \"vortex_a\", s, 1f, s, n * 28f, 0, 0, 2);\n"
    "                nfx.set(vb, \"vortex_b\", s, 1f, s, -n * 28f, 0, 0, 2);\n"
    "            });\n"
    "            gone(va, 28);\n            gone(vb, 28);\n")
rep("                w.spawnParticle(Particle.EXPLOSION, c.clone().add(0, 0.5, 0), 3, 1.5, 0.3, 1.5, 0);\n                w.playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.8f);\n",
    "                w.spawnParticle(Particle.EXPLOSION, c.clone().add(0, 0.5, 0), 3, 1.5, 0.3, 1.5, 0);\n                w.playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.8f);\n"
    "                final ItemDisplay burst = mdl(f, c.clone().add(0, 0.1, 0), null, \"vortex_burst\", 0.4f, 1f, 0.4f);\n"
    "                nfx.set(burst, \"vortex_burst\", 0.7f, 1f, 0.7f, 0, 0, 0, 10);\n"
    "                gone(burst, 14);\n")

# ---------------------------------------------------------------- 익사자 소환
rep("            boss.telegraph(at, 1.8, CYAN, 30);\n            later(30, () -> {\n                if (!live(f, b) || aliveDrowned(f) >= 2) return;\n                w.spawnParticle(Particle.BUBBLE_COLUMN_UP, at, 40, 0.5, 1, 0.5, 0.1);\n",
    "            boss.telegraph(at, 1.8, CYAN, 30);\n"
    "            gone(mdl(f, at.clone().add(0, 0.1, 0), null, \"summon_circle\", 1f, 1f, 1f), 30);\n"
    "            later(30, () -> {\n                if (!live(f, b) || aliveDrowned(f) >= 2) return;\n                w.spawnParticle(Particle.BUBBLE_COLUMN_UP, at, 40, 0.5, 1, 0.5, 0.1);\n"
    "                gone(mdl(f, at.clone(), null, \"summon_bubbles\", 1f, 1f, 1f), 24);\n")

# ---------------------------------------------------------------- 색의 진주·보호막
rep("            BlockDisplay d = block(f, at.clone().add(0, 0.2, 0), PEARL_BLOCK[color], 1.1f, true, PEARL[color]);\n            t.display = d.getUniqueId();\n",
    "            ItemDisplay pm = mdl(f, at.clone().add(0, 0.7, 0), null, \"pearl_\" + PEARL_KEY[color], 1.1f, 1.1f, 1.1f);\n"
    "            if (pm != null) {\n                pm.setGlowing(true);\n                pm.setGlowColorOverride(PEARL[color]);\n                t.display = pm.getUniqueId();\n"
    "                mdl(f, new Location(w, at.getX(), fy(f), at.getZ()), null, \"pearl_pedestal\", 1f, 1.4f, 1f); // 받침대\n"
    "            } else {\n                BlockDisplay d = block(f, at.clone().add(0, 0.2, 0), PEARL_BLOCK[color], 1.1f, true, PEARL[color]);\n                t.display = d.getUniqueId();\n            }\n")
rep("        final BlockDisplay[] mark = {block(f, b.getLocation().clone().add(0, 5.2, 0), PEARL_BLOCK[st.color], 0.8f, true, PEARL[st.color])};\n        f.fx.add(mark[0].getUniqueId());\n",
    "        final BlockDisplay[] mark = {block(f, b.getLocation().clone().add(0, 5.2, 0), PEARL_BLOCK[st.color], 0.8f, true, PEARL[st.color])};\n        f.fx.add(mark[0].getUniqueId());\n"
    "        final ItemDisplay markM = mdl(f, b.getLocation().clone().add(0, 5.6, 0), null, \"pearl_\" + PEARL_KEY[st.color], 0.7f, 0.7f, 0.7f); // 머리 위 정답 색 (진주 모델을 작게)\n"
    "        if (markM != null) {\n            mark[0].setBlock(Material.AIR.createBlockData());\n            st.markFx = markM.getUniqueId();\n        }\n"
    "        final ItemDisplay shieldM = mdl(f, b.getLocation().clone().add(0, 3.5, 0), null, \"shield\", 1.35f, 1.35f, 1.35f);\n"
    "        if (shieldM != null) st.shieldFx = shieldM.getUniqueId();\n")
rep("            if (!st.shield) {\n                remove(mark[0].getUniqueId());\n                return;\n            }\n            Location l = b.getLocation().add(0, 5.2, 0);\n            mark[0].teleport(l);\n            mark[0].setBlock(Bukkit.createBlockData(PEARL_BLOCK[st.color]));\n            mark[0].setGlowColorOverride(PEARL[st.color]);\n",
    "            if (!st.shield) {\n                remove(mark[0].getUniqueId());\n                if (markM != null) nfx.remove(markM);\n                return;\n            }\n            Location l = b.getLocation().add(0, 5.2, 0);\n            mark[0].teleport(l);\n"
    "            if (markM != null) {\n                markM.teleport(l.clone().add(0, 0.4, 0));\n                nfx.swap(markM, \"pearl_\" + PEARL_KEY[st.color]);\n            } else {\n                mark[0].setBlock(Bukkit.createBlockData(PEARL_BLOCK[st.color]));\n            }\n            mark[0].setGlowColorOverride(PEARL[st.color]);\n")

# 진주를 맞혔을 때: 보호막 금감 / 깨짐
rep("                    st.need--;\n                    w.playSound(m.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 2f, 1.3f);\n",
    "                    st.need--;\n                    gone(mdl(f, m.getLocation().clone().add(0, 0.2, 0), null, \"pearl_hit\", 1f, 1f, 1f), 10);\n"
    "                    if (st.need == 1 && st.shieldFx != null && Bukkit.getEntity(st.shieldFx) instanceof ItemDisplay sd) nfx.swap(sd, \"shield_cracked\");\n"
    "                    w.playSound(m.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 2f, 1.3f);\n")
rep("                        st.shield = false;\n                        st.busy = false;\n                        f.weakUntil = Math.max(f.weakUntil, f.seconds + 9); // 보호막이 깨진 직후 딜 타임\n",
    "                        st.shield = false;\n                        st.busy = false;\n                        endShield(f, true);\n                        f.weakUntil = Math.max(f.weakUntil, f.seconds + 9); // 보호막이 깨진 직후 딜 타임\n")

# ---------------------------------------------------------------- 낙뢰
rep("            boss.telegraph(spot, 3.0, YELLOW, 36);\n            later(36, () -> {\n                if (!live(f, b)) return;\n                w.strikeLightningEffect(spot);\n",
    "            boss.telegraph(spot, 3.0, YELLOW, 36);\n"
    "            gone(mdl(f, spot.clone().add(0, 0.1, 0), null, \"thunder_mark\", 1f, 1f, 1f), 36);\n"
    "            later(36, () -> {\n                if (!live(f, b)) return;\n                w.strikeLightningEffect(spot);\n"
    "                gone(mdl(f, spot.clone(), null, \"thunder_bolt\", 1f, 1f, 1f), 6);\n"
    "                gone(mdl(f, spot.clone().add(0, 0.1, 0), null, \"thunder_impact\", 1f, 1f, 1f), 14);\n")

# ---------------------------------------------------------------- 물감옥
rep("            w.playSound(spot, Sound.BLOCK_BUBBLE_COLUMN_UPWARDS_AMBIENT, 2f, 0.7f);\n            f.gapUntil = Math.max(f.gapUntil, f.vsec + 5); // 갇힌 동안 보스는 쉰다\n",
    "            w.playSound(spot, Sound.BLOCK_BUBBLE_COLUMN_UPWARDS_AMBIENT, 2f, 0.7f);\n"
    "            final ItemDisplay cg = mdl(f, spot.clone(), null, \"cage\", 1f, 1f, 1f);\n"
    "            later(60, () -> {\n                nfx.remove(cg);\n                gone(mdl(f, spot.clone(), null, \"cage_break\", 1f, 1f, 1f), 10);\n            });\n"
    "            f.gapUntil = Math.max(f.gapUntil, f.vsec + 5); // 갇힌 동안 보스는 쉰다\n")

# ---------------------------------------------------------------- 분신
rep("        final int real = random.nextInt(3);\n        b.teleport(spots[real]);\n",
    "        final int real = random.nextInt(3);\n        b.teleport(spots[real]);\n"
    "        gone(mdl(f, spots[real].clone().add(0, 5.0, 0), null, \"clone_bubble\", 1f, 1f, 1f), 160); // 진짜 머리 위 거품\n")
rep("                m.setAI(false);\n                m.setGravity(false);\n                m.setSilent(true);\n                m.setPersistent(false);\n                m.setRemoveWhenFarAway(false);\n                m.customName(Component.text(\"나르가스의 분신\", NamedTextColor.DARK_AQUA));\n",
    "                m.setAI(false);\n                m.setGravity(false);\n                m.setSilent(true);\n                m.setPersistent(false);\n                m.setRemoveWhenFarAway(false);\n"
    "                if (nfx.on()) m.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false)); // 모델을 얹는다\n"
    "                m.customName(Component.text(\"나르가스의 분신\", NamedTextColor.DARK_AQUA));\n")
rep("            f.minions.add(g.getUniqueId());\n            Target t = new Target();\n            t.kind = \"decoy\";\n",
    "            f.minions.add(g.getUniqueId());\n"
    "            if (nfx.on()) {\n                final Location dl = spots[i].clone();\n                dl.setDirection(f.center.toVector().subtract(dl.toVector()).setY(0));\n"
    "                final NargasModel dm = new NargasModel(w, dl);\n                st.decoyModels.put(g.getUniqueId(), dm);\n"
    "                final UUID gid = g.getUniqueId();\n                repeat(f, 0, 2, 82, n -> {\n                    NargasModel cur = st.decoyModels.get(gid);\n                    if (cur != null) cur.update(dl);\n                });\n            }\n"
    "            Target t = new Target();\n            t.kind = \"decoy\";\n")
rep("                final Location at = m.getLocation();\n                repeat(f, 0, 3, 6, n -> w.spawnParticle(Particle.CLOUD, at.clone().add(0, 2, 0), 12, 1, 1, 1, 0.02));\n",
    "                final Location at = m.getLocation();\n                gone(mdl(f, at.clone().add(0, 0.1, 0), null, \"clone_flicker\", 1f, 1f, 1f), 20);\n"
    "                repeat(f, 0, 3, 6, n -> w.spawnParticle(Particle.CLOUD, at.clone().add(0, 2, 0), 12, 1, 1, 1, 0.02));\n")
# dropTarget: 분신 모델 정리
rep("    private void dropTarget(Boss.Fight f, UUID id) {\n        Target t = f.ng.targets.remove(id);\n",
    "    private void dropTarget(Boss.Fight f, UUID id) {\n        NargasModel dm = f.ng.decoyModels.remove(id);\n        if (dm != null) dm.remove();\n        Target t = f.ng.targets.remove(id);\n")

# ---------------------------------------------------------------- 반사 물대포
rep("        final List<UUID> shown = new ArrayList<>();\n        for (Location m : mirrors) {\n            BlockDisplay d = block(f, m.clone().add(0, 0.1, 0), Material.LIGHT_BLUE_STAINED_GLASS, 1.6f, true, Color.fromRGB(150, 220, 255));\n            d.setTransformation(new Transformation(new Vector3f(-0.8f, 0f, -0.8f), new Quaternionf(), new Vector3f(1.6f, 4f, 1.6f), new Quaternionf()));\n            shown.add(d.getUniqueId());\n        }\n",
    "        final List<UUID> shown = new ArrayList<>();\n        final List<ItemDisplay> pillars = new ArrayList<>();\n        for (Location m : mirrors) {\n"
    "            ItemDisplay pd = mdl(f, m.clone().add(0, 0.1, 0), f.center.toVector().subtract(m.toVector()).setY(0), \"mirror_pillar\", 1f, 1f, 1f); // 반사면(+Z)이 가운데를 본다\n"
    "            pillars.add(pd);\n            if (pd != null) {\n                shown.add(pd.getUniqueId());\n                continue;\n            }\n"
    "            BlockDisplay d = block(f, m.clone().add(0, 0.1, 0), Material.LIGHT_BLUE_STAINED_GLASS, 1.6f, true, Color.fromRGB(150, 220, 255));\n            d.setTransformation(new Transformation(new Vector3f(-0.8f, 0f, -0.8f), new Quaternionf(), new Vector3f(1.6f, 4f, 1.6f), new Quaternionf()));\n            shown.add(d.getUniqueId());\n        }\n")
rep("        later(42, () -> {\n            for (UUID id : shown) remove(id);\n            if (!live(f, b)) return;\n            // 선 위에서 보스에 가장 가까운 거울 기둥 (선에서 1.4칸 안)\n            double hitAt = -1;\n            for (Location m : mirrors) {\n                Vector v = m.toVector().subtract(from.toVector()).setY(0);\n                double along = v.dot(dir);\n                if (along < 1 || along > len) continue;\n                double side = v.clone().subtract(dir.clone().multiply(along)).length();\n                if (side <= 1.4 && (hitAt < 0 || along < hitAt)) hitAt = along;\n            }\n",
    "        later(42, () -> {\n            if (!live(f, b)) {\n                for (UUID id : shown) remove(id);\n                return;\n            }\n            // 선 위에서 보스에 가장 가까운 거울 기둥 (선에서 1.4칸 안)\n            double hitAt = -1;\n            int hitIdx = -1;\n            for (int mi = 0; mi < mirrors.size(); mi++) {\n                Location m = mirrors.get(mi);\n                Vector v = m.toVector().subtract(from.toVector()).setY(0);\n                double along = v.dot(dir);\n                if (along < 1 || along > len) continue;\n                double side = v.clone().subtract(dir.clone().multiply(along)).length();\n                if (side <= 1.4 && (hitAt < 0 || along < hitAt)) {\n                    hitAt = along;\n                    hitIdx = mi;\n                }\n            }\n"
    "            for (int mi = 0; mi < shown.size(); mi++) {\n                if (mi == hitIdx && pillars.get(mi) != null) {\n                    nfx.swap(pillars.get(mi), \"mirror_lit\"); // 반사되는 순간 번쩍인다\n                    final UUID keep = shown.get(mi);\n                    later(14, () -> remove(keep));\n                } else {\n                    remove(shown.get(mi));\n                }\n            }\n"
    "            final double beamEnd = hitAt > 0 ? hitAt : len;\n"
    "            for (int i = 0; i * 6 < beamEnd; i++) gone(mdl(f, new Location(w, from.getX() + dir.getX() * 6 * i, fy(f) + 1.2, from.getZ() + dir.getZ() * 6 * i), dir, \"cannon_beam\", 1f, 1f, 1f), 12);\n"
    "            if (hitAt > 0) {\n                final Vector back = dir.clone().multiply(-1);\n                for (int i = 0; i * 6 < beamEnd; i++) gone(mdl(f, new Location(w, from.getX() + dir.getX() * (beamEnd - 6 * i), fy(f) + 1.8, from.getZ() + dir.getZ() * (beamEnd - 6 * i)), back, \"reflect_beam\", 1f, 1f, 1f), 14);\n"
    "                gone(mdl(f, b.getLocation().clone().add(0, 7.2, 0), null, \"stun_stars\", 1f, 1f, 1f), 120);\n            }\n")

# ---------------------------------------------------------------- 만조
rep("        f.fx.add(water.getUniqueId());\n        final int rise = 60, hold = 50, fall = 30;",
    "        f.fx.add(water.getUniqueId());\n"
    "        final ItemDisplay surf = mdl(f, new Location(w, f.center.getX(), fy(f) + 0.05, f.center.getZ()), null, \"tide_surface\", 8f, 1f, 8f); // 수면 무늬 (한 장을 크게)\n"
    "        if (surf != null) st.tideFx = surf.getUniqueId();\n"
    "        final int rise = 60, hold = 50, fall = 30;")
rep("            st.tideY = y;\n            water.setTransformation(",
    "            st.tideY = y;\n            if (surf != null) nfx.set(surf, \"tide_surface\", 8f, 1f, 8f, 0, (float) Math.max(0.05, y), 0, 2);\n            water.setTransformation(")
rep("            if (n == rise + hold + fall - 1) {\n                water.remove();\n",
    "            if (n == rise + hold + fall - 1) {\n                water.remove();\n                if (surf != null) nfx.remove(surf);\n                st.tideFx = null;\n")

# ---------------------------------------------------------------- 심해의 심장
rep("        BlockDisplay hd = block(f, hl.clone().add(0, -0.4, 0), Material.PRISMARINE, 1.8f, true, Color.fromRGB(60, 200, 255));\n        ht.display = hd.getUniqueId();\n",
    "        ItemDisplay hm = mdl(f, new Location(w, f.center.getX(), fy(f), f.center.getZ()), null, \"heart\", 1f, 1f, 1f);\n"
    "        if (hm != null) {\n            ht.display = hm.getUniqueId();\n        } else {\n            BlockDisplay hd = block(f, hl.clone().add(0, -0.4, 0), Material.PRISMARINE, 1.8f, true, Color.fromRGB(60, 200, 255));\n            ht.display = hd.getUniqueId();\n        }\n")
rep("            columns.add(floorOf(f, f.center.getX() + Math.cos(a) * 11, f.center.getZ() + Math.sin(a) * 11));\n        }\n        repeat(f, 0, 4, 20 * 45 / 4, n -> {\n            if (!st.heartOn) return;\n",
    "            columns.add(floorOf(f, f.center.getX() + Math.cos(a) * 11, f.center.getZ() + Math.sin(a) * 11));\n        }\n"
    "        for (Location c : columns) {\n            ItemDisplay ac = mdl(f, c.clone().add(0, 0.1, 0), null, \"air_column\", 1f, 1f, 1f);\n            if (ac != null) st.heartFx.add(ac.getUniqueId());\n        }\n"
    "        repeat(f, 0, 4, 20 * 45 / 4, n -> {\n            if (!st.heartOn) return;\n"
    "            if (hm != null && hm.isValid()) { // 박동: 크기가 맥박처럼 커졌다 작아진다\n                float pulse = 1f + 0.07f * (float) Math.sin(n * 0.9);\n                nfx.set(hm, ht.idx == 0 ? \"heart\" : \"heart_cracked_\" + ht.idx, pulse, pulse, pulse, 0, 0, 0, 4);\n            }\n")
# 심장 맞을 때: 균열 단계, 부서짐
rep("                t.hp -= dmg;\n                w.spawnParticle(Particle.DUST, m.getLocation(), 8, 0.5, 0.5, 0.5, 0, new Particle.DustOptions(Color.fromRGB(60, 200, 255), 1.6f));\n",
    "                t.hp -= dmg;\n"
    "                double ratio = t.max > 0 ? t.hp / t.max : 1;\n"
    "                int stage = ratio < 0.34 ? 2 : ratio < 0.67 ? 1 : 0;\n"
    "                if (stage > t.idx && t.display != null && Bukkit.getEntity(t.display) instanceof ItemDisplay hdm) {\n                    t.idx = stage;\n                    nfx.swap(hdm, \"heart_cracked_\" + stage);\n                }\n"
    "                w.spawnParticle(Particle.DUST, m.getLocation(), 8, 0.5, 0.5, 0.5, 0, new Particle.DustOptions(Color.fromRGB(60, 200, 255), 1.6f));\n")
rep("                w.spawnParticle(Particle.EXPLOSION, m.getLocation(), 4, 1, 1, 1, 0);\n                w.playSound(m.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 2f, 0.6f);\n                boss.announce(f, \"심해의 심장이 부서졌습니다!",
    "                w.spawnParticle(Particle.EXPLOSION, m.getLocation(), 4, 1, 1, 1, 0);\n                w.playSound(m.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 2f, 0.6f);\n"
    "                gone(mdl(f, new Location(w, m.getLocation().getX(), fy(f), m.getLocation().getZ()), null, \"heart_break\", 1f, 1f, 1f), 24);\n"
    "                if (Bukkit.getEntity(f.boss) instanceof Mob sb) gone(mdl(f, sb.getLocation().clone().add(0, 7.2, 0), null, \"stun_stars\", 1f, 1f, 1f), 200);\n"
    "                boss.announce(f, \"심해의 심장이 부서졌습니다!")
rep("    private void endHeart(Boss.Fight f, UUID id) {\n        State st = f.ng;\n        st.heartOn = false;\n",
    "    private void endHeartFx(Boss.Fight f) {\n        for (UUID id : f.ng.heartFx) remove(id);\n        f.ng.heartFx.clear();\n    }\n\n"
    "    private void endHeart(Boss.Fight f, UUID id) {\n        State st = f.ng;\n        endHeartFx(f);\n        st.heartOn = false;\n")

# ---------------------------------------------------------------- 조수 시계
rep("            st.clockOn = true;\n            st.clockUntil = f.seconds + 30;\n",
    "            st.clockOn = true;\n            st.clockUntil = f.seconds + 30;\n"
    "            ItemDisplay cr = mdl(f, b.getLocation().clone().add(0, 8.0, 0), null, \"clock_ring\", 1f, 1f, 1f);\n"
    "            ItemDisplay ch = mdl(f, b.getLocation().clone().add(0, 8.1, 0), null, \"clock_hand\", 1f, 1f, 1f);\n"
    "            st.clockRing = cr == null ? null : cr.getUniqueId();\n            st.clockHand = ch == null ? null : ch.getUniqueId();\n")
rep("        int left = st.clockUntil - f.seconds;\n        for (Player p : in)",
    "        int left = st.clockUntil - f.seconds;\n"
    "        if (st.clockHand != null && Bukkit.getEntity(st.clockHand) instanceof ItemDisplay hd2) { // 30초에 한 바퀴\n"
    "            nfx.set(hd2, \"clock_hand\", 1f, 1f, 1f, 360f * (1f - Math.max(0, left) / 30f), 0, 0, 20);\n"
    "            if (st.clockRing != null && Bukkit.getEntity(st.clockRing) instanceof ItemDisplay rd) rd.teleport(b.getLocation().clone().add(0, 8.0, 0));\n"
    "            hd2.teleport(b.getLocation().clone().add(0, 8.1, 0));\n        }\n"
    "        for (Player p : in)")
rep("        if (left <= 0) {\n            st.clockOn = false;\n            st.clockUses++;\n",
    "        if (left <= 0) {\n            st.clockOn = false;\n            endClock(f);\n            st.clockUses++;\n")
rep("    /** 체력 10% 이하: 30초 안에 못 잡으면",
    "    private void endClock(Boss.Fight f) {\n        State st = f.ng;\n        remove(st.clockRing);\n        remove(st.clockHand);\n        st.clockRing = null;\n        st.clockHand = null;\n    }\n\n    /** 체력 10% 이하: 30초 안에 못 잡으면")

P.write_text(s, encoding="utf-8")
print("patched")
