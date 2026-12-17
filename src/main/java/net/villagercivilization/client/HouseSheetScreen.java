package net.villagercivilization.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.villagercivilization.network.HouseSheetPayload;

import java.util.ArrayList;
import java.util.List;

/** O registro de casa (seção 13): validação, camas, área, qualidade e moradores. */
public final class HouseSheetScreen extends Screen {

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
    private static final int BAR_BACK = 0xFF403830;

    private final HouseSheetPayload sheet;
    /** Cada linha: rótulo (ou nulo para linha inteira), texto e cor. */
    private final List<Line> lines = new ArrayList<>();
    private int left;
    private int top;
    private int panelHeight;

    public HouseSheetScreen(HouseSheetPayload sheet) {
        super(Component.translatable("villagercivilization.house.title", sheet.number()));
        this.sheet = sheet;
    }

    @Override
    protected void init() {
        super.init();
        lines.clear();

        boolean valid = sheet.problems().isEmpty();
        lines.add(Line.wide(Component.translatable(valid ? "villagercivilization.house.valid" : "villagercivilization.house.invalid"),
                valid ? GOOD : BAD));
        for (String problem : sheet.problems()) {
            lines.add(Line.wide(Component.literal(" - ").append(Component.translatable("villagercivilization.house.problem." + problem)), BAD));
        }
        lines.add(Line.GAP);
        lines.add(Line.of("beds", Component.literal(sheet.residents().size() + " / " + sheet.beds())));
        lines.add(Line.of("doors", Component.literal(String.valueOf(sheet.doors()))));
        lines.add(Line.of("storage", Component.literal(String.valueOf(sheet.storage()))));
        lines.add(Line.of("area", Component.literal(String.valueOf(sheet.area()))));
        lines.add(Line.of("light", Component.translatable(sheet.lit() ? "villagercivilization.house.yes" : "villagercivilization.house.no")));
        lines.add(Line.of("quality", null));
        lines.add(Line.GAP);
        if (sheet.residents().isEmpty()) {
            lines.add(Line.wide(Component.translatable("villagercivilization.house.empty"), LABEL));
        } else {
            lines.add(Line.of("residents", Component.empty()));
            for (String resident : sheet.residents()) {
                lines.add(Line.wide(Component.literal(resident), VALUE));
            }
        }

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

        int valueX = x + 90;
        for (Line line : lines) {
            if (line.label == null) {
                if (line.text != null) {
                    graphics.text(this.font, line.text, x + 6, y, line.color);
                }
            } else {
                graphics.text(this.font, Component.translatable("villagercivilization.house.label." + line.label), x, y, LABEL);
                if (line.text != null) {
                    graphics.text(this.font, line.text, valueX, y, line.color);
                } else {
                    graphics.fill(valueX, y + 1, valueX + BAR_WIDTH, y + 7, BAR_BACK);
                    graphics.fill(valueX, y + 1, valueX + BAR_WIDTH * sheet.quality() / 100, y + 7, GOOD);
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

    private record Line(String label, Component text, int color) {
        static final Line GAP = new Line(null, null, 0);

        static Line wide(Component text, int color) {
            return new Line(null, text, color);
        }

        /** Com rótulo; sem texto, a linha é a barra de qualidade. */
        static Line of(String label, Component text) {
            return new Line(label, text, VALUE);
        }
    }
}
