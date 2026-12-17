package net.villagercivilization.road;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.villagercivilization.citizen.CitizenProfile;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * As ligações de uma vila com as outras: as estradas conferidas, o porto e a situação das
 * estradas (se houve assalto, se foram patrulhadas). Vai salvo junto com a vila.
 */
public final class VillageLinks {

    /**
     * Uma ligação conferida até outra vila.
     *
     * @param to     a outra vila
     * @param sea    por mar, de porto a porto; senão, por estrada
     * @param length o comprimento do caminho, em blocos
     * @param path   pontos do caminho, daqui até lá, um a cada poucos blocos (vazio por mar)
     */
    public record Link(UUID to, boolean sea, int length, List<Long> path) {
        public static final Codec<Link> CODEC = RecordCodecBuilder.create(i -> i.group(
                CitizenProfile.UUID_CODEC.fieldOf("to").forGetter(Link::to),
                Codec.BOOL.optionalFieldOf("sea", false).forGetter(Link::sea),
                Codec.INT.fieldOf("length").forGetter(Link::length),
                Codec.LONG.listOf().optionalFieldOf("path", List.of()).forGetter(Link::path)
        ).apply(i, Link::new));
    }

    public static final Codec<VillageLinks> CODEC = RecordCodecBuilder.create(i -> i.group(
            Link.CODEC.listOf().optionalFieldOf("links", List.of()).forGetter(VillageLinks::all),
            Codec.LONG.optionalFieldOf("port").forGetter(VillageLinks::port),
            Codec.BOOL.optionalFieldOf("raided", false).forGetter(VillageLinks::raided),
            Codec.LONG.optionalFieldOf("safe_until", 0L).forGetter(VillageLinks::safeUntil)
    ).apply(i, VillageLinks::new));

    private final Map<UUID, Link> links = new LinkedHashMap<>();
    private Optional<Long> port;
    private boolean raided;
    private long safeUntil;

    public VillageLinks() {
        this(List.of(), Optional.empty(), false, 0L);
    }

    private VillageLinks(List<Link> links, Optional<Long> port, boolean raided, long safeUntil) {
        links.forEach(link -> this.links.put(link.to(), link));
        this.port = port;
        this.raided = raided;
        this.safeUntil = safeUntil;
    }

    public List<Link> all() {
        return List.copyOf(links.values());
    }

    public Optional<Link> to(UUID village) {
        return Optional.ofNullable(links.get(village));
    }

    public void put(Link link) {
        links.put(link.to(), link);
    }

    public void remove(UUID village) {
        links.remove(village);
    }

    /** A posição empacotada do bloco do Porto, se a vila tem um. */
    public Optional<Long> port() {
        return port;
    }

    public void setPort(Optional<Long> port) {
        this.port = port;
    }

    /** Se alguém desta vila foi assaltado na estrada e ninguém patrulhou desde então. */
    public boolean raided() {
        return raided;
    }

    public void setRaided(boolean raided) {
        this.raided = raided;
    }

    /** Até quando as estradas desta vila estão seguras, por terem sido patrulhadas. */
    public long safeUntil() {
        return safeUntil;
    }

    public void setSafeUntil(long safeUntil) {
        this.safeUntil = safeUntil;
    }
}
