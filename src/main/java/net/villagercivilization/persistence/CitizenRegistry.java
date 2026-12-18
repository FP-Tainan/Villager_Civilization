package net.villagercivilization.persistence;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.villagercivilization.VillagerCivilization;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Membership;
import net.villagercivilization.housing.HouseData;
import net.villagercivilization.kingdom.KingdomData;
import net.villagercivilization.trade.Shipment;
import net.villagercivilization.memory.EventRecord;
import net.villagercivilization.reputation.ReputationAction;
import net.villagercivilization.request.RequestData;
import net.villagercivilization.settlement.VillageData;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.UUID;

/**
 * O registro lógico de cidadãos do mundo inteiro: a fonte de verdade (seção 11).
 * Fica salvo junto do Overworld e vale para todas as dimensões, porque um cidadão
 * continua sendo a mesma pessoa se atravessar um portal.
 */
public final class CitizenRegistry extends SavedData {

    /** Versão do formato salvo; sobe quando o formato muda e uma migração passa a ser necessária. */
    public static final int SCHEMA = 6;

    /** Quantos acontecimentos o mundo guarda; passando disso, o mais antigo some (e as memórias dele com ele). */
    public static final int MAX_EVENTS = 4096;

    public static final Codec<CitizenRegistry> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("schema", SCHEMA).forGetter(registry -> SCHEMA),
            CitizenProfile.CODEC.listOf().optionalFieldOf("citizens", List.of())
                    .forGetter(registry -> List.copyOf(registry.citizens.values())),
            EventRecord.CODEC.listOf().optionalFieldOf("events", List.of())
                    .forGetter(registry -> List.copyOf(registry.events.values())),
            HouseData.CODEC.listOf().optionalFieldOf("houses", List.of())
                    .forGetter(registry -> List.copyOf(registry.houses.values())),
            VillageData.CODEC.listOf().optionalFieldOf("villages", List.of())
                    .forGetter(registry -> List.copyOf(registry.villages.values())),
            RequestData.CODEC.listOf().optionalFieldOf("requests", List.of())
                    .forGetter(registry -> List.copyOf(registry.requests.values())),
            KingdomData.CODEC.listOf().optionalFieldOf("kingdoms", List.of())
                    .forGetter(registry -> List.copyOf(registry.kingdoms.values())),
            Shipment.CODEC.listOf().optionalFieldOf("shipments", List.of())
                    .forGetter(registry -> List.copyOf(registry.shipments.values())),
            net.villagercivilization.intrigue.Intrigue.CODEC.listOf().optionalFieldOf("intrigues", List.of())
                    .forGetter(registry -> List.copyOf(registry.intrigues.values()))
    ).apply(i, CitizenRegistry::new));

    /** O tipo de correção não importa: os dados são deste mod; o 26.4 só não aceita nulo. */
    public static final SavedDataType<CitizenRegistry> TYPE = new SavedDataType<>(
            VillagerCivilization.id("citizens"), CitizenRegistry::new, CODEC, DataFixTypes.SAVED_DATA_RANDOM_SEQUENCES);

    private final Map<UUID, CitizenProfile> citizens = new LinkedHashMap<>();
    private final SequencedMap<UUID, EventRecord> events = new LinkedHashMap<>();

    private final Map<UUID, HouseData> houses = new LinkedHashMap<>();
    private final Map<UUID, VillageData> villages = new LinkedHashMap<>();
    private final Map<UUID, RequestData> requests = new LinkedHashMap<>();
    private final Map<UUID, KingdomData> kingdoms = new LinkedHashMap<>();
    private final Map<UUID, Shipment> shipments = new LinkedHashMap<>();
    /** As intrigas de cada vila (os marcos em volta, o palerma, a peça roubada), pela id da vila. */
    private final Map<UUID, net.villagercivilization.intrigue.Intrigue> intrigues = new LinkedHashMap<>();

    public CitizenRegistry() {
        Membership.changed();
    }

    private CitizenRegistry(int schema, List<CitizenProfile> profiles, List<EventRecord> events, List<HouseData> houses,
                            List<VillageData> villages, List<RequestData> requests, List<KingdomData> kingdoms,
                            List<Shipment> shipments, List<net.villagercivilization.intrigue.Intrigue> intrigues) {
        Membership.changed();
        intrigues.forEach(intrigue -> this.intrigues.put(intrigue.village(), intrigue));
        kingdoms.forEach(kingdom -> this.kingdoms.put(kingdom.id(), kingdom));
        shipments.forEach(shipment -> this.shipments.put(shipment.id(), shipment));
        if (schema > SCHEMA) {
            VillagerCivilization.LOGGER.warn("O registro de cidadãos foi salvo por uma versão mais nova (formato {}, este mod conhece até {}).", schema, SCHEMA);
        }
        for (CitizenProfile profile : profiles) {
            this.citizens.put(profile.id(), profile);
        }
        for (EventRecord event : events) {
            this.events.put(event.id(), event);
        }
        for (HouseData house : houses) {
            this.houses.put(house.id(), house);
        }
        for (VillageData village : villages) {
            this.villages.put(village.id(), village);
        }
        for (RequestData request : requests) {
            this.requests.put(request.id(), request);
        }
    }

    public static CitizenRegistry get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public Optional<CitizenProfile> find(UUID id) {
        return Optional.ofNullable(citizens.get(id));
    }

    /** Guarda um cidadão novo. Se o id já existe, o registro antigo vale: ninguém é duplicado. */
    public CitizenProfile add(CitizenProfile profile) {
        Membership.changed();
        CitizenProfile existing = citizens.putIfAbsent(profile.id(), profile);
        if (existing != null) {
            return existing;
        }
        setDirty();
        return profile;
    }

    public Collection<CitizenProfile> all() {
        return Collections.unmodifiableCollection(citizens.values());
    }

    public int size() {
        return citizens.size();
    }

    public Optional<EventRecord> findEvent(UUID id) {
        return Optional.ofNullable(events.get(id));
    }

    /** Do mais antigo para o mais novo. */
    public Collection<EventRecord> events() {
        return Collections.unmodifiableCollection(events.values());
    }

    public void addEvent(EventRecord event) {
        events.put(event.id(), event);
        while (events.size() > MAX_EVENTS) {
            events.pollFirstEntry();
        }
        setDirty();
    }

    /**
     * O mesmo jogador, a mesma ação e a mesma vítima desde {@code since}: é a mesma briga, não outro crime.
     * Só olha os acontecimentos mais recentes, que é onde uma briga em curso está.
     */
    public Optional<EventRecord> findOngoing(ReputationAction action, UUID author, Optional<UUID> victim, long since) {
        int looked = 0;
        for (EventRecord event : events.reversed().values()) {
            if (event.time() < since || ++looked > 64) {
                break;
            }
            if (event.action() == action && event.author().equals(author) && event.victim().equals(victim)) {
                return Optional.of(event);
            }
        }
        return Optional.empty();
    }

    public Optional<HouseData> findHouse(UUID id) {
        return Optional.ofNullable(houses.get(id));
    }

    public Collection<HouseData> houses() {
        return Collections.unmodifiableCollection(houses.values());
    }

    public void addHouse(HouseData house) {
        houses.put(house.id(), house);
        setDirty();
    }

    public void removeHouse(UUID id) {
        if (houses.remove(id) != null) {
            setDirty();
        }
    }

    public Optional<VillageData> findVillage(UUID id) {
        return Optional.ofNullable(villages.get(id));
    }

    public Collection<VillageData> villages() {
        return Collections.unmodifiableCollection(villages.values());
    }

    public void addVillage(VillageData village) {
        villages.put(village.id(), village);
        setDirty();
    }

    /** As intrigas de uma vila, se já há alguma anotada; não cria. */
    public net.villagercivilization.intrigue.@org.jspecify.annotations.Nullable Intrigue intrigue(UUID village) {
        return intrigues.get(village);
    }

    /** As intrigas de uma vila, criando a folha em branco na primeira vez. */
    public net.villagercivilization.intrigue.Intrigue intrigueOf(UUID village) {
        return intrigues.computeIfAbsent(village, net.villagercivilization.intrigue.Intrigue::new);
    }

    public Collection<net.villagercivilization.intrigue.Intrigue> intrigues() {
        return intrigues.values();
    }

    public void removeVillage(UUID id) {
        intrigues.remove(id);
        if (villages.remove(id) != null) {
            setDirty();
        }
    }

    public Optional<RequestData> findRequest(UUID id) {
        return Optional.ofNullable(requests.get(id));
    }

    /** Os pedidos do quadro, do mais antigo para o mais novo. Cópia: dá para encerrar pedidos enquanto se percorre. */
    public List<RequestData> requests() {
        return List.copyOf(requests.values());
    }

    public void addRequest(RequestData request) {
        requests.put(request.id(), request);
        setDirty();
    }

    public void removeRequest(UUID id) {
        if (requests.remove(id) != null) {
            setDirty();
        }
    }

    public Optional<KingdomData> findKingdom(UUID id) {
        return Optional.ofNullable(kingdoms.get(id));
    }

    /** Os reinos. Cópia: dá para tirar reinos enquanto se percorre. */
    public List<KingdomData> kingdoms() {
        return List.copyOf(kingdoms.values());
    }

    public void addKingdom(KingdomData kingdom) {
        kingdoms.put(kingdom.id(), kingdom);
        setDirty();
    }

    public void removeKingdom(UUID id) {
        if (kingdoms.remove(id) != null) {
            setDirty();
        }
    }

    /** As cargas em viagem entre vilas. Cópia: dá para entregar cargas enquanto se percorre. */
    public List<Shipment> shipments() {
        return List.copyOf(shipments.values());
    }

    public void addShipment(Shipment shipment) {
        shipments.put(shipment.id(), shipment);
        setDirty();
    }

    public void removeShipment(UUID id) {
        if (shipments.remove(id) != null) {
            setDirty();
        }
    }

    /** O próximo número de casa: um a mais que o maior já dado, para nenhum número se repetir. */
    public int nextHouseNumber() {
        int highest = 0;
        for (HouseData house : houses.values()) {
            highest = Math.max(highest, house.number());
        }
        return highest + 1;
    }
}
