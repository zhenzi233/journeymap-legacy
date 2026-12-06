/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import journeymap.client.Constants;

/**
 * [zhenzi] The list of structures offered by the structure panel.
 * <p>
 * The entries mirror the marker kinds of the Chunkbase companion project
 * (Chunkbase-GTNH, dist/engine/catalog.js) so the panel exposes the same vocabulary the
 * external tool uses. Only {@link Kind#supported} entries have a finder wired up in
 * {@link StructureSearch}; the rest are listed as a roadmap and are greyed out in the UI.
 * <p>
 * Adding support for a kind is a two step change: flip its supported flag here, then handle
 * its id in {@link StructureSearch#searchWithSeed}.
 * <p>
 * The nether fortress rule (vanilla MapGenNetherBridge, same as Chunkbase) keeps the right 16 chunk
 * grid but picks a different offset inside the cell than the pack's generator, so results drift by
 * up to seven chunks. It stays enabled on purpose: the caller gets a fresh candidate every click and
 * the chat line warns that the spot is approximate.
 * <p>
 * The three vanilla temples stay disabled on purpose: {@code MapGenScatteredFeature} compares the
 * biome by identity against BiomeGenBase.desert/jungle/swampland, RWG2 registers its own biome
 * objects, and the test world has never written a Temple.dat - they simply do not generate here.
 */
public final class StructureCatalog
{
    private StructureCatalog()
    {
    }

    public static final class Kind
    {
        public final String id;
        public final String nameZh;
        public final String nameEn;
        public final int color;
        /** Vanilla dimension the finder expects, or null when the finder does not care. */
        public final Integer dimension;
        public final String dimZh;
        public final String dimEn;
        public final boolean supported;

        Kind(String id, String nameZh, String nameEn, int color, Integer dimension,
             String dimZh, String dimEn, boolean supported)
        {
            this.id = id;
            this.nameZh = nameZh;
            this.nameEn = nameEn;
            this.color = color;
            this.dimension = dimension;
            this.dimZh = dimZh;
            this.dimEn = dimEn;
            this.supported = supported;
        }

        /**
         * Display name in the current game language.
         */
        public String getName()
        {
            return isChinese() ? nameZh : nameEn;
        }

        /**
         * Dimension this structure generates in, in the current game language.
         */
        public String getDimension()
        {
            return isChinese() ? dimZh : dimEn;
        }
    }

    private static boolean isChinese()
    {
        try
        {
            String language = Constants.getLocale().getLanguage();
            return language != null && language.startsWith("zh");
        }
        catch (Throwable t)
        {
            return false;
        }
    }

    private static final List<Kind> ALL;

    static
    {
        List<Kind> kinds = new ArrayList<Kind>(80);

        kinds.add(new Kind("WORLD_SPAWN", "世界出生点", "World spawn", 0xEDDA6B, null, "主世界", "Overworld", false));
        kinds.add(new Kind("DEEP_DARK_DUNGEON", "深暗之域地牢", "Deep Dark dungeon", 0x9B91B1, null, "深暗之域", "Deep Dark", false));
        kinds.add(new Kind("ANUBIS_ROBOT_VILLAGE", "机器人村庄", "Robot village", 0xD8B582, null, "Anubis", "Anubis", false));
        kinds.add(new Kind("HORUS_OBSIDIAN_PYRAMID", "黑曜石金字塔", "Obsidian pyramid", 0xB894CE, null, "Horus", "Horus", false));
        kinds.add(new Kind("MEHEN_DARK_MATTER_ASTEROID", "暗物质小行星", "Dark matter asteroid", 0x9172B9, null, "Mehen", "Mehen", false));
        kinds.add(new Kind("ROSS_128B_RUIN", "Ross 128b 遗迹候选", "Ross 128b ruin candidate", 0xB9A485, null, "Ross 128b", "Ross 128b", false));
        kinds.add(new Kind("HEE_BIOME_ISLAND", "HEE 生物群系岛", "HEE biome island", 0xB3C595, null, "末地", "The End", false));
        kinds.add(new Kind("HEE_DUNGEON_TOWER", "HEE 地牢塔", "HEE dungeon tower", 0xCAB4E9, null, "末地", "The End", false));
        kinds.add(new Kind("DRACONIC_CHAOS_ISLAND", "混沌岛", "Chaos island", 0xDC7B98, null, "末地", "The End", false));
        kinds.add(new Kind("END_NAQUADAH_ASTEROID", "硅岩小行星", "Naquadah asteroid", 0x456442, null, "末地", "The End", false));
        kinds.add(new Kind("END_SCHEELITE_ASTEROID", "白钨矿小行星", "Scheelite asteroid", 0xD7A32D, null, "末地", "The End", false));
        kinds.add(new Kind("END_PLATINUM_ASTEROID", "铂小行星", "Platinum asteroid", 0xDEDB9E, null, "末地", "The End", false));
        kinds.add(new Kind("STRONGHOLD", "要塞", "Stronghold", 0xD8D3AD, 0, "主世界", "Overworld", true));
        kinds.add(new Kind("MINESHAFT", "废弃矿井", "Mineshaft", 0xC8996C, 0, "主世界", "Overworld", true));
        kinds.add(new Kind("MOON_DUNGEON", "月球地牢", "Moon dungeon", 0xE5C88D, null, "月球", "Moon", false));
        kinds.add(new Kind("MOON_VILLAGE", "月球村庄", "Moon village", 0xA3D89E, null, "月球", "Moon", false));
        kinds.add(new Kind("VILLAGE", "村庄", "Village", 0xD9B773, 0, "主世界", "Overworld", true));
        kinds.add(new Kind("VANILLA_SPAWNER_DUNGEON", "刷怪笼候选", "Spawner dungeon candidate", 0xA5A5A5, 0, "主世界", "Overworld", false));
        kinds.add(new Kind("HOLLOW_ASTEROID", "空心小行星", "Hollow asteroid", 0x7CAA69, null, "小行星带", "Asteroid belt", false));
        kinds.add(new Kind("ASTEROID_BASE_HUMAN", "人类基地（兼容候选）", "Human base (logical start)", 0x8EAAA9, null, "小行星带", "Asteroid belt", false));
        kinds.add(new Kind("ASTEROID_BASE_MECHANICAL", "机械基地（兼容候选）", "Mechanical base (logical start)", 0xBBBBBB, null, "小行星带", "Asteroid belt", false));
        kinds.add(new Kind("ASTEROID_BASE_BIRD", "鸟类基地（兼容候选）", "Bird base (logical start)", 0xA3A08C, null, "小行星带", "Asteroid belt", false));
        kinds.add(new Kind("NETHER_FORTRESS", "下界要塞", "Nether fortress", 0xA76D65, -1, "下界", "Nether", true));
        kinds.add(new Kind("DESERT_PYRAMID", "沙漠神殿", "Desert pyramid", 0xE2C173, 0, "主世界", "Overworld", false));
        kinds.add(new Kind("JUNGLE_TEMPLE", "丛林神庙", "Jungle temple", 0x63A55F, 0, "主世界", "Overworld", false));
        kinds.add(new Kind("WITCH_HUT", "女巫小屋", "Witch hut", 0x7C5C93, 0, "主世界", "Overworld", false));
        kinds.add(new Kind("LOOTGAMES_DUNGEON", "LootGames 地牢", "LootGames dungeon", 0xC69BDB, null, "主世界", "Overworld", false));
        kinds.add(new Kind("LOOTGAMES_DUNGEON_NORMAL", "LootGames 普通地牢", "LootGames normal dungeon", 0xC69BDB, null, "主世界", "Overworld", false));
        kinds.add(new Kind("RWG2_LAVA_CAVE_GAME", "LootGames 熔岩洞室", "LootGames lava cave", 0xE67532, null, "主世界", "Overworld", false));
        kinds.add(new Kind("RWG2_RIVER_CHAMBER_GAME", "LootGames 河道洞室", "LootGames river chamber", 0x46BBD0, null, "主世界", "Overworld", false));
        kinds.add(new Kind("OCEAN_MONUMENT", "海底神殿", "Ocean monument", 0x79C4C0, 0, "主世界", "Overworld", true));
        kinds.add(new Kind("RWG2_NETHER_PORTAL", "天然下界传送门", "Natural Nether portal", 0xBC83D4, null, "主世界", "Overworld", false));
        kinds.add(new Kind("RWG2_UNLIT_TWILIGHT_PORTAL", "未激活暮色传送池", "Unlit Twilight portal pool", 0xF1D055, null, "主世界", "Overworld", false));
        kinds.add(new Kind("RWG2_TWILIGHT_PORTAL", "天然暮色传送门", "Natural Twilight portal", 0x7ACB9E, null, "主世界", "Overworld", false));
        kinds.add(new Kind("TINKERS_SLIME_ISLAND", "史莱姆空岛", "Slime island", 0x74CAD3, null, "主世界", "Overworld", false));
        kinds.add(new Kind("TINKERS_NETHER_SLIME_ISLAND", "下界史莱姆空岛", "Nether slime island", 0xCC824E, null, "下界", "Nether", false));
        kinds.add(new Kind("AUTOMAGY_NETHER_SPIRE", "Automagy 下界尖塔", "Automagy Nether spire", 0xD7917E, null, "下界", "Nether", false));
        kinds.add(new Kind("AE2_METEORITE", "AE2 陨石候选", "AE2 meteorite candidate", 0xADA49E, null, "主世界", "Overworld", false));
        kinds.add(new Kind("ROGUELIKE_DUNGEON", "Roguelike 地牢", "Roguelike dungeon", 0xCAA779, null, "主世界", "Overworld", false));
        kinds.add(new Kind("THAUMCRAFT_AURA_NODE", "灵气节点", "Aura node", 0x96D3E6, null, "主世界", "Overworld", false));
        kinds.add(new Kind("THAUMCRAFT_ELDRITCH_ALTAR", "邪术祭坛", "Eldritch altar", 0xB290D8, null, "主世界", "Overworld", false));
        kinds.add(new Kind("MARS_CAVERN", "火星洞穴", "Mars cavern", 0xDFA58A, null, "火星", "Mars", false));
        kinds.add(new Kind("MARS_DUNGEON", "火星地牢", "Mars dungeon", 0xE6CB93, null, "火星", "Mars", false));
        kinds.add(new Kind("CERES_DUNGEON", "谷神星地牢", "Ceres dungeon", 0xE6CB93, null, "谷神星", "Ceres", false));
        kinds.add(new Kind("IO_DUNGEON", "木卫一地牢", "Io dungeon", 0xE6CB93, null, "木卫一", "Io", false));
        kinds.add(new Kind("ENCELADUS_DUNGEON", "土卫二地牢", "Enceladus dungeon", 0xE6CB93, null, "土卫二", "Enceladus", false));
        kinds.add(new Kind("PROTEUS_DUNGEON", "海卫八地牢", "Proteus dungeon", 0xE6CB93, null, "海卫八", "Proteus", false));
        kinds.add(new Kind("PLUTO_DUNGEON", "冥王星地牢", "Pluto dungeon", 0xE6CB93, null, "冥王星", "Pluto", false));
        kinds.add(new Kind("TWILIGHT_SMALL_HOLLOW_HILL", "小型矿山", "Small Hollow Hill", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_MEDIUM_HOLLOW_HILL", "中型矿山", "Medium Hollow Hill", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_LARGE_HOLLOW_HILL", "大型矿山", "Large Hollow Hill", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_HEDGE_MAZE", "树篱迷宫", "Hedge Maze", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_NAGA_COURTYARD", "娜迦庭院", "Naga Courtyard", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_LICH_TOWER", "巫妖塔", "Lich Tower", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_ICE_TOWER", "极光宫殿", "Ice Tower", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_QUEST_ISLAND", "任务岛", "Quest Island", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_QUEST_GROVE", "任务树丛", "Quest Grove", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_DRUID_GROVE", "德鲁伊树丛", "Druid Grove", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_FLOATING_RUINS", "浮空遗迹", "Floating Ruins", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_HYDRA_LAIR", "九头蛇巢穴", "Hydra Lair", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_LABYRINTH", "地下迷宫", "Labyrinth", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_DARK_TOWER", "黑暗高塔", "Dark Tower", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_KNIGHT_STRONGHOLD", "骑士要塞", "Knight Stronghold", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_WORLD_TREE", "世界树", "World Tree", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_YETI_LAIR", "雪怪巢穴", "Yeti Lair", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_TROLL_LAIR", "巨魔洞窟", "Troll Lair", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_FINAL_CASTLE", "最终城堡", "Final Castle", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("TWILIGHT_MUSHROOM_TOWER", "蘑菇塔", "Mushroom Tower", 0xB8C785, null, "暮色森林", "Twilight Forest", false));
        kinds.add(new Kind("ROGUELIKE_DUNGEON_DESERT", "Roguelike 地牢－沙漠", "Roguelike dungeon — Desert", 0xCAA779, null, "主世界", "Overworld", false));
        kinds.add(new Kind("ROGUELIKE_DUNGEON_FOREST", "Roguelike 地牢－森林", "Roguelike dungeon — Forest", 0xCAA779, null, "主世界", "Overworld", false));
        kinds.add(new Kind("ROGUELIKE_DUNGEON_ICE", "Roguelike 地牢－冰原", "Roguelike dungeon — Ice", 0xCAA779, null, "主世界", "Overworld", false));
        kinds.add(new Kind("ROGUELIKE_DUNGEON_JUNGLE", "Roguelike 地牢－丛林", "Roguelike dungeon — Jungle", 0xCAA779, null, "主世界", "Overworld", false));
        kinds.add(new Kind("ROGUELIKE_DUNGEON_MESA", "Roguelike 地牢－恶地", "Roguelike dungeon — Mesa", 0xCAA779, null, "主世界", "Overworld", false));
        kinds.add(new Kind("ROGUELIKE_DUNGEON_MOUNTAIN", "Roguelike 地牢－山地", "Roguelike dungeon — Mountain", 0xCAA779, null, "主世界", "Overworld", false));
        kinds.add(new Kind("ROGUELIKE_DUNGEON_PLAINS", "Roguelike 地牢－平原", "Roguelike dungeon — Plains", 0xCAA779, null, "主世界", "Overworld", false));
        kinds.add(new Kind("ROGUELIKE_DUNGEON_SWAMP", "Roguelike 地牢－沼泽", "Roguelike dungeon — Swamp", 0xCAA779, null, "主世界", "Overworld", false));

        // supported kinds first, catalog order otherwise
        Collections.sort(kinds, new Comparator<Kind>()
        {
            @Override
            public int compare(Kind left, Kind right)
            {
                if (left.supported != right.supported)
                {
                    return left.supported ? -1 : 1;
                }
                return 0;
            }
        });

        ALL = Collections.unmodifiableList(kinds);
    }

    public static List<Kind> all()
    {
        return ALL;
    }

    public static Kind byId(String id)
    {
        for (Kind kind : ALL)
        {
            if (kind.id.equals(id))
            {
                return kind;
            }
        }
        return null;
    }

    public static int supportedCount()
    {
        int count = 0;
        for (Kind kind : ALL)
        {
            if (kind.supported)
            {
                count++;
            }
        }
        return count;
    }
}