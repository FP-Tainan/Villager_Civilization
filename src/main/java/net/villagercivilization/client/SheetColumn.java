package net.villagercivilization.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Uma coluna de uma ficha: linhas de "rótulo e valor", barras e texto corrido. A coluna mede os
 * rótulos para alinhar os valores depois do mais comprido, e quebra o valor que não cabe na
 * largura, para nada passar por cima de nada nem sair do painel.
 */
final class SheetColumn {

    static final int LINE = 11;
    static final int LABEL = 0xFFB0A090;
    static final int VALUE = 0xFFFFFFFF;
    static final int BAR_BACK = 0xFF403830;

    private static final int LABEL_GAP = 8;
    private static final int INDENT = 6;
    private static final int MAX_BAR = 100;

    /** O que foi pedido, antes de medir. Sem rótulo é texto corrido; sem texto e com nível é barra. */
    private record Entry(@Nullable Component label, @Nullable Component text, int color, int level) {
    }

    /** Uma linha já pronta para desenhar. */
    private record Line(@Nullable Component label, @Nullable FormattedCharSequence text, int color, int level, boolean wide) {
    }

    private final Font font;
    private final int width;
    private final List<Entry> entries = new ArrayList<>();
    private final List<Line> lines = new ArrayList<>();
    private int labelWidth;

    SheetColumn(Font font, int width) {
        this.font = font;
        this.width = width;
    }

    int width() {
        return width;
    }

    void text(Component label, Component value) {
        text(label, value, VALUE);
    }

    void text(Component label, Component value, int color) {
        entries.add(new Entry(label, value, color, -1));
    }

    /** Texto que ocupa a largura toda, um pouco recuado. */
    void wide(Component value, int color) {
        entries.add(new Entry(null, value, color, -1));
    }

    /** Uma barra de 0 a 100. O rótulo pode ser vazio. */
    void bar(Component label, int level, int color) {
        entries.add(new Entry(label, null, color, Math.clamp(level, 0, 100)));
    }

    void gap() {
        entries.add(new Entry(null, null, 0, -1));
    }

    /** Mede e quebra as linhas. Devolve a altura da coluna. */
    int layout() {
        lines.clear();
        labelWidth = 0;
        for (Entry entry : entries) {
            if (entry.label() != null) {
                labelWidth = Math.max(labelWidth, font.width(entry.label()) + LABEL_GAP);
            }
        }
        // Um rótulo enorme não pode tomar a coluna toda do valor.
        labelWidth = Math.min(labelWidth, width * 3 / 5);
        for (Entry entry : entries) {
            if (entry.text() == null) {
                lines.add(new Line(entry.label(), null, entry.color(), entry.level(), false));
                continue;
            }
            boolean wide = entry.label() == null;
            int room = Math.max(20, wide ? width - INDENT : width - labelWidth);
            List<FormattedCharSequence> parts = font.split(entry.text(), room);
            if (parts.isEmpty()) {
                lines.add(new Line(entry.label(), null, entry.color(), -1, wide));
            }
            for (int n = 0; n < parts.size(); n++) {
                lines.add(new Line(n == 0 ? entry.label() : null, parts.get(n), entry.color(), -1, wide));
            }
        }
        return lines.size() * LINE;
    }

    void draw(GuiGraphicsExtractor graphics, int x, int y) {
        for (Line line : lines) {
            if (line.label() != null) {
                graphics.text(font, line.label(), x, y, LABEL);
            }
            int textX = line.wide() ? x + INDENT : x + labelWidth;
            if (line.text() != null) {
                graphics.text(font, line.text(), textX, y, line.color());
            } else if (line.level() >= 0) {
                int bar = Math.min(MAX_BAR, width - labelWidth);
                graphics.fill(textX, y + 1, textX + bar, y + 7, BAR_BACK);
                graphics.fill(textX, y + 1, textX + bar * line.level() / 100, y + 7, line.color());
            }
            y += LINE;
        }
    }
}
