package net.villagercivilization.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.villagercivilization.network.VillageSheetPayload;
import net.villagercivilization.reputation.ReputationLevel;
import net.villagercivilization.village.VillageContent;

/**
 * O painel da vila (seção 13): de um lado, o que ela é, com uma vista; do outro, população,
 * moradia, empregos, guardas, comida e tesouro; embaixo, a reputação comunitária de quem olha.
 */
public final class VillageSheetScreen extends SheetScreen {

    private static final int REPUTATION_HEIGHT = 21;

    private final VillageSheetPayload sheet;

    private SheetRows general;
    private SheetRows structure;
    private int generalHeight;
    private int structureHeight;
    private int sceneHeight;
    private int upper;

    public VillageSheetScreen(VillageSheetPayload sheet) {
        super(Component.literal(sheet.name()));
        this.sheet = sheet;
    }

    @Override
    protected int wantedWidth() {
        return 420;
    }

    @Override
    protected Component subtitle() {
        return Component.translatable("villagercivilization.tier." + sheet.tier());
    }

    @Override
    protected ItemStack emblem() {
        return new ItemStack(VillageContent.VILLAGE_MARKER);
    }

    @Override
    protected void init() {
        super.init();
        // O mapa territorial: o servidor manda o da vila em que o jogador está.
        int mapWidth = 34;
        addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.translatable("villagercivilization.map.button"),
                        pressed -> net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new net.villagercivilization.network.MapRequestPayload()))
                .bounds(left + panelWidth - EDGE - 18 - mapWidth - 4, top + EDGE + 5, mapWidth, 13).build());
    }

    /** As vilas conhecidas, cada uma com o caminho que há até ela. */
    private Component knownNames() {
        net.minecraft.network.chat.MutableComponent names = Component.empty();
        for (String known : sheet.known()) {
            if (!names.getSiblings().isEmpty()) {
                names.append(", ");
            }
            boolean road = known.startsWith("=");
            boolean sea = known.startsWith("~");
            names.append(road || sea ? Component.translatable("villagercivilization.village.link." + (road ? "road" : "sea"), known.substring(1))
                    : Component.literal(known));
        }
        return names;
    }

    @Override
    protected int layout(int width, int room) {
        int column = (width - GAP) / 2;

        this.general = new SheetRows(this.font, column - 8, true, false);
        general.text(label("tier"), Component.translatable("villagercivilization.tier." + sheet.tier()));
        general.text(label("founder"), sheet.founder().isEmpty()
                ? Component.translatable("villagercivilization.village.no_founder") : Component.literal(sheet.founder()));
        general.text(label("territory"), Component.translatable("villagercivilization.village.radius", sheet.radius()));
        general.text(label("kingdom"), sheet.kingdom().isEmpty() ? Component.translatable("villagercivilization.village.independent")
                : Component.translatable(sheet.capital() ? "villagercivilization.village.kingdom_capital" : "villagercivilization.village.kingdom_member", sheet.kingdom()));
        if (!sheet.ruler().isEmpty()) {
            general.text(label("ruler"), Component.literal(sheet.ruler()));
        }
        general.text(label("known"), sheet.known().isEmpty()
                ? Component.translatable("villagercivilization.village.knows_none") : knownNames());
        this.generalHeight = general.layout();

        this.structure = new SheetRows(this.font, column - 8, true, true);
        structure.text(SheetRows.Icon.HEAD, label("population"), population());
        structure.text(SheetRows.Icon.of(Items.OAK_DOOR), label("housing"), Component.empty()
                .append(counted("houses", sheet.houses())).append(", ").append(counted("beds", sheet.beds())));
        structure.text(SheetRows.Icon.HEAD_CROSSED, label("homeless"), Component.literal(String.valueOf(sheet.homeless())));
        structure.text(SheetRows.Icon.of(Items.IRON_PICKAXE), label("employed"), Component.literal(String.valueOf(sheet.employed())));
        structure.text(SheetRows.Icon.of(Items.IRON_SWORD), label("guards"), Component.literal(String.valueOf(sheet.guards())));
        int days = sheet.food() / Math.max(1, sheet.population());
        structure.text(SheetRows.Icon.of(Items.BREAD), label("food"), Component.translatable(
                "villagercivilization.village.food" + (days == 1 ? ".one" : ".many"), sheet.food(), days));
        structure.text(SheetRows.Icon.of(Items.EMERALD), label("treasury"), Component.literal(String.valueOf(sheet.emeralds())));
        this.structureHeight = structure.layout();

        // A vista ocupa o que sobrar ao lado da outra coluna, e some se a tela for baixa demais.
        int fixed = SheetArt.PLATE + 6 + GAP + REPUTATION_HEIGHT;
        this.sceneHeight = Math.min((column - 8) / 2, room - fixed - generalHeight - 4);
        if (sceneHeight < 48) {
            this.sceneHeight = 0;
        }
        this.upper = SheetArt.PLATE + 6 + Math.max(structureHeight, generalHeight + (sceneHeight > 0 ? 4 + sceneHeight : 0));
        return upper + GAP + REPUTATION_HEIGHT;
    }

    private Component population() {
        if (sheet.children() == 0) {
            return Component.literal(String.valueOf(sheet.population()));
        }
        return Component.literal(sheet.population() + " (").append(counted("children", sheet.children())).append(")");
    }

    /** "1 casa" ou "3 casas". */
    private static Component counted(String what, int amount) {
        return Component.translatable("villagercivilization.village." + what + (amount == 1 ? ".one" : ".many"), amount);
    }

    @Override
    protected void content(GuiGraphicsExtractor graphics, int x, int y, int width) {
        int column = (width - GAP) / 2;
        int right = x + width - column;

        SheetArt.box(graphics, x, y + SheetArt.PLATE - 2, column, upper - SheetArt.PLATE + 2);
        SheetArt.plate(graphics, this.font, x, y, column, Component.translatable("villagercivilization.village.general"));
        general.draw(graphics, x + 4, y + SheetArt.PLATE + 2);
        if (sceneHeight > 0) {
            int sceneWidth = sceneHeight * 2;
            SheetArt.scene(graphics, "village_scene", x + (column - sceneWidth) / 2, y + upper - 4 - sceneHeight, sceneWidth, sceneHeight);
        }

        SheetArt.box(graphics, right, y + SheetArt.PLATE - 2, column, upper - SheetArt.PLATE + 2);
        SheetArt.plate(graphics, this.font, right, y, column, Component.translatable("villagercivilization.village.structure"));
        structure.draw(graphics, right + 4, y + SheetArt.PLATE + 2 + Math.max(0, (upper - SheetArt.PLATE - 6 - structureHeight) / 2));

        // A reputação: a placa, o nível e uma barra que vai do -100, à esquerda, ao +100, à direita.
        int row = y + upper + GAP;
        SheetArt.box(graphics, x, row, width, REPUTATION_HEIGHT);
        Component title = label("reputation");
        int plate = this.font.width(title) + 36;
        SheetArt.plate(graphics, this.font, x + 4, row + 4, plate, title);
        int reputation = sheet.reputation();
        int color = reputation >= 25 ? SheetArt.GOOD : reputation <= -25 ? SheetArt.BAD : SheetArt.NEUTRAL;
        Component level = Component.translatable("villagercivilization.reputation." + ReputationLevel.of(reputation).id())
                .append(" (" + (reputation > 0 ? "+" : "") + reputation + ")").withStyle(ChatFormatting.BOLD);
        int levelX = x + 4 + plate + 8;
        SheetArt.sprite(graphics, "pill", levelX - 4, row + 4, this.font.width(level) + 8, 13);
        graphics.text(this.font, level, levelX, row + 7, color);
        int barX = levelX + this.font.width(level) + 10;
        SheetArt.bar(graphics, barX, row + 6, x + width - 5 - barX, (reputation + 100) / 2, color);
    }

    private static Component label(String key) {
        return Component.translatable("villagercivilization.village.label." + key);
    }
}
