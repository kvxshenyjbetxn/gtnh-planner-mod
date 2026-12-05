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
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import com.gtnhplanner.nei.HologramNeiBrowser;
import com.gtnhplanner.ui.theme.Hyb;
import com.gtnhplanner.ui.world.WorldView;

/**
 * The editor of a custom hologram, Factory Holograms' editor ported (docs/design/holograms.md): a title, recipes of up
 * to 16 input and 16 output icons each (filled from the inventory or NEI, right click clears), the panel's offsets,
 * Apply, Delete and Link to a card. It edits copies; only Apply writes into the {@link Hologram}.
 */
public final class HologramEditor extends GuiContainer {

    private static final int APPLY = 0, DELETE = 1, RESET = 2, LINK = 3;
    private static final int OFFSET_FIRST = 10;
    private static final int RECIPE_PREV = 20, RECIPE_NEXT = 21, RECIPE_ADD = 22, RECIPE_REMOVE = 23;
    private static final int SELECTOR_Y = 43, GHOST_Y = 60, ACTION_Y = GHOST_Y + 78, INVENTORY_Y = 172, HOTBAR_Y = 230,
        TITLE_Y = 6, TITLE_FIELD_Y = 18, ROW_Y = 22, ROW_STEP = 24, RESET_Y = 96, STEP_HINT_Y = 118, LINK_Y = 138,
        ICONS_PER_ROW = 4;

    private static final int PANEL = 0xFF141416, EDGE = Hyb.KEY_HI, INSET = 0xFF0D0E10, SLOT = 0xFF1D1F23;

    private final Hologram target;
    @Nullable
    private final String presetTitle;
    private final boolean canLink;
    private final List<Hologram.Recipe> recipes = new ArrayList<>();
    private final float[] offsets = new float[3];
    private final RenderItem itemRenderer = new RenderItem();
    private final GhostDrag drag = new GhostDrag();
    private EntityPlayer contextPlayer;
    private GuiTextField titleField, recipeField;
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
        offsets[0] = h.offsetX;
        offsets[1] = h.offsetY;
        offsets[2] = h.offsetZ;
        for (final Hologram.Recipe r : h.recipes) {
            if (recipes.size() >= Hologram.MAX_RECIPES) break;
            recipes.add(copy(r));
        }
        if (recipes.isEmpty()) recipes.add(new Hologram.Recipe());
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
        final String title = titleField != null ? titleField.getText()
            : presetTitle != null ? presetTitle : target.title;
        final boolean titleFocused = titleField == null || titleField.isFocused();
        titleField = new GuiTextField(fontRendererObj, guiLeft + 9, guiTop + TITLE_FIELD_Y, 158, 18);
        titleField.setMaxStringLength(Hologram.MAX_TITLE);
        titleField.setText(title == null ? "" : title);
        titleField.setFocused(titleFocused);
        final boolean recipeFocused = recipeField != null && recipeField.isFocused();
        recipeField = new GuiTextField(fontRendererObj, guiLeft + 22, guiTop + SELECTOR_Y, 82, 12);
        recipeField.setMaxStringLength(Hologram.MAX_RECIPE_NAME);
        recipeField.setFocused(recipeFocused && !titleFocused);
        currentRecipe = Math.max(0, Math.min(currentRecipe, recipes.size() - 1));
        loadRecipeField();

        buttonList.clear();
        buttonList.add(new Flat(APPLY, guiLeft + 8, guiTop + ACTION_Y, 78, 18, "Apply"));
        buttonList.add(new Flat(DELETE, guiLeft + 90, guiTop + ACTION_Y, 78, 18, "Delete"));
        buttonList.add(new Flat(RECIPE_PREV, guiLeft + 8, guiTop + SELECTOR_Y, 12, 12, "<"));
        buttonList.add(new Flat(RECIPE_NEXT, guiLeft + 106, guiTop + SELECTOR_Y, 12, 12, ">"));
        buttonList.add(new Flat(RECIPE_ADD, guiLeft + 142, guiTop + SELECTOR_Y, 12, 12, "+"));
        buttonList.add(new Flat(RECIPE_REMOVE, guiLeft + 156, guiTop + SELECTOR_Y, 12, 12, "-"));
        for (int axis = 0; axis < 3; axis++) {
            final int y = guiTop + ROW_Y + axis * ROW_STEP;
            buttonList.add(new Flat(OFFSET_FIRST + axis * 2, guiLeft + 198, y, 18, 18, "-"));
            buttonList.add(new Flat(OFFSET_FIRST + axis * 2 + 1, guiLeft + 278, y, 18, 18, "+"));
        }
        buttonList.add(new Flat(RESET, guiLeft + 184, guiTop + RESET_Y, 112, 18, "Reset position"));
        if (canLink) buttonList.add(new Flat(LINK, guiLeft + 184, guiTop + LINK_Y, 112, 18, "Link to a card"));
        updateButtons();
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        if (!checkContext()) return;
        titleField.updateCursorCounter();
        recipeField.updateCursorCounter();
        updateButtons();
    }

    private void updateButtons() {
        for (final Object value : buttonList) {
            final GuiButton button = (GuiButton) value;
            final int index = button.id - OFFSET_FIRST;
            if (index >= 0 && index < 6)
                button.enabled = EditorRules.canStep(offsets[index / 2], index % 2 == 0 ? -1 : 1);
            else if (button.id == RECIPE_PREV) button.enabled = currentRecipe > 0;
            else if (button.id == RECIPE_NEXT) button.enabled = currentRecipe < recipes.size() - 1;
            else if (button.id == RECIPE_ADD) button.enabled = recipes.size() < Hologram.MAX_RECIPES;
            else if (button.id == RECIPE_REMOVE) button.enabled = !(recipes.size() == 1 && recipeEmpty(recipes.get(0)));
            else if (button.id == DELETE) button.enabled = stored();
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
            case LINK -> {
                final HologramCardPick.Target t = new HologramCardPick.Target(
                    target.dim,
                    target.x,
                    target.y,
                    target.z,
                    target.blockName,
                    target.blockMeta,
                    null,
                    stored() ? target : null);
                mc.displayGuiScreen(null);
                HologramCardPick.begin(t);
                return;
            }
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

    /** Writes the copies into the hologram and keeps it; a world already full of them refuses and the editor stays. */
    private void apply() {
        final String name = titleField.getText()
            .trim();
        final Hologram h = target;
        final String title = h.title;
        final float x = h.offsetX, y = h.offsetY, z = h.offsetZ;
        final com.gtnhplanner.data.flowchart.Tasks.Link link = h.link;
        final Summary summary = h.summary;
        final List<Hologram.Recipe> was = new ArrayList<>(h.recipes);
        h.title = name;
        h.offsetX = offsets[0];
        h.offsetY = offsets[1];
        h.offsetZ = offsets[2];
        h.link = null;
        h.summary = null;
        h.recipes.clear();
        h.recipes.addAll(recipes);
        if (!HologramStore.get()
            .put(h)) {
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

    private void loadRecipeField() {
        recipeField.setText(recipes.get(currentRecipe).name);
        recipeField.setCursorPositionEnd();
    }

    @Override
    protected void keyTyped(final char character, final int keyCode) {
        if (!checkContext()) return;
        if (keyCode == Keyboard.KEY_ESCAPE) {
            if (drag.active()) clearDrag();
            else mc.displayGuiScreen(null);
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
        if (mouseButton == 0) {
            gestureStartedOnPress = false;
            gestureMoved = false;
        }
        // Even a panel click must reach the bridge so it can relinquish search focus.
        final boolean consumed = HologramNeiBrowser.mouseDown(this, mouseX, mouseY, mouseButton);
        titleField.mouseClicked(mouseX, mouseY, mouseButton);
        recipeField.mouseClicked(mouseX, mouseY, mouseButton);
        if (consumed) {
            titleField.setFocused(false);
            recipeField.setFocused(false);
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
        return (titleField != null && titleField.isFocused()) || (recipeField != null && recipeField.isFocused());
    }

    /** An item dropped at a place on the screen: the title, the recipe's name or an icon cell takes it. */
    public boolean acceptBrowserDrop(final int screenX, final int screenY, final ItemStack stack) {
        if (!checkContext() || stack == null || stack.getItem() == null) return false;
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
        for (int s = 0; s < 2; s++) {
            final int cells = EditorRules.cells(side(s == 1));
            for (int c = 0; c < cells; c++) if (inside(x, y, cellX(s == 1, c), cellY(c))) return s * Hologram.SLOTS + c;
        }
        return -1;
    }

    private int inventoryAt(final int x, final int y) {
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
            titleField.drawTextBox();
            recipeField.drawTextBox();
            if (recipeField.getText()
                .isEmpty() && !recipeField.isFocused()) {
                fontRendererObj.drawString(
                    String.format(Locale.ROOT, "Recipe %d", currentRecipe + 1),
                    recipeField.xPosition + 4,
                    recipeField.yPosition + 2,
                    0x707070);
            }
            for (final Object value : buttonList) ((GuiButton) value).drawButton(mc, mouseX, mouseY);
            HologramNeiBrowser.draw(this, mouseX, mouseY);
            if (drag.active()) {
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
        drawLabel((currentRecipe + 1) + "/" + recipes.size(), 121, SELECTOR_Y + 2, Hyb.INK);
        drawLabel("->", 87 - fontRendererObj.getStringWidth("->") / 2, GHOST_Y + 32, Hyb.INK);
        drawLabel("Position", 184, TITLE_Y, Hyb.INK);
        final String[] axes = { "X", "Y", "Z" };
        for (int axis = 0; axis < 3; axis++) {
            final int y = ROW_Y + axis * ROW_STEP + 5;
            drawLabel(axes[axis], 184, y, Hyb.INK);
            final String value = String.format(Locale.ROOT, "%+.2f", offsets[axis]);
            drawLabel(value, 247 - fontRendererObj.getStringWidth(value) / 2, y, Hyb.INK);
        }
        drawLabel("0.25 (Shift: 1)", 184, STEP_HINT_Y, Hyb.MUTED);
        drawLabel("Inventory", 8, INVENTORY_Y - 11, Hyb.INK);
    }

    private void drawLabel(final String value, final int x, final int y, final int color) {
        fontRendererObj.drawString(value, guiLeft + x, guiTop + y, color & 0xFFFFFF);
    }

    private void drawTooltips(final int mouseX, final int mouseY) {
        final int x = mouseX - guiLeft, y = mouseY - guiTop;
        final int ghost = ghostAt(x, y), inventory = inventoryAt(x, y);
        final List<String> lines = new ArrayList<>();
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

    /** A flat key in the planner's colours. */
    private static final class Flat extends GuiButton {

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
