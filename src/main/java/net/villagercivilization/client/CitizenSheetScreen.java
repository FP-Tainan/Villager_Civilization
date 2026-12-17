package net.villagercivilization.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.villagercivilization.network.CitizenSheetPayload;
import net.villagercivilization.reputation.ReputationLevel;

import java.util.List;

/** A ficha do aldeão (seção 13): identidade, profissão, gostos, necessidades e amizade. */
public final class CitizenSheetScreen extends SheetScreen {

    private final CitizenSheetPayload sheet;

    public CitizenSheetScreen(CitizenSheetPayload sheet) {
        super(Component.literal(sheet.firstName() + " " + sheet.surname()));
        this.sheet = sheet;
    }

    @Override
    protected int wantedWidth() {
        return 410;
    }

    /** À esquerda, quem ele é e com quem vive; à direita, como está e o que pensa de quem olha. */
    @Override
    protected List<SheetColumn> columns(int innerWidth) {
        int rightWidth = (innerWidth - COLUMN_GAP) * 45 / 100;
        SheetColumn who = new SheetColumn(this.font, innerWidth - COLUMN_GAP - rightWidth);
        who.text(label("gender"), Component.translatable("villagercivilization.gender." + sheet.gender()));
        who.text(label("age"), Component.translatable("villagercivilization.sheet.years", sheet.age()));
        who.text(label("profession"), professionName(sheet.profession()));
        if (!sheet.origin().isEmpty()) {
            who.text(label("origin"), Component.literal(sheet.origin()));
        }
        who.text(label("personality"), sheet.traits().isEmpty()
                ? Component.translatable("villagercivilization.trait.balanced")
                : join(sheet.traits().stream().map(trait -> (Component) Component.translatable("villagercivilization.trait." + trait)).toList()));
        who.text(label("likes"), join(sheet.favoriteFoods().stream().map(CitizenSheetScreen::itemName).toList()));
        who.text(label("activity"), Component.translatable("villagercivilization.activity." + sheet.favoriteActivity()));
        who.gap();
        if (!sheet.village().isEmpty()) {
            who.text(label("village"), Component.literal(sheet.village()));
        }
        who.text(label("home"), sheet.house() == CitizenSheetPayload.HOMELESS
                ? Component.translatable("villagercivilization.sheet.homeless")
                : Component.translatable("villagercivilization.sheet.house", sheet.house()));
        if (!sheet.partner().isEmpty()) {
            who.text(label("partner"), Component.literal(sheet.partner()));
        }
        if (!sheet.parents().isEmpty()) {
            who.text(label("parents"), Component.literal(String.join(", ", sheet.parents())));
        }
        if (!sheet.children().isEmpty()) {
            who.text(label("children"), Component.literal(String.join(", ", sheet.children())));
        }
        if (!sheet.friends().isEmpty()) {
            who.text(label("friends"), join(sheet.friends().stream().map(name -> (Component) Component.literal(name)).toList()));
        }

        SheetColumn how = new SheetColumn(this.font, rightWidth);
        how.bar(label("hunger"), sheet.needs().hunger(), 0xFFD09040);
        how.bar(label("energy"), sheet.needs().energy(), 0xFFE0D050);
        how.bar(label("safety"), sheet.needs().safety(), 0xFF5090D0);
        how.bar(label("social"), sheet.needs().social(), 0xFFD070B0);
        how.bar(label("satisfaction"), sheet.needs().satisfaction(), 0xFF60C060);
        how.gap();
        int reputation = sheet.reputation();
        ReputationLevel level = ReputationLevel.of(reputation);
        how.wide(label("reputation"), SheetColumn.LABEL);
        how.wide(Component.translatable("villagercivilization.reputation." + level.id())
                .append(" (" + (reputation > 0 ? "+" : "") + reputation + ")"), reputation >= 25 ? GOOD : reputation <= -25 ? BAD : NEUTRAL);
        if (!sheet.memories().isEmpty()) {
            how.gap();
            how.wide(label("memories"), SheetColumn.LABEL);
            for (CitizenSheetPayload.MemoryLine line : sheet.memories()) {
                how.wide(memoryText(line), SheetColumn.VALUE);
            }
        }
        return List.of(who, how);
    }

    private static Component label(String key) {
        return Component.translatable("villagercivilization.sheet." + key);
    }

    /** As profissões seguem a chave vanilla {@code entity.<mod>.villager.<profissão>}; as de outros mods também. */
    private static Component professionName(String id) {
        Identifier identifier = Identifier.tryParse(id);
        if (identifier == null) {
            return Component.literal(id);
        }
        return Component.translatable("entity." + identifier.getNamespace() + ".villager." + identifier.getPath());
    }

    private static Component itemName(String id) {
        Identifier identifier = Identifier.tryParse(id);
        if (identifier == null) {
            return Component.literal(id);
        }
        return BuiltInRegistries.ITEM.getOptional(identifier).map(item -> item.getDefaultInstance().getHoverName()).orElseGet(() -> Component.literal(id));
    }

    /** "Viu: você agrediu Helena Pinheiro", montado das chaves de fonte e de acontecimento. */
    private static Component memoryText(CitizenSheetPayload.MemoryLine line) {
        Component victim = CitizenSheetPayload.MemoryLine.SELF.equals(line.victim())
                ? Component.translatable("villagercivilization.memory.self")
                : line.victim().isEmpty() ? Component.translatable("villagercivilization.memory.someone") : Component.literal(line.victim());
        Component event = Component.translatable("villagercivilization.event." + line.action(), victim);
        return Component.translatable("villagercivilization.memory." + line.source(), event, line.teller());
    }

    private static Component join(List<Component> parts) {
        MutableComponent out = Component.empty();
        for (int n = 0; n < parts.size(); n++) {
            if (n > 0) {
                out.append(", ");
            }
            out.append(parts.get(n));
        }
        return out;
    }

}
