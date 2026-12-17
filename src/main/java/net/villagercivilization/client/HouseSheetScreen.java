package net.villagercivilization.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.villagercivilization.network.HouseSheetPayload;
import net.villagercivilization.village.VillageContent;

/**
 * O registro de casa (seção 13): de um lado, a estrutura (camas, portas, despensa, chão,
 * luz e qualidade); do outro, os moradores e uma vista do interior. Se a casa ainda não
 * vale como residência, o que falta aparece no lugar da vista.
 */
public final class HouseSheetScreen extends SheetScreen {

    private final HouseSheetPayload sheet;

    private SheetRows structure;
    private SheetRows residents;
    private SheetRows problems;
    private int structureHeight;
    private int residentsHeight;
    private int problemsHeight;
    private int sceneHeight;
    private int total;

    public HouseSheetScreen(HouseSheetPayload sheet) {
        super(Component.translatable("villagercivilization.house.title", sheet.number()));
        this.sheet = sheet;
    }

    @Override
    protected int wantedWidth() {
        return 420;
    }

    @Override
    protected Component subtitle() {
        return Component.translatable(sheet.problems().isEmpty()
                ? "villagercivilization.house.ribbon.valid" : "villagercivilization.house.ribbon.invalid");
    }

    @Override
    protected Boolean verdict() {
        return sheet.problems().isEmpty();
    }

    @Override
    protected ItemStack emblem() {
        return new ItemStack(VillageContent.HOUSE_REGISTER);
    }

    @Override
    protected int layout(int width, int room) {
        int column = (width - GAP) / 2;

        this.structure = new SheetRows(this.font, column - 8, true, false);
        structure.text(SheetRows.Icon.HEAD, label("beds"), Component.literal(sheet.residents().size() + " / " + sheet.beds()));
        structure.text(SheetRows.Icon.of(Items.OAK_DOOR), label("doors"), Component.literal(String.valueOf(sheet.doors())));
        structure.text(SheetRows.Icon.of(Items.CHEST), label("storage"), Component.literal(String.valueOf(sheet.storage())));
        structure.text(SheetRows.Icon.of(Items.OAK_PLANKS), label("area"), Component.literal(String.valueOf(sheet.area())));
        structure.text(SheetRows.Icon.of(Items.LANTERN), label("light"),
                Component.translatable(sheet.lit() ? "villagercivilization.house.yes" : "villagercivilization.house.no"));
        structure.bar(SheetRows.Icon.of(Items.EMERALD), label("quality"), sheet.quality(), SheetArt.GOOD);
        this.structureHeight = structure.layout();

        this.residents = new SheetRows(this.font, column - 8, true, false);
        for (String resident : sheet.residents()) {
            residents.entry(SheetRows.Icon.HEAD, Component.literal(resident));
        }
        if (residents.isEmpty()) {
            residents.note(Component.translatable("villagercivilization.house.empty"), SheetArt.INK_FAINT);
        }
        this.residentsHeight = residents.layout();

        this.problems = new SheetRows(this.font, column - 8, true, true);
        for (String problem : sheet.problems()) {
            problems.note(Component.literal("✖ ").append(Component.translatable("villagercivilization.house.problem." + problem)), SheetArt.BAD_INK);
        }
        this.problemsHeight = problems.isEmpty() ? 0 : problems.layout();

        // A vista do interior entra se a casa vale e se sobra altura para ela.
        // Encolhe para caber, e some se ficar pequena demais para se ver alguma coisa.
        int fixed = SheetArt.PLATE + 6;
        this.sceneHeight = problems.isEmpty() ? Math.min((column - 8) * 172 / 304, room - fixed - residentsHeight - 4) : 0;
        if (sceneHeight < 56) {
            this.sceneHeight = 0;
        }
        int below = sceneHeight > 0 ? 4 + sceneHeight : problemsHeight > 0 ? 4 + problemsHeight : 0;
        this.total = fixed + Math.max(structureHeight, residentsHeight + below);
        return total;
    }

    @Override
    protected void content(GuiGraphicsExtractor graphics, int x, int y, int width) {
        int column = (width - GAP) / 2;
        int right = x + width - column;

        SheetArt.box(graphics, x, y + SheetArt.PLATE - 2, column, total - SheetArt.PLATE + 2);
        SheetArt.plate(graphics, this.font, x, y, column, Component.translatable("villagercivilization.house.structure"));
        structure.draw(graphics, x + 4, y + SheetArt.PLATE + 2 + Math.max(0, (total - SheetArt.PLATE - 6 - structureHeight) / 2));

        SheetArt.box(graphics, right, y + SheetArt.PLATE - 2, column, total - SheetArt.PLATE + 2);
        SheetArt.plate(graphics, this.font, right, y, column, label("residents"));
        residents.draw(graphics, right + 4, y + SheetArt.PLATE + 2);
        if (sceneHeight > 0) {
            int sceneWidth = sceneHeight * 304 / 172;
            SheetArt.scene(graphics, "house_scene", right + (column - sceneWidth) / 2, y + total - 4 - sceneHeight, sceneWidth, sceneHeight);
        } else if (problemsHeight > 0) {
            int row = y + SheetArt.PLATE + 2 + residentsHeight + 2;
            graphics.fill(right + 4, row, right + column - 4, row + 1, SheetArt.RULE);
            problems.draw(graphics, right + 4, row + 2);
        }
    }

    private static Component label(String key) {
        return Component.translatable("villagercivilization.house.label." + key);
    }
}
