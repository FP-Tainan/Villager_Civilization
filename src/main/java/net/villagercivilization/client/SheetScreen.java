package net.villagercivilization.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * A base das fichas do mod (seção 13): um painel centrado, com título, um traço e uma ou mais
 * colunas lado a lado. O painel nunca é mais largo que a tela, e as colunas quebram o que não cabe.
 */
abstract class SheetScreen extends Screen {

    protected static final int PADDING = 10;
    protected static final int COLUMN_GAP = 14;

    protected static final int BACKGROUND = 0xF0201810;
    protected static final int BORDER = 0xFFB08040;
    protected static final int TITLE = 0xFFFFD890;
    protected static final int GOOD = 0xFF80E080;
    protected static final int BAD = 0xFFFF8070;
    protected static final int NEUTRAL = 0xFFE0D080;

    private static final int HEADER = SheetColumn.LINE + 6;

    private List<SheetColumn> columns = List.of();
    private int panelWidth;
    private int panelHeight;
    private int left;
    private int top;

    protected SheetScreen(Component title) {
        super(title);
    }

    /** A largura que o painel quer ter; a tela pode dar menos. */
    protected abstract int wantedWidth();

    /**
     * Monta as colunas, da esquerda para a direita. As larguras delas, somadas aos espaços de
     * {@link #COLUMN_GAP} entre elas, devem dar {@code innerWidth}.
     */
    protected abstract List<SheetColumn> columns(int innerWidth);

    @Override
    protected void init() {
        super.init();
        this.panelWidth = Math.min(wantedWidth(), this.width - 12);
        this.columns = columns(panelWidth - PADDING * 2);
        int tallest = 0;
        for (SheetColumn column : columns) {
            tallest = Math.max(tallest, column.layout());
        }
        this.panelHeight = PADDING * 2 + HEADER + tallest;
        this.left = (this.width - panelWidth) / 2;
        this.top = Math.max(4, (this.height - panelHeight) / 2);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);

        graphics.fill(left - 1, top - 1, left + panelWidth + 1, top + panelHeight + 1, BORDER);
        graphics.fill(left, top, left + panelWidth, top + panelHeight, BACKGROUND);

        int x = left + PADDING;
        int y = top + PADDING;
        graphics.text(this.font, this.title, x, y, TITLE);
        y += SheetColumn.LINE + 2;
        graphics.fill(x, y, left + panelWidth - PADDING, y + 1, BORDER);
        y += 4;

        for (SheetColumn column : columns) {
            column.draw(graphics, x, y);
            x += column.width() + COLUMN_GAP;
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
}
