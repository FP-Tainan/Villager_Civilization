package net.villagercivilization.housing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.villagercivilization.citizen.CitizenProfile;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Uma residência (seção 05): uma unidade de moradia, e não uma cama solta.
 *
 * <p>Há dois jeitos de uma casa existir. A <b>registrada</b> é a que o jogador marcou com o
 * bloco de Registro de Residência; a âncora dela é o bloco. A <b>reconhecida</b> é uma casa que
 * já estava no mundo (a de uma vila gerada, por exemplo) e foi encontrada a partir da cama de um
 * aldeão; a âncora dela é essa cama. As duas são medidas pela mesma varredura ({@link HouseScanner}).
 */
public final class HouseData {

    public static final Codec<HouseData> CODEC = RecordCodecBuilder.create(i -> i.group(
            CitizenProfile.UUID_CODEC.fieldOf("id").forGetter(HouseData::id),
            Codec.INT.fieldOf("number").forGetter(HouseData::number),
            Codec.STRING.fieldOf("dimension").forGetter(HouseData::dimension),
            Codec.LONG.fieldOf("anchor").forGetter(HouseData::anchor),
            Codec.BOOL.fieldOf("registered").forGetter(HouseData::registered),
            CitizenProfile.UUID_CODEC.optionalFieldOf("owner").forGetter(HouseData::owner),
            HouseScan.CODEC.fieldOf("scan").forGetter(HouseData::scan),
            CitizenProfile.UUID_CODEC.listOf().optionalFieldOf("residents", List.of()).forGetter(HouseData::residents),
            Codec.LONG.optionalFieldOf("scanned_at", 0L).forGetter(HouseData::scannedAt)
    ).apply(i, HouseData::new));

    private final UUID id;
    private final int number;
    private final String dimension;
    private long anchor;
    private boolean registered;
    private Optional<UUID> owner;
    private HouseScan scan;
    private final List<UUID> residents;
    private long scannedAt;

    public HouseData(UUID id, int number, String dimension, long anchor, boolean registered, Optional<UUID> owner,
                     HouseScan scan, List<UUID> residents, long scannedAt) {
        this.id = id;
        this.number = number;
        this.dimension = dimension;
        this.anchor = anchor;
        this.registered = registered;
        this.owner = owner;
        this.scan = scan;
        this.residents = new ArrayList<>(residents);
        this.scannedAt = scannedAt;
    }

    public UUID id() {
        return id;
    }

    /** Número da casa no mundo ("Casa 4"), dado em ordem de registro. */
    public int number() {
        return number;
    }

    public String dimension() {
        return dimension;
    }

    /** Posição empacotada ({@code BlockPos.asLong}) do bloco de registro ou da cama de onde a casa foi reconhecida. */
    public long anchor() {
        return anchor;
    }

    public boolean registered() {
        return registered;
    }

    /** A casa reconhecida passa a ter escritura: fica registrada, em nome de quem a lavrou. */
    public void claim(Optional<UUID> owner) {
        this.registered = true;
        this.owner = owner;
    }

    /** A âncora muda quando a cama que servia de âncora some e a casa ainda tem outra. */
    public void setAnchor(long anchor) {
        this.anchor = anchor;
    }

    /** O jogador que registrou a casa, se foi um jogador. */
    public Optional<UUID> owner() {
        return owner;
    }

    public HouseScan scan() {
        return scan;
    }

    public void setScan(HouseScan scan, long gameTime) {
        this.scan = scan;
        this.scannedAt = gameTime;
    }

    public long scannedAt() {
        return scannedAt;
    }

    /** UUIDs lógicos dos moradores. Cópia só de leitura. */
    public List<UUID> residents() {
        return List.copyOf(residents);
    }

    public int capacity() {
        return scan.beds().size();
    }

    public int freeBeds() {
        return Math.max(0, capacity() - residents.size());
    }

    /** A casa registrada precisa passar em tudo; a reconhecida só precisa ser fechada e ter cama. */
    public boolean valid() {
        return scan.problems(registered).isEmpty();
    }

    boolean addResident(UUID citizen) {
        if (residents.contains(citizen)) {
            return false;
        }
        return residents.add(citizen);
    }

    boolean removeResident(UUID citizen) {
        return residents.remove(citizen);
    }
}
