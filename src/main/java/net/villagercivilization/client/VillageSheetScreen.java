package net.villagercivilization.client;

import net.minecraft.network.chat.Component;
import net.villagercivilization.network.VillageSheetPayload;
import net.villagercivilization.reputation.ReputationLevel;

import java.util.List;

/** O painel da vila (seção 13): população, moradia, empregos, segurança e reputação comunitária. */
public final class VillageSheetScreen extends SheetScreen {

    private final VillageSheetPayload sheet;

    public VillageSheetScreen(VillageSheetPayload sheet) {
        super(Component.literal(sheet.name()));
        this.sheet = sheet;
    }

    @Override
    protected int wantedWidth() {
        return 260;
    }

    @Override
    protected List<SheetColumn> columns(int innerWidth) {
        SheetColumn column = new SheetColumn(this.font, innerWidth);
        column.text(label("tier"), Component.translatable("villagercivilization.tier." + sheet.tier()));
        column.text(label("founder"), sheet.founder().isEmpty()
                ? Component.translatable("villagercivilization.village.no_founder") : Component.literal(sheet.founder()));
        column.text(label("territory"), Component.translatable("villagercivilization.village.radius", sheet.radius()));
        column.gap();
        column.text(label("population"), Component.translatable("villagercivilization.village.population",
                sheet.population(), sheet.children()));
        column.text(label("housing"), Component.translatable("villagercivilization.village.housing", sheet.houses(), sheet.beds()));
        column.text(label("homeless"), Component.literal(String.valueOf(sheet.homeless())));
        column.text(label("employed"), Component.literal(String.valueOf(sheet.employed())));
        column.text(label("guards"), Component.literal(String.valueOf(sheet.guards())));
        column.gap();
        int reputation = sheet.reputation();
        int color = reputation >= 25 ? GOOD : reputation <= -25 ? BAD : NEUTRAL;
        column.text(label("reputation"), Component.translatable("villagercivilization.reputation." + ReputationLevel.of(reputation).id())
                .append(" (" + (reputation > 0 ? "+" : "") + reputation + ")"), color);
        // A barra vai do -100, à esquerda, ao +100, à direita.
        column.bar(Component.empty(), (reputation + 100) / 2, color);
        return List.of(column);
    }

    private static Component label(String key) {
        return Component.translatable("villagercivilization.village.label." + key);
    }
}
