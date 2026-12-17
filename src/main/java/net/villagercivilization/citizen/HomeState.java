package net.villagercivilization.citizen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Casa e família de um cidadão (0.3): onde mora, com quem é casado, de quem é filho e de quem é pai.
 * Todos os vínculos são UUIDs lógicos; a casa é o id de uma {@code HouseData}.
 */
public final class HomeState {

    public static final Codec<HomeState> CODEC = RecordCodecBuilder.create(i -> i.group(
            CitizenProfile.UUID_CODEC.optionalFieldOf("house").forGetter(HomeState::house),
            CitizenProfile.UUID_CODEC.optionalFieldOf("partner").forGetter(HomeState::partner),
            CitizenProfile.UUID_CODEC.listOf().optionalFieldOf("parents", List.of()).forGetter(HomeState::parents),
            CitizenProfile.UUID_CODEC.listOf().optionalFieldOf("children", List.of()).forGetter(HomeState::children)
    ).apply(i, HomeState::new));

    private Optional<UUID> house;
    private Optional<UUID> partner;
    private final List<UUID> parents;
    private final List<UUID> children;

    public HomeState() {
        this(Optional.empty(), Optional.empty(), List.of(), List.of());
    }

    public HomeState(Optional<UUID> house, Optional<UUID> partner, List<UUID> parents, List<UUID> children) {
        this.house = house;
        this.partner = partner;
        this.parents = new ArrayList<>(parents);
        this.children = new ArrayList<>(children);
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
