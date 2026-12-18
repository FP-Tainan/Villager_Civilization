package net.villagercivilization.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.villagercivilization.network.RequestActionPayload;
import net.villagercivilization.network.RequestBoardPayload;
import net.villagercivilization.village.VillageContent;

import java.util.List;

/**
 * O quadro de pedidos (seção 13): solicitantes, objetivos, progresso, prazos e recompensas.
 * Cada pedido tem o botão do que dá para fazer com ele agora: aceitar, entregar ou desistir.
 * O botão só avisa o servidor; a resposta é um quadro novo, que substitui este.
 */
public final class RequestBoardScreen extends SheetScreen {

    private static final int ROW = 35;
    private static final int ICON = 20;
    private static final int BUTTON_WIDTH = 64;
    private static final int BUTTON_HEIGHT = 15;
    private static final int NAV = 13;

    private RequestBoardPayload board;
    /** Os pedidos que cabem na tela de uma vez, e a página que está à vista. */
    private int perPage = 1;
    private int pages = 1;
    private int page;

    public RequestBoardScreen(RequestBoardPayload board) {
        super(Component.translatable("villagercivilization.request.board"));
        this.board = board;
    }

    /** O servidor mandou o quadro de novo, depois de uma ação. */
    public void update(RequestBoardPayload board) {
        this.board = board;
        rebuildWidgets();
    }

    @Override
    protected int wantedWidth() {
        return 410;
    }

    @Override
    protected Component subtitle() {
        return Component.literal(board.village());
    }

    @Override
    protected ItemStack emblem() {
        return new ItemStack(VillageContent.REQUEST_BOARD);
    }

    @Override
    protected int layout(int width, int room) {
        this.perPage = Math.max(1, room / ROW);
        this.pages = Math.max(1, (board.entries().size() + perPage - 1) / perPage);
        this.page = Math.clamp(page, 0, pages - 1);
        return Math.max(1, visible().size()) * ROW;
    }

    @Override
    protected void init() {
        super.init();
        if (pages > 1) {
            int navX = left + panelWidth - EDGE - 18 - (NAV + 2) * 2 - 4;
            turn("<", navX, page > 0, -1);
            turn(">", navX + NAV + 2, page < pages - 1, 1);
        }

        int buttonX = contentX + contentWidth - 4 - BUTTON_WIDTH;
        int y = contentY;
        for (RequestBoardPayload.Entry entry : visible()) {
            switch (entry.status()) {
                case RequestBoardPayload.OPEN -> button(entry, RequestActionPayload.ACCEPT, buttonX, y + 9, true);
                case RequestBoardPayload.READY -> {
                    button(entry, RequestActionPayload.DELIVER, buttonX, y + 2, true);
                    button(entry, RequestActionPayload.ABANDON, buttonX, y + 2 + BUTTON_HEIGHT + 1, true);
                }
                case RequestBoardPayload.MINE -> {
                    // Um pedido de itens dá para entregar assim que os itens estiverem na mochila;
                    // o de estrada dá para conferir a qualquer hora.
                    button(entry, RequestActionPayload.DELIVER, buttonX, y + 2, entry.kind().equals("road"));
                    button(entry, RequestActionPayload.ABANDON, buttonX, y + 2 + BUTTON_HEIGHT + 1, true);
                }
                default -> button(entry, "taken", buttonX, y + 9, false);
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
        }).bounds(x, top + EDGE + 5, NAV, NAV).build();
        button.active = active;
        addRenderableWidget(button);
    }

    private void button(RequestBoardPayload.Entry entry, String action, int x, int y, boolean active) {
        String label = action.equals(RequestActionPayload.DELIVER) && entry.kind().equals("road") ? "check" : action;
        Button button = Button.builder(Component.translatable("villagercivilization.request.button." + label),
                        pressed -> ClientPlayNetworking.send(new RequestActionPayload(entry.id(), action)))
                .bounds(x, y, BUTTON_WIDTH, BUTTON_HEIGHT).build();
        button.active = active;
        addRenderableWidget(button);
    }

    @Override
    protected void content(GuiGraphicsExtractor graphics, int x, int y, int width) {
        if (board.entries().isEmpty()) {
            SheetArt.box(graphics, x, y, width, ROW - 2);
            graphics.text(this.font, Component.translatable("villagercivilization.request.none"), x + 6, y + 12, SheetArt.INK_FAINT, false);
            return;
        }
        int textX = x + 4 + ICON + 4;
        int textWidth = width - 8 - ICON - 4 - BUTTON_WIDTH - 6;
        for (RequestBoardPayload.Entry entry : visible()) {
            SheetArt.box(graphics, x, y, width, ROW - 2);
            boolean deliver = entry.kind().equals("deliver");
            graphics.item(deliver ? itemOf(entry.target()) : new ItemStack(switch (entry.kind()) {
                case "discover" -> Items.FILLED_MAP;
                case "road" -> Items.STONE_BRICKS;
                case "patrol" -> Items.CROSSBOW;
                case "build" -> Items.OAK_DOOR;
                default -> Items.IRON_SWORD;
            }), x + 6, y + 8);

            graphics.text(this.font, fit(Component.literal(entry.requester()).withStyle(ChatFormatting.BOLD).append(
                    Component.literal(" (").append(CitizenSheetScreen.professionName(entry.profession())).append(")")
                            .withStyle(style -> style.withBold(false))), textWidth), textX, y + 3, SheetArt.INK, false);

            Component goal = Component.translatable("villagercivilization.request." + entry.kind(), entry.amount(), targetName(entry));
            Component progress = entry.status().equals(RequestBoardPayload.OPEN) && !deliver ? Component.empty()
                    : Component.literal(" ").append(Component.translatable("villagercivilization.request.have", entry.have(), entry.amount()));
            graphics.text(this.font, fit(Component.empty().append(goal).append(progress), textWidth), textX, y + 3 + SheetRows.LINE,
                    entry.status().equals(RequestBoardPayload.READY) ? SheetArt.GOOD_INK : SheetArt.INK_SOFT, false);

            graphics.text(this.font, fit(entry.hoursLeft() < 0
                    ? Component.translatable("villagercivilization.request.reward_timeless", entry.emeralds(), entry.friendship())
                    : Component.translatable("villagercivilization.request.reward", entry.emeralds(), entry.friendship(), entry.hoursLeft()),
                    textWidth), textX, y + 3 + SheetRows.LINE * 2, SheetArt.INK_FAINT, false);
            y += ROW;
        }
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
        if (entry.kind().equals("road")) {
            // O alvo da estrada já vem como o nome da outra vila.
            return Component.literal(entry.target());
        }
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
}
