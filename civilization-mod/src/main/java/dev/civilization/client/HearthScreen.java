package dev.civilization.client;

import dev.civilization.CivicService;
import dev.civilization.HearthMenu;
import dev.civilization.HearthPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * The hearth's cabinet: its fire and coal heap above the inventory, the header over them, and on the right the actions
 * this player has, or the owner's whitelist editor while it is open.
 */
public final class HearthScreen extends AbstractContainerScreen<HearthMenu> implements SidePanels.Wide {
    private final CivicWidget[] names = new CivicWidget[5];
    private CivicWidget access, sale, take, collect, buy, add, remove, previous, next;
    private EditBox username;
    private boolean editing;
    private int page;
    public HearthScreen(HearthMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title); imageHeight = 168; inventoryLabelY = 74;
    }
    private CivicWidget button(String text, int x, int y, int width, Runnable action) {
        return addRenderableWidget(new CivicWidget(text, x, y, width, 20, action));
    }
    private CivicWidget tab(String text, String glyph, int button) {
        var tab = addRenderableWidget(new CivicWidget(text, 0, 0, 22, 22, () -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button)));
        tab.glyph = glyph; return tab;
    }
    @Override protected void init() {
        super.init();
        int right = leftPos + imageWidth + 6;
        access = addRenderableWidget(new CivicWidget("Whitelist", 0, 0, 22, 22, () -> { editing = !editing; page = 0; updateButtons(); }));
        sale = tab("Sale", "sale", HearthMenu.SALE_BUTTON);
        take = tab("Take Coal", "take", HearthMenu.TAKE_BUTTON);
        collect = tab("Collect", "collect", HearthMenu.COLLECT_BUTTON);
        buy = tab("Buy", "buy", HearthMenu.BUY_BUTTON);
        username = addRenderableWidget(new EditBox(font, right, topPos + 35, 94, 16, Component.literal("Username")));
        username.setMaxLength(16); username.setHint(Component.literal("Username"));
        add = button("Add", right, topPos + 55, 44, () -> access(false));
        remove = button("Remove", right + 48, topPos + 55, 46, () -> access(true));
        for (int i = 0; i < names.length; i++) {
            final int row = i;
            names[i] = addRenderableWidget(new CivicWidget("", right, topPos + 79 + i * 13, 94, 12, () -> {
                int index = page * names.length + row;
                if (index < menu.state.whitelist().size()) username.setValue(menu.state.whitelist().get(index));
            }));
        }
        previous = button("<", right, topPos + 145, 44, () -> { page = Math.max(0, page - 1); updateButtons(); });
        next = button(">", right + 48, topPos + 145, 46, () -> { page++; updateButtons(); });
        updateButtons();
    }
    private void access(boolean remove) {
        if (!username.getValue().isBlank()) net.neoforged.neoforge.network.PacketDistributor.sendToServer(new HearthPayload.Access(menu.containerId, username.getValue(), remove));
    }
    private boolean has(int flag) { return (menu.state.flags() & flag) != 0; }
    /** The tabs this player has, stacked down the right side; the whitelist editor takes their place while open. */
    private void updateButtons() {
        var s = menu.state;
        if (!has(HearthMenu.OWNER)) editing = false;
        access.visible = has(HearthMenu.OWNER);
        sale.visible = has(HearthMenu.OWNER) && !editing;
        take.visible = has(HearthMenu.TAKE) && !editing;
        collect.visible = has(HearthMenu.COLLECT) && !editing;
        buy.visible = has(HearthMenu.BUY) && !editing;
        sale.selected = has(HearthMenu.FOR_SALE); buy.selected = has(HearthMenu.CONFIRM);
        access.setMessage(Component.literal(editing ? "Done" : "Whitelist"));
        access.glyph = editing ? "" : "access";
        access.setTooltip(Tooltip.create(Component.literal("Whitelist: who may build, use and feed here")));
        sale.setTooltip(Tooltip.create(Component.literal(has(HearthMenu.FOR_SALE) ? "Open to sale · press to close it" : "Open the claim to sale, so anyone may buy it without a siege")));
        take.setTooltip(Tooltip.create(Component.literal("Take a stack of Coal from the reserve")));
        collect.setTooltip(Tooltip.create(Component.literal("Collect Coal held for you here: a sale's payment or a refund")));
        buy.setTooltip(Tooltip.create(Component.literal(has(HearthMenu.CONFIRM) ? "Press again to pay" : "Buy this claim, paid whole from what you carry and the stores within reach; the owner has 48 hours to move")));
        int y = topPos + 5;
        for (var tab : new CivicWidget[]{access, sale, take, collect, buy}) if (tab.visible) {
            tab.setX(leftPos + imageWidth + (editing && tab == access ? 6 : 3)); tab.setY(y + 3); tab.setWidth(editing && tab == access ? 94 : 22);
            y += 30;
        }
        username.visible = add.visible = remove.visible = editing;
        page = Math.min(page, Math.max(0, (s.whitelist().size() - 1) / names.length));
        for (int i = 0; i < names.length; i++) {
            int index = page * names.length + i; names[i].visible = editing && index < s.whitelist().size();
            if (names[i].visible) names[i].setMessage(Component.literal(font.plainSubstrByWidth(s.whitelist().get(index), 80)));
        }
        previous.visible = next.visible = editing && s.whitelist().size() > names.length;
        previous.active = page > 0; next.active = (page + 1) * names.length < s.whitelist().size();
    }
    @Override protected void containerTick() { updateButtons(); }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (editing && username.isFocused() && key != org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER) { access(false); return true; }
            if (username.keyPressed(key, scan, mods) || username.canConsumeInput()) return true;
        }
        return super.keyPressed(key, scan, mods);
    }
    /** The right-hand tabs, or the whitelist editor while it is open. */
    @Override public int rightReach() { return imageWidth + (editing ? 106 : 28); }
    /** The header's lines, wrapped to the panel. */
    private java.util.List<net.minecraft.util.FormattedCharSequence> header() {
        var lines = new java.util.ArrayList<net.minecraft.util.FormattedCharSequence>();
        for (var line : menu.state.header()) lines.addAll(font.split(Component.literal(line), imageWidth - 14));
        return lines;
    }
    /** The header panel's height above the cabinet, clear of the title plaque. */
    private int headerHeight() { return header().size() * 11 + 16; }
    private int footer() { return menu.state.notice().isEmpty() ? 0 : font.split(Component.literal(menu.state.notice()), imageWidth - 12).size() * 9 + 12; }
    @Override protected boolean hasClickedOutside(double x, double y, int left, int top, int button) {
        return x < left || x >= left + rightReach() || y < top - headerHeight() || y >= top + imageHeight + footer();
    }
    @Override protected void renderLabels(GuiGraphics g, int x, int y) { g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, MachineUi.INK, false); }
    @Override protected void renderBg(GuiGraphics g, float partial, int x, int y) {
        CivicWidget.panel(g, leftPos, topPos - headerHeight(), imageWidth, headerHeight() + 6);
        if (editing) CivicWidget.panel(g, leftPos + imageWidth - 3, topPos + 2, 109, 168);
        else for (var tab : new CivicWidget[]{access, sale, take, collect, buy}) if (tab.visible) CivicWidget.panel(g, leftPos + imageWidth - 3, tab.getY() - 3, 31, 28);
        MachineUi.panel(g, leftPos, topPos, imageWidth, imageHeight);
        MachineUi.slots(g, menu, leftPos, topPos);
        MachineUi.title(g, title.getString(), leftPos, topPos, imageWidth);
        MachineUi.fire(g, leftPos + 8, topPos + 22, 112, 44, has(HearthMenu.BURNING));
        MachineUi.gauge(g, leftPos + 146, topPos + 24, menu.state.coal(), CivicService.MAX_RESERVE, 0xff17161a);
        if (footer() > 0) CivicWidget.panel(g, leftPos, topPos + imageHeight - 3, imageWidth, footer());
    }
    @Override public void render(GuiGraphics g, int x, int y, float partial) {
        super.render(g, x, y, partial);
        var header = header(); int top = topPos - headerHeight() + 6;
        for (int i = 0; i < header.size(); i++) g.drawString(font, header.get(i), leftPos + 7, top + i * 11, i == 0 ? 0xFF303030 : 0xFF484848, false);
        if (!menu.state.notice().isEmpty()) g.drawWordWrap(font, Component.literal(menu.state.notice()), leftPos + 6, topPos + imageHeight + 3, imageWidth - 12, 0xFF303030);
        renderTooltip(g, x, y);
        if (isHovering(146, 24, 18, 40, x, y)) g.renderTooltip(font, Component.literal(menu.state.coal() + " of " + CivicService.MAX_RESERVE + " Coal"), x, y);
    }
}
