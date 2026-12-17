package net.villagercivilization.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.villagercivilization.network.RequestActionPayload;
import net.villagercivilization.network.RequestBoardPayload;

import java.util.List;

/**
 * O quadro de pedidos (seção 13): solicitantes, objetivos, progresso, prazos e recompensas.
 * Cada pedido tem o botão do que dá para fazer com ele agora: aceitar, entregar ou desistir.
 * O botão só avisa o servidor; a resposta é um quadro novo, que substitui este.
 */
public final class RequestBoardScreen extends Screen {

    private static final int WIDTH = 410;
    private static final int PADDING = 10;
    private static final int HEADER = SheetColumn.LINE + 6;
    private static final int ROW = 36;
    private static final int ICON = 20;
    private static final int BUTTON_WIDTH = 64;
    private static final int BUTTON_HEIGHT = 16;

    private static final int NAV = 14;

    private RequestBoardPayload board;
    /** Os pedidos que cabem na tela de uma vez, e a página que está à vista. */
    private int perPage = 1;
    private int page;
    private int panelWidth;
    private int panelHeight;
    private int left;
    private int top;

    public RequestBoardScreen(RequestBoardPayload board) {
        super(Component.translatable("villagercivilization.request.title", board.village()));
        this.board = board;
    }

    /** O servidor mandou o quadro de novo, depois de uma ação. */
    public void update(RequestBoardPayload board) {
        this.board = board;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        super.init();
        this.panelWidth = Math.min(WIDTH, this.width - 12);
        this.perPage = Math.max(1, (this.height - 12 - PADDING * 2 - HEADER) / ROW);
        int pages = Math.max(1, (board.entries().size() + perPage - 1) / perPage);
        this.page = Math.clamp(page, 0, pages - 1);
        this.panelHeight = PADDING * 2 + HEADER + Math.max(1, visible().size()) * ROW;
        this.left = (this.width - panelWidth) / 2;
        this.top = Math.max(4, (this.height - panelHeight) / 2);

        if (pages > 1) {
            int navX = left + panelWidth - PADDING - NAV * 2 - 2;
            turn("<", navX, page > 0, -1);
            turn(">", navX + NAV + 2, page < pages - 1, 1);
        }

        int buttonX = left + panelWidth - PADDING - BUTTON_WIDTH;
        int y = top + PADDING + HEADER;
        for (RequestBoardPayload.Entry entry : visible()) {
            switch (entry.status()) {
                case RequestBoardPayload.OPEN -> button(entry, RequestActionPayload.ACCEPT, buttonX, y + 1, true);
                case RequestBoardPayload.READY -> {
                    button(entry, RequestActionPayload.DELIVER, buttonX, y, true);
                    button(entry, RequestActionPayload.ABANDON, buttonX, y + BUTTON_HEIGHT + 1, true);
                }
                case RequestBoardPayload.MINE -> {
                    // Um pedido de itens dá para entregar assim que os itens estiverem na mochila.
                    button(entry, RequestActionPayload.DELIVER, buttonX, y, false);
                    button(entry, RequestActionPayload.ABANDON, buttonX, y + BUTTON_HEIGHT + 1, true);
                }
                default -> button(entry, "taken", buttonX, y + 1, false);
            }
            y += ROW;
        }
    }

    private List<RequestBoardPayload.Entry> visible() {
        List<RequestBoardPayload.Entry> entries = board.entries();
        int from = Math.min(page * perPage, entries.size());
        return entries.subList(from, Math.min(from + perPage, entries.size()));
    }

    private void turn(String label, int x, boolean active, int step) {
        Button button = Button.builder(Component.literal(label), pressed -> {
            page += step;
            rebuildWidgets();
        }).bounds(x, top + PADDING - 3, NAV, NAV).build();
        button.active = active;
        addRenderableWidget(button);
    }

    private void button(RequestBoardPayload.Entry entry, String action, int x, int y, boolean active) {
        Button button = Button.builder(Component.translatable("villagercivilization.request.button." + action),
                        pressed -> ClientPlayNetworking.send(new RequestActionPayload(entry.id(), action)))
                .bounds(x, y, BUTTON_WIDTH, BUTTON_HEIGHT).build();
        button.active = active;
        addRenderableWidget(button);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        // O painel vai por baixo dos botões, que o {@code super} desenha.
        graphics.fill(left - 1, top - 1, left + panelWidth + 1, top + panelHeight + 1, SheetScreen.BORDER);
        graphics.fill(left, top, left + panelWidth, top + panelHeight, SheetScreen.BACKGROUND);

        int x = left + PADDING;
        int y = top + PADDING;
        graphics.text(this.font, this.title, x, y, SheetScreen.TITLE);
        y += SheetColumn.LINE + 2;
        graphics.fill(x, y, left + panelWidth - PADDING, y + 1, SheetScreen.BORDER);
        y += 4;

        if (board.entries().isEmpty()) {
            graphics.text(this.font, Component.translatable("villagercivilization.request.none"), x, y + 4, SheetColumn.LABEL);
        }
        int textX = x + ICON + 4;
        int textWidth = panelWidth - PADDING * 2 - ICON - 4 - BUTTON_WIDTH - 6;
        for (RequestBoardPayload.Entry entry : visible()) {
            boolean deliver = entry.kind().equals("deliver");
            graphics.item(deliver ? itemOf(entry.target()) : new ItemStack(Items.IRON_SWORD), x, y + 6);

            graphics.text(this.font, fit(Component.literal(entry.requester()).append(" (")
                    .append(CitizenSheetScreen.professionName(entry.profession())).append(")"), textWidth), textX, y, SheetScreen.TITLE);

            Component goal = Component.translatable("villagercivilization.request." + entry.kind(), entry.amount(), targetName(entry));
            Component progress = entry.status().equals(RequestBoardPayload.OPEN) && !deliver ? Component.empty()
                    : Component.literal(" ").append(Component.translatable("villagercivilization.request.have", entry.have(), entry.amount()));
            graphics.text(this.font, fit(Component.empty().append(goal).append(progress), textWidth), textX, y + SheetColumn.LINE,
                    entry.status().equals(RequestBoardPayload.READY) ? SheetScreen.GOOD : SheetColumn.VALUE);

            graphics.text(this.font, fit(Component.translatable("villagercivilization.request.reward",
                    entry.emeralds(), entry.friendship(), entry.hoursLeft()), textWidth), textX, y + SheetColumn.LINE * 2, SheetColumn.LABEL);
            y += ROW;
        }
        super.extractRenderState(graphics);
    }

    /** Corta com reticências o que não cabe ao lado dos botões. */
    private Component fit(Component text, int room) {
        if (this.font.width(text) <= room) {
            return text;
        }
        String plain = this.font.plainSubstrByWidth(text.getString(), room - this.font.width("..."));
        return Component.literal(plain + "...");
    }

    private static ItemStack itemOf(String id) {
        Identifier identifier = Identifier.tryParse(id);
        return identifier == null ? ItemStack.EMPTY
                : BuiltInRegistries.ITEM.getOptional(identifier).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private static Component targetName(RequestBoardPayload.Entry entry) {
        Identifier identifier = Identifier.tryParse(entry.target());
        if (identifier == null) {
            return Component.literal(entry.target());
        }
        if (entry.kind().equals("deliver")) {
            return BuiltInRegistries.ITEM.getOptional(identifier).map(item -> item.getDefaultInstance().getHoverName())
                    .orElseGet(() -> Component.literal(entry.target()));
        }
        return BuiltInRegistries.ENTITY_TYPE.getOptional(identifier).map(EntityType::getDescription)
                .orElseGet(() -> Component.literal(entry.target()));
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.minecraft != null && this.minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
