package net.villagercivilization.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.villagercivilization.network.CitizenSheetPayload;
import net.villagercivilization.reputation.ReputationLevel;

import java.util.ArrayList;
import java.util.List;

/** A ficha do aldeão (seção 13): identidade, profissão, gostos, necessidades e amizade. */
public final class CitizenSheetScreen extends Screen {

    private static final int WIDTH = 310;
    private static final int LINE = 11;
    private static final int PADDING = 10;
    private static final int BAR_WIDTH = 100;

    private static final int BACKGROUND = 0xF0201810;
    private static final int BORDER = 0xFFB08040;
    private static final int TITLE = 0xFFFFD890;
    private static final int LABEL = 0xFFB0A090;
    private static final int VALUE = 0xFFFFFFFF;
    private static final int BAR_BACK = 0xFF403830;

    private final CitizenSheetPayload sheet;
    private final List<Row> rows = new ArrayList<>();
    private int left;
    private int top;
    private int panelHeight;

    public CitizenSheetScreen(CitizenSheetPayload sheet) {
        super(Component.literal(sheet.firstName() + " " + sheet.surname()));
        this.sheet = sheet;
    }

    @Override
    protected void init() {
        super.init();
        rows.clear();

        rows.add(Row.text("gender", Component.translatable("villagercivilization.gender." + sheet.gender())));
        rows.add(Row.text("age", Component.translatable("villagercivilization.sheet.years", sheet.age())));
        rows.add(Row.text("profession", professionName(sheet.profession())));
        if (!sheet.origin().isEmpty()) {
            rows.add(Row.text("origin", Component.literal(sheet.origin())));
        }
        rows.add(Row.text("personality", sheet.traits().isEmpty()
                ? Component.translatable("villagercivilization.trait.balanced")
                : join(sheet.traits().stream().map(trait -> (Component) Component.translatable("villagercivilization.trait." + trait)).toList())));
        rows.add(Row.text("likes", join(sheet.favoriteFoods().stream().map(CitizenSheetScreen::itemName).toList())));
        rows.add(Row.text("activity", Component.translatable("villagercivilization.activity." + sheet.favoriteActivity())));
        if (!sheet.village().isEmpty()) {
            rows.add(Row.text("village", Component.literal(sheet.village())));
        }
        rows.add(Row.text("home", sheet.house() == CitizenSheetPayload.HOMELESS
                ? Component.translatable("villagercivilization.sheet.homeless")
                : Component.translatable("villagercivilization.sheet.house", sheet.house())));
        if (!sheet.partner().isEmpty()) {
            rows.add(Row.text("partner", Component.literal(sheet.partner())));
        }
        if (!sheet.parents().isEmpty()) {
            rows.add(Row.text("parents", Component.literal(String.join(", ", sheet.parents()))));
        }
        if (!sheet.children().isEmpty()) {
            rows.add(Row.text("children", Component.literal(String.join(", ", sheet.children()))));
        }
        if (!sheet.friends().isEmpty()) {
            rows.add(Row.text("friends", join(sheet.friends().stream().map(name -> (Component) Component.literal(name)).toList())));
        }
        rows.add(Row.GAP);
        rows.add(Row.bar("hunger", sheet.needs().hunger(), 0xFFD09040));
        rows.add(Row.bar("energy", sheet.needs().energy(), 0xFFE0D050));
        rows.add(Row.bar("safety", sheet.needs().safety(), 0xFF5090D0));
        rows.add(Row.bar("social", sheet.needs().social(), 0xFFD070B0));
        rows.add(Row.bar("satisfaction", sheet.needs().satisfaction(), 0xFF60C060));
        rows.add(Row.GAP);
        ReputationLevel level = ReputationLevel.of(sheet.reputation());
        rows.add(Row.text("reputation", Component.translatable("villagercivilization.reputation." + level.id())
                .append(" (" + (sheet.reputation() > 0 ? "+" : "") + sheet.reputation() + ")")));

        if (!sheet.memories().isEmpty()) {
            rows.add(Row.GAP);
            rows.add(Row.text("memories", Component.empty()));
            for (CitizenSheetPayload.MemoryLine line : sheet.memories()) {
                rows.add(Row.wide(memoryText(line)));
            }
        }

        this.panelHeight = PADDING * 2 + LINE + 6 + rows.size() * LINE;
        this.left = (this.width - WIDTH) / 2;
        this.top = (this.height - panelHeight) / 2;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);

        graphics.fill(left - 1, top - 1, left + WIDTH + 1, top + panelHeight + 1, BORDER);
        graphics.fill(left, top, left + WIDTH, top + panelHeight, BACKGROUND);

        int x = left + PADDING;
        int y = top + PADDING;
        graphics.text(this.font, this.title, x, y, TITLE);
        y += LINE + 2;
        graphics.fill(x, y, left + WIDTH - PADDING, y + 1, BORDER);
        y += 4;

        int valueX = x + 78;
        for (Row row : rows) {
            if (row.label == null) {
                graphics.text(this.font, row.value, x + 6, y, VALUE);
            } else if (row != Row.GAP) {
                graphics.text(this.font, Component.translatable("villagercivilization.sheet." + row.label), x, y, LABEL);
                if (row.value != null) {
                    graphics.text(this.font, row.value, valueX, y, VALUE);
                } else {
                    graphics.fill(valueX, y + 1, valueX + BAR_WIDTH, y + 7, BAR_BACK);
                    graphics.fill(valueX, y + 1, valueX + BAR_WIDTH * row.level / 100, y + 7, row.color);
                }
            }
            y += LINE;
        }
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

    private record Row(String label, Component value, int level, int color) {
        static final Row GAP = new Row("", null, 0, 0);

        /** Uma linha inteira de texto, sem rótulo. */
        static Row wide(Component value) {
            return new Row(null, value, 0, 0);
        }

        static Row text(String label, Component value) {
            return new Row(label, value, 0, 0);
        }

        static Row bar(String label, int level, int color) {
            return new Row(label, null, level, color);
        }
    }
}
