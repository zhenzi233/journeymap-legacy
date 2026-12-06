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
 * (subject to the same permission /tp needs). The wheel scrolls this list only — the panel below
 * ignores it while the popup is open. Closing it never closes the panel underneath.
 */
public class StructureHistoryPopup
{
    private static final int ROW_HEIGHT = 18;
    private static final int PAD = 6;
    private static final int MIN_WIDTH = 220;
    private static final int VISIBLE_ROWS = 10;

    private final Minecraft mc = ForgeHelper.INSTANCE.getClient();
    private final FontRenderer fr = ForgeHelper.INSTANCE.getFontRenderer();

    private boolean open;
    private int x, y, width, height;
    private String title = "";
    private long seed;
    private int dimension;
    private String kindId;
    private boolean clearArmed;
    private int scrollRow;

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
                     List<StructureHistory.Entry> found, long seed, int dimension, String kindId)
    {
        rows.clear();
        entries.clear();
        title = popupTitle;
        this.seed = seed;
        this.dimension = dimension;
        this.kindId = kindId;
        this.clearArmed = false;
        this.scrollRow = 0;
        permitted = CmdTeleportWaypoint.isPermitted(mc);

        int fromX = mc.thePlayer == null ? 0 : MathHelper.floor_double(mc.thePlayer.posX);
        int fromZ = mc.thePlayer == null ? 0 : MathHelper.floor_double(mc.thePlayer.posZ);

        for (StructureHistory.Entry entry : found)
        {
            int distance = StructureFinder.distance(new int[]{ entry.x, entry.z }, fromX, fromZ);
            rows.add(entry.x + ", " + entry.z + "   " + distance + "m");
            entries.add(entry);
        }

        width = MIN_WIDTH;
        width = Math.max(width, fr.getStringWidth(title) + (PAD * 2) + 8);
        for (String row : rows)
        {
            width = Math.max(width, fr.getStringWidth(row) + (PAD * 3) + 40);
        }
        width = Math.min(width, Math.max(160, screenWidth - 20));

        height = (PAD * 2) + 12 + (ROW_HEIGHT * (visibleRows() + 1));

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

    private int visibleRows()
    {
        return Math.min(entries.size(), VISIBLE_ROWS);
    }

    private int maxScroll()
    {
        return Math.max(0, entries.size() - VISIBLE_ROWS);
    }

    /**
     * Wheel while the popup is open; the panel below stops scrolling for the same event.
     */
    public void scroll(int wheelDelta)
    {
        if (!open || wheelDelta == 0)
        {
            return;
        }
        scrollRow = Math.max(0, Math.min(maxScroll(), scrollRow - Integer.signum(wheelDelta)));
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
        int visible = visibleRows();

        for (int i = 0; i < visible; i++)
        {
            int index = scrollRow + i;
            if (index >= entries.size())
            {
                break;
            }

            int rowY = rowTop + (i * ROW_HEIGHT);

            if (index == hovered)
            {
                DrawUtil.drawRectangle(x + PAD, rowY, width - (PAD * 2), ROW_HEIGHT - 1, 0xFFFFFF, 40);
            }

            int color = permitted ? 0xFFFFFF : 0x909090;
            fr.drawStringWithShadow(rows.get(index), x + PAD + 2, rowY + 5, color);

            String action = Constants.getString(permitted
                    ? "jm.fullscreen.structures.teleport"
                    : "jm.fullscreen.structures.locked");
            int actionWidth = fr.getStringWidth(action);
            fr.drawStringWithShadow(action, x + width - PAD - actionWidth, rowY + 5,
                    permitted ? 0x55FF55 : 0x666666);
        }

        drawFooter();
    }

    private void drawFooter()
    {
        int footerY = y + height - ROW_HEIGHT - (PAD / 2);

        String limit = Constants.getString("jm.fullscreen.structures.limit", StructureHistory.MAX_PER_KIND);
        fr.drawStringWithShadow(limit, x + PAD + 2, footerY + 5, 0x808080);

        if (maxScroll() > 0)
        {
            String position = Constants.getString("jm.fullscreen.structures.scroll_position",
                    scrollRow + 1, Math.min(entries.size(), scrollRow + VISIBLE_ROWS), entries.size());
            int positionWidth = fr.getStringWidth(position);
            fr.drawStringWithShadow(position, x + (width - positionWidth) / 2, footerY + 5, 0xA0A0A0);
        }

        String clear = Constants.getString(clearArmed
                ? "jm.fullscreen.structures.clear.confirm"
                : "jm.fullscreen.structures.clear");
        int clearWidth = fr.getStringWidth(clear);
        int[] clearRect = clearRect(clearWidth);
        DrawUtil.drawRectangle(clearRect[0], clearRect[1], clearRect[2], clearRect[3],
                clearArmed ? 0x8B1A1A : 0x000000, 200);
        DrawUtil.drawRectangle(clearRect[0], clearRect[1], clearRect[2], 1, 0xFFFFFF, 80);
        fr.drawStringWithShadow(clear, clearRect[0] + 4, clearRect[1] + 2, clearArmed ? 0xFF8080 : 0xD0D0D0);
    }

    private int[] clearRect(int textWidth)
    {
        int footerY = y + height - ROW_HEIGHT - (PAD / 2);
        int w = textWidth + 8;
        return new int[]{ x + width - PAD - w, footerY + 1, w, 14 };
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

        int slot = (mouseY - rowTop) / ROW_HEIGHT;
        if (slot < 0 || slot >= visibleRows())
        {
            return -1;
        }

        int index = scrollRow + slot;
        return index < entries.size() ? index : -1;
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

        int[] clearRect = clearRect(fr.getStringWidth(Constants.getString(clearArmed
                ? "jm.fullscreen.structures.clear.confirm"
                : "jm.fullscreen.structures.clear")));
        if (mouseButton == 0 && mouseX >= clearRect[0] && mouseX < clearRect[0] + clearRect[2]
                && mouseY >= clearRect[1] && mouseY < clearRect[1] + clearRect[3])
        {
            if (!clearArmed)
            {
                clearArmed = true;
                return true;
            }

            StructureHistory.clear(seed, dimension, kindId);
            rows.clear();
            entries.clear();
            close();
            StructureSearch.chat(mc, Constants.getString("jm.fullscreen.structures.cleared", title));
            return true;
        }

        int index = rowAt(mouseX, mouseY);
        if (mouseButton == 0 && index >= 0)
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
