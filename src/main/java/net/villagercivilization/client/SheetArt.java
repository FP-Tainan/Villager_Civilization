package net.villagercivilization.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.villagercivilization.VillagerCivilization;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A arte das fichas: madeira, pergaminho, placas e ícones. Os sprites saem de
 * {@code tools/texturas/sheet.js}; corações, coxas e escudos são os da própria HUD do jogo.
 */
final class SheetArt {

    /** Texto sobre o pergaminho. */
    static final int INK = 0xFF2E1C0C;
    static final int INK_SOFT = 0xFF5B4020;
    static final int INK_FAINT = 0xFF85693A;
    static final int RULE = 0xFFC9B27E;
    /** Texto sobre a madeira. */
    static final int WHITE = 0xFFFFF4D8;

    static final int GOOD = 0xFF4FC530;
    static final int BAD = 0xFFE0463A;
    static final int NEUTRAL = 0xFFFFD23A;
    /** As mesmas três, escuras, para texto sem sombra sobre o pergaminho. */
    static final int GOOD_INK = 0xFF2B7A1A;
    static final int BAD_INK = 0xFFA8261C;

    static final int PLATE = 13;
    static final int ICON = 9;

    private static final Identifier VILLAGER = Identifier.withDefaultNamespace("textures/entity/villager/villager.png");

    /** Uma fileira de dez ícones: os cheios por cima dos vazios. */
    enum Meter {
        SMILE(mod("smile_full"), mod("smile_empty")),
        FOOD(Identifier.withDefaultNamespace("hud/food_full"), Identifier.withDefaultNamespace("hud/food_empty")),
        BOLT(mod("bolt_full"), mod("bolt_empty")),
        ARMOR(Identifier.withDefaultNamespace("hud/armor_full"), Identifier.withDefaultNamespace("hud/armor_empty")),
        HEART(Identifier.withDefaultNamespace("hud/heart/full"), Identifier.withDefaultNamespace("hud/heart/container"));

        private final Identifier full;
        private final Identifier empty;

        Meter(Identifier full, Identifier empty) {
            this.full = full;
            this.empty = empty;
        }
    }

    private SheetArt() {
    }

    static Identifier mod(String name) {
        return VillagerCivilization.id("sheet/" + name);
    }

    static void sprite(GuiGraphicsExtractor graphics, String name, int x, int y, int width, int height) {
        graphics.blitSprite(GuiPipeline.TEXTURED, mod(name), x, y, width, height);
    }

    /** A placa de madeira com o título de uma seção, entre duas estrelas. */
    static void plate(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, Component title) {
        sprite(graphics, "plate", x, y, width, PLATE);
        if (width >= font.width(title) + 30) {
            sprite(graphics, "star", x + 6, y + 4, 5, 5);
            sprite(graphics, "star", x + width - 11, y + 4, 5, 5);
        }
        graphics.centeredText(font, title, x + width / 2, y + 3, WHITE);
    }

    static void box(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        sprite(graphics, "box", x, y, width, height);
    }

    /** Dez ícones para um valor de 0 a 100, com {@code step} pontos de um ao outro. */
    static void meter(GuiGraphicsExtractor graphics, Meter meter, int x, int y, int step, int value) {
        int filled = Math.clamp(Math.round(value / 10.0f), 0, 10);
        for (int n = 0; n < 10; n++) {
            graphics.blitSprite(GuiPipeline.TEXTURED, meter.empty, x + n * step, y, ICON, ICON);
            if (n < filled) {
                graphics.blitSprite(GuiPipeline.TEXTURED, meter.full, x + n * step, y, ICON, ICON);
            }
        }
    }

    /** Uma barra em gomos, de 0 a 100. */
    static void bar(GuiGraphicsExtractor graphics, int x, int y, int width, int percent, int color) {
        sprite(graphics, "bar", x, y, width, 9);
        int segments = Math.max(1, (width - 4) / 6);
        int room = width - 4;
        int filled = Math.round(segments * Math.clamp(percent, 0, 100) / 100.0f);
        for (int n = 0; n < filled; n++) {
            int x0 = x + 2 + n * room / segments;
            int x1 = x + 2 + (n + 1) * room / segments - 1;
            graphics.fill(x0, y + 2, x1, y + 7, color);
            graphics.fill(x0, y + 2, x1, y + 3, 0x50FFFFFF);
        }
    }

    /** O rosto de um aldeão, tirado da textura dele: 8x11 pontos vezes {@code scale}. */
    static void head(GuiGraphicsExtractor graphics, int x, int y, int scale) {
        graphics.blit(GuiPipeline.TEXTURED, VILLAGER, x, y, 8, 8, 8 * scale, 10 * scale, 8, 10, 64, 64);
        graphics.blit(GuiPipeline.TEXTURED, VILLAGER, x + 3 * scale, y + 7 * scale, 26, 2, 2 * scale, 4 * scale, 2, 4, 64, 64);
    }

    /** Uma das ilustrações de {@code textures/gui}, encolhida para caber. */
    static void scene(GuiGraphicsExtractor graphics, String name, int x, int y, int width, int height) {
        graphics.blit(GuiPipeline.TEXTURED, VillagerCivilization.id("textures/gui/" + name + ".png"), x, y, 0, 0, width, height, width, height);
    }

    /** Texto centrado e ampliado, para o título. */
    static void title(GuiGraphicsExtractor graphics, Font font, Component text, int centerX, int y, int scale) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(centerX, y);
        graphics.pose().scale(scale, scale);
        graphics.centeredText(font, text, 0, 0, WHITE);
        graphics.pose().popMatrix();
    }

    /** O próprio morador, de corpo inteiro, como o jogador aparece no inventário. */
    static void entity(GuiGraphicsExtractor graphics, LivingEntity entity, int x0, int y0, int x1, int y1, float size) {
        EntityRenderState state = Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(entity, 1.0f);
        state.lightCoords = 15728880;
        state.shadowPieces.clear();
        state.outlineColor = 0;
        state.nameTag = null;
        if (state instanceof LivingEntityRenderState living) {
            living.bodyRot = 205.0f;
            living.yRot = 8.0f;
            living.xRot = 0.0f;
            living.boundingBoxWidth /= living.scale;
            living.boundingBoxHeight /= living.scale;
            living.scale = 1.0f;
        }
        Quaternionf tilt = new Quaternionf().rotateX((float) Math.toRadians(-8));
        Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI).mul(tilt);
        Vector3f translation = new Vector3f(0, state.boundingBoxHeight / 2.0f + 0.0625f, 0);
        graphics.entity(state, size, translation, rotation, tilt, x0, y0, x1, y1);
    }
}
