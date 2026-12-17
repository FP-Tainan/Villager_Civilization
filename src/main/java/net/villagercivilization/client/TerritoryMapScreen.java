package net.villagercivilization.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.villagercivilization.network.TerritoryMapPayload;

import java.util.ArrayList;
import java.util.List;

/**
 * O mapa territorial (seção 13): as vilas que a vila conhece, cada uma com o território na cor
 * do reino, as estradas e as ligações por mar entre elas, e onde o jogador está.
 */
public class TerritoryMapScreen extends SheetScreen {

    /** As cores dos reinos, na ordem em que aparecem no mapa; a vila independente é cinza. */
    private static final int[] REALMS = {0xFFB8402E, 0xFF2F6FB0, 0xFF3C8C46, 0xFF8A4FA8, 0xFFC08A1E, 0xFF2E8F8F};
    private static final int FREE = 0xFF7A7468;
    private static final int ROAD = 0xFF6B4A22;
    private static final int SEA = 0xFF2F6FB0;
    private static final int PAPER = 0xFFE9DDB6;
    private static final int LEGEND = 12;
    /** O mapa nunca mostra menos que isto de mundo, para uma vila só não ocupar a tela toda. */
    private static final int MIN_SPAN = 256;

    private final TerritoryMapPayload map;
    private int mapHeight;

    public TerritoryMapScreen(TerritoryMapPayload map) {
        super(Component.translatable("villagercivilization.map.title"));
        this.map = map;
    }

    @Override
    protected int wantedWidth() {
        return 360;
    }

    @Override
    protected Component subtitle() {
        return Component.literal(map.village());
    }

    @Override
    protected ItemStack emblem() {
        return new ItemStack(Items.FILLED_MAP);
    }

    @Override
    protected int layout(int width, int room) {
        this.mapHeight = Math.clamp(room - LEGEND - GAP, 60, 190);
        return mapHeight + GAP + LEGEND;
    }

    @Override
    protected void content(GuiGraphicsExtractor graphics, int x, int y, int width) {
        SheetArt.box(graphics, x, y, width, mapHeight);
        int x0 = x + 3;
        int y0 = y + 3;
        int w = width - 6;
        int h = mapHeight - 6;
        graphics.fill(x0, y0, x0 + w, y0 + h, PAPER);
        if (map.places().isEmpty()) {
            return;
        }

        // A escala: tudo o que o mapa mostra, com os territórios inteiros e uma margem para os nomes.
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (TerritoryMapPayload.Place place : map.places()) {
            minX = Math.min(minX, place.x() - place.radius());
            maxX = Math.max(maxX, place.x() + place.radius());
            minZ = Math.min(minZ, place.z() - place.radius());
            maxZ = Math.max(maxZ, place.z() + place.radius());
        }
        double spanX = Math.max(MIN_SPAN, maxX - minX);
        double spanZ = Math.max(MIN_SPAN, maxZ - minZ);
        double scale = Math.min((w - 60) / spanX, (h - 30) / spanZ);
        double midX = (minX + maxX) / 2.0;
        double midZ = (minZ + maxZ) / 2.0;
        int cx = x0 + w / 2;
        int cy = y0 + h / 2 - 4;

        graphics.enableScissor(x0, y0, x0 + w, y0 + h);
        int[] px = new int[map.places().size()];
        int[] py = new int[map.places().size()];
        for (int n = 0; n < map.places().size(); n++) {
            TerritoryMapPayload.Place place = map.places().get(n);
            px[n] = cx + (int) Math.round((place.x() - midX) * scale);
            py[n] = cy + (int) Math.round((place.z() - midZ) * scale);
            disc(graphics, px[n], py[n], Math.max(4, (int) Math.round(place.radius() * scale)), translucent(color(place.realm())));
        }
        for (TerritoryMapPayload.Route route : map.routes()) {
            if (route.from() < px.length && route.to() < px.length) {
                line(graphics, px[route.from()], py[route.from()], px[route.to()], py[route.to()], route.sea() ? SEA : ROAD, route.sea());
            }
        }
        for (int n = 0; n < map.places().size(); n++) {
            TerritoryMapPayload.Place place = map.places().get(n);
            int size = place.capital() ? 3 : 2;
            graphics.fill(px[n] - size, py[n] - size, px[n] + size + 1, py[n] + size + 1, SheetArt.INK);
            graphics.fill(px[n] - size + 1, py[n] - size + 1, px[n] + size, py[n] + size, place.capital() ? 0xFFF2C744 : color(place.realm()));
            Component name = Component.literal(place.name());
            graphics.text(this.font, name, px[n] - this.font.width(name) / 2, py[n] + size + 3, n == 0 ? SheetArt.INK : SheetArt.INK_SOFT, false);
        }
        // O jogador: um ponto branco de borda escura.
        int playerX = cx + (int) Math.round((map.playerX() - midX) * scale);
        int playerY = cy + (int) Math.round((map.playerZ() - midZ) * scale);
        graphics.fill(playerX - 2, playerY - 2, playerX + 3, playerY + 3, 0xFF000000);
        graphics.fill(playerX - 1, playerY - 1, playerX + 2, playerY + 2, 0xFFFFFFFF);
        graphics.disableScissor();

        legend(graphics, x, y + mapHeight + GAP + 2, width);
    }

    /** A legenda: os reinos do mapa, as terras livres, a estrada e o mar. */
    private void legend(GuiGraphicsExtractor graphics, int x, int y, int width) {
        List<String> realms = new ArrayList<>();
        boolean free = false;
        for (TerritoryMapPayload.Place place : map.places()) {
            if (place.realm() < 0) {
                free = true;
            } else {
                while (realms.size() <= place.realm()) {
                    realms.add("");
                }
                realms.set(place.realm(), place.kingdom());
            }
        }
        int at = x + 2;
        for (int n = 0; n < realms.size(); n++) {
            at = entry(graphics, at, y, x + width, color(n), Component.literal(realms.get(n)), false);
        }
        if (free) {
            at = entry(graphics, at, y, x + width, FREE, Component.translatable("villagercivilization.map.free"), false);
        }
        at = entry(graphics, at, y, x + width, ROAD, Component.translatable("villagercivilization.map.road"), true);
        entry(graphics, at, y, x + width, SEA, Component.translatable("villagercivilization.map.sea"), true);
    }

    /** Uma entrada da legenda; devolve onde começa a próxima. O que não cabe na linha fica de fora. */
    private int entry(GuiGraphicsExtractor graphics, int x, int y, int limit, int color, Component label, boolean line) {
        int width = 10 + this.font.width(label) + 8;
        if (x + width > limit) {
            return x;
        }
        if (line) {
            graphics.fill(x, y + 3, x + 7, y + 5, color);
        } else {
            graphics.fill(x, y, x + 7, y + 7, SheetArt.INK);
            graphics.fill(x + 1, y + 1, x + 6, y + 6, color);
        }
        graphics.text(this.font, label, x + 10, y, SheetArt.INK_SOFT, false);
        return x + width;
    }

    private static int color(int realm) {
        return realm < 0 ? FREE : REALMS[realm % REALMS.length];
    }

    private static int translucent(int color) {
        return (color & 0x00FFFFFF) | 0x70000000;
    }

    private static void disc(GuiGraphicsExtractor graphics, int cx, int cy, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int half = (int) Math.sqrt(radius * radius - dy * dy);
            graphics.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
        }
    }

    /** Uma linha de dois pontos de espessura; tracejada para o mar. */
    private static void line(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int color, boolean dashed) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int n = 0; n <= steps; n++) {
            if (dashed && (n / 4) % 2 == 1) {
                continue;
            }
            int x = x0 + (steps == 0 ? 0 : (x1 - x0) * n / steps);
            int y = y0 + (steps == 0 ? 0 : (y1 - y0) * n / steps);
            graphics.fill(x, y, x + 2, y + 2, color);
        }
    }
}
