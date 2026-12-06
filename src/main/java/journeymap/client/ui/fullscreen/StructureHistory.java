/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import journeymap.client.forge.helper.ForgeHelper;

/**
 * [zhenzi] Remembers which structure positions were already reported for a given seed, so that
 * searching the same kind again walks on to the next one instead of repeating the first hit.
 * <p>
 * The log lives next to the other JourneyMap settings
 * ({@code config/journeymap-structures.txt}, one "seed dimension kind x y z" per line) and is
 * append only, which keeps it readable and crash proof.
 */
public final class StructureHistory
{
    public static final class Entry
    {
        public final long seed;
        public final int dimension;
        public final String kindId;
        public final int x;
        public final int y;
        public final int z;

        Entry(long seed, int dimension, String kindId, int x, int y, int z)
        {
            this.seed = seed;
            this.dimension = dimension;
            this.kindId = kindId;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    /**
     * Upper bound of stored positions per kind. The nearest ones are the ones a player actually
     * uses, so the oldest entry is dropped once the cap is hit.
     */
    public static final int MAX_PER_KIND = 64;

    private static final Map<String, List<Entry>> BY_KEY = new HashMap<String, List<Entry>>();
    private static boolean loaded;
    private static File file;

    private StructureHistory()
    {
    }

    private static String key(long seed, int dimension, String kindId)
    {
        return seed + "|" + dimension + "|" + kindId;
    }

    public static List<Entry> entries(long seed, int dimension, String kindId)
    {
        ensureLoaded();
        List<Entry> list = BY_KEY.get(key(seed, dimension, kindId));
        return list == null ? new ArrayList<Entry>() : list;
    }

    public static int count(long seed, int dimension, String kindId)
    {
        return entries(seed, dimension, kindId).size();
    }

    public static boolean contains(long seed, int dimension, String kindId, int x, int z)
    {
        for (Entry entry : entries(seed, dimension, kindId))
        {
            if (entry.x == x && entry.z == z)
            {
                return true;
            }
        }
        return false;
    }

    public static void add(long seed, int dimension, String kindId, int x, int y, int z)
    {
        if (contains(seed, dimension, kindId, x, z))
        {
            return;
        }

        Entry entry = new Entry(seed, dimension, kindId, x, y, z);
        ensureLoaded();
        String key = key(seed, dimension, kindId);
        List<Entry> list = BY_KEY.get(key);
        if (list == null)
        {
            list = new ArrayList<Entry>();
            BY_KEY.put(key, list);
        }
        list.add(entry);
        while (list.size() > MAX_PER_KIND)
        {
            list.remove(0);
        }
        saveAll();
    }

    /**
     * Forgets every recorded position of one kind (the panel exposes this as a button).
     */
    public static void clear(long seed, int dimension, String kindId)
    {
        ensureLoaded();
        BY_KEY.remove(key(seed, dimension, kindId));
        saveAll();
    }

    // ---------------------------------------------------------------- storage

    private static File file()
    {
        if (file == null)
        {
            File dir = new File(ForgeHelper.INSTANCE.getClient().mcDataDir, "config");
            if (!dir.exists())
            {
                dir.mkdirs();
            }
            file = new File(dir, "journeymap-structures.txt");
        }
        return file;
    }

    private static void ensureLoaded()
    {
        if (loaded)
        {
            return;
        }
        loaded = true;

        try
        {
            File f = file();
            if (!f.isFile())
            {
                return;
            }

            BufferedReader reader = new BufferedReader(new FileReader(f));
            try
            {
                String line;
                while ((line = reader.readLine()) != null)
                {
                    Entry entry = parse(line);
                    if (entry == null)
                    {
                        continue;
                    }
                    String key = key(entry.seed, entry.dimension, entry.kindId);
                    List<Entry> list = BY_KEY.get(key);
                    if (list == null)
                    {
                        list = new ArrayList<Entry>();
                        BY_KEY.put(key, list);
                    }
                    list.add(entry);
                }
            }
            finally
            {
                reader.close();
            }
        }
        catch (Throwable ignored)
        {
            // a broken log must never break the search; just start empty
        }
    }

    private static Entry parse(String line)
    {
        String trimmed = line.trim();
        if (trimmed.length() == 0 || trimmed.startsWith("#"))
        {
            return null;
        }

        String[] parts = trimmed.split("\\s+");
        if (parts.length < 5)
        {
            return null;
        }

        try
        {
            long seed = Long.parseLong(parts[0]);
            int dimension = Integer.parseInt(parts[1]);
            String kindId = parts[2];
            int x = Integer.parseInt(parts[3]);
            int z = Integer.parseInt(parts[4]);
            int y = parts.length >= 6 ? Integer.parseInt(parts[5]) : 64;
            return new Entry(seed, dimension, kindId, x, y, z);
        }
        catch (NumberFormatException e)
        {
            return null;
        }
    }

    /**
     * Rewrites the whole log. Small enough (a few hundred lines at most) that keeping memory and
     * file in sync this way beats tracking appends and removals separately.
     */
    private static void saveAll()
    {
        try
        {
            FileWriter writer = new FileWriter(file(), false);
            try
            {
                writer.write("# seed dimension kind x z y\n");
                for (List<Entry> list : BY_KEY.values())
                {
                    for (Entry entry : list)
                    {
                        writer.write(entry.seed + " " + entry.dimension + " " + entry.kindId + " "
                                + entry.x + " " + entry.z + " " + entry.y + "\n");
                    }
                }
            }
            finally
            {
                writer.close();
            }
        }
        catch (Throwable ignored)
        {
            // keep working in memory even when the log can not be written
        }
    }
}