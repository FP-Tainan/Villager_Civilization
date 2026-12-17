package net.villagercivilization.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

import java.util.ArrayList;
import java.util.List;

/**
 * As linhas de uma seção da ficha: rótulo à esquerda, valor à direita e um traço entre uma e
 * outra. O rótulo e o valor quebram quando não cabem, e a linha pode trazer um ícone ou uma
 * barra. Um valor comprido demais para a coluna dele continua por baixo do rótulo, na largura toda.
 */
final class SheetRows {

    static final int LINE = 9;
    private static final int ICON_ROOM = 20;

    /** O ícone de uma linha: um item do jogo ou o rosto de um aldeão, talvez riscado. */
    record Icon(ItemStack stack, boolean crossed) {
        static final Icon HEAD = new Icon(ItemStack.EMPTY, false);
        static final Icon HEAD_CROSSED = new Icon(ItemStack.EMPTY, true);

        static Icon of(ItemLike item) {
            return new Icon(new ItemStack(item), false);
        }

        int height() {
            return stack.isEmpty() ? 12 : 17;
        }
    }

    private static final class Row {
        final Icon icon;
        final Component label;
        final Component value;
        final int color;
        final int bar;
        /** O rótulo e o valor, cada um na sua coluna; ou tudo junto em {@code flow}, na largura toda. */
        List<FormattedCharSequence> labelLines = List.of();
        List<FormattedCharSequence> valueLines = List.of();
        List<FormattedCharSequence> flow = List.of();
        int body;

        Row(Icon icon, Component label, Component value, int color, int bar) {
            this.icon = icon;
            this.label = label;
            this.value = value;
            this.color = color;
            this.bar = bar;
        }

        boolean labelled() {
            return !label.getString().isEmpty();
        }
    }

    private final Font font;
    private final int width;
    private final boolean bold;
    /** Linhas mais juntas, para as telas baixas. */
    private final boolean dense;
    private final List<Row> rows = new ArrayList<>();
    private int labelWidth;
    private int indent;

    SheetRows(Font font, int width, boolean bold, boolean dense) {
        this.font = font;
        this.width = width;
        this.bold = bold;
        this.dense = dense;
    }

    void text(Component label, Component value) {
        rows.add(new Row(null, label(label), value, SheetArt.INK_SOFT, -1));
    }

    void text(Icon icon, Component label, Component value) {
        rows.add(new Row(icon, label(label), value, SheetArt.INK_SOFT, -1));
    }

    /** Só o ícone e um texto, sem rótulo: um morador da casa, por exemplo. */
    void entry(Icon icon, Component value) {
        rows.add(new Row(icon, Component.empty(), value, SheetArt.INK, -1));
    }

    /** Uma linha de texto solto, da cor dada. */
    void note(Component value, int color) {
        rows.add(new Row(null, Component.empty(), value, color, -1));
    }

    /** Uma barra de 0 a 100 no lugar do valor. */
    void bar(Icon icon, Component label, int percent, int color) {
        rows.add(new Row(icon, label(label), Component.empty(), color, Math.clamp(percent, 0, 100)));
    }

    private Component label(Component text) {
        Component out = Component.empty().append(text).append(":");
        return bold ? out.copy().withStyle(ChatFormatting.BOLD) : out;
    }

    boolean isEmpty() {
        return rows.isEmpty();
    }

    private int spacing() {
        return dense ? 1 : 2;
    }

    /** Quebra os textos e devolve a altura total. Chamar antes de desenhar. */
    int layout() {
        boolean icons = rows.stream().anyMatch(row -> row.icon != null);
        this.indent = icons ? ICON_ROOM : 0;
        int room = width - indent;
        int widest = 0;
        for (Row row : rows) {
            if (row.labelled()) {
                widest = Math.max(widest, font.width(row.label) + 5);
            }
        }
        this.labelWidth = Math.min(widest, room * 62 / 100);
        int total = 0;
        for (Row row : rows) {
            int valueRoom = Math.max(20, room - (row.labelled() ? labelWidth : 0));
            row.flow = List.of();
            if (row.labelled() && row.bar < 0 && row.icon == null && font.width(row.value) > valueRoom) {
                row.flow = font.split(Component.empty().append(row.label.copy().withColor(SheetArt.INK)).append(" ")
                        .append(row.value.copy().withColor(row.color)), room);
            } else {
                row.labelLines = row.labelled() ? font.split(row.label, labelWidth - 3) : List.of();
                row.valueLines = row.bar >= 0 ? List.of() : font.split(row.value, valueRoom);
            }
            int lines = Math.max(1, Math.max(row.flow.size(), Math.max(row.labelLines.size(), row.valueLines.size())));
            row.body = Math.max(lines * LINE, row.icon != null ? row.icon.height() : LINE);
            total += row.body + spacing();
        }
        return total;
    }

    void draw(GuiGraphicsExtractor graphics, int x, int y) {
        for (int n = 0; n < rows.size(); n++) {
            Row row = rows.get(n);
            int top = y + spacing() - 1;
            if (row.icon != null) {
                if (row.icon.stack().isEmpty()) {
                    int iconY = top + (row.body - 11) / 2;
                    SheetArt.head(graphics, x + 4, iconY, 1);
                    if (row.icon.crossed()) {
                        SheetArt.sprite(graphics, "cross", x + 10, iconY + 5, 8, 8);
                    }
                } else {
                    graphics.item(row.icon.stack(), x, top + (row.body - 16) / 2);
                }
            }
            int textX = x + indent;
            if (!row.flow.isEmpty()) {
                lines(graphics, row.flow, textX, top, row.body, 0xFFFFFFFF);
            } else {
                int valueX = textX + (row.labelled() ? labelWidth : 0);
                lines(graphics, row.labelLines, textX, top, row.body, SheetArt.INK);
                lines(graphics, row.valueLines, valueX, top, row.body, row.color);
                if (row.bar >= 0) {
                    SheetArt.bar(graphics, valueX, top + (row.body - 9) / 2, x + width - valueX, row.bar, row.color);
                }
            }
            y += row.body + spacing();
            if (n < rows.size() - 1) {
                graphics.fill(x, y - 1, x + width, y, SheetArt.RULE);
            }
        }
    }

    /** Um bloco de linhas, centrado na altura da linha da ficha. */
    private void lines(GuiGraphicsExtractor graphics, List<FormattedCharSequence> lines, int x, int top, int body, int color) {
        int y = top + (body - lines.size() * LINE) / 2 + 1;
        for (FormattedCharSequence line : lines) {
            graphics.text(font, line, x, y, color, false);
            y += LINE;
        }
    }
}
