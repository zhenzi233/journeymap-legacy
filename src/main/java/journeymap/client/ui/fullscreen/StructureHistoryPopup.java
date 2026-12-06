/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.util.ArrayList;
import java.util.List;

import journeymap.client.Constants;
import journeymap.client.command.CmdTeleportWaypoint;
import journeymap.client.forge.helper.ForgeHelper;
import journeymap.client.render.draw.DrawUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.MathHelper;
import org.lwjgl.input.Keyboard;

/**
 * [zhenzi] Small floating list of the structures already reported for one kind.
 * <p>
 * Sits on top of the structure panel, one row per found position; clicking a row teleports there
 * (subject to the same permission /tp needs). Closing it never closes the panel underneath.
 */
public class StructureHistoryPopup
{
    private static final int ROW_HEIGHT = 18;
    private static final int PAD = 6;
    private static final int MIN_WIDTH = 220;
    private static final int MAX_ROWS = 12;

    private final Minecraft mc = ForgeHelper.INSTANCE.getClient();
    private final FontRenderer fr = ForgeHelper.INSTANCE.getFontRenderer();

    private boolean open;
    private int x, y, width, height;
    private String title = "";
    private final List<String> rows = new ArrayList<String>();
    private final List<StructureHistory.Entry> entries = new ArrayList<StructureHistory.Entry>();
    private boolean permitted;

    public boolean isOpen()
    {
        return open;
    }

    public void close()
    {
        open = false;
    }

    public void open(int anchorX, int anchorY, int screenWidth, int screenHeight, String popupTitle,
                     List<StructureHistory.Entry> found)
    {
        rows.clear();
        entries.clear();
        title = popupTitle;
        permitted = CmdTeleportWaypoint.isPermitted(mc);

        int fromX = mc.thePlayer == null ? 0 : MathHelper.floor_double(mc.thePlayer.posX);
        int fromZ = mc.thePlayer == null ? 0 : MathHelper.floor_double(mc.thePlayer.posZ);

        int shown = 0;
        for (StructureHistory.Entry entry : found)
        {
            if (shown >= MAX_ROWS)
            {
                rows.add(Constants.getString("jm.fullscreen.structures.more", found.size() - MAX_ROWS));
                break;
            }
            int distance = StructureFinder.distance(new int[]{ entry.x, entry.z }, fromX, fromZ);
            rows.add(entry.x + ", " + entry.z + "   " + distance + "m");
            entries.add(entry);
            shown++;
        }

        width = MIN_WIDTH;
        width = Math.max(width, fr.getStringWidth(title) + (PAD * 2) + 8);
        for (String row : rows)
        {
            width = Math.max(width, fr.getStringWidth(row) + (PAD * 3) + 40);
        }
        width = Math.min(width, Math.max(160, screenWidth - 20));

        height = (PAD * 2) + 12 + (ROW_HEIGHT * rows.size());

        this.x = anchorX;
        this.y = anchorY;
        if (this.x + width > screenWidth)
        {
            this.x = screenWidth - width - 4;
        }
        if (this.y + height > screenHeight)
        {
            this.y = screenHeight - height - 4;
        }
        this.x = Math.max(4, this.x);
        this.y = Math.max(4, this.y);

        this.open = true;
    }

    public void draw(int mouseX, int mouseY)
    {
        if (!open)
        {
            return;
        }

        DrawUtil.drawRectangle(x - 1, y - 1, width + 2, height + 2, 0xA0A0A0, 255);
        DrawUtil.drawRectangle(x, y, width, height, 0x000000, 225);

        fr.drawStringWithShadow(title, x + PAD, y + PAD, 0x6CD4FF);
        DrawUtil.drawRectangle(x + PAD, y + PAD + 11, width - (PAD * 2), 1, 0x707070, 180);

        int rowTop = y + PAD + 14;
        int hovered = rowAt(mouseX, mouseY);

        for (int i = 0; i < rows.size(); i++)
        {
            int rowY = rowTop + (i * ROW_HEIGHT);
            boolean isEntry = i < entries.size();

            if (i == hovered && isEntry)
            {
                DrawUtil.drawRectangle(x + PAD, rowY, width - (PAD * 2), ROW_HEIGHT - 1, 0xFFFFFF, 40);
            }

            int color = isEntry && permitted ? 0xFFFFFF : 0x909090;
            fr.drawStringWithShadow(rows.get(i), x + PAD + 2, rowY + 5, color);

            if (isEntry)
            {
                String action = Constants.getString(permitted
                        ? "jm.fullscreen.structures.teleport"
                        : "jm.fullscreen.structures.locked");
                int actionWidth = fr.getStringWidth(action);
                fr.drawStringWithShadow(action, x + width - PAD - actionWidth, rowY + 5,
                        permitted ? 0x55FF55 : 0x666666);
            }
        }
    }

    private int rowAt(int mouseX, int mouseY)
    {
        if (!open)
        {
            return -1;
        }

        int rowTop = y + PAD + 14;
        if (mouseX < x || mouseX >= x + width || mouseY < rowTop)
        {
            return -1;
        }

        int index = (mouseY - rowTop) / ROW_HEIGHT;
        return index >= 0 && index < rows.size() ? index : -1;
    }

    /**
     * @return true when the click was aimed at open popup (inside or outside, it is consumed).
     */
    public boolean mouseClicked(int mouseX, int mouseY, int mouseButton)
    {
        if (!open)
        {
            return false;
        }

        boolean inside = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        if (!inside)
        {
            close();
            return true;
        }

        int index = rowAt(mouseX, mouseY);
        if (mouseButton == 0 && index >= 0 && index < entries.size())
        {
            StructureHistory.Entry entry = entries.get(index);
            close();
            StructureSearch.teleport(entry);
            return true;
        }

        return true;
    }

    public boolean keyTyped(int keyCode)
    {
        if (open && keyCode == Keyboard.KEY_ESCAPE)
        {
            close();
            return true;
        }
        return false;
    }
}
