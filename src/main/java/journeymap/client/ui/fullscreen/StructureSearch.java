/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.util.List;

import journeymap.client.Constants;
import journeymap.client.command.CmdTeleportWaypoint;
import journeymap.client.model.Waypoint;
import journeymap.client.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.MathHelper;
import net.minecraft.world.chunk.Chunk;

/**
 * [zhenzi] Runs a structure search for one {@link StructureCatalog.Kind} and reports the result
 * the way the old right-click entries did: one chat line plus a coloured JourneyMap waypoint.
 * <p>
 * Everything here is pure client side arithmetic on the level seed; the only world access is the
 * surface height lookup for the waypoint, which never forces a chunk to generate.
 */
public final class StructureSearch
{
    public static final int[] RADII = new int[]{ 64, 128, 200, 320, 512 };
    public static final int MIN_RADIUS = 16;
    public static final int MAX_RADIUS = 1024;

    private static int radius = 200;

    /** Block position of the most recent hit, so the panel can centre the map on it. */
    private static int[] lastResult;

    private StructureSearch()
    {
    }

    public static int radiusChunks()
    {
        return radius;
    }

    /** Walks the preset list; a custom value simply resumes from the next preset. */
    public static void cycleRadius()
    {
        for (int i = 0; i < RADII.length; i++)
        {
            if (RADII[i] > radius)
            {
                radius = RADII[i];
                return;
            }
        }
        radius = RADII[0];
    }

    /**
     * Sets the chunk radius, clamped to {@link #MIN_RADIUS}..{@link #MAX_RADIUS}.
     *
     * @return the value that was actually applied
     */
    public static int setRadiusChunks(int chunks)
    {
        radius = Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, chunks));
        return radius;
    }

    /**
     * Entry point for the panel and any future hotkey: resolves the seed when needed and reports.
     */
    public static void run(final StructureCatalog.Kind kind)
    {
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || kind == null)
        {
            return;
        }

        lastResult = null;

        if (kind.absent)
        {
            chat(mc, Constants.getString("jm.fullscreen.search.absent", kind.getName()));
            chat(mc, Constants.getString(kind.absentNote));
            return;
        }

        if (!kind.supported)
        {
            chat(mc, Constants.getString("jm.fullscreen.structures.unsupported_hint", kind.getName()));
            return;
        }

        // Search only from the dimension the structure lives in. Cross dimension searches used to be
        // allowed for the remote kinds, but a waypoint in a dimension the player is not in is worse
        // than a plain "wrong dimension" answer, so every dimension bound kind is guarded here.
        if (kind.dimension != null && mc.thePlayer.dimension != kind.dimension.intValue())
        {
            chat(mc, Constants.getString("jm.fullscreen.search.wrong_dimension", kind.getName(), kind.getDimension()));
            return;
        }

        Long known = SeedStore.knownSeed(mc);
        if (known != null)
        {
            searchWithSeed(mc, kind, known.longValue());
            return;
        }

        chat(mc, Constants.getString("jm.fullscreen.search.requesting_seed"));
        SeedStore.requestSeed(mc, new Runnable()
        {
            @Override
            public void run()
            {
                Long resolved = SeedStore.knownSeed(mc);
                if (resolved == null)
                {
                    chat(mc, Constants.getString("jm.fullscreen.search.no_seed"));
                    return;
                }
                searchWithSeed(mc, kind, resolved.longValue());
            }
        }, new Runnable()
        {
            @Override
            public void run()
            {
                chat(mc, Constants.getString("jm.fullscreen.search.no_seed"));
            }
        });
    }

    /**
     * The block position reported by the last {@link #run} call, or null when nothing was found.
     * Consumed once: the structure panel uses it to centre the map on the new waypoint.
     */
    public static int[] takeLastResult()
    {
        int[] result = lastResult;
        lastResult = null;
        return result;
    }

    /**
     * Per-kind dispatch. Add a branch here when a catalog entry becomes supported.
     */
    private static void searchWithSeed(Minecraft mc, StructureCatalog.Kind kind, long seed)
    {
        if (mc.thePlayer == null)
        {
            return;
        }

        int fromX = MathHelper.floor_double(mc.thePlayer.posX);
        int fromZ = MathHelper.floor_double(mc.thePlayer.posZ);

        final int dimension = mc.thePlayer.dimension;

        if (kind.remote)
        {
            searchRemote(mc, kind, seed);
            return;
        }

        if ("STRONGHOLD".equals(kind.id))
        {
            List<int[]> rings = RwgBiomeSampler.available()
                    ? StructureFinder.strongholdsExact(seed)
                    : StructureFinder.strongholds(seed);
            List<int[]> candidates = StructureFinder.sortByDistance(rings, fromX, fromZ);
            for (int[] candidate : candidates)
            {
                if (!isKnown(seed, dimension, kind.id, candidate[0], candidate[1]))
                {
                    report(mc, kind, seed, candidate[0], candidate[1]);
                    return;
                }
            }
            reportExhausted(mc, kind, seed, dimension);
            return;
        }

        if ("VILLAGE".equals(kind.id))
        {
            if (!RwgBiomeSampler.available())
            {
                chat(mc, Constants.getString("jm.fullscreen.search.biome_unavailable", kind.getName()));
                return;
            }

            List<int[]> villages = VillageFinder.villages(seed, fromX, fromZ, radiusChunks());
            for (int[] village : villages)
            {
                if (!isKnown(seed, dimension, kind.id, village[0], village[1]))
                {
                    report(mc, kind, seed, village[0], village[1]);
                    return;
                }
            }
            reportExhausted(mc, kind, seed, dimension);
            return;
        }

        if ("OCEAN_MONUMENT".equals(kind.id))
        {
            if (!RwgBiomeSampler.available())
            {
                chat(mc, Constants.getString("jm.fullscreen.search.biome_unavailable", kind.getName()));
                return;
            }
            if (!StructureFinder.hasDeepOceanBiome())
            {
                chat(mc, Constants.getString("jm.fullscreen.search.no_deep_ocean", kind.getName()));
                return;
            }

            List<int[]> monuments = StructureFinder.oceanMonuments(seed, fromX, fromZ, radiusChunks(), 32);
            for (int[] monument : monuments)
            {
                if (!isKnown(seed, dimension, kind.id, monument[0], monument[1]))
                {
                    report(mc, kind, seed, monument[0], monument[1]);
                    return;
                }
            }
            reportExhausted(mc, kind, seed, dimension);
            return;
        }

        if ("NETHER_FORTRESS".equals(kind.id))
        {
            List<int[]> fortresses = StructureFinder.netherFortresses(seed, fromX, fromZ, radiusChunks());
            for (int[] fortress : fortresses)
            {
                if (!isKnown(seed, dimension, kind.id, fortress[0], fortress[1]))
                {
                    report(mc, kind, seed, fortress[0], fortress[1]);
                    return;
                }
            }
            reportExhausted(mc, kind, seed, dimension);
            return;
        }

        if ("DESERT_PYRAMID".equals(kind.id) || "JUNGLE_TEMPLE".equals(kind.id)
                || "WITCH_HUT".equals(kind.id))
        {
            if (!RwgBiomeSampler.available())
            {
                chat(mc, Constants.getString("jm.fullscreen.search.biome_unavailable", kind.getName()));
                return;
            }

            List<int[]> temples = StructureFinder.temples(seed, fromX, fromZ, radiusChunks(), kind.id);
            for (int[] temple : temples)
            {
                if (!isKnown(seed, dimension, kind.id, temple[0], temple[1]))
                {
                    report(mc, kind, seed, temple[0], temple[1]);
                    return;
                }
            }
            reportExhausted(mc, kind, seed, dimension);
            return;
        }

        if ("MINESHAFT".equals(kind.id))
        {
            List<int[]> shafts = StructureFinder.mineshafts(seed, fromX, fromZ, radiusChunks());
            for (int[] shaft : shafts)
            {
                if (!isKnown(seed, dimension, kind.id, shaft[0], shaft[1]))
                {
                    report(mc, kind, seed, shaft[0], shaft[1]);
                    return;
                }
            }
            reportExhausted(mc, kind, seed, dimension);
            return;
        }

        if ("LOOTGAMES_DUNGEON".equals(kind.id))
        {
            List<int[]> dungeons = StructureFinder.lootGamesDungeons(seed, fromX, fromZ, radiusChunks());
            for (int[] dungeon : dungeons)
            {
                if (!isKnown(seed, dimension, kind.id, dungeon[0], dungeon[1]))
                {
                    report(mc, kind, seed, dungeon[0], dungeon[1]);
                    return;
                }
            }
            reportExhausted(mc, kind, seed, dimension);
            return;
        }

        if ("TINKERS_SLIME_ISLAND".equals(kind.id))
        {
            List<int[]> islands = TinkersFinder.slimeIslands(seed, fromX, fromZ, radiusChunks());
            for (int[] island : islands)
            {
                if (!isKnown(seed, dimension, kind.id, island[0], island[1]))
                {
                    report(mc, kind, seed, island[0], island[1]);
                    return;
                }
            }
            reportExhausted(mc, kind, seed, dimension);
            return;
        }

        if ("AUTOMAGY_NETHER_SPIRE".equals(kind.id))
        {
            // The spire is built above a lava lake, so the finder can only give x/z; y stays a hint.
            List<int[]> spires = AutomagyFinder.netherSpires(seed, fromX, fromZ, radiusChunks());
            for (int[] spire : spires)
            {
                if (!isKnown(seed, dimension, kind.id, spire[0], spire[1]))
                {
                    report(mc, kind, seed, spire[0], spire[1], 64);
                    return;
                }
            }
            reportExhausted(mc, kind, seed, dimension);
            return;
        }

        if ("AE2_METEORITE".equals(kind.id))
        {
            List<RwgLandmarks.Site> sites = RwgLandmarks.ae2Meteorites(seed, fromX, fromZ, radiusChunks());
            reportSites(mc, kind, seed, dimension, sites);
            return;
        }

        if ("RWG2_LAVA_CAVE_GAME".equals(kind.id) || "RWG2_NETHER_PORTAL".equals(kind.id))
        {
            if (!RwgLandmarks.available())
            {
                chat(mc, Constants.getString("jm.fullscreen.search.landmarks_unavailable", kind.getName()));
                return;
            }
            String wanted = "RWG2_NETHER_PORTAL".equals(kind.id) ? RwgLandmarks.NETHER_PORTAL : RwgLandmarks.LAVA_PUZZLE;
            List<RwgLandmarks.Site> sites = RwgLandmarks.lavaCaves(seed, fromX, fromZ, radiusChunks(), wanted);
            reportSites(mc, kind, seed, dimension, sites);
            return;
        }

        if ("RWG2_RIVER_CHAMBER_GAME".equals(kind.id) || "RWG2_TWILIGHT_PORTAL".equals(kind.id)
                || "RWG2_UNLIT_TWILIGHT_PORTAL".equals(kind.id))
        {
            if (!RwgLandmarks.available())
            {
                chat(mc, Constants.getString("jm.fullscreen.search.landmarks_unavailable", kind.getName()));
                return;
            }
            String wanted = "RWG2_TWILIGHT_PORTAL".equals(kind.id) ? RwgLandmarks.LIT_PORTAL
                    : "RWG2_UNLIT_TWILIGHT_PORTAL".equals(kind.id) ? RwgLandmarks.UNLIT_PORTAL
                    : RwgLandmarks.RIVER_PUZZLE;
            List<RwgLandmarks.Site> sites = RwgLandmarks.riverJunctions(seed, fromX, fromZ, radiusChunks(), wanted);
            reportSites(mc, kind, seed, dimension, sites);
            return;
        }

        chat(mc, Constants.getString("jm.fullscreen.structures.unsupported_hint", kind.getName()));
    }

    /**
     * Structures that only exist in one dimension (moon dungeons, twilight towers, ...). {@link #run}
     * refuses them outside their own dimension, so by the time this runs the player is always standing
     * in the target one: everything is measured from the player and the waypoint plus the history
     * entry are filed under that dimension. The "not here" branch of {@link #reportRemote} is kept as
     * a safety net in case that guard is ever relaxed again.
     */
    private static void searchRemote(Minecraft mc, StructureCatalog.Kind kind, long seed)
    {
        if (mc.thePlayer == null)
        {
            return;
        }

        int target = StructureCatalog.searchDimension(kind, mc.thePlayer.dimension);
        boolean here = mc.thePlayer.dimension == target;
        int fromX = here ? MathHelper.floor_double(mc.thePlayer.posX) : 0;
        int fromZ = here ? MathHelper.floor_double(mc.thePlayer.posZ) : 0;

        // {x, z, y} per candidate
        List<int[]> sites;

        if (kind.id.startsWith("TWILIGHT_"))
        {
            List<int[]> found = TwilightFinder.find(seed, kind.id, fromX, fromZ, radiusChunks());
            if (found == null)
            {
                chat(mc, Constants.getString("jm.fullscreen.search.twilight_unavailable", kind.getName()));
                return;
            }
            sites = new java.util.ArrayList<int[]>(found.size());
            for (int[] position : found)
            {
                // The feature starts at y=32 and builds up, but the waypoint is more useful at the
                // surface, which would need terrain generation to know.
                sites.add(new int[]{ position[0], position[1], 64 });
            }
        }
        else if ("MOON_VILLAGE".equals(kind.id) || "MARS_CAVERN".equals(kind.id))
        {
            sites = MoonMarsFinder.find(seed, kind.id, fromX, fromZ, radiusChunks());
        }
        else if (kind.id.startsWith("ROGUELIKE_DUNGEON"))
        {
            List<int[]> found = RoguelikeFinder.find(seed, kind.id, fromX, fromZ, radiusChunks());
            if (found == null)
            {
                chat(mc, Constants.getString("jm.fullscreen.search.biome_unavailable", kind.getName()));
                return;
            }
            sites = new java.util.ArrayList<int[]>(found.size());
            for (int[] position : found)
            {
                // The complex starts at the surface; the exact height needs terrain the client may
                // not have, so the waypoint sits at a sea level guess.
                sites.add(new int[]{ position[0], position[1], 64 });
            }
        }
        else
        {
            List<SpaceFinder.Site> space = SpaceFinder.search(seed, kind.id, target, fromX, fromZ, radiusChunks());
            if (space == null)
            {
                chat(mc, Constants.getString("jm.fullscreen.structures.unsupported_hint", kind.getName()));
                return;
            }
            sites = new java.util.ArrayList<int[]>(space.size());
            for (SpaceFinder.Site site : space)
            {
                sites.add(new int[]{ site.x, site.z, site.y });
            }
        }

        for (int[] site : sites)
        {
            if (isKnown(seed, target, kind.id, site[0], site[1]))
            {
                continue;
            }
            reportRemote(mc, kind, seed, target, here, site[0], site[1], site[2], fromX, fromZ);
            return;
        }

        reportExhausted(mc, kind, seed, target);
    }

    private static void reportRemote(Minecraft mc, StructureCatalog.Kind kind, long seed, int dimension,
                                     boolean here, int blockX, int blockZ, int y, int fromX, int fromZ)
    {
        int distance = StructureFinder.distance(new int[]{ blockX, blockZ }, fromX, fromZ);

        Waypoint waypoint = Waypoint.at(blockX, y, blockZ, Waypoint.Type.Normal, dimension);
        waypoint.setName(waypointName(kind, distance));
        waypoint.setColor(kind.color);
        WaypointStore.instance().save(waypoint);

        StructureHistory.add(seed, dimension, kind.id, blockX, y, blockZ);

        if (here)
        {
            lastResult = new int[]{ blockX, blockZ };
            if (Minecraft.getMinecraft().currentScreen instanceof Fullscreen)
            {
                ((Fullscreen) Minecraft.getMinecraft().currentScreen).centerOn(blockX, blockZ);
            }
        }

        chat(mc, Constants.getString(kind.candidate
                        ? "jm.fullscreen.search.remote_result_candidate"
                        : "jm.fullscreen.search.remote_result",
                kind.getName(), kind.getDimension(), blockX, blockZ, distance));
    }

    /**
     * Reports the nearest landmark that was not recorded yet.
     * <p>
     * Note for future edits: do NOT try to confirm a river junction against the loaded world by
     * testing {@code world.getBlock(x, 62, z) == water && isAirBlock(x, 65, z)}. Those are the
     * conditions RWG2 tests <b>before</b> it builds the platform, and the platform it builds fills
     * exactly those blocks, so every site that really generated fails the check. That mistake cost a
     * whole round of "radius has nothing" reports.
     */
    private static void reportSites(Minecraft mc, StructureCatalog.Kind kind, long seed, int dimension,
                                    List<RwgLandmarks.Site> sites)
    {
        if (sites.isEmpty() && !RwgBiomeSampler.isContinental())
        {
            // RWG2 only places landmark volcanoes / lava caves on its continental world type.
            chat(mc, Constants.getString("jm.fullscreen.search.not_continental", kind.getName()));
            return;
        }

        for (RwgLandmarks.Site site : sites)
        {
            if (isKnown(seed, dimension, kind.id, site.x, site.z))
            {
                continue;
            }
            report(mc, kind, seed, site.x, site.z, site.y);
            return;
        }
        reportExhausted(mc, kind, seed, dimension);
    }

    private static boolean isRiverJunction(String kindId)
    {
        return "RWG2_RIVER_CHAMBER_GAME".equals(kindId) || "RWG2_TWILIGHT_PORTAL".equals(kindId)
                || "RWG2_UNLIT_TWILIGHT_PORTAL".equals(kindId);
    }

    /**
     * Translation key of the one-line explanation shown in the panel tooltip for this kind, or null.
     * These used to be extra chat lines, which turned a handful of clicks into a wall of text.
     */
    public static String noteKeyFor(String kindId)
    {
        if (kindId == null)
        {
            return null;
        }
        if ("NETHER_FORTRESS".equals(kindId))
        {
            return "jm.fullscreen.search.approximate";
        }
        if ("AE2_METEORITE".equals(kindId))
        {
            return "jm.fullscreen.search.meteor_note";
        }
        if (isRiverJunction(kindId))
        {
            return "jm.fullscreen.search.junction_note";
        }
        if ("RWG2_LAVA_CAVE_GAME".equals(kindId) || "RWG2_NETHER_PORTAL".equals(kindId))
        {
            return "jm.fullscreen.search.lava_cave_note";
        }
        if ("LOOTGAMES_DUNGEON".equals(kindId))
        {
            return "jm.fullscreen.search.dungeon_note";
        }
        if (kindId.startsWith("ROGUELIKE_DUNGEON"))
        {
            return "jm.fullscreen.search.roguelike_note";
        }
        if ("MOON_VILLAGE".equals(kindId))
        {
            return "jm.fullscreen.search.moon_village_note";
        }
        if ("MARS_CAVERN".equals(kindId))
        {
            return "jm.fullscreen.search.mars_cavern_note";
        }
        if ("TINKERS_SLIME_ISLAND".equals(kindId))
        {
            return "jm.fullscreen.search.slime_island_note";
        }
        if ("AUTOMAGY_NETHER_SPIRE".equals(kindId))
        {
            return "jm.fullscreen.search.nether_spire_note";
        }
        return null;
    }

    private static void report(Minecraft mc, StructureCatalog.Kind kind, long seed, int blockX, int blockZ)
    {
        report(mc, kind, seed, blockX, blockZ, -1);
    }

    /**
     * @param knownY block height the prediction already knows, or -1 to use the surface
     */
    private static void report(Minecraft mc, StructureCatalog.Kind kind, long seed, int blockX, int blockZ,
                               int knownY)
    {
        if (mc.thePlayer == null)
        {
            return;
        }
        int fromX = MathHelper.floor_double(mc.thePlayer.posX);
        int fromZ = MathHelper.floor_double(mc.thePlayer.posZ);
        int distance = StructureFinder.distance(new int[]{ blockX, blockZ }, fromX, fromZ);
        int y = knownY >= 0 ? knownY : surfaceY(mc, blockX, blockZ);
        int dimension = mc.thePlayer.dimension;

        Waypoint waypoint = Waypoint.at(blockX, y, blockZ, Waypoint.Type.Normal, dimension);
        waypoint.setName(waypointName(kind, distance));
        waypoint.setColor(kind.color);
        WaypointStore.instance().save(waypoint);

        StructureHistory.add(seed, dimension, kind.id, blockX, y, blockZ);
        lastResult = new int[]{ blockX, blockZ };

        // A search that had to wait for /seed reports after the panel closed; if the player is back
        // on the full map, centre it here as well (the panel covers the synchronous path).
        if (Minecraft.getMinecraft().currentScreen instanceof Fullscreen)
        {
            ((Fullscreen) Minecraft.getMinecraft().currentScreen).centerOn(blockX, blockZ);
        }

        // One chat line per hit: the explanations live in the panel tooltip (see noteKeyFor), so a
        // series of clicks does not fill the chat window.
        chat(mc, Constants.getString(kind.candidate
                        ? "jm.fullscreen.search.result_candidate"
                        : "jm.fullscreen.search.result",
                kind.getName(), blockX, blockZ, distance));
    }

    /**
     * Waypoint label. Candidates say so, because the point is the cell origin the finder could prove
     * and the structure itself may be a few dozen blocks away.
     */
    private static String waypointName(StructureCatalog.Kind kind, int distance)
    {
        String name = kind.getName() + " (" + distance + "m)";
        return kind.candidate
                ? name + Constants.getString("jm.fullscreen.structures.candidate_suffix")
                : name;
    }

    private static boolean isKnown(long seed, int dimension, String kindId, int blockX, int blockZ)
    {
        return StructureHistory.contains(seed, dimension, kindId, blockX, blockZ);
    }

    private static void reportExhausted(Minecraft mc, StructureCatalog.Kind kind, long seed, int dimension)
    {
        chat(mc, Constants.getString("jm.fullscreen.search.exhausted", kind.getName(),
                StructureHistory.count(seed, dimension, kind.id)));
    }

    /**
     * Teleports to an entry of the history popup (needs the same permission /tp does).
     */
    public static void teleport(StructureHistory.Entry entry)
    {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null)
        {
            return;
        }

        if (!CmdTeleportWaypoint.isPermitted(mc))
        {
            chat(mc, Constants.getString("jm.fullscreen.search.no_permission"));
            return;
        }

        mc.thePlayer.sendChatMessage("/tp " + mc.thePlayer.getCommandSenderName() + " "
                + entry.x + " " + entry.y + " " + entry.z);
        mc.displayGuiScreen(null);
    }

    /**
     * Surface Y without generating chunks: an unloaded column falls back to sea level.
     */
    private static int surfaceY(Minecraft mc, int blockX, int blockZ)
    {
        try
        {
            if (mc.theWorld == null || !mc.theWorld.getChunkProvider().chunkExists(blockX >> 4, blockZ >> 4))
            {
                return 64;
            }
            Chunk chunk = mc.theWorld.getChunkFromChunkCoords(blockX >> 4, blockZ >> 4);
            if (chunk != null && !chunk.isEmpty())
            {
                return Math.max(1, chunk.getPrecipitationHeight(blockX & 15, blockZ & 15));
            }
        }
        catch (Throwable ignored)
        {
            // a failed height lookup must not break the search; fall through to sea level
        }
        return 64;
    }

    public static void chat(Minecraft mc, String text)
    {
        if (mc.thePlayer != null)
        {
            mc.thePlayer.addChatMessage(new ChatComponentText(text));
        }
    }
}