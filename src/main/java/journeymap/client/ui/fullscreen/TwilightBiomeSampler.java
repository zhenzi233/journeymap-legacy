/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import journeymap.common.Journeymap;
import net.minecraft.world.WorldType;
import net.minecraft.world.biome.BiomeGenBase;

/**
 * [zhenzi] Twilight Forest biome sampling through reflection.
 * <p>
 * {@code TFFeature.generateFeatureFor1Point7} picks the structure type from the biome at the centre of
 * each 16x16 chunk region, so the finder needs the TF biome map. {@code TWWorldChunkManager} has a
 * public {@code (long, WorldType)} constructor that builds the whole GenLayer stack from the seed
 * alone - the same trick {@link RwgBiomeSampler} uses for RWG2 - so the layers never have to be ported.
 * <p>
 * The client world in multiplayer carries a hard-coded seed 0, which is why the seed comes from
 * {@link SeedStore} rather than {@code world.getSeed()}.
 */
public final class TwilightBiomeSampler
{
    private static final String MANAGER_CLASS = "twilightforest.world.TFWorldChunkManager";
    private static final String BIOME_CLASS = "twilightforest.biomes.TFBiomeBase";

    /**
     * TFBiomeBase field -> key handed to {@link TwilightFinder}. The finder only needs to tell these
     * apart, and identity comparison keeps it independent of the client language.
     */
    private static final String[][] BIOME_FIELDS = {
            { "glacier", "glacier" },
            { "tfSnow", "snow" },
            { "tfLake", "lake" },
            { "enchantedForest", "enchanted" },
            { "fireSwamp", "fireSwamp" },
            { "tfSwamp", "swamp" },
            { "darkForest", "darkForest" },
            { "darkForestCenter", "darkForestCenter" },
            { "highlandsCenter", "highlandsCenter" },
            { "highlands", "highlands" },
            { "deepMushrooms", "mushrooms" },
    };

    private static boolean probed;
    private static Constructor<?> seedConstructor;
    private static Method biomeAtMethod;
    private static Field[] biomeFields;
    private static String[] biomeKeys;

    private static Object manager;
    private static long managerSeed = Long.MIN_VALUE;

    private TwilightBiomeSampler()
    {
    }

    /** True when Twilight Forest is present and its sampler could be resolved. */
    public static boolean available()
    {
        return probe();
    }

    /**
     * Key for the TF biome at these block coordinates ({@code glacier}, {@code darkForest}, ...), or
     * null when the point is not one of the biomes the feature rule branches on - which is the common
     * case and simply means "fall through to the randnum switch".
     */
    public static String keyAt(int blockX, int blockZ)
    {
        Object mgr = manager();
        if (mgr == null)
        {
            return null;
        }

        try
        {
            BiomeGenBase biome = (BiomeGenBase) biomeAtMethod.invoke(mgr, Integer.valueOf(blockX), Integer.valueOf(blockZ));
            if (biome == null)
            {
                return null;
            }

            for (int i = 0; i < biomeFields.length; i++)
            {
                if (biomeFields[i].get(null) == biome)
                {
                    return biomeKeys[i];
                }
            }
        }
        catch (Throwable t)
        {
            // a failed sample must not break the search
        }

        return null;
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
            seedConstructor = managerClass.getConstructor(long.class, WorldType.class);
            biomeAtMethod = managerClass.getMethod("func_76935_a", int.class, int.class);

            Class<?> biomeClass = Class.forName(BIOME_CLASS);
            biomeFields = new Field[BIOME_FIELDS.length];
            biomeKeys = new String[BIOME_FIELDS.length];
            for (int i = 0; i < BIOME_FIELDS.length; i++)
            {
                biomeFields[i] = biomeClass.getField(BIOME_FIELDS[i][0]);
                biomeKeys[i] = BIOME_FIELDS[i][1];
            }
        }
        catch (Throwable t)
        {
            seedConstructor = null;
            Journeymap.getLogger().warn("[zhenzi] Twilight Forest biome sampler unavailable: {}", String.valueOf(t));
        }

        if (seedConstructor != null)
        {
            Journeymap.getLogger().info("[zhenzi] Twilight Forest biome sampler ready");
        }

        return seedConstructor != null;
    }

    private static Object manager()
    {
        if (!probe())
        {
            return null;
        }

        Long seed = SeedStore.knownSeed(net.minecraft.client.Minecraft.getMinecraft());
        if (seed == null)
        {
            return null;
        }

        if (manager == null || managerSeed != seed.longValue())
        {
            try
            {
                // The constructor ignores the world type (it only switches on TwilightForestMod.oldMapGen),
                // so DEFAULT is fine and keeps this independent of where the player currently stands.
                manager = seedConstructor.newInstance(Long.valueOf(seed.longValue()), WorldType.DEFAULT);
                managerSeed = seed.longValue();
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
}
