/*
 * JourneyMap Mod <journeymap.info> for Minecraft
 * Copyright (c) 2011-2017  Techbrew Interactive, LLC <techbrew.net>.  All Rights Reserved.
 */

package journeymap.client.ui.fullscreen;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import journeymap.client.Constants;
import journeymap.client.render.draw.DrawUtil;
import journeymap.client.ui.component.Button;
import journeymap.client.ui.component.JmUI;
import org.lwjgl.input.Mouse;

/**
 * [zhenzi] Structure panel for the fullscreen map.
 * <p>
 * Lists every structure kind of {@link StructureCatalog}, greying out the ones without a finder,
 * and runs the search of the picked entry through {@link StructureSearch} (chat line plus a
 * coloured waypoint, same as the old right-click entries). The bottom row carries the search
 * radius, which future radius based finders (mineshaft, dungeons) read from
 * {@link StructureSearch#radiusChunks()}.
 */
public class StructurePanel extends JmUI
{
    private static final int ROW_HEIGHT = 18;
    private static final int LIST_MAX_WIDTH = 460;

    private static final int SORT_NAME = 0;
    private static final int SORT_DIMENSION = 1;

    private final List<StructureCatalog.Kind> kinds =
            new ArrayList<StructureCatalog.Kind>(StructureCatalog.all());
    private final StructureHistoryPopup historyPopup = new StructureHistoryPopup();
    private Button buttonSort;
    private Button buttonRadius;
    private Button buttonClose;
    /** Custom chunk radius; the button next to it only cycles the presets. */
    private String radiusText = String.valueOf(StructureSearch.radiusChunks());
    private boolean radiusFocused;
    /** Session wide: the panel is rebuilt every time it opens, and the choice should survive that. */
    private static int sortMode = SORT_NAME;
    private int scrollRow;

    public StructurePanel(JmUI returnDisplay)
    {
        super(Constants.getString("jm.fullscreen.structures.title"), returnDisplay);
        applySort();
    }

    /**
     * Reorders the displayed rows. Supported kinds stay on top when sorting by name; sorting by
     * dimension groups the whole catalog by where it generates instead.
     */
    private void applySort()
    {
        final Collator collator = Collator.getInstance(Constants.getLocale());

        Collections.sort(kinds, new Comparator<StructureCatalog.Kind>()
        {
            @Override
            public int compare(StructureCatalog.Kind left, StructureCatalog.Kind right)
            {
                if (sortMode == SORT_DIMENSION)
                {
                    int byDimension = collator.compare(left.getDimension(), right.getDimension());
                    if (byDimension != 0)
                    {
                        return byDimension;
                    }
                }

                int byRank = StructureCatalog.rank(left) - StructureCatalog.rank(right);
                if (byRank != 0)
                {
                    return byRank;
                }

                return collator.compare(left.getName(), right.getName());
            }
        });

        scrollRow = 0;
    }

    private String sortLabel()
    {
        String mode = Constants.getString(sortMode == SORT_NAME
                ? "jm.fullscreen.structures.sort.name"
                : "jm.fullscreen.structures.sort.dimension");
        return Constants.getString("jm.fullscreen.structures.sort", mode);
    }

    @Override
    public void initGui()
    {
        buttonList.clear();

        buttonSort = new Button(sortLabel());
        buttonSort.setTooltip(Constants.getString("jm.fullscreen.structures.sort.tooltip"));
        buttonRadius = new Button(radiusLabel());
        buttonRadius.setTooltip(Constants.getString("jm.fullscreen.structures.radius.tooltip"));
        buttonClose = new Button(Constants.getString("jm.common.close"));

        buttonList.add(buttonSort);
        buttonList.add(buttonRadius);
        buttonList.add(buttonClose);

        radiusText = String.valueOf(StructureSearch.radiusChunks());
        radiusFocused = false;
    }

    private static final int FIELD_WIDTH = 42;
    private static final int FIELD_HEIGHT = 18;
    private int fieldX;
    private int fieldY;

    /**
     * Reads the field back into {@link StructureSearch}; a value that cannot be parsed or is out of
     * range is replaced by whatever the search actually applied, so the field never lies.
     */
    private void commitRadius()
    {
        int requested = StructureSearch.radiusChunks();
        try
        {
            requested = Integer.parseInt(radiusText.trim());
        }
        catch (NumberFormatException ignored)
        {
            // keep the current radius
        }

        radiusText = String.valueOf(StructureSearch.setRadiusChunks(requested));
    }

    private boolean overRadiusField(int mouseX, int mouseY)
    {
        return mouseX >= fieldX && mouseX < fieldX + FIELD_WIDTH
                && mouseY >= fieldY && mouseY < fieldY + FIELD_HEIGHT;
    }

    /** Draws the little numeric editor; a plain box keeps it in step with the panel's own look. */
    private void drawRadiusField()
    {
        DrawUtil.drawRectangle(fieldX, fieldY, FIELD_WIDTH, FIELD_HEIGHT, 0x000000, radiusFocused ? 200 : 140);
        DrawUtil.drawRectangle(fieldX, fieldY, FIELD_WIDTH, 1, radiusFocused ? 0xFFFFFF : 0x808080, 200);
        DrawUtil.drawRectangle(fieldX, fieldY + FIELD_HEIGHT - 1, FIELD_WIDTH, 1, radiusFocused ? 0xFFFFFF : 0x555555, 200);

        int color = radiusFocused ? 0xFFFF80 : 0xE0E0E0;
        getFontRenderer().drawStringWithShadow(radiusText, fieldX + 4, fieldY + 5, color);
        if (radiusFocused && (System.currentTimeMillis() / 500L) % 2L == 0L)
        {
            int caretX = fieldX + 4 + getFontRenderer().getStringWidth(radiusText);
            DrawUtil.drawRectangle(caretX, fieldY + 4, 1, FIELD_HEIGHT - 8, 0xFFFFFF, 220);
        }
    }

    private String radiusLabel()
    {
        return Constants.getString("jm.fullscreen.structures.radius", StructureSearch.radiusChunks());
    }

    @Override
    protected void layoutButtons()
    {
        if (buttonSort == null || buttonRadius == null || buttonClose == null)
        {
            return;
        }

        buttonSort.displayString = sortLabel();
        buttonRadius.displayString = radiusLabel();
        buttonSort.fitWidth(getFontRenderer());
        buttonRadius.fitWidth(getFontRenderer());
        buttonClose.fitWidth(getFontRenderer());

        int gap = 6;
        int total = buttonSort.getWidth() + buttonRadius.getWidth() + FIELD_WIDTH + buttonClose.getWidth() + (gap * 3);
        int x = (width - total) / 2;
        int y = height - 34;

        buttonSort.setPosition(x, y);
        buttonRadius.setPosition(x + buttonSort.getWidth() + gap, y);

        fieldX = x + buttonSort.getWidth() + gap + buttonRadius.getWidth() + gap;
        fieldY = y + 1;

        buttonClose.setPosition(fieldX + FIELD_WIDTH + gap, y);
    }

    // ---------------------------------------------------------------- geometry

    private int listWidth()
    {
        return Math.min(LIST_MAX_WIDTH, width - 40);
    }

    private int listLeft()
    {
        return (width - listWidth()) / 2;
    }

    private int listTop()
    {
        return headerHeight + 10;
    }

    private int listBottom()
    {
        return height - 46;
    }

    private int visibleRows()
    {
        return Math.max(1, (listBottom() - listTop()) / ROW_HEIGHT);
    }

    private int maxScroll()
    {
        return Math.max(0, kinds.size() - visibleRows());
    }

    private int rowAt(int mouseX, int mouseY)
    {
        int left = listLeft();
        int right = left + listWidth();
        if (mouseX < left || mouseX >= right)
        {
            return -1;
        }

        int index = scrollRow + (mouseY - listTop()) / ROW_HEIGHT;
        if (mouseY < listTop() || mouseY >= listBottom() || index < 0 || index >= kinds.size())
        {
            return -1;
        }
        return index;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void drawScreen(int mouseX, int mouseY, float partial)
    {
        if (buttonList.isEmpty() || buttonRadius == null)
        {
            initGui();
        }

        super.drawScreen(mouseX, mouseY, partial);
        drawRadiusField();
        drawList(mouseX, mouseY);
        historyPopup.draw(mouseX, mouseY);

        if (!historyPopup.isOpen() && overRadiusField(mouseX, mouseY))
        {
            List<String> lines = new ArrayList<String>();
            lines.add(Constants.getString("jm.fullscreen.structures.radius.custom",
                    StructureSearch.MIN_RADIUS, StructureSearch.MAX_RADIUS));
            drawHoveringText(lines, mouseX, mouseY, getFontRenderer());
        }

        if (!historyPopup.isOpen())
        {
            int hoveredRow = rowAt(mouseX, mouseY);
            if (hoveredRow >= 0)
            {
                StructureCatalog.Kind hoveredKind = kinds.get(hoveredRow);
                List<String> lines = new ArrayList<String>();
                lines.add(Constants.getString("jm.fullscreen.structures.dimension", hoveredKind.getDimension()));
                String noteKey = StructureSearch.noteKeyFor(hoveredKind.id);
                if (noteKey != null)
                {
                    // the explanations that used to be extra chat lines live here instead; wrap them
                    // so the tooltip stays inside the window
                    String note = Constants.getString(noteKey);
                    for (String part : wrap(note, 34))
                    {
                        lines.add(net.minecraft.util.EnumChatFormatting.GRAY + part);
                    }
                }
                if (hoveredKind.absent)
                {
                    lines.add(net.minecraft.util.EnumChatFormatting.GRAY
                            + Constants.getString(hoveredKind.absentNote));
                }
                else if (hoveredKind.candidate && noteKey == null)
                {
                    lines.add(net.minecraft.util.EnumChatFormatting.GRAY
                            + Constants.getString("jm.fullscreen.structures.candidate_note"));
                }
                drawHoveringText(lines, mouseX, mouseY, getFontRenderer());
            }
        }
    }

    private void drawList(int mouseX, int mouseY)
    {
        int left = listLeft();
        int width = listWidth();
        int top = listTop();
        int bottom = listBottom();
        // no row highlight while the history popup owns the mouse: nothing under it is clickable
        int hovered = historyPopup.isOpen() ? -1 : rowAt(mouseX, mouseY);

        // frame
        DrawUtil.drawRectangle(left - 3, top - 3, width + 6, (bottom - top) + 6, 0x000000, 90);

        for (int i = scrollRow; i < kinds.size(); i++)
        {
            int y = top + (i - scrollRow) * ROW_HEIGHT;
            if (y + ROW_HEIGHT > bottom)
            {
                break;
            }

            StructureCatalog.Kind kind = kinds.get(i);

            if (i == hovered)
            {
                DrawUtil.drawRectangle(left, y, width, ROW_HEIGHT - 1, 0xFFFFFF, 40);
            }

            // type colour swatch, same palette the Chunkbase companion uses
            DrawUtil.drawRectangle(left + 4, y + 5, 8, 8, kind.color, 255);
            DrawUtil.drawRectangle(left + 4, y + 5, 8, 1, 0x000000, 120);

            int textColor = nameColor(kind);
            String name = kind.getName();
            if (kind.absent)
            {
                name = net.minecraft.util.EnumChatFormatting.STRIKETHROUGH + name
                        + net.minecraft.util.EnumChatFormatting.RESET;
            }
            fontRendererObj.drawStringWithShadow(name, left + 18, y + 5, textColor);

            String tag = Constants.getString(tagKey(kind));
            int tagWidth = fontRendererObj.getStringWidth(tag);
            fontRendererObj.drawStringWithShadow(tag, left + width - tagWidth - 6, y + 5, tagColor(kind));

            if (kind.supported)
            {
                int[] chip = chipRect(i);
                if (chip != null)
                {
                    DrawUtil.drawRectangle(chip[0], chip[1], chip[2], chip[3], 0x000000, 150);
                    DrawUtil.drawRectangle(chip[0], chip[1], chip[2], 1, 0xFFFFFF, 70);
                    String label = historyLabel(kind);
                    fontRendererObj.drawStringWithShadow(label,
                            chip[0] + (chip[2] - fontRendererObj.getStringWidth(label)) / 2,
                            chip[1] + 2, 0xFFD700);
                }
            }
        }

        int candidates = StructureCatalog.candidateCount();
        String count = candidates > 0
                ? Constants.getString("jm.fullscreen.structures.count_candidate",
                        StructureCatalog.supportedCount(), kinds.size(), candidates)
                : Constants.getString("jm.fullscreen.structures.count",
                        StructureCatalog.supportedCount(), kinds.size());
        count = count + "  " + Constants.getString(RwgBiomeSampler.available()
                ? "jm.fullscreen.structures.sampler.on"
                : "jm.fullscreen.structures.sampler.off");
        int countWidth = fontRendererObj.getStringWidth(count);
        fontRendererObj.drawStringWithShadow(count, left + width - countWidth, top - 12, 0xB0B0B0);

        if (maxScroll() > 0)
        {
            String more = Constants.getString("jm.fullscreen.structures.scroll_hint");
            int hintWidth = fontRendererObj.getStringWidth(more);
            fontRendererObj.drawStringWithShadow(more, left + (width - hintWidth) / 2, bottom - 10, 0x909090);
        }
    }

    // ---------------------------------------------------------------- input

    @Override
    public void handleMouseInput()
    {
        super.handleMouseInput();

        int wheel = Mouse.getEventDWheel();
        if (wheel == 0)
        {
            return;
        }

        // while the history popup is up the wheel belongs to it, the panel stays put
        if (historyPopup.isOpen())
        {
            historyPopup.scroll(wheel);
            return;
        }

        scrollRow = clamp(scrollRow - Integer.signum(wheel) * 2, 0, maxScroll());
    }

    private static int clamp(int value, int min, int max)
    {
        return value < min ? min : (value > max ? max : value);
    }

    /**
     * Bounds of the per-row history chip, or null when the row has none / is off screen.
     */
    private int[] chipRect(int index)
    {
        if (index < 0 || index >= kinds.size())
        {
            return null;
        }

        StructureCatalog.Kind kind = kinds.get(index);
        if (!kind.supported || mc.thePlayer == null)
        {
            return null;
        }

        int y = listTop() + (index - scrollRow) * ROW_HEIGHT;
        if (y < listTop() || y + ROW_HEIGHT > listBottom())
        {
            return null;
        }

        String tag = Constants.getString(tagKey(kind));
        String label = historyLabel(kind);
        int chipWidth = fontRendererObj.getStringWidth(label) + 10;
        int right = listLeft() + listWidth() - fontRendererObj.getStringWidth(tag) - 14;
        return new int[]{ right - chipWidth, y + 3, chipWidth, 12 };
    }

    /**
     * Breaks a long tooltip line at a punctuation mark (or hard at {@code width} characters) so a full
     * sentence does not stretch across the screen.
     */
    private static List<String> wrap(String text, int width)
    {
        List<String> parts = new ArrayList<String>();
        if (text == null || text.length() == 0)
        {
            return parts;
        }

        int start = 0;
        while (start < text.length())
        {
            int end = Math.min(text.length(), start + width);
            if (end < text.length())
            {
                int cut = -1;
                for (int i = end; i > start + width / 2; i--)
                {
                    char c = text.charAt(i - 1);
                    if (c == '；' || c == '，' || c == '。' || c == ';' || c == ',')
                    {
                        cut = i;
                        break;
                    }
                }
                if (cut > 0)
                {
                    end = cut;
                }
            }
            parts.add(text.substring(start, end));
            start = end;
        }

        return parts;
    }

    /** Tag shown on the right of a row. */
    private static String tagKey(StructureCatalog.Kind kind)
    {
        if (kind.absent)
        {
            return "jm.fullscreen.structures.absent";
        }
        if (!kind.supported)
        {
            return "jm.fullscreen.structures.unsupported";
        }
        return kind.candidate ? "jm.fullscreen.structures.candidate" : "jm.fullscreen.structures.supported";
    }

    private static int tagColor(StructureCatalog.Kind kind)
    {
        if (kind.absent)
        {
            return 0xC07070;
        }
        if (!kind.supported)
        {
            return 0x777777;
        }
        return kind.candidate ? 0xFFAA00 : 0x55FF55;
    }

    /** Name colour; candidates get a warm tint so they do not read like an exact hit. */
    private static int nameColor(StructureCatalog.Kind kind)
    {
        if (kind.absent)
        {
            return 0x9C7878;
        }
        if (!kind.supported)
        {
            return 0x8B8B8B;
        }
        return kind.candidate ? 0xFFD9A0 : 0xFFFFFF;
    }

    private String historyLabel(StructureCatalog.Kind kind)
    {
        int count = 0;
        Long seed = SeedStore.knownSeed(mc);
        if (seed != null && mc.thePlayer != null)
        {
            count = StructureHistory.count(seed.longValue(),
                    StructureCatalog.searchDimension(kind, mc.thePlayer.dimension), kind.id);
        }
        return Constants.getString("jm.fullscreen.structures.history", count);
    }

    private int chipAt(int mouseX, int mouseY)
    {
        for (int i = scrollRow; i < kinds.size(); i++)
        {
            int[] chip = chipRect(i);
            if (chip == null)
            {
                if (listTop() + (i - scrollRow) * ROW_HEIGHT >= listBottom())
                {
                    break;
                }
                continue;
            }
            if (mouseX >= chip[0] && mouseX < chip[0] + chip[2]
                    && mouseY >= chip[1] && mouseY < chip[1] + chip[3])
            {
                return i;
            }
        }
        return -1;
    }

    private void openHistory(StructureCatalog.Kind kind)
    {
        Long seed = SeedStore.knownSeed(mc);
        long seedValue = seed == null ? 0L : seed.longValue();
        int dimension = mc.thePlayer == null ? 0 : StructureCatalog.searchDimension(kind, mc.thePlayer.dimension);

        List<StructureHistory.Entry> found = new ArrayList<StructureHistory.Entry>();
        if (seed != null)
        {
            found = StructureHistory.entries(seedValue, dimension, kind.id);
        }

        int[] chip = chipRect(kinds.indexOf(kind));
        int anchorX = chip == null ? (width - 220) / 2 : chip[0];
        int anchorY = chip == null ? headerHeight + 20 : chip[1] + chip[3] + 2;
        historyPopup.open(anchorX, anchorY, width, height, kind.getName(), found, seedValue, dimension, kind.id);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton)
    {
        if (historyPopup.mouseClicked(mouseX, mouseY, mouseButton))
        {
            return;
        }

        if (mouseButton == 0 && overRadiusField(mouseX, mouseY))
        {
            radiusFocused = true;
            radiusText = String.valueOf(StructureSearch.radiusChunks());
            return;
        }

        if (radiusFocused)
        {
            commitRadius();
            radiusFocused = false;
        }

        int chip = mouseButton == 0 ? chipAt(mouseX, mouseY) : -1;
        if (chip >= 0)
        {
            openHistory(kinds.get(chip));
            return;
        }

        int index = mouseButton == 0 ? rowAt(mouseX, mouseY) : -1;
        if (index < 0)
        {
            super.mouseClicked(mouseX, mouseY, mouseButton);
            return;
        }

        StructureCatalog.Kind kind = kinds.get(index);
        if (!kind.supported)
        {
            // greyed out entries only explain themselves; keep the panel open
            StructureSearch.run(kind);
            return;
        }

        StructureSearch.run(kind);
        int[] target = StructureSearch.takeLastResult();
        closeAndReturn();
        centerOnTarget(target);
    }

    /**
     * After a hit, put the map where the structure is instead of leaving the player in the middle.
     * The follow button gets switched off by {@code centerOn}, exactly like clicking a waypoint does.
     */
    private void centerOnTarget(int[] target)
    {
        if (target == null || !(returnDisplay instanceof Fullscreen))
        {
            return;
        }
        ((Fullscreen) returnDisplay).centerOn(target[0], target[1]);
    }

    @Override
    protected void keyTyped(char character, int keyCode)
    {
        if (historyPopup.keyTyped(keyCode))
        {
            return;
        }

        if (radiusFocused)
        {
            // Esc / Enter commit and leave the field; only digits and backspace get in.
            if (keyCode == 1 || keyCode == 28)
            {
                commitRadius();
                radiusFocused = false;
                return;
            }

            if (keyCode == 14)
            {
                if (radiusText.length() > 0)
                {
                    radiusText = radiusText.substring(0, radiusText.length() - 1);
                }
                return;
            }

            if (character >= '0' && character <= '9' && radiusText.length() < 4)
            {
                radiusText = radiusText + character;
            }
            return;
        }

        super.keyTyped(character, keyCode);
    }

    @Override
    protected void actionPerformed(net.minecraft.client.gui.GuiButton button)
    {
        if (button == buttonSort)
        {
            sortMode = sortMode == SORT_NAME ? SORT_DIMENSION : SORT_NAME;
            applySort();
            return;
        }

        if (button == buttonRadius)
        {
            StructureSearch.cycleRadius();
            radiusText = String.valueOf(StructureSearch.radiusChunks());
            radiusFocused = false;
            return;
        }

        super.actionPerformed(button);
    }
}