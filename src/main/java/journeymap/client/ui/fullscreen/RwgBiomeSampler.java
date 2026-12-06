/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Random;

import journeymap.common.Journeymap;
import net.minecraft.client.Minecraft;
import net.minecraft.world.biome.BiomeGenBase;

/**
 * [zhenzi] RWG2 biome sampling through reflection.
 * <p>
 * The pack ships {@code rwg2.world.ChunkManagerRealistic}, whose {@code (long, boolean)} constructor
 * gives a pure, world-free biome provider (Chunkbase ports the very same class to JavaScript). We
 * call it instead of re-implementing RWG2, and everything here degrades to "unavailable" when the
 * mod is missing, so JourneyMap keeps working without RWG2.
 * <p>
 * Important: on a server the client world is created with a hard-coded seed 0
 * ({@code NetHandlerPlayClient}), so we must never use {@code world.getSeed()}; the real seed comes
 * from {@link SeedStore} (single player, /seed, or the config file).
 */
public final class RwgBiomeSampler
{
    private static final String MANAGER_CLASS = "rwg2.world.ChunkManagerRealistic";

    private static boolean probed;
    private static Constructor<?> seedConstructor;
    private static Method biomeAtMethod;
    private static Method findBiomeMethod;

    private static Object manager;
    private static long managerSeed = Long.MIN_VALUE;
    private static boolean managerContinental;

    private RwgBiomeSampler()
    {
    }

    /** True when RWG2 is present and its sampler could be resolved. */
    public static boolean available()
    {
        return probe();
    }

    /**
     * Biome at block coordinates, or null when sampling is not possible.
     */
    public static BiomeGenBase biomeAt(int blockX, int blockZ)
    {
        Object mgr = manager();
        if (mgr == null)
        {
            return null;
        }
        try
        {
            return (BiomeGenBase) biomeAtMethod.invoke(mgr, Integer.valueOf(blockX), Integer.valueOf(blockZ));
        }
        catch (Throwable t)
        {
            return null;
        }
    }

    /**
     * Vanilla {@code findBiomePosition}: nearest position within the radius whose biome is in the
     * list. Used by the stronghold snapping step. Returns block coordinates or null.
     */
    public static int[] findBiomePosition(int blockX, int blockZ, int radius, List<BiomeGenBase> allowed, Random random)
    {
        Object mgr = manager();
        if (mgr == null)
        {
            return null;
        }
        try
        {
            Object result = findBiomeMethod.invoke(mgr, Integer.valueOf(blockX), Integer.valueOf(blockZ),
                    Integer.valueOf(radius), allowed, random);
            if (result == null)
            {
                return null;
            }

            // ChunkPosition carries SRG field names at runtime (FML deobfuscates vanilla to SRG);
            // read them reflectively so this class does not depend on the MCP naming.
            Class<?> type = result.getClass();
            int x = readInt(type, result, "field_151329_a", "chunkPosX", "x");
            int z = readInt(type, result, "field_151328_c", "chunkPosZ", "z");
            return new int[]{ x, z };
        }
        catch (Throwable t)
        {
            return null;
        }
    }

    /**
     * Biomes with a positive base temperature, i.e. what {@code MapGenStronghold} snaps onto.
     */
    public static List<BiomeGenBase> warmBiomes()
    {
        List<BiomeGenBase> result = new java.util.ArrayList<BiomeGenBase>();
        BiomeGenBase[] all = BiomeGenBase.getBiomeGenArray();
        if (all == null)
        {
            return result;
        }
        for (BiomeGenBase biome : all)
        {
            if (biome != null && biome.temperature > 0.0F)
            {
                result.add(biome);
            }
        }
        return result;
    }

    // ---------------------------------------------------------------- internals

    private static synchronized boolean probe()
    {
        if (probed)
        {
            return seedConstructor != null;
        }
        probed = true;

        try
        {
            Class<?> managerClass = Class.forName(MANAGER_CLASS);
            seedConstructor = managerClass.getConstructor(long.class, boolean.class);
            biomeAtMethod = findMethod(managerClass, "func_76935_a", int.class, int.class);
            findBiomeMethod = findMethod(managerClass, "func_150795_a", int.class, int.class, int.class,
                    List.class, Random.class);
            if (biomeAtMethod == null || findBiomeMethod == null)
            {
                seedConstructor = null;
            }
        }
        catch (Throwable t)
        {
            seedConstructor = null;
            Journeymap.getLogger().warn("[zhenzi] RWG2 biome sampler unavailable: {}", String.valueOf(t));
        }

        if (seedConstructor != null)
        {
            Journeymap.getLogger().info("[zhenzi] RWG2 biome sampler ready");
        }

        return seedConstructor != null;
    }

    private static int readInt(Class<?> type, Object target, String... names)
    {
        for (String name : names)
        {
            try
            {
                return type.getField(name).getInt(target);
            }
            catch (Throwable ignored)
            {
                // try the next naming scheme
            }
        }
        throw new IllegalStateException("Cannot read ChunkPosition fields");
    }

    private static Method findMethod(Class<?> owner, String name, Class<?>... parameters)
    {
        try
        {
            return owner.getMethod(name, parameters);
        }
        catch (Throwable t)
        {
            return null;
        }
    }

    private static Object manager()
    {
        if (!probe())
        {
            return null;
        }

        Minecraft mc = Minecraft.getMinecraft();
        Long seed = SeedStore.knownSeed(mc);
        if (seed == null)
        {
            return null;
        }

        boolean continental = isContinentalWorld(mc);
        if (manager == null || managerSeed != seed.longValue() || managerContinental != continental)
        {
            try
            {
                manager = seedConstructor.newInstance(Long.valueOf(seed.longValue()), Boolean.valueOf(continental));
                managerSeed = seed.longValue();
                managerContinental = continental;
            }
            catch (Throwable t)
            {
                manager = null;
                managerSeed = Long.MIN_VALUE;
                return null;
            }
        }
        return manager;
    }

    /**
     * True when the current world uses RWG2's continental world type, which is the only one that
     * places landmark volcanoes, lava caves and river junctions.
     */
    public static boolean isContinental()
    {
        return isContinentalWorld(Minecraft.getMinecraft());
    }

    /**
     * Package private accessor so {@link RwgLandmarks} reuses the manager instance built here
     * (constructing a ChunkManagerRealistic allocates its noise fields and is worth caching).
     */
    static Object managerForLandmarks()
    {
        return manager();
    }

    /**
     * RWG2 ships two world types ("RWG2" and "RWG2_CONTINENTS"); the flag has to match the world.
     */
    private static boolean isContinentalWorld(Minecraft mc)
    {
        try
        {
            if (mc.theWorld != null && mc.theWorld.getWorldInfo() != null
                    && mc.theWorld.getWorldInfo().getTerrainType() != null)
            {
                String name = mc.theWorld.getWorldInfo().getTerrainType().getWorldTypeName();
                return name != null && name.toUpperCase().contains("CONTINENT");
            }
        }
        catch (Throwable ignored)
        {
            // default to the non-continental world type
        }
        return false;
    }
}