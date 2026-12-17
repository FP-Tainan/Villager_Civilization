package net.villagercivilization.settlement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.economy.Economy;
import net.villagercivilization.economy.VillageStock;

import net.villagercivilization.road.VillageLinks;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Uma vila (seção 08): identidade, centro e território próprios.
 *
 * <p>Há dois jeitos de uma vila existir. A <b>reconhecida</b> é uma comunidade que já estava no
 * mundo (uma vila gerada pelo jogo) e foi notada pelos cidadãos que vivem nela. A <b>fundada</b>
 * nasce de um Marco da Vila posto por um jogador; o centro dela é o marco. Um marco posto dentro
 * de uma vila reconhecida vira o marco dela, sem torná-la de ninguém. A vila gerada pelo jogo
 * ganha o marco sozinha, ao lado do sino, quando é reconhecida.
 *
 * <p>O território é um círculo no plano (a altura não conta). População, casas e reputação não
 * ficam guardadas aqui: são contadas do registro de cidadãos, que é a fonte de verdade. O que
 * fica aqui é o estoque comunitário, com o tesouro, e o último dia que a economia da vila rodou.
 */
public final class VillageData {

    public static final Codec<VillageData> CODEC = RecordCodecBuilder.create(i -> i.group(
            CitizenProfile.UUID_CODEC.fieldOf("id").forGetter(VillageData::id),
            Codec.STRING.fieldOf("name").forGetter(VillageData::name),
            Codec.STRING.fieldOf("dimension").forGetter(VillageData::dimension),
            Codec.LONG.fieldOf("center").forGetter(VillageData::center),
            Codec.INT.fieldOf("radius").forGetter(VillageData::radius),
            Codec.BOOL.optionalFieldOf("marked", false).forGetter(VillageData::marked),
            CitizenProfile.UUID_CODEC.optionalFieldOf("founder").forGetter(VillageData::founder),
            Codec.STRING.optionalFieldOf("founder_name", "").forGetter(VillageData::founderName),
            Codec.LONG.optionalFieldOf("founded_at", 0L).forGetter(VillageData::foundedAt),
            Codec.BOOL.optionalFieldOf("marker_offered", false).forGetter(VillageData::markerOffered),
            VillageStock.CODEC.optionalFieldOf("stock").forGetter(village -> Optional.of(village.stock())),
            Codec.LONG.optionalFieldOf("last_day", -1L).forGetter(VillageData::lastDay),
            CitizenProfile.UUID_CODEC.listOf().optionalFieldOf("known", List.of()).forGetter(village -> List.copyOf(village.known)),
            CitizenProfile.UUID_CODEC.listOf().optionalFieldOf("visitors", List.of()).forGetter(village -> List.copyOf(village.visitors)),
            VillageLinks.CODEC.optionalFieldOf("links").forGetter(village -> Optional.of(village.links)),
            CitizenProfile.UUID_CODEC.optionalFieldOf("kingdom").forGetter(VillageData::kingdom)
    ).apply(i, VillageData::new));

    private final UUID id;
    private String name;
    private final String dimension;
    private long center;
    private int radius;
    private boolean marked;
    private final Optional<UUID> founder;
    private final String founderName;
    private final long foundedAt;
    private boolean markerOffered;
    private final VillageStock stock;
    private long lastDay;
    /** As outras vilas de que esta sabe (seção 09), e os jogadores que já estiveram aqui. */
    private final Set<UUID> known = new LinkedHashSet<>();
    private final Set<UUID> visitors = new LinkedHashSet<>();
    /** As estradas e o porto (0.7): por onde se vai daqui às outras vilas. */
    private final VillageLinks links;
    /** O reino da vila (0.8); vazio para a vila independente. */
    private Optional<UUID> kingdom;

    public VillageData(UUID id, String name, String dimension, long center, int radius, boolean marked,
                       Optional<UUID> founder, String founderName, long foundedAt) {
        // A vila nova começa com um pouco de comida e de esmeraldas, e o primeiro dia dela é o seguinte.
        this(id, name, dimension, center, radius, marked, founder, founderName, foundedAt, false,
                Optional.empty(), foundedAt / Economy.DAY, List.of(), List.of(), Optional.empty(), Optional.empty());
    }

    private VillageData(UUID id, String name, String dimension, long center, int radius, boolean marked,
                        Optional<UUID> founder, String founderName, long foundedAt, boolean markerOffered,
                        Optional<VillageStock> stock, long lastDay, List<UUID> known, List<UUID> visitors,
                        Optional<VillageLinks> links, Optional<UUID> kingdom) {
        this.kingdom = kingdom;
        this.links = links.orElseGet(VillageLinks::new);
        this.known.addAll(known);
        this.visitors.addAll(visitors);
        this.markerOffered = markerOffered;
        this.stock = stock.orElseGet(VillageStock::starting);
        this.lastDay = lastDay;
        this.id = id;
        this.name = name;
        this.dimension = dimension;
        this.center = center;
        this.radius = radius;
        this.marked = marked;
        this.founder = founder;
        this.founderName = founderName;
        this.foundedAt = foundedAt;
    }

    public UUID id() {
        return id;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String dimension() {
        return dimension;
    }

    /** Posição empacotada ({@code BlockPos.asLong}) do centro: o marco, o sino ou o lugar onde a vila foi notada. */
    public long center() {
        return center;
    }

    public BlockPos centerPos() {
        return BlockPos.of(center);
    }

    /** Raio do território, em blocos, a partir do centro. */
    public int radius() {
        return radius;
    }

    public void setRadius(int radius) {
        this.radius = radius;
    }

    /** Se a vila tem um Marco da Vila no centro. */
    public boolean marked() {
        return marked;
    }

    /** Põe ou tira o marco. Com o marco, o centro passa a ser ele. */
    public void setMarker(Optional<BlockPos> marker) {
        this.marked = marker.isPresent();
        marker.ifPresent(pos -> this.center = pos.asLong());
    }

    /** O jogador que fundou a vila; vazio para a vila reconhecida. */
    public Optional<UUID> founder() {
        return founder;
    }

    /** O nome do fundador no dia da fundação, para o painel não depender de ele estar no servidor. */
    public String founderName() {
        return founderName;
    }

    /** Se a vila reconhecida já ganhou o marco dela. Só ganha uma vez: quem o quebra fica sem. */
    public boolean markerOffered() {
        return markerOffered;
    }

    public void setMarkerOffered(boolean markerOffered) {
        this.markerOffered = markerOffered;
    }

    public long foundedAt() {
        return foundedAt;
    }

    /** O inventário comunitário e o tesouro. */
    public VillageStock stock() {
        return stock;
    }

    /** O último dia de jogo em que a economia desta vila rodou. */
    public long lastDay() {
        return lastDay;
    }

    public void setLastDay(long lastDay) {
        this.lastDay = lastDay;
    }

    public Optional<UUID> kingdom() {
        return kingdom;
    }

    public void setKingdom(Optional<UUID> kingdom) {
        this.kingdom = kingdom;
    }

    public VillageLinks links() {
        return links;
    }

    /** As vilas de que esta sabe, na ordem em que soube. */
    public List<UUID> known() {
        return List.copyOf(known);
    }

    public boolean knows(UUID village) {
        return known.contains(village);
    }

    /** Passa a saber de outra vila. Devolve se era novidade. */
    public boolean learn(UUID village) {
        return !village.equals(id) && known.add(village);
    }

    public boolean visitedBy(UUID player) {
        return visitors.contains(player);
    }

    /** Registra que o jogador esteve aqui. Devolve se foi a primeira vez. */
    public boolean visit(UUID player) {
        return visitors.add(player);
    }

    /** Distância no plano, ao quadrado, do centro até {@code pos}. */
    public double distanceSqr(BlockPos pos) {
        BlockPos c = centerPos();
        double dx = pos.getX() - c.getX();
        double dz = pos.getZ() - c.getZ();
        return dx * dx + dz * dz;
    }

    public boolean contains(String dimension, BlockPos pos) {
        return this.dimension.equals(dimension) && distanceSqr(pos) <= (double) radius * radius;
    }
}
