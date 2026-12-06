/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.util.List;

import journeymap.client.Constants;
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

    private static int radiusIndex = 2;

    private StructureSearch()
    {
    }

    public static int radiusChunks()
    {
        return RADII[radiusIndex];
    }

    public static void cycleRadius()
    {
        radiusIndex = (radiusIndex + 1) % RADII.length;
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

        if (!kind.supported)
        {
            chat(mc, Constants.getString("jm.fullscreen.structures.unsupported_hint", kind.getName()));
            return;
        }

        if (kind.dimension != null && mc.thePlayer.dimension != kind.dimension.intValue())
        {
            chat(mc, Constants.getString("jm.fullscreen.search.overworld_only"));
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

        if ("STRONGHOLD".equals(kind.id))
        {
            List<int[]> candidates = StructureFinder.sortByDistance(StructureFinder.strongholds(seed), fromX, fromZ);
            int[] best = candidates.get(0);
            report(mc, kind, best[0], best[1]);
            return;
        }

        if ("MINESHAFT".equals(kind.id))
        {
            int[] shaft = StructureFinder.nearestMineshaft(seed, fromX, fromZ, radiusChunks());
            if (shaft == null)
            {
                chat(mc, Constants.getString("jm.fullscreen.search.not_found", kind.getName(), radiusChunks()));
                return;
            }
            report(mc, kind, shaft[0], shaft[1]);
            return;
        }

        chat(mc, Constants.getString("jm.fullscreen.structures.unsupported_hint", kind.getName()));
    }

    private static void report(Minecraft mc, StructureCatalog.Kind kind, int blockX, int blockZ)
    {
        int fromX = MathHelper.floor_double(mc.thePlayer.posX);
        int fromZ = MathHelper.floor_double(mc.thePlayer.posZ);
        int distance = StructureFinder.distance(new int[]{ blockX, blockZ }, fromX, fromZ);

        Waypoint waypoint = Waypoint.at(blockX, surfaceY(mc, blockX, blockZ), blockZ,
                Waypoint.Type.Normal, mc.thePlayer.dimension);
        waypoint.setName(kind.getName() + " (" + distance + "m)");
        waypoint.setColor(kind.color);
        WaypointStore.instance().save(waypoint);

        chat(mc, Constants.getString("jm.fullscreen.search.result", kind.getName(), blockX, blockZ, distance));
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
