package net.villagercivilization.client;

import net.minecraft.network.chat.Component;
import net.villagercivilization.network.HouseSheetPayload;

import java.util.List;

/** O registro de casa (seção 13): validação, camas, área, qualidade e moradores. */
public final class HouseSheetScreen extends SheetScreen {

    private final HouseSheetPayload sheet;

    public HouseSheetScreen(HouseSheetPayload sheet) {
        super(Component.translatable("villagercivilization.house.title", sheet.number()));
        this.sheet = sheet;
    }

    @Override
    protected int wantedWidth() {
        return 260;
    }

    @Override
    protected List<SheetColumn> columns(int innerWidth) {
        SheetColumn column = new SheetColumn(this.font, innerWidth);
        boolean valid = sheet.problems().isEmpty();
        column.wide(Component.translatable(valid ? "villagercivilization.house.valid" : "villagercivilization.house.invalid"),
                valid ? GOOD : BAD);
        for (String problem : sheet.problems()) {
            column.wide(Component.literal("- ").append(Component.translatable("villagercivilization.house.problem." + problem)), BAD);
        }
        column.gap();
        column.text(label("beds"), Component.literal(sheet.residents().size() + " / " + sheet.beds()));
        column.text(label("doors"), Component.literal(String.valueOf(sheet.doors())));
        column.text(label("storage"), Component.literal(String.valueOf(sheet.storage())));
        column.text(label("area"), Component.literal(String.valueOf(sheet.area())));
        column.text(label("light"), Component.translatable(sheet.lit() ? "villagercivilization.house.yes" : "villagercivilization.house.no"));
        column.bar(label("quality"), sheet.quality(), GOOD);
        column.gap();
        if (sheet.residents().isEmpty()) {
            column.wide(Component.translatable("villagercivilization.house.empty"), SheetColumn.LABEL);
        } else {
            column.text(label("residents"), Component.empty());
            for (String resident : sheet.residents()) {
                column.wide(Component.literal(resident), SheetColumn.VALUE);
            }
        }
        return List.of(column);
    }

    private static Component label(String key) {
        return Component.translatable("villagercivilization.house.label." + key);
    }
}
