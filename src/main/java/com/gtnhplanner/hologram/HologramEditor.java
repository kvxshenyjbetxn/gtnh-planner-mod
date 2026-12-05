package com.gtnhplanner.hologram;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import com.gtnhplanner.nei.HologramNeiBrowser;
import com.gtnhplanner.ui.Planner;
import com.gtnhplanner.ui.theme.Hyb;
import com.gtnhplanner.ui.world.WorldView;

import cpw.mods.fml.common.registry.GameData;

/**
 * The editor of a custom hologram, Factory Holograms' editor ported (docs/design/holograms.md): a title, recipes of up
 * to 16 input and 16 output icons each (filled from the inventory or NEI, right click clears), the panel's offsets,
 * Apply, Delete and Link to a card. It edits copies; only Apply writes into the {@link Hologram}.
 */
public final class HologramEditor extends GuiContainer {

    private static final int APPLY = 0, DELETE = 1, RESET = 2, LINK = 3, LINES = 4, TIER = 5, EDIT_CARD = 6,
        PICK_CARD = 7, MAKE_CUSTOM = 8, COLOUR = 9, OPACITY_DOWN = 30, OPACITY_UP = 31;
    private static final int OFFSET_FIRST = 10;
    private static final int RECIPE_PREV = 20, RECIPE_NEXT = 21, RECIPE_ADD = 22, RECIPE_REMOVE = 23;
    private static final int SELECTOR_Y = 43, GHOST_Y = 60, ACTION_Y = GHOST_Y + 78, INVENTORY_Y = 172, HOTBAR_Y = 230,
        TITLE_Y = 6, TITLE_FIELD_Y = 18, ROW_Y = 22, ROW_STEP = 24, RESET_Y = 96, STEP_HINT_Y = 118, ICONS_PER_ROW = 4,
        TIER_Y = 134, COUNT_Y = 158, LINES_Y = 180, LINK_Y = 202, LINKED_LINES_Y = 134, CARD_Y = 18, CARD_ICONS_Y = 50,
        NOTE_Y = 78, EDIT_Y = 100, PICK_Y = 120, MAKE_Y = 140, LINKED_ACTION_Y = 164, COLOUR_Y = 202, OPACITY_Y = 224,
        LINKED_COLOUR_Y = 158, LINKED_OPACITY_Y = 180;
    /** The colour palette: 4 by 4 swatches, a Standard key and a hex box, drawn over the right column. */
    private static final int POP_X = 180, POP_W = 120, POP_H = 108, SWATCH_W = 22, SWATCH_H = 12, SWATCH_STEP_X = 26,
        SWATCH_STEP_Y = 15;

    private static final int PANEL = 0xFF141416, EDGE = Hyb.KEY_HI, INSET = 0xFF0D0E10, SLOT = 0xFF1D1F23;

    private final Hologram target;
    @Nullable
    private final String presetTitle;
    private final boolean canLink;
    private boolean linked;
    private String tier;
    private boolean showLinks;
    private int color, opacity;
    private boolean paletteOpen;
    private String hexText = "";
    private String countText = "";
    private String startTitle;
    private final List<Hologram.Recipe> recipes = new ArrayList<>();
    private final float[] offsets = new float[3];
    private final RenderItem itemRenderer = new RenderItem();
    private final GhostDrag drag = new GhostDrag();
    private EntityPlayer contextPlayer;
    private GuiTextField titleField, recipeField, countField, hexField;
    private GuiButton pressedButton;
    private boolean gestureStartedOnPress, gestureMoved, repeatStateSaved, previousRepeatState;
    private int pressedMouseButton = -1, currentRecipe;
    private long lastMousePress;

    /** A private cursor copy, never the player's real carried stack. */
    private static final class GhostDrag {

        private ItemStack stack;
        private int pressX, pressY;
        private boolean moved;

        void begin(final ItemStack source, final int x, final int y) {
            clear();
            if (source == null || source.getItem() == null) return;
            stack = source.copy();
            stack.stackSize = 1;
            pressX = x;
            pressY = y;
        }

        boolean active() {
            return stack != null;
        }

        ItemStack stack() {
            return stack == null ? null : stack.copy();
        }

        boolean movedTo(final int x, final int y) {
            if (!active()) return false;
            final long dx = (long) x - pressX, dy = (long) y - pressY;
            moved |= dx * dx + dy * dy > 9;
            return moved;
        }

        void clear() {
            stack = null;
            moved = false;
        }
    }

    /** Opens the editor on a hologram (kept as it is until Apply); {@code title} replaces its title when not null. */
    public static void open(final Hologram h, @Nullable final String title, final boolean canLink) {
        Minecraft.getMinecraft()
            .displayGuiScreen(new HologramEditor(h, title, canLink));
    }

    private HologramEditor(final Hologram h, @Nullable final String title, final boolean canLink) {
        super(new LocalContainer());
        xSize = 304;
        ySize = 254;
        this.target = h;
        this.presetTitle = title;
        this.canLink = canLink;
        this.linked = h.isLinked();
        this.tier = EditorRules.tierName(h.tier);
        this.showLinks = h.showLinks;
        this.color = h.color;
        this.opacity = h.opacity;
        this.countText = h.count > 0 ? Integer.toString(h.count) : "";
        this.startTitle = title != null ? title : h.title;
        offsets[0] = h.offsetX;
        offsets[1] = h.offsetY;
        offsets[2] = h.offsetZ;
        for (final Hologram.Recipe r : h.recipes) {
            if (recipes.size() >= Hologram.MAX_RECIPES) break;
            recipes.add(copy(r));
        }
        if (linked && title != null) makeCustom();
        if (recipes.isEmpty()) recipes.add(new Hologram.Recipe());
    }

    /** The linked card's summary copied into the editor's custom fields (nothing is written until Apply). */
    private void makeCustom() {
        final Summary s = target.summary;
        linked = false;
        startTitle = s != null ? s.name() : target.title;
        if (s != null) {
            tier = EditorRules.tierName(s.tier());
            final int n = EditorRules.countFromText(s.countText());
            countText = n > 0 ? Integer.toString(n) : "";
        }
        recipes.clear();
        final Hologram.Recipe r = new Hologram.Recipe();
        if (s != null) {
            fill(r.inputs, s.inputs());
            fill(r.outputs, s.outputs());
        }
        recipes.add(r);
        currentRecipe = 0;
    }

    private static void fill(final ItemStack[] side, final List<Summary.Rate> rates) {
        int n = 0;
        for (final Summary.Rate rate : rates) {
            if (n >= side.length) break;
            final ItemStack icon = iconCopy(rate.stack());
            if (icon != null) side[n++] = icon;
        }
    }

    private static Hologram.Recipe copy(final Hologram.Recipe r) {
        final Hologram.Recipe c = new Hologram.Recipe();
        c.name = r.name == null ? "" : r.name;
        for (int i = 0; i < Hologram.SLOTS; i++) {
            c.inputs[i] = iconCopy(r.inputs[i]);
            c.outputs[i] = iconCopy(r.outputs[i]);
        }
        EditorRules.pack(c.inputs);
        EditorRules.pack(c.outputs);
        return c;
    }

    // region screen

    @Override
    public void initGui() {
        if (contextPlayer == null) contextPlayer = mc.thePlayer;
        guiLeft = (width - xSize) / 2;
        guiTop = (height - ySize) / 2;
        if (!repeatStateSaved) {
            previousRepeatState = Keyboard.areRepeatEventsEnabled();
            repeatStateSaved = true;
        }
        Keyboard.enableRepeatEvents(true);
        final String title = titleField != null ? titleField.getText() : startTitle;
        final boolean titleFocused = titleField == null || titleField.isFocused();
        if (countField != null) countText = countField.getText();
        titleField = new GuiTextField(fontRendererObj, guiLeft + 9, guiTop + TITLE_FIELD_Y, 158, 18);
        titleField.setMaxStringLength(Hologram.MAX_TITLE);
        titleField.setText(title == null ? "" : title);
        titleField.setFocused(titleFocused && !linked);
        final boolean countFocused = countField != null && countField.isFocused();
        countField = new GuiTextField(fontRendererObj, guiLeft + 242, guiTop + COUNT_Y, 54, 16);
        countField.setMaxStringLength(6);
        countField.setText(countText);
        countField.setFocused(countFocused && !linked);
        final boolean hexFocused = hexField != null && hexField.isFocused();
        if (hexField != null) hexText = hexField.getText();
        hexField = new GuiTextField(fontRendererObj, guiLeft + POP_X + 8, guiTop + paletteTop() + 84, 104, 14);
        hexField.setMaxStringLength(7);
        hexField.setText(hexText);
        hexField.setFocused(paletteOpen && hexFocused);
        final boolean recipeFocused = recipeField != null && recipeField.isFocused();
        recipeField = new GuiTextField(fontRendererObj, guiLeft + 22, guiTop + SELECTOR_Y, 82, 12);
        recipeField.setMaxStringLength(Hologram.MAX_RECIPE_NAME);
        recipeField.setFocused(recipeFocused && !titleFocused && !linked);
        currentRecipe = Math.max(0, Math.min(currentRecipe, recipes.size() - 1));
        loadRecipeField();

        buttonList.clear();
        final int actionY = linked ? LINKED_ACTION_Y : ACTION_Y;
        buttonList.add(new Flat(APPLY, guiLeft + 8, guiTop + actionY, 78, 18, "Apply"));
        buttonList.add(new Flat(DELETE, guiLeft + 90, guiTop + actionY, 78, 18, "Delete"));
        if (linked) {
            buttonList.add(new Flat(EDIT_CARD, guiLeft + 8, guiTop + EDIT_Y, 160, 18, "Edit card in plan"));
            buttonList.add(new Flat(PICK_CARD, guiLeft + 8, guiTop + PICK_Y, 160, 18, "Pick another card"));
            buttonList.add(new Flat(MAKE_CUSTOM, guiLeft + 8, guiTop + MAKE_Y, 160, 18, "Make custom"));
        } else {
            buttonList.add(new Flat(RECIPE_PREV, guiLeft + 8, guiTop + SELECTOR_Y, 12, 12, "<"));
            buttonList.add(new Flat(RECIPE_NEXT, guiLeft + 106, guiTop + SELECTOR_Y, 12, 12, ">"));
            buttonList.add(new Flat(RECIPE_ADD, guiLeft + 142, guiTop + SELECTOR_Y, 12, 12, "+"));
            buttonList.add(new Flat(RECIPE_REMOVE, guiLeft + 156, guiTop + SELECTOR_Y, 12, 12, "-"));
            buttonList.add(new TierKey(TIER, guiLeft + 214, guiTop + TIER_Y, 82, 18));
        }
        for (int axis = 0; axis < 3; axis++) {
            final int y = guiTop + ROW_Y + axis * ROW_STEP;
            buttonList.add(new Flat(OFFSET_FIRST + axis * 2, guiLeft + 198, y, 18, 18, "-"));
            buttonList.add(new Flat(OFFSET_FIRST + axis * 2 + 1, guiLeft + 278, y, 18, 18, "+"));
        }
        buttonList.add(new Flat(RESET, guiLeft + 184, guiTop + RESET_Y, 112, 18, "Reset position"));
        final boolean shareRow = canLink && !linked;
        buttonList.add(
            new Flat(
                LINES,
                guiLeft + 184,
                guiTop + (linked ? LINKED_LINES_Y : LINES_Y),
                shareRow ? 54 : 112,
                18,
                linesLabel()));
        if (shareRow) buttonList.add(new Flat(LINK, guiLeft + 242, guiTop + LINES_Y, 54, 18, "Link card"));
        final int colourY = linked ? LINKED_COLOUR_Y : COLOUR_Y, opacityY = linked ? LINKED_OPACITY_Y : OPACITY_Y;
        buttonList.add(new ColourKey(COLOUR, guiLeft + 184, guiTop + colourY, 112, 18));
        buttonList.add(new Flat(OPACITY_DOWN, guiLeft + 184, guiTop + opacityY, 18, 18, "-"));
        buttonList.add(new Flat(OPACITY_UP, guiLeft + 278, guiTop + opacityY, 18, 18, "+"));
        updateButtons();
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (!checkContext()) return;
        titleField.updateCursorCounter();
        recipeField.updateCursorCounter();
        countField.updateCursorCounter();
        updateButtons();
    }

    private String linesLabel() {
        return showLinks ? "Lines: on" : "Lines: off";
    }

    private void updateButtons() {
        for (final Object value : buttonList) {
            final GuiButton button = (GuiButton) value;
            if (button.id == LINES) button.displayString = linesLabel();
            final int index = button.id - OFFSET_FIRST;
            if (index >= 0 && index < 6)
                button.enabled = EditorRules.canStep(offsets[index / 2], index % 2 == 0 ? -1 : 1);
            else if (button.id == RECIPE_PREV) button.enabled = currentRecipe > 0;
            else if (button.id == RECIPE_NEXT) button.enabled = currentRecipe < recipes.size() - 1;
            else if (button.id == RECIPE_ADD) button.enabled = recipes.size() < Hologram.MAX_RECIPES;
            else if (button.id == RECIPE_REMOVE) button.enabled = !(recipes.size() == 1 && recipeEmpty(recipes.get(0)));
            else if (button.id == DELETE) button.enabled = stored();
            else if (button.id == OPACITY_DOWN) button.enabled = opacity > HologramColors.MIN_OPACITY;
            else if (button.id == OPACITY_UP) button.enabled = opacity < HologramColors.MAX_OPACITY;
        }
    }

    private static boolean recipeEmpty(final Hologram.Recipe r) {
        return r.name.isEmpty() && EditorRules.filled(r.inputs) == 0 && EditorRules.filled(r.outputs) == 0;
    }

    private boolean stored() {
        return HologramStore.get()
            .at(target.dim, target.x, target.y, target.z) == target;
    }

    @Override
    protected void actionPerformed(final GuiButton button) {
        if (!button.enabled || !checkContext()) return;
        switch (button.id) {
            case APPLY -> {
                apply();
                return;
            }
            case DELETE -> {
                if (stored()) HologramStore.get()
                    .remove(target);
                mc.displayGuiScreen(null);
                return;
            }
            case LINK, PICK_CARD -> {
                final HologramCardPick.Target t = new HologramCardPick.Target(
                    target.dim,
                    target.x,
                    target.y,
                    target.z,
                    target.blockName,
                    target.blockMeta,
                    blockItem(),
                    stored() ? target : null,
                    target.face);
                mc.displayGuiScreen(null);
                HologramCardPick.begin(t);
                return;
            }
            case EDIT_CARD -> {
                final com.gtnhplanner.data.flowchart.Tasks.Link link = target.link;
                mc.displayGuiScreen(null);
                final com.gtnhplanner.ui.BoardScreen board = Planner.open();
                if (board != null && link != null) board.session()
                    .openLink(link);
                return;
            }
            case MAKE_CUSTOM -> {
                makeCustom();
                initGui();
                titleField.setText(startTitle == null ? "" : startTitle);
                titleField.setCursorPositionEnd();
                titleField.setFocused(true);
                updateButtons();
                return;
            }
            case LINES -> showLinks = !showLinks;
            case COLOUR -> openPalette();
            case OPACITY_DOWN, OPACITY_UP -> opacity = HologramColors.clampOpacity(
                opacity + (button.id == OPACITY_UP ? 1 : -1)
                    * (Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT) ? 1 : 10));
            case TIER -> tier = EditorRules.cycleTier(tier, 1);
            case RECIPE_PREV -> {
                currentRecipe = Math.max(0, currentRecipe - 1);
                loadRecipeField();
            }
            case RECIPE_NEXT -> {
                currentRecipe = Math.min(recipes.size() - 1, currentRecipe + 1);
                loadRecipeField();
            }
            case RECIPE_ADD -> {
                if (recipes.size() < Hologram.MAX_RECIPES) {
                    recipes.add(new Hologram.Recipe());
                    currentRecipe = recipes.size() - 1;
                }
                loadRecipeField();
            }
            case RECIPE_REMOVE -> {
                recipes.remove(currentRecipe);
                if (recipes.isEmpty()) recipes.add(new Hologram.Recipe());
                currentRecipe = Math.max(0, Math.min(currentRecipe, recipes.size() - 1));
                loadRecipeField();
            }
            case RESET -> offsets[0] = offsets[1] = offsets[2] = 0f;
            default -> {
                if (button.id >= OFFSET_FIRST && button.id < OFFSET_FIRST + 6) {
                    final int axis = (button.id - OFFSET_FIRST) / 2;
                    offsets[axis] = EditorRules
                        .step(offsets[axis], (button.id - OFFSET_FIRST) % 2 == 0 ? -1 : 1, isShiftKeyDown());
                }
            }
        }
        updateButtons();
    }

    /** The block as an item, for the pick banner (null when it has none). */
    @Nullable
    private ItemStack blockItem() {
        try {
            final Object block = GameData.getBlockRegistry()
                .getObject(target.blockName);
            final Item item = block instanceof net.minecraft.block.Block b ? Item.getItemFromBlock(b) : null;
            return item == null ? null : new ItemStack(item, 1, target.blockMeta);
        } catch (final RuntimeException e) {
            return null;
        }
    }

    /** Writes the copies into the hologram and keeps it; a world already full of them refuses and the editor stays. */
    private void apply() {
        final String name = titleField.getText()
            .trim();
        final Hologram h = target;
        final boolean wasLines = h.showLinks;
        final int wasColor = h.color, wasOpacity = h.opacity;
        final String wasTier = h.tier;
        final int wasCount = h.count;
        final String title = h.title;
        final float x = h.offsetX, y = h.offsetY, z = h.offsetZ;
        final com.gtnhplanner.data.flowchart.Tasks.Link link = h.link;
        final Summary summary = h.summary;
        final List<Hologram.Recipe> was = new ArrayList<>(h.recipes);
        h.offsetX = offsets[0];
        h.offsetY = offsets[1];
        h.offsetZ = offsets[2];
        h.showLinks = showLinks;
        h.color = color;
        h.opacity = opacity;
        if (!linked) {
            h.title = name;
            h.tier = tier;
            h.count = EditorRules.parseCount(countField.getText());
            h.link = null;
            h.summary = null;
            h.recipes.clear();
            h.recipes.addAll(recipes);
        }
        if (!HologramStore.get()
            .put(h)) {
            h.showLinks = wasLines;
            h.color = wasColor;
            h.opacity = wasOpacity;
            h.tier = wasTier;
            h.count = wasCount;
            h.title = title;
            h.offsetX = x;
            h.offsetY = y;
            h.offsetZ = z;
            h.link = link;
            h.summary = summary;
            h.recipes.clear();
            h.recipes.addAll(was);
            WorldView.say("Too many holograms here");
            return;
        }
        mc.displayGuiScreen(null);
    }

    // region colour palette

    /** The palette's top in the panel: just above the Colour row, kept inside the panel. */
    private int paletteTop() {
        final int row = linked ? LINKED_COLOUR_Y : COLOUR_Y;
        return Math.max(4, Math.min(row - 4 - POP_H, ySize - POP_H - 4));
    }

    private void openPalette() {
        paletteOpen = true;
        hexField.setText(color >= 0 ? HologramColors.hex(color) : "");
        hexField.setFocused(false);
        titleField.setFocused(false);
        recipeField.setFocused(false);
        countField.setFocused(false);
    }

    /** Takes the hex box's text when it is a colour; leaves it otherwise. */
    private boolean applyHex() {
        final int c = HologramColors.parseHex(hexField.getText());
        if (c < 0) return false;
        color = c;
        return true;
    }

    private void closePalette() {
        if (hexField.isFocused()) applyHex();
        paletteOpen = false;
        hexField.setFocused(false);
    }

    private void paletteKey(final char character, final int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            paletteOpen = false;
            hexField.setFocused(false);
            return;
        }
        if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
            if (applyHex()) closePalette();
            return;
        }
        if (hexField.isFocused()) hexField.textboxKeyTyped(character, keyCode);
    }

    private int swatchX(final int i) {
        return guiLeft + POP_X + 8 + i % 4 * SWATCH_STEP_X;
    }

    private int swatchY(final int i) {
        return guiTop + paletteTop() + 6 + i / 4 * SWATCH_STEP_Y;
    }

    private boolean standardKeyAt(final int mx, final int my) {
        final int x = guiLeft + POP_X + 8, y = guiTop + paletteTop() + 66;
        return mx >= x && mx < x + 104 && my >= y && my < y + 14;
    }

    private void paletteClick(final int mx, final int my, final int button) {
        final int left = guiLeft + POP_X, top = guiTop + paletteTop();
        final boolean inside = mx >= left && mx < left + POP_W && my >= top && my < top + POP_H;
        if (!inside) {
            closePalette();
            return;
        }
        if (button != 0) return;
        hexField.mouseClicked(mx, my, button);
        if (hexField.isFocused()) return;
        for (int i = 0; i < HologramColors.PRESETS.length; i++) {
            final int sx = swatchX(i), sy = swatchY(i);
            if (mx >= sx && mx < sx + SWATCH_W && my >= sy && my < sy + SWATCH_H) {
                color = HologramColors.PRESETS[i];
                paletteOpen = false;
                return;
            }
        }
        if (standardKeyAt(mx, my)) {
            color = HologramColors.STANDARD;
            paletteOpen = false;
        }
    }

    private void drawPalette(final int mouseX, final int mouseY) {
        final int left = guiLeft + POP_X, top = guiTop + paletteTop();
        GL11.glPushMatrix();
        GL11.glTranslatef(0, 0, 300);
        drawRect(left - 1, top - 1, left + POP_W + 1, top + POP_H + 1, EDGE);
        drawRect(left, top, left + POP_W, top + POP_H, PANEL);
        String hovered = null;
        for (int i = 0; i < HologramColors.PRESETS.length; i++) {
            final int sx = swatchX(i), sy = swatchY(i);
            final boolean on = color == HologramColors.PRESETS[i];
            drawRect(sx - 1, sy - 1, sx + SWATCH_W + 1, sy + SWATCH_H + 1, on ? Hyb.INK : Hyb.KEY_LO);
            drawRect(sx, sy, sx + SWATCH_W, sy + SWATCH_H, 0xFF000000 | HologramColors.PRESETS[i]);
            if (mouseX >= sx && mouseX < sx + SWATCH_W && mouseY >= sy && mouseY < sy + SWATCH_H)
                hovered = HologramColors.NAMES[i];
        }
        final int kx = left + 8, ky = top + 66;
        final boolean overKey = standardKeyAt(mouseX, mouseY);
        drawRect(kx, ky, kx + 104, ky + 14, Hyb.KEY_LO);
        drawRect(kx + 1, ky + 1, kx + 103, ky + 13, overKey ? Hyb.KEY_HOVER : color < 0 ? Hyb.KEY_HI : Hyb.KEY);
        drawCenteredString(fontRendererObj, "Standard", kx + 52, ky + 3, Hyb.INK & 0xFFFFFF);
        hexField.drawTextBox();
        if (hexField.getText()
            .isEmpty() && !hexField.isFocused())
            fontRendererObj.drawString("#RRGGBB", hexField.xPosition + 4, hexField.yPosition + 3, 0x707070);
        if (hovered != null)
            drawHoveringText(java.util.Collections.singletonList(hovered), mouseX, mouseY, fontRendererObj);
        GL11.glPopMatrix();
    }

    // endregion

    private void loadRecipeField() {
        recipeField.setText(recipes.get(currentRecipe).name);
        recipeField.setCursorPositionEnd();
    }

    @Override
    protected void keyTyped(final char character, final int keyCode) {
        if (!checkContext()) return;
        if (paletteOpen) {
            paletteKey(character, keyCode);
            return;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            if (drag.active()) clearDrag();
            else mc.displayGuiScreen(null);
            return;
        }
        if (linked) {
            if (keyCode == mc.gameSettings.keyBindInventory.getKeyCode()) mc.displayGuiScreen(null);
            return;
        }
        if (countField.isFocused()) {
            if (character >= ' ' && character != 127 && !Character.isDigit(character)) return;
            countField.textboxKeyTyped(character, keyCode);
            countField.setText(EditorRules.digitsOnly(countField.getText()));
            return;
        }
        if (keyCode == Keyboard.KEY_TAB) {
            final boolean toRecipe = titleField.isFocused();
            titleField.setFocused(recipeField.isFocused() || !titleField.isFocused());
            recipeField.setFocused(toRecipe);
            return;
        }
        if (titleField.isFocused()) {
            titleField.textboxKeyTyped(character, keyCode);
            return;
        }
        if (recipeField.isFocused()) {
            recipeField.textboxKeyTyped(character, keyCode);
            recipes.get(currentRecipe).name = recipeField.getText();
            return;
        }
        if (HologramNeiBrowser.keyTyped(this, character, keyCode)) return;
        if (keyCode == mc.gameSettings.keyBindInventory.getKeyCode()) mc.displayGuiScreen(null);
    }

    @Override
    public void handleKeyboardInput() {
        if (!checkContext()) return;
        if (Keyboard.getEventKeyState()) keyTyped(Keyboard.getEventCharacter(), Keyboard.getEventKey());
    }

    @Override
    public void handleMouseInput() {
        if (!checkContext()) return;
        final int x = Mouse.getEventX() * width / mc.displayWidth;
        final int y = height - Mouse.getEventY() * height / mc.displayHeight - 1;
        final int button = Mouse.getEventButton();
        if (Mouse.getEventButtonState()) {
            pressedMouseButton = button;
            lastMousePress = Minecraft.getSystemTime();
            mouseClicked(x, y, button);
        } else if (button != -1) {
            if (pressedMouseButton == button) pressedMouseButton = -1;
            mouseMovedOrUp(x, y, button);
        } else if (pressedMouseButton != -1) {
            mouseClickMove(x, y, pressedMouseButton, Minecraft.getSystemTime() - lastMousePress);
        }
        if (mc.currentScreen == this && Mouse.getEventDWheel() != 0)
            HologramNeiBrowser.mouseWheel(this, x, y, Mouse.getEventDWheel());
    }

    @Override
    protected void mouseClicked(final int mouseX, final int mouseY, final int mouseButton) {
        if (!checkContext()) return;
        if (paletteOpen) {
            paletteClick(mouseX, mouseY, mouseButton);
            return;
        }
        if (mouseButton == 0) {
            gestureStartedOnPress = false;
            gestureMoved = false;
        }
        // Even a panel click must reach the bridge so it can relinquish search focus.
        final boolean consumed = HologramNeiBrowser.mouseDown(this, mouseX, mouseY, mouseButton);
        if (!linked) {
            titleField.mouseClicked(mouseX, mouseY, mouseButton);
            recipeField.mouseClicked(mouseX, mouseY, mouseButton);
            countField.mouseClicked(mouseX, mouseY, mouseButton);
            if (countField.isFocused()) {
                titleField.setFocused(false);
                recipeField.setFocused(false);
            } else if (titleField.isFocused() || recipeField.isFocused()) {
                countField.setFocused(false);
            }
        }
        if (consumed) {
            titleField.setFocused(false);
            recipeField.setFocused(false);
            countField.setFocused(false);
            return;
        }
        if (mouseButton == 0 && drag.active() && (inTitleField(mouseX, mouseY) || inRecipeField(mouseX, mouseY))) {
            acceptBrowserDrop(mouseX, mouseY, drag.stack());
            clearDrag();
            return;
        }
        final int x = mouseX - guiLeft, y = mouseY - guiTop;
        final int ghost = ghostAt(x, y);
        if (ghost >= 0) {
            if (mouseButton == 1) EditorRules.clear(side(ghost >= Hologram.SLOTS), ghost % Hologram.SLOTS);
            else if (mouseButton == 0 && drag.active() && acceptBrowserDrop(mouseX, mouseY, drag.stack())) clearDrag();
            return;
        }
        final int inventory = inventoryAt(x, y);
        if (mouseButton == 0) {
            final ItemStack source = inventory >= 0 ? playerStack(inventory)
                : HologramNeiBrowser.stackAt(this, mouseX, mouseY);
            if (source != null && source.getItem() != null) {
                drag.begin(iconCopy(source), mouseX, mouseY);
                gestureStartedOnPress = true;
                return;
            }
        }
        if (mouseButton == 1 && !linked) {
            for (final Object value : buttonList) {
                final GuiButton button = (GuiButton) value;
                if (button.id == TIER && button.mousePressed(mc, mouseX, mouseY)) {
                    button.func_146113_a(mc.getSoundHandler());
                    tier = EditorRules.cycleTier(tier, -1);
                    return;
                }
            }
        }
        if (inventory >= 0 || mouseButton != 0) return;
        for (final Object value : buttonList) {
            final GuiButton button = (GuiButton) value;
            if (button.mousePressed(mc, mouseX, mouseY)) {
                pressedButton = button;
                button.func_146113_a(mc.getSoundHandler());
                actionPerformed(button);
                break;
            }
        }
    }

    @Override
    protected void mouseClickMove(final int mouseX, final int mouseY, final int button, final long elapsed) {
        if (button == 0 && gestureStartedOnPress) gestureMoved |= drag.movedTo(mouseX, mouseY);
    }

    @Override
    protected void mouseMovedOrUp(final int mouseX, final int mouseY, final int button) {
        if (button != 0) return;
        if (pressedButton != null) {
            pressedButton.mouseReleased(mouseX, mouseY);
            pressedButton = null;
        }
        if (gestureStartedOnPress && drag.active()) {
            final boolean moved = gestureMoved || drag.movedTo(mouseX, mouseY);
            if (acceptBrowserDrop(mouseX, mouseY, drag.stack()) || moved) clearDrag();
            // A stationary source click keeps the copy on the cursor for click-to-place.
        }
        gestureStartedOnPress = false;
        gestureMoved = false;
    }

    @Override
    protected void handleMouseClick(final Slot slot, final int slotId, final int mouseButton, final int mode) {
        // Never a vanilla window click.
    }

    @Override
    public void onGuiClosed() {
        try {
            HologramNeiBrowser.close(this);
        } finally {
            clearDrag();
            pressedButton = null;
            if (repeatStateSaved) {
                Keyboard.enableRepeatEvents(previousRepeatState);
                repeatStateSaved = false;
            }
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private boolean checkContext() {
        if (mc != null && mc.currentScreen == this
            && mc.theWorld != null
            && mc.thePlayer != null
            && mc.thePlayer == contextPlayer
            && !mc.thePlayer.isDead) return true;
        clearDrag();
        if (mc != null && mc.currentScreen == this) mc.displayGuiScreen(null);
        return false;
    }

    private void clearDrag() {
        drag.clear();
        gestureStartedOnPress = false;
        gestureMoved = false;
    }

    // endregion

    // region for the NEI side

    public int getPanelLeft() {
        return guiLeft;
    }

    public int getPanelTop() {
        return guiTop;
    }

    public int getPanelWidth() {
        return xSize;
    }

    public int getPanelHeight() {
        return ySize;
    }

    public boolean isTitleFocused() {
        return (titleField != null && titleField.isFocused()) || (recipeField != null && recipeField.isFocused())
            || (countField != null && countField.isFocused());
    }

    /** An item dropped at a place on the screen: the title, the recipe's name or an icon cell takes it. */
    public boolean acceptBrowserDrop(final int screenX, final int screenY, final ItemStack stack) {
        if (!checkContext() || stack == null || stack.getItem() == null) return false;
        if (linked) return false;
        final boolean toTitle = inTitleField(screenX, screenY);
        if (toTitle || inRecipeField(screenX, screenY)) {
            final String name;
            try {
                name = stack.getDisplayName();
            } catch (final RuntimeException e) {
                return false;
            }
            if (name == null) return false;
            if (toTitle) {
                titleField.setText(name);
                titleField.setCursorPositionEnd();
                titleField.setFocused(true);
                recipeField.setFocused(false);
            } else {
                recipes.get(currentRecipe).name = name.length() > Hologram.MAX_RECIPE_NAME
                    ? name.substring(0, Hologram.MAX_RECIPE_NAME)
                    : name;
                loadRecipeField();
                titleField.setFocused(false);
                recipeField.setFocused(true);
            }
            return true;
        }
        final int ghost = ghostAt(screenX - guiLeft, screenY - guiTop);
        if (ghost < 0) return false;
        return EditorRules.place(side(ghost >= Hologram.SLOTS), ghost % Hologram.SLOTS, iconCopy(stack));
    }

    private boolean inRecipeField(final int x, final int y) {
        return recipeField != null && x >= recipeField.xPosition
            && x < recipeField.xPosition + recipeField.width
            && y >= recipeField.yPosition
            && y < recipeField.yPosition + recipeField.height;
    }

    private boolean inTitleField(final int x, final int y) {
        return titleField != null && x >= titleField.xPosition
            && x < titleField.xPosition + titleField.width
            && y >= titleField.yPosition
            && y < titleField.yPosition + titleField.height;
    }

    // endregion

    // region slots

    /** The icons of the open recipe's inputs or outputs. */
    private ItemStack[] side(final boolean outputs) {
        final Hologram.Recipe r = recipes.get(Math.max(0, Math.min(currentRecipe, recipes.size() - 1)));
        return outputs ? r.outputs : r.inputs;
    }

    private static int cellX(final boolean outputs, final int cell) {
        return (outputs ? 96 : 8) + cell % ICONS_PER_ROW * 18;
    }

    private static int cellY(final int cell) {
        return GHOST_Y + cell / ICONS_PER_ROW * 18;
    }

    /** The cell at a panel position: 0-15 an input's, 16-31 an output's; -1 for none. */
    private int ghostAt(final int x, final int y) {
        if (linked) return -1;
        for (int s = 0; s < 2; s++) {
            final int cells = EditorRules.cells(side(s == 1));
            for (int c = 0; c < cells; c++) if (inside(x, y, cellX(s == 1, c), cellY(c))) return s * Hologram.SLOTS + c;
        }
        return -1;
    }

    private int inventoryAt(final int x, final int y) {
        if (linked) return -1;
        for (int i = 0; i < 36; i++) if (inside(x, y, inventoryX(i), inventoryY(i))) return i;
        return -1;
    }

    private static boolean inside(final int x, final int y, final int sx, final int sy) {
        return x >= sx && x < sx + 16 && y >= sy && y < sy + 16;
    }

    private static int inventoryX(final int index) {
        return 8 + index % 9 * 18;
    }

    private static int inventoryY(final int index) {
        return index < 9 ? HOTBAR_Y : INVENTORY_Y + (index / 9 - 1) * 18;
    }

    private ItemStack playerStack(final int index) {
        return mc.thePlayer == null ? null : mc.thePlayer.inventory.getStackInSlot(index);
    }

    private static ItemStack iconCopy(final ItemStack stack) {
        if (stack == null || stack.getItem() == null) return null;
        final ItemStack copy = stack.copy();
        copy.stackSize = 1;
        return copy;
    }

    // endregion

    // region drawing

    @Override
    protected void drawGuiContainerBackgroundLayer(final float partialTicks, final int mouseX, final int mouseY) {}

    @Override
    public void drawScreen(final int mouseX, final int mouseY, final float partialTicks) {
        if (!checkContext()) return;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushMatrix();
        try {
            HologramNeiBrowser.beforeDraw(this);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glColor4f(1, 1, 1, 1);
            drawDefaultBackground();
            drawPanel();
            drawLabels();
            if (!linked) {
                titleField.drawTextBox();
                recipeField.drawTextBox();
                countField.drawTextBox();
            }
            if (!linked && recipeField.getText()
                .isEmpty() && !recipeField.isFocused()) {
                fontRendererObj.drawString(
                    String.format(Locale.ROOT, "Recipe %d", currentRecipe + 1),
                    recipeField.xPosition + 4,
                    recipeField.yPosition + 2,
                    0x707070);
            }
            for (final Object value : buttonList) ((GuiButton) value).drawButton(mc, mouseX, mouseY);
            HologramNeiBrowser.draw(this, mouseX, mouseY);
            if (paletteOpen) drawPalette(mouseX, mouseY);
            else if (drag.active()) {
                GL11.glPushMatrix();
                try {
                    GL11.glTranslatef(0, 0, 200);
                    drawItem(drag.stack(), mouseX - 8, mouseY - 8);
                } finally {
                    GL11.glPopMatrix();
                }
            } else {
                drawTooltips(mouseX, mouseY);
                HologramNeiBrowser.drawTooltips(this, mouseX, mouseY);
            }
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private void drawPanel() {
        final int x = guiLeft, y = guiTop;
        drawRect(x - 1, y - 1, x + xSize + 1, y + ySize + 1, EDGE);
        drawRect(x, y, x + xSize, y + ySize, PANEL);
        drawRect(x + 176, y + 6, x + 177, y + ySize - 6, EDGE);
        if (linked) {
            drawCard(x, y);
            return;
        }
        drawRect(x + 5, y + GHOST_Y - 3, x + 170, y + GHOST_Y + 74, INSET);
        for (int s = 0; s < 2; s++) {
            final ItemStack[] icons = side(s == 1);
            final int cells = EditorRules.cells(icons);
            for (int c = 0; c < cells; c++) {
                final int sx = x + cellX(s == 1, c), sy = y + cellY(c);
                drawSlot(sx, sy);
                drawItem(icons[c], sx, sy);
            }
        }
        for (int i = 0; i < 36; i++) {
            final int sx = x + inventoryX(i), sy = y + inventoryY(i);
            drawSlot(sx, sy);
            drawItem(playerStack(i), sx, sy);
        }
    }

    /** The linked card, read only: its picture and name, tier and count, and what goes in and out. */
    private void drawCard(final int x, final int y) {
        final Summary s = target.summary;
        if (s == null) {
            fontRendererObj.drawString("Linked card", x + 8, y + CARD_Y + 4, Hyb.INK & 0xFFFFFF);
        } else {
            final ItemStack face = s.mainOutput() != null ? s.mainOutput() : s.machine();
            drawItem(face, x + 8, y + CARD_Y);
            fontRendererObj
                .drawString(fontRendererObj.trimStringToWidth(s.name(), 138), x + 28, y + CARD_Y, Hyb.INK & 0xFFFFFF);
            int cx = x + 28;
            final int cy = y + CARD_Y + 11;
            if (!s.tier()
                .isEmpty()) cx += drawTierChip(s.tier(), cx, cy) + 4;
            if (!s.countText()
                .isEmpty()) {
                fontRendererObj.drawString(s.countText(), cx, cy + 2, Hyb.INK & 0xFFFFFF);
                cx += fontRendererObj.getStringWidth(s.countText()) + 4;
            }
            if (s.gone()) fontRendererObj.drawString("Card gone", cx, cy + 2, 0xE06060);
        }
        drawRect(x + 5, y + CARD_ICONS_Y - 3, x + 170, y + CARD_ICONS_Y + 21, INSET);
        if (s != null) {
            drawRates(s.inputs(), x + 8, y + CARD_ICONS_Y);
            drawLabel("->", 87 - fontRendererObj.getStringWidth("->") / 2, CARD_ICONS_Y + 4, Hyb.INK);
            drawRates(s.outputs(), x + 96, y + CARD_ICONS_Y);
        }
        int ny = y + NOTE_Y;
        for (final Object line : fontRendererObj
            .listFormattedStringToWidth("Tier and recipe follow the card. Change them in the plan.", 160)) {
            fontRendererObj.drawString((String) line, x + 8, ny, Hyb.MUTED & 0xFFFFFF);
            ny += 10;
        }
    }

    private void drawRates(final List<Summary.Rate> rates, final int x, final int y) {
        int n = 0;
        for (final Summary.Rate rate : rates) {
            if (!shown(rate)) continue;
            final int sx = x + n++ * 18;
            drawSlot(sx, y);
            if (rate.stack() != null) drawItem(rate.stack(), sx, y);
            else {
                final Fluid fluid = FluidRegistry.getFluid(rate.fluid());
                drawRect(
                    sx + 3,
                    y + 3,
                    sx + 13,
                    y + 13,
                    0xFF000000 | (fluid == null ? 0x4060C0 : fluid.getColor() & 0xFFFFFF));
            }
        }
    }

    private static boolean shown(final Summary.Rate rate) {
        return rate.stack() != null || rate.fluid() != null;
    }

    /** Draws a tier's chip at a place; returns its width. */
    private int drawTierChip(final String tierName, final int x, final int y) {
        final Hyb.Tier t = Hyb.tier(tierName);
        final int w = fontRendererObj.getStringWidth(t.name()) + 6;
        drawRect(x, y, x + w, y + 11, t.border());
        drawRect(x + 1, y + 1, x + w - 1, y + 10, t.bg());
        fontRendererObj.drawString(t.name(), x + 3, y + 2, Hyb.contrastInk(t.bg()) & 0xFFFFFF);
        return w;
    }

    private static void drawSlot(final int x, final int y) {
        drawRect(x - 1, y - 1, x + 17, y + 17, Hyb.KEY_LO);
        drawRect(x, y, x + 16, y + 16, SLOT);
    }

    private void drawItem(final ItemStack stack, final int x, final int y) {
        if (stack == null) return;
        final float previousZ = itemRenderer.zLevel;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushMatrix();
        try {
            RenderHelper.enableGUIStandardItemLighting();
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL12.GL_RESCALE_NORMAL);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glColor4f(1, 1, 1, 1);
            itemRenderer.zLevel = 100;
            itemRenderer.renderItemAndEffectIntoGUI(fontRendererObj, mc.getTextureManager(), stack, x, y);
            itemRenderer.renderItemOverlayIntoGUI(fontRendererObj, mc.getTextureManager(), stack, x, y);
        } finally {
            itemRenderer.zLevel = previousZ;
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private void drawLabels() {
        drawLabel("Hologram", 8, TITLE_Y, Hyb.INK);
        if (!linked) {
            drawLabel((currentRecipe + 1) + "/" + recipes.size(), 121, SELECTOR_Y + 2, Hyb.INK);
            drawLabel("->", 87 - fontRendererObj.getStringWidth("->") / 2, GHOST_Y + 32, Hyb.INK);
            drawLabel("Tier", 184, TIER_Y + 5, Hyb.INK);
            drawLabel("Machines", 184, COUNT_Y + 4, Hyb.INK);
        }
        drawLabel("Position", 184, TITLE_Y, Hyb.INK);
        final String[] axes = { "X", "Y", "Z" };
        for (int axis = 0; axis < 3; axis++) {
            final int y = ROW_Y + axis * ROW_STEP + 5;
            drawLabel(axes[axis], 184, y, Hyb.INK);
            final String value = String.format(Locale.ROOT, "%+.2f", offsets[axis]);
            drawLabel(value, 247 - fontRendererObj.getStringWidth(value) / 2, y, Hyb.INK);
        }
        drawLabel("0.25 (Shift: 1)", 184, STEP_HINT_Y, Hyb.MUTED);
        final String opaque = "Opacity " + opacity + "%";
        drawLabel(
            opaque,
            240 - fontRendererObj.getStringWidth(opaque) / 2,
            (linked ? LINKED_OPACITY_Y : OPACITY_Y) + 5,
            Hyb.INK);
        if (!linked) drawLabel("Inventory", 8, INVENTORY_Y - 11, Hyb.INK);
    }

    private void drawLabel(final String value, final int x, final int y, final int color) {
        fontRendererObj.drawString(value, guiLeft + x, guiTop + y, color & 0xFFFFFF);
    }

    private void drawTooltips(final int mouseX, final int mouseY) {
        final int x = mouseX - guiLeft, y = mouseY - guiTop;
        final int ghost = ghostAt(x, y), inventory = inventoryAt(x, y);
        final List<String> lines = new ArrayList<>();
        for (final Object value : buttonList) {
            final GuiButton b = (GuiButton) value;
            final boolean over = mouseX >= b.xPosition && mouseY >= b.yPosition
                && mouseX < b.xPosition + b.width
                && mouseY < b.yPosition + b.height;
            if (!over) continue;
            if (b.id == LINES) lines.add("Draw lines to holograms that make or use the same items");
            else if (b.id == COLOUR) lines.add("The panel's colour. Standard is the planner's own look.");
            else if (b.id == OPACITY_DOWN || b.id == OPACITY_UP)
                lines.add("How solid the background is. Shift: 1, otherwise 10.");
            else if (b.id == TIER) lines.add("Left click: next tier. Right click: previous.");
            break;
        }
        if (linked && target.summary != null) cardTooltip(lines, x, y);
        if (ghost >= 0) {
            addItemTooltip(lines, side(ghost >= Hologram.SLOTS)[ghost % Hologram.SLOTS]);
            lines.add("Click with a copied item, or drag one here.");
            lines.add("Right-click: clear the icon");
            lines.add("16 a side, up to 8 recipes.");
        } else if (inventory >= 0) {
            addItemTooltip(lines, playerStack(inventory));
            lines.add("Click or drag, then a slot. The real item stays put.");
        }
        if (lines.isEmpty()) return;
        final List<String> wrapped = new ArrayList<>();
        for (final String line : lines)
            wrapped.addAll(fontRendererObj.listFormattedStringToWidth(line, Math.max(1, Math.min(250, width - 24))));
        drawHoveringText(wrapped, mouseX, mouseY, fontRendererObj);
    }

    /** The name of the flow under the mouse in the linked card's icons. */
    private void cardTooltip(final List<String> lines, final int x, final int y) {
        if (y < CARD_ICONS_Y || y >= CARD_ICONS_Y + 18) return;
        final Summary s = target.summary;
        for (int side = 0; side < 2; side++) {
            int n = 0;
            for (final Summary.Rate rate : side == 0 ? s.inputs() : s.outputs()) {
                if (!shown(rate)) continue;
                final int sx = (side == 0 ? 8 : 96) + n++ * 18;
                if (x >= sx && x < sx + 16) lines.add(rate.label());
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void addItemTooltip(final List<String> lines, final ItemStack stack) {
        if (stack == null || mc.thePlayer == null) return;
        final List<String> tooltip = stack.getTooltip(mc.thePlayer, mc.gameSettings.advancedItemTooltips);
        for (int line = 0; line < tooltip.size(); line++)
            lines.add((line == 0 ? stack.getRarity().rarityColor : EnumChatFormatting.GRAY) + tooltip.get(line));
    }

    // endregion

    /** No player slots, cursor ownership, close effects, or server-side counterpart. */
    private static final class LocalContainer extends Container {

        @Override
        public boolean canInteractWith(final EntityPlayer player) {
            return true;
        }

        @Override
        public ItemStack slotClick(final int slotId, final int button, final int mode, final EntityPlayer player) {
            return null;
        }

        @Override
        public ItemStack transferStackInSlot(final EntityPlayer player, final int index) {
            return null;
        }

        @Override
        public void onContainerClosed(final EntityPlayer player) {}
    }

    /** The colour key: the colour's swatch and its name. */
    private final class ColourKey extends Flat {

        ColourKey(final int id, final int x, final int y, final int width, final int height) {
            super(id, x, y, width, height, "");
        }

        @Override
        public void drawButton(final Minecraft mc, final int mouseX, final int mouseY) {
            super.drawButton(mc, mouseX, mouseY);
            if (!visible) return;
            final int sx = xPosition + 5, sy = yPosition + 4;
            drawRect(sx - 1, sy - 1, sx + 15, sy + 11, Hyb.KEY_LO);
            if (color < 0) {
                drawRect(sx, sy, sx + 14, sy + 10, Hyb.PICTURE);
                drawRect(sx, sy + 4, sx + 14, sy + 6, Hyb.RING);
            } else drawRect(sx, sy, sx + 14, sy + 10, 0xFF000000 | color);
            mc.fontRenderer
                .drawString(HologramColors.name(color), sx + 19, yPosition + (height - 8) / 2, Hyb.INK & 0xFFFFFF);
        }
    }

    /** The tier key: flat, with the tier as its chip (or "No tier"). */
    private final class TierKey extends Flat {

        TierKey(final int id, final int x, final int y, final int width, final int height) {
            super(id, x, y, width, height, "");
        }

        @Override
        public void drawButton(final Minecraft mc, final int mouseX, final int mouseY) {
            super.drawButton(mc, mouseX, mouseY);
            if (!visible) return;
            if (tier.isEmpty()) {
                drawCenteredString(
                    mc.fontRenderer,
                    "No tier",
                    xPosition + width / 2,
                    yPosition + (height - 8) / 2,
                    0xA0A4AD);
            } else {
                final int w = mc.fontRenderer.getStringWidth(
                    Hyb.tier(tier)
                        .name())
                    + 6;
                drawTierChip(tier, xPosition + (width - w) / 2, yPosition + 3);
            }
        }
    }

    /** A flat key in the planner's colours. */
    private static class Flat extends GuiButton {

        Flat(final int id, final int x, final int y, final int width, final int height, final String label) {
            super(id, x, y, width, height, label);
        }

        @Override
        public void drawButton(final Minecraft mc, final int mouseX, final int mouseY) {
            if (!visible) return;
            final FontRenderer font = mc.fontRenderer;
            field_146123_n = mouseX >= xPosition && mouseY >= yPosition
                && mouseX < xPosition + width
                && mouseY < yPosition + height;
            final int fill = enabled && field_146123_n ? Hyb.KEY_HOVER : Hyb.KEY;
            drawRect(xPosition, yPosition, xPosition + width, yPosition + height, Hyb.KEY_LO);
            drawRect(xPosition + 1, yPosition + 1, xPosition + width - 1, yPosition + height - 1, Hyb.KEY_HI);
            drawRect(xPosition + 1, yPosition + 2, xPosition + width - 2, yPosition + height - 1, fill);
            final int color = enabled ? Hyb.INK : 0xFF5A5C65;
            drawCenteredString(
                font,
                displayString,
                xPosition + width / 2,
                yPosition + (height - 8) / 2,
                color & 0xFFFFFF);
        }
    }
}
