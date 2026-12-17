package net.villagercivilization.citizen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Casa, família e vila de um cidadão (0.3 e 0.4): onde mora, com quem é casado, de quem é filho e de quem é pai.
 * Todos os vínculos são UUIDs lógicos; a casa é o id de uma {@code HouseData}.
 */
public final class HomeState {

    public static final Codec<HomeState> CODEC = RecordCodecBuilder.create(i -> i.group(
            CitizenProfile.UUID_CODEC.optionalFieldOf("house").forGetter(HomeState::house),
            CitizenProfile.UUID_CODEC.optionalFieldOf("partner").forGetter(HomeState::partner),
            CitizenProfile.UUID_CODEC.listOf().optionalFieldOf("parents", List.of()).forGetter(HomeState::parents),
            CitizenProfile.UUID_CODEC.listOf().optionalFieldOf("children", List.of()).forGetter(HomeState::children),
            CitizenProfile.UUID_CODEC.optionalFieldOf("village").forGetter(HomeState::village),
            Travel.CODEC.optionalFieldOf("travel").forGetter(HomeState::travel)
    ).apply(i, HomeState::new));

    private Optional<UUID> house;
    private Optional<UUID> partner;
    private final List<UUID> parents;
    private final List<UUID> children;
    private Optional<UUID> village;
    private Optional<Travel> travel;

    public HomeState() {
        this(Optional.empty(), Optional.empty(), List.of(), List.of(), Optional.empty());
    }

    public HomeState(Optional<UUID> house, Optional<UUID> partner, List<UUID> parents, List<UUID> children,
                     Optional<UUID> village) {
        this(house, partner, parents, children, village, Optional.empty());
    }

    public HomeState(Optional<UUID> house, Optional<UUID> partner, List<UUID> parents, List<UUID> children,
                     Optional<UUID> village, Optional<Travel> travel) {
        this.travel = travel;
        this.house = house;
        this.partner = partner;
        this.parents = new ArrayList<>(parents);
        this.children = new ArrayList<>(children);
        this.village = village;
    }

    public Optional<UUID> house() {
        return house;
    }

    public void setHouse(Optional<UUID> house) {
        this.house = house;
    }

    public Optional<UUID> partner() {
        return partner;
    }

    public void setPartner(Optional<UUID> partner) {
        this.partner = partner;
    }

    /** A vila de que o cidadão é (0.4): o id de uma {@code VillageData}. */
    public Optional<UUID> village() {
        return village;
    }

    public void setVillage(Optional<UUID> village) {
        this.village = village;
        Membership.changed();
    }

    /** A viagem em andamento (0.7), se ele está de mudança para outra vila. */
    public Optional<Travel> travel() {
        return travel;
    }

    public void setTravel(Optional<Travel> travel) {
        this.travel = travel;
    }

    public List<UUID> parents() {
        return List.copyOf(parents);
    }

    public List<UUID> children() {
        return List.copyOf(children);
    }

    public void addChild(UUID child) {
        if (!children.contains(child)) {
            children.add(child);
        }
    }
}
