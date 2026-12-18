package net.villagercivilization.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.villagercivilization.network.CitizenSheetPayload;
import net.villagercivilization.reputation.ReputationLevel;

import java.util.ArrayList;
import java.util.List;

/**
 * A ficha do aldeão (seção 13). No alto, o retrato e as cinco necessidades, em ícones; embaixo,
 * o perfil, a família e a moradia de um lado, e do outro o que ele pensa de quem olha, com as
 * lembranças numa lista que rola. Em telas baixas, a família sobe para o lado das necessidades,
 * as linhas se juntam e sai o que a fita do subtítulo já diz (a profissão e a vila).
 */
public final class CitizenSheetScreen extends SheetScreen {

    private static final int PORTRAIT_WIDTH = 46;
    private static final int FAMILY_WIDTH = 150;
    private static final int MEMORY_LINE = 9;
    private static final int SCROLL_WIDTH = 6;

    private final CitizenSheetPayload sheet;

    private SheetRows profile;
    private SheetRows family;
    private int profileHeight;
    private int familyHeight;
    /** A família cabe embaixo do perfil, como no desenho da ficha, ou sobe para o alto? */
    private boolean tall;
    private int statusHeight;
    private int lowerHeight;
    private List<FormattedCharSequence> friends = List.of();

    private final List<List<FormattedCharSequence>> memories = new ArrayList<>();
    private int memoriesHeight;
    private int scroll;
    /** Onde a lista de lembranças foi desenhada, para a roda do mouse. */
    private int listX;
    private int listY;
    private int listWidth;
    private int listHeight;

    public CitizenSheetScreen(CitizenSheetPayload sheet) {
        super(Component.literal(sheet.firstName() + " " + sheet.surname()));
        this.sheet = sheet;
    }

    @Override
    protected int wantedWidth() {
        return 420;
    }

    @Override
    protected Component subtitle() {
        Component profession = professionName(sheet.profession());
        return sheet.village().isEmpty() ? profession
                : Component.translatable("villagercivilization.sheet.subtitle", profession, sheet.village());
    }

    @Override
    protected ItemStack emblem() {
        return new ItemStack(Items.EMERALD);
    }

    @Override
    protected void init() {
        super.init();
        // A conversa: o servidor responde com o cumprimento, que abre a tela de conversa.
        Component talk = Component.translatable("villagercivilization.talk.button.talk");
        int talkWidth = this.font.width(talk) + 10;
        addRenderableWidget(net.minecraft.client.gui.components.Button.builder(talk,
                        pressed -> net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                                new net.villagercivilization.network.CitizenActionPayload(sheet.entityId(), net.villagercivilization.social.Dialogue.GREET)))
                .bounds(left + panelWidth - EDGE - 18 - talkWidth - 4, top + EDGE + 5, talkWidth, 13).build());
    }

    @Override
    protected int layout(int width, int room) {
        int column = (width - GAP) / 2;
        int familyWidth = Math.min(FAMILY_WIDTH, width / 2);

        // Primeiro como no desenho da ficha; se a tela não tem altura para isso, a versão enxuta.
        this.tall = true;
        this.statusHeight = 61;
        profileRows(column - 8);
        familyRows(column - 8);
        if (statusHeight + GAP + profileHeight + GAP + familyHeight > room) {
            this.tall = false;
            this.statusHeight = 56;
            profileRows(column - 8);
            familyRows(familyWidth - 8);
        }

        int upper = tall ? statusHeight : Math.max(statusHeight, familyHeight);
        int left = tall ? profileHeight + GAP + familyHeight : profileHeight;
        this.lowerHeight = Math.max(left, 96);
        if (upper + GAP + lowerHeight > room) {
            this.lowerHeight = Math.max(60, room - upper - GAP);
        }

        this.friends = sheet.friends().isEmpty() ? List.of() : this.font.split(Component.empty()
                .append(Component.empty().append(label("friends")).append(": ").withColor(SheetArt.INK))
                .append(Component.literal(String.join(", ", sheet.friends())).withColor(SheetArt.INK_SOFT)), column - 8);

        // As lembranças quebram na largura da lista, já sem o ícone e a barra de rolagem.
        int memoryWidth = column - 8 - 14 - SCROLL_WIDTH - 3;
        memories.clear();
        this.memoriesHeight = 0;
        for (CitizenSheetPayload.MemoryLine line : sheet.memories()) {
            List<FormattedCharSequence> lines = this.font.split(memoryText(line), memoryWidth);
            memories.add(lines);
            this.memoriesHeight += lines.size() * MEMORY_LINE + 4;
        }
        return upper + GAP + lowerHeight;
    }

    private void profileRows(int width) {
        this.profile = new SheetRows(this.font, width, tall, !tall);
        profile.text(label("gender"), Component.translatable("villagercivilization.gender." + sheet.gender()));
        profile.text(label("age"), Component.translatable("villagercivilization.sheet.years", sheet.age()));
        if (tall) {
            profile.text(label("profession"), professionName(sheet.profession()));
        }
        if (!sheet.origin().isEmpty()) {
            profile.text(label("origin"), Component.literal(sheet.origin()));
        }
        profile.text(label("personality"), sheet.traits().isEmpty()
                ? Component.translatable("villagercivilization.trait.balanced")
                : join(sheet.traits().stream().map(trait -> (Component) Component.translatable("villagercivilization.trait." + trait)).toList()));
        profile.text(label("likes"), join(sheet.favoriteFoods().stream().map(CitizenSheetScreen::itemName).toList()));
        profile.text(label("activity"), Component.translatable("villagercivilization.activity." + sheet.favoriteActivity()));
        this.profileHeight = SheetArt.PLATE + profile.layout() + 5;
    }

    private void familyRows(int width) {
        this.family = new SheetRows(this.font, width, tall, !tall);
        if (tall && !sheet.village().isEmpty()) {
            family.text(label("village"), Component.literal(sheet.village()));
        }
        family.text(label("home"), sheet.house() == CitizenSheetPayload.HOMELESS
                ? Component.translatable("villagercivilization.sheet.homeless")
                : Component.translatable("villagercivilization.sheet.house", sheet.house()));
        if (!sheet.partner().isEmpty()) {
            family.text(label("partner"), Component.literal(sheet.partner()));
        }
        if (!sheet.parents().isEmpty()) {
            family.text(label("parents"), Component.literal(String.join(", ", sheet.parents())));
        }
        if (!sheet.children().isEmpty()) {
            family.text(label("children"), Component.literal(String.join(", ", sheet.children())));
        }
        this.familyHeight = SheetArt.PLATE + family.layout() + 5;
    }

    @Override
    protected void content(GuiGraphicsExtractor graphics, int x, int y, int width) {
        int column = (width - GAP) / 2;
        int right = x + width - column;

        int upper;
        if (tall) {
            upper = statusHeight;
            status(graphics, x, y, width);
        } else {
            int familyWidth = Math.min(FAMILY_WIDTH, width / 2);
            upper = Math.max(statusHeight, familyHeight);
            status(graphics, x, y, width - familyWidth - GAP);
            section(graphics, x + width - familyWidth, y, familyWidth, upper, label("family"), family);
        }

        int lower = y + upper + GAP;
        if (tall) {
            section(graphics, x, lower, column, profileHeight, label("profile"), profile);
            section(graphics, x, lower + profileHeight + GAP, column, lowerHeight - profileHeight - GAP, label("family"), family);
        } else {
            section(graphics, x, lower, column, lowerHeight, label("profile"), profile);
        }
        relationship(graphics, right, lower, column, lowerHeight);
    }

    private void section(GuiGraphicsExtractor graphics, int x, int y, int width, int height, Component title, SheetRows rows) {
        SheetArt.box(graphics, x, y + SheetArt.PLATE - 2, width, height - SheetArt.PLATE + 2);
        SheetArt.plate(graphics, this.font, x, y, width, title);
        rows.draw(graphics, x + 4, y + SheetArt.PLATE + 2);
    }

    /** O retrato e as cinco necessidades, cada uma com dez ícones. */
    private void status(GuiGraphicsExtractor graphics, int x, int y, int width) {
        SheetArt.box(graphics, x, y, width, statusHeight);
        int portraitX = x + 3;
        int portraitY = y + 3;
        int portraitHeight = statusHeight - 6;
        SheetArt.sprite(graphics, "portrait", portraitX, portraitY, PORTRAIT_WIDTH, portraitHeight);
        Entity entity = this.minecraft == null || this.minecraft.level == null ? null : this.minecraft.level.getEntity(sheet.entityId());
        if (entity instanceof LivingEntity living) {
            SheetArt.entity(graphics, living, portraitX + 3, portraitY + 3, portraitX + PORTRAIT_WIDTH - 3,
                    portraitY + portraitHeight - 3, living.isBaby() ? 42.0f : 25.0f);
        } else {
            SheetArt.head(graphics, portraitX + (PORTRAIT_WIDTH - 32) / 2, portraitY + (portraitHeight - 44) / 2, 4);
        }

        String[] keys = {"satisfaction", "hunger", "energy", "safety", "social"};
        int[] values = {sheet.needs().satisfaction(), sheet.needs().hunger(), sheet.needs().energy(),
                sheet.needs().safety(), sheet.needs().social()};
        SheetArt.Meter[] meters = {SheetArt.Meter.SMILE, SheetArt.Meter.FOOD, SheetArt.Meter.BOLT,
                SheetArt.Meter.ARMOR, SheetArt.Meter.HEART};
        int labelWidth = 0;
        for (String key : keys) {
            labelWidth = Math.max(labelWidth, this.font.width(label(key)) + 8);
        }
        int labelX = portraitX + PORTRAIT_WIDTH + 5;
        int iconsX = labelX + labelWidth + 4;
        // Os ícones se espalham pelo espaço que houver, como no desenho da ficha.
        int step = Math.clamp((x + width - 4 - iconsX - SheetArt.ICON) / 9, SheetArt.ICON, 20);
        int pitch = (statusHeight - 6) / keys.length;
        int rowY = y + (statusHeight - pitch * keys.length) / 2 + (pitch - 10) / 2;
        for (int n = 0; n < keys.length; n++) {
            SheetArt.sprite(graphics, "label", labelX, rowY, labelWidth, 10);
            graphics.centeredText(this.font, label(keys[n]), labelX + labelWidth / 2, rowY + 1, SheetArt.WHITE);
            SheetArt.meter(graphics, meters[n], iconsX, rowY, step, values[n]);
            rowY += pitch;
        }
    }

    /** A opinião sobre quem olha e, embaixo, o que ele lembra dessa pessoa. */
    private void relationship(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        SheetArt.box(graphics, x, y + SheetArt.PLATE - 2, width, height - SheetArt.PLATE + 2);
        SheetArt.plate(graphics, this.font, x, y, width, label("relationship"));

        int innerX = x + 4;
        int innerWidth = width - 8;
        int row = y + SheetArt.PLATE + 3;
        graphics.text(this.font, Component.empty().append(label("reputation")).append(":"), innerX, row, SheetArt.INK, false);
        row += SheetRows.LINE + 1;

        int reputation = sheet.reputation();
        Component opinion = Component.translatable("villagercivilization.reputation." + ReputationLevel.of(reputation).id())
                .append(" (" + (reputation > 0 ? "+" : "") + reputation + ")").withStyle(ChatFormatting.BOLD);
        SheetArt.sprite(graphics, "pill", innerX, row, innerWidth, 13);
        graphics.text(this.font, opinion, innerX + 5, row + 3,
                reputation >= 25 ? SheetArt.GOOD : reputation <= -25 ? SheetArt.BAD : SheetArt.NEUTRAL);
        row += 13 + 3;

        for (FormattedCharSequence line : friends) {
            graphics.text(this.font, line, innerX, row, 0xFFFFFFFF, false);
            row += SheetRows.LINE;
        }
        if (!friends.isEmpty()) {
            row += 2;
        }

        SheetArt.sprite(graphics, "label", innerX, row, innerWidth, 10);
        graphics.text(this.font, label("memories_title"), innerX + 5, row + 1, SheetArt.WHITE);
        row += 10 + 2;

        this.listX = innerX;
        this.listY = row;
        this.listWidth = innerWidth;
        this.listHeight = y + height - 3 - row;
        if (memories.isEmpty()) {
            graphics.text(this.font, label("no_memories"), innerX + 1, row + 1, SheetArt.INK_FAINT, false);
            return;
        }

        int overflow = Math.max(0, memoriesHeight - listHeight);
        this.scroll = Math.clamp(scroll, 0, overflow);
        graphics.enableScissor(listX, listY, listX + listWidth, listY + listHeight);
        int lineY = listY - scroll;
        for (List<FormattedCharSequence> lines : memories) {
            int entry = lines.size() * MEMORY_LINE;
            SheetArt.sprite(graphics, "eye", listX, lineY + (entry - 6) / 2, 11, 7);
            for (int n = 0; n < lines.size(); n++) {
                graphics.text(this.font, lines.get(n), listX + 14, lineY + n * MEMORY_LINE, SheetArt.INK_SOFT, false);
            }
            lineY += entry + 2;
            graphics.fill(listX, lineY, listX + listWidth - SCROLL_WIDTH - 2, lineY + 1, SheetArt.RULE);
            lineY += 2;
        }
        graphics.disableScissor();

        if (overflow > 0) {
            int trackX = listX + listWidth - SCROLL_WIDTH;
            SheetArt.sprite(graphics, "scroll_track", trackX, listY, SCROLL_WIDTH, listHeight);
            int thumb = Math.max(8, listHeight * listHeight / memoriesHeight);
            int thumbY = listY + (listHeight - thumb) * scroll / overflow;
            SheetArt.sprite(graphics, "scroll_thumb", trackX, thumbY, SCROLL_WIDTH, thumb);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= listX && mouseX < listX + listWidth && mouseY >= listY && mouseY < listY + listHeight) {
            this.scroll = Math.clamp(scroll - (int) Math.round(scrollY * MEMORY_LINE * 2), 0, Math.max(0, memoriesHeight - listHeight));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private static Component label(String key) {
        return Component.translatable("villagercivilization.sheet." + key);
    }

    /** As profissões seguem a chave vanilla {@code entity.<mod>.villager.<profissão>}; as de outros mods também. */
    static Component professionName(String id) {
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

    /** "Viu você agredir Helena Pinheiro", montado das chaves de fonte e de acontecimento. */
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

    /** Fechar a tela solta o cidadão, que estava parado atendendo. */
    @Override
    public void onClose() {
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new net.villagercivilization.network.CitizenActionPayload(sheet.entityId(), net.villagercivilization.social.Dialogue.RELEASE));
        super.onClose();
    }
}
