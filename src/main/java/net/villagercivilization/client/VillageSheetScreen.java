package net.villagercivilization.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.villagercivilization.network.VillageSheetPayload;
import net.villagercivilization.reputation.ReputationLevel;

import java.util.ArrayList;
import java.util.List;

/** O painel da vila (seção 13): população, moradia, empregos, segurança e reputação comunitária. */
public final class VillageSheetScreen extends Screen {

    private static final int WIDTH = 260;
    private static final int LINE = 11;
    private static final int PADDING = 10;
    private static final int BAR_WIDTH = 100;

    private static final int BACKGROUND = 0xF0201810;
    private static final int BORDER = 0xFFB08040;
    private static final int TITLE = 0xFFFFD890;
    private static final int LABEL = 0xFFB0A090;
    private static final int VALUE = 0xFFFFFFFF;
    private static final int GOOD = 0xFF80E080;
    private static final int BAD = 0xFFFF8070;
    private static final int NEUTRAL = 0xFFE0D080;
    private static final int BAR_BACK = 0xFF403830;

    private final VillageSheetPayload sheet;
    /** Cada linha: rótulo e texto; rótulo nulo é um espaço. */
    private final List<Line> lines = new ArrayList<>();
    private int left;
    private int top;
    private int panelHeight;

    public VillageSheetScreen(VillageSheetPayload sheet) {
        super(Component.literal(sheet.name()));
        this.sheet = sheet;
    }

    @Override
    protected void init() {
        super.init();
        lines.clear();
        lines.add(new Line("tier", Component.translatable("villagercivilization.tier." + sheet.tier())));
        lines.add(new Line("founder", sheet.founder().isEmpty()
                ? Component.translatable("villagercivilization.village.no_founder") : Component.literal(sheet.founder())));
        lines.add(new Line("territory", Component.translatable("villagercivilization.village.radius", sheet.radius())));
        lines.add(Line.GAP);
        lines.add(new Line("population", Component.translatable("villagercivilization.village.population",
                sheet.population(), sheet.children())));
        lines.add(new Line("housing", Component.translatable("villagercivilization.village.housing",
                sheet.houses(), sheet.beds())));
        lines.add(new Line("homeless", Component.literal(String.valueOf(sheet.homeless()))));
        lines.add(new Line("employed", Component.literal(String.valueOf(sheet.employed()))));
        lines.add(new Line("guards", Component.literal(String.valueOf(sheet.guards()))));
        lines.add(Line.GAP);
        lines.add(new Line("reputation", Component.translatable(
                "villagercivilization.reputation." + ReputationLevel.of(sheet.reputation()).id())
                .append(" (" + (sheet.reputation() > 0 ? "+" : "") + sheet.reputation() + ")")));
        lines.add(new Line("", null));

        this.panelHeight = PADDING * 2 + LINE + 6 + lines.size() * LINE;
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

        int valueX = x + 100;
        for (Line line : lines) {
            if (line.label != null && line.text != null) {
                graphics.text(this.font, Component.translatable("villagercivilization.village.label." + line.label), x, y, LABEL);
                graphics.text(this.font, line.text, valueX, y, VALUE);
            } else if (line.label != null) {
                // A barra da reputação comunitária: do -100 à esquerda ao +100 à direita.
                int color = sheet.reputation() >= 25 ? GOOD : sheet.reputation() <= -25 ? BAD : NEUTRAL;
                graphics.fill(valueX, y + 1, valueX + BAR_WIDTH, y + 7, BAR_BACK);
                graphics.fill(valueX, y + 1, valueX + BAR_WIDTH * (sheet.reputation() + 100) / 200, y + 7, color);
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

    private record Line(String label, Component text) {
        static final Line GAP = new Line(null, null);
    }
}
