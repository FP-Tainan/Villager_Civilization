package net.villagercivilization.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * A base das fichas do mod (seção 13): uma moldura de madeira com pergaminho por dentro, uma
 * faixa com o título entre dois ramos de trigo, uma fita com o subtítulo e o botão de fechar.
 * Cada ficha diz a altura do que tem a mostrar e desenha o próprio miolo.
 */
abstract class SheetScreen extends Screen {

    /** A espessura da moldura, e a folga entre ela e o miolo. */
    protected static final int EDGE = 8;
    protected static final int PAD = 4;
    protected static final int GAP = 4;

    private static final int BAND = 26;
    private static final int RIBBON = 12;
    private static final WidgetSprites CLOSE = new WidgetSprites(SheetArt.mod("close"), SheetArt.mod("close_hover"));

    protected int left;
    protected int top;
    protected int panelWidth;
    protected int panelHeight;
    /** Onde começa o miolo, e a largura dele. */
    protected int contentX;
    protected int contentY;
    protected int contentWidth;

    protected SheetScreen(Component title) {
        super(title);
    }

    /** A largura que o painel quer ter; a tela pode dar menos. */
    protected abstract int wantedWidth();

    /** O texto da fita sob o título; {@code null} para não ter fita. */
    protected Component subtitle() {
        return null;
    }

    /** Se o subtítulo é uma boa ou má notícia: desenha um ✔ ou um ✖ antes dele. */
    protected Boolean verdict() {
        return null;
    }

    /** O item desenhado no canto da faixa do título. */
    protected ItemStack emblem() {
        return ItemStack.EMPTY;
    }

    /**
     * Prepara o miolo para a largura dada e devolve a altura dele.
     *
     * @param room a altura que a tela tem para o miolo; passar disso corta a ficha
     */
    protected abstract int layout(int width, int room);

    protected abstract void content(GuiGraphicsExtractor graphics, int x, int y, int width);

    private int header() {
        return subtitle() == null ? BAND + GAP : BAND + RIBBON / 2 + GAP + 1;
    }

    @Override
    protected void init() {
        super.init();
        this.panelWidth = Math.min(wantedWidth(), this.width - 8);
        this.contentWidth = panelWidth - (EDGE + PAD) * 2;
        int fixed = EDGE - 1 + header() + PAD + EDGE;
        int height = layout(contentWidth, this.height - 8 - fixed);
        this.panelHeight = fixed + height;
        this.left = (this.width - panelWidth) / 2;
        this.top = Math.max(4, (this.height - panelHeight) / 2);
        this.contentX = left + EDGE + PAD;
        this.contentY = top + EDGE - 1 + header();
        addRenderableWidget(new ImageButton(left + panelWidth - EDGE - 18, top + EDGE + 5, 13, 13, CLOSE,
                pressed -> onClose(), Component.translatable("gui.back")));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        SheetArt.sprite(graphics, "frame", left, top, panelWidth, panelHeight);
        SheetArt.sprite(graphics, "band", left + EDGE - 1, top + EDGE - 1, panelWidth - (EDGE - 1) * 2, BAND);

        int center = left + panelWidth / 2;
        Component subtitle = subtitle();
        int titleWidth = this.font.width(this.title);
        int scale = titleWidth * 2 <= panelWidth - 110 ? 2 : 1;
        int titleY = top + EDGE + (subtitle == null ? (scale == 2 ? 4 : 8) : (scale == 2 ? 1 : 5));
        SheetArt.title(graphics, this.font, this.title, center, titleY, scale);
        int half = titleWidth * scale / 2;
        SheetArt.sprite(graphics, "laurel_left", center - half - 17, titleY + (scale == 2 ? 1 : -3), 11, 14);
        SheetArt.sprite(graphics, "laurel_right", center + half + 6, titleY + (scale == 2 ? 1 : -3), 11, 14);

        ItemStack emblem = emblem();
        if (!emblem.isEmpty()) {
            graphics.item(emblem, left + EDGE + 6, top + EDGE + 4);
        }

        if (subtitle != null) {
            Boolean verdict = verdict();
            int mark = verdict == null ? 0 : 12;
            int width = Math.min(panelWidth - 80, this.font.width(subtitle) + mark + 28);
            int x = center - width / 2;
            int y = top + EDGE - 1 + BAND - RIBBON / 2;
            SheetArt.sprite(graphics, "ribbon", x, y, width, RIBBON);
            int textX = center - (this.font.width(subtitle) + mark) / 2;
            if (verdict != null) {
                if (verdict) {
                    SheetArt.sprite(graphics, "check", textX, y + 2, 9, 8);
                } else {
                    SheetArt.sprite(graphics, "cross", textX, y + 2, 8, 8);
                }
            }
            graphics.text(this.font, subtitle, textX + mark, y + 2, SheetArt.INK, false);
        }

        content(graphics, contentX, contentY, contentWidth);
        super.extractRenderState(graphics);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.minecraft != null && (this.minecraft.options.keyInventory.matches(event) || VillagerCivilizationClient.SHEET_KEY.matches(event))) {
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
