package net.villagercivilization.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.villagercivilization.network.CitizenActionPayload;
import net.villagercivilization.network.DialoguePayload;
import net.villagercivilization.reputation.ReputationLevel;
import net.villagercivilization.social.Dialogue;

import java.util.List;

/**
 * A conversa com um cidadão: o retrato, o que ele pensa de quem fala, a fala dele, e o que o
 * jogador pode fazer em seguida. Cada botão pergunta ao servidor; a resposta troca a fala.
 */
public final class TalkScreen extends SheetScreen {

    private static final int PORTRAIT_WIDTH = 46;
    private static final int PORTRAIT_HEIGHT = 61;
    private static final int PILL = 13;
    private static final int BUTTON = 14;

    private DialoguePayload talk;
    private List<FormattedCharSequence> lines = List.of();
    private int bodyHeight;

    public TalkScreen(DialoguePayload talk) {
        super(Component.literal(talk.name()));
        this.talk = talk;
    }

    public int entityId() {
        return talk.entityId();
    }

    /** Fechar a tela solta o cidadão, que estava parado atendendo. */
    @Override
    public void onClose() {
        ClientPlayNetworking.send(new net.villagercivilization.network.CitizenActionPayload(talk.entityId(), net.villagercivilization.social.Dialogue.RELEASE));
        super.onClose();
    }

    /** Chegou outra fala do mesmo cidadão: troca o texto e a opinião, sem fechar a tela. */
    public void update(DialoguePayload talk) {
        this.talk = talk;
        rebuildWidgets();
    }

    @Override
    protected int wantedWidth() {
        return 340;
    }

    @Override
    protected Component subtitle() {
        return CitizenSheetScreen.professionName(talk.profession());
    }

    @Override
    protected ItemStack emblem() {
        return new ItemStack(Items.WRITABLE_BOOK);
    }

    @Override
    protected int layout(int width, int room) {
        int textWidth = width - PORTRAIT_WIDTH - 6 - GAP - 10;
        this.lines = this.font.split(talk.line(), textWidth);
        int speech = Math.max(PORTRAIT_HEIGHT + 6 - PILL - GAP, lines.size() * SheetRows.LINE + 9);
        this.bodyHeight = PILL + GAP + speech;
        return bodyHeight + GAP + talk.options().size() * (BUTTON + 2);
    }

    @Override
    protected void init() {
        super.init();
        // As respostas do jogador, uma por linha; o servidor responde com a fala seguinte.
        for (int n = 0; n < talk.options().size(); n++) {
            DialoguePayload.Option option = talk.options().get(n);
            addRenderableWidget(Button.builder(option.text(),
                            pressed -> ClientPlayNetworking.send(new net.villagercivilization.network.DialogueChoicePayload(talk.entityId(), talk.node(), option.id())))
                    .bounds(contentX, contentY + bodyHeight + GAP + n * (BUTTON + 2), contentWidth, BUTTON).build());
        }
        // A ficha dele, na linha da opinião.
        Component sheet = Component.translatable("villagercivilization.talk.button.sheet");
        int sheetWidth = this.font.width(sheet) + 10;
        addRenderableWidget(Button.builder(sheet, pressed -> ClientPlayNetworking.send(new CitizenActionPayload(talk.entityId(), Dialogue.SHEET)))
                .bounds(contentX + contentWidth - sheetWidth, contentY, sheetWidth, PILL).build());
    }

    @Override
    protected void content(GuiGraphicsExtractor graphics, int x, int y, int width) {
        int boxWidth = PORTRAIT_WIDTH + 6;
        SheetArt.box(graphics, x, y, boxWidth, bodyHeight);
        int portraitX = x + 3;
        int portraitY = y + 3 + (bodyHeight - 6 - PORTRAIT_HEIGHT + 6) / 2;
        int portraitHeight = PORTRAIT_HEIGHT - 6;
        SheetArt.sprite(graphics, "portrait", portraitX, portraitY, PORTRAIT_WIDTH, portraitHeight);
        Entity entity = this.minecraft == null || this.minecraft.level == null ? null : this.minecraft.level.getEntity(talk.entityId());
        if (entity instanceof LivingEntity living) {
            SheetArt.entity(graphics, living, portraitX + 3, portraitY + 3, portraitX + PORTRAIT_WIDTH - 3,
                    portraitY + portraitHeight - 3, living.isBaby() ? 42.0f : 25.0f);
        } else {
            SheetArt.head(graphics, portraitX + (PORTRAIT_WIDTH - 32) / 2, portraitY + (portraitHeight - 44) / 2, 4);
        }

        int right = x + boxWidth + GAP;
        int rightWidth = width - boxWidth - GAP;
        int reputation = talk.reputation();
        Component opinion = Component.translatable("villagercivilization.reputation." + ReputationLevel.of(reputation).id())
                .append(" (" + (reputation > 0 ? "+" : "") + reputation + ")").withStyle(ChatFormatting.BOLD);
        SheetArt.sprite(graphics, "pill", right, y, rightWidth - this.font.width(Component.translatable("villagercivilization.talk.button.sheet")) - 10 - GAP, PILL);
        graphics.text(this.font, opinion, right + 5, y + 3,
                reputation >= 25 ? SheetArt.GOOD : reputation <= -25 ? SheetArt.BAD : SheetArt.NEUTRAL);

        int speechY = y + PILL + GAP;
        SheetArt.box(graphics, right, speechY, rightWidth, bodyHeight - PILL - GAP);
        for (int n = 0; n < lines.size(); n++) {
            graphics.text(this.font, lines.get(n), right + 5, speechY + 5 + n * SheetRows.LINE, SheetArt.INK, false);
        }
    }
}
