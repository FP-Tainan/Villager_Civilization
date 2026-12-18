package net.villagercivilization.housing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.citizen.VitalState;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.village.VillageContent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * O convite para morar (seção 05): o jogador registra uma residência, liga um Convite de
 * Residência a ela (clicando no bloco de registro) e o entrega a um cidadão.
 *
 * <p>O cidadão pesa amizade, distância, a casa que já tem e se cabe a família toda. Se aceita,
 * a família inteira muda de casa de uma vez só: ou todos, ou ninguém, e ninguém fica em duas casas.
 * Segurança, trabalho e alimentação ainda não entram na conta. A viagem longa existe para quem migra
 * por conta própria (0.7), mas não para o convite: ele só vale até {@link #MAX_DISTANCE}.
 */
public final class Invitations {

    /** Distância máxima, em blocos, entre o cidadão e a casa. */
    public static final double MAX_DISTANCE = 128.0;
    /** A opinião sobre o jogador conta um quarto na comparação entre a casa nova e a atual. */
    public static final int FRIENDSHIP_WEIGHT = 4;

    private static final String HOUSE_KEY = "house";

    /** A resposta do cidadão; o id é o sufixo de {@code villagercivilization.invite.<id>}. */
    public enum Answer {
        ACCEPTED, UNBOUND, HOUSE_GONE, HOUSE_INVALID, NOT_YOURS, CHILD, ALREADY_HOME,
        NOT_FRIENDLY, FAMILY_OBJECTS, TOO_FAR, NO_ROOM, HAPPY_WHERE_IS;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private Invitations() {
    }

    // ------------------------------------------------------------------ o item

    /** Liga o convite a uma casa. O nome do item passa a dizer qual. */
    public static void bind(ItemStack stack, HouseData house) {
        CompoundTag tag = new CompoundTag();
        tag.putString(HOUSE_KEY, house.id().toString());
        CustomData.set(DataComponents.CUSTOM_DATA, stack, tag);
        stack.set(DataComponents.ITEM_NAME, Component.translatable("item.villagercivilization.house_invitation.bound", house.number()));
    }

    public static Optional<UUID> boundHouse(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return Optional.empty();
        }
        try {
            return data.copyTag().getString(HOUSE_KEY).map(UUID::fromString);
        } catch (IllegalArgumentException malformed) {
            return Optional.empty();
        }
    }

    /**
     * A escritura usada numa cama: lavra a escritura daquela casa em nome do jogador. A casa
     * precisa servir de residência (fechada, com porta, luz e chão). Usada de novo na mesma casa,
     * mostra a situação dela.
     */
    public static void useOnBed(ServerPlayer player, ServerLevel level, BlockPos pos, net.minecraft.world.level.block.state.BlockState state, ItemStack stack) {
        BlockPos head = state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.BED_PART)
                == net.minecraft.world.level.block.state.properties.BedPart.HEAD
                ? pos : pos.relative(net.minecraft.world.level.block.BedBlock.getConnectedDirection(state));
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        HouseData house = Housing.houseWithBed(level, head).filter(HouseData::registered).orElse(null);
        if (house != null && house.owner().isPresent() && !house.owner().get().equals(player.getUUID())) {
            player.sendOverlayMessage(Component.translatable("villagercivilization.invite.not_yours"));
            return;
        }
        if (house == null) {
            List<String> problems = HouseScanner.scan(level, head).problems(true);
            if (!problems.isEmpty()) {
                net.minecraft.network.chat.MutableComponent text = Component.translatable("villagercivilization.house.invalid");
                for (String problem : problems) {
                    text.append("\n - ").append(Component.translatable("villagercivilization.house.problem." + problem));
                }
                player.sendSystemMessage(text);
                return;
            }
            house = Housing.register(level, head, player);
        } else {
            Housing.rescan(level, house);
        }
        if (registry.findHouse(house.id()).isEmpty() || !house.valid()) {
            player.sendOverlayMessage(Component.translatable("villagercivilization.invite.house_invalid"));
            return;
        }
        if (boundHouse(stack).filter(house.id()::equals).isPresent()) {
            if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(player, net.villagercivilization.network.HouseSheetPayload.TYPE)) {
                net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, net.villagercivilization.network.HouseSheetPayload.of(house, registry));
            }
            return;
        }
        bind(stack, house);
        player.sendOverlayMessage(Component.translatable("villagercivilization.invite.bound", house.number()));
    }

    /** O jogador entrega o convite: o cidadão responde, e o convite aceito é gasto. */
    public static Answer use(ServerPlayer player, ServerLevel level, LivingEntity target, ItemStack stack) {
        CitizenProfile profile = Citizens.resolve(level, target);
        Answer answer = boundHouse(stack).map(house -> invite(level, player, target, house)).orElse(Answer.UNBOUND);
        if (answer == Answer.ACCEPTED) {
            stack.consume(1, player);
        }
        player.sendOverlayMessage(Component.translatable("villagercivilization.invite." + answer.id(), profile.firstName()));
        return answer;
    }

    // ------------------------------------------------------------------ a decisão

    /** Avalia o convite e, se o cidadão aceita, muda a família toda para a casa. */
    public static Answer invite(ServerLevel level, ServerPlayer player, LivingEntity target, UUID houseId) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        CitizenProfile profile = Citizens.resolve(level, target);
        long now = level.getGameTime();

        HouseData house = registry.findHouse(houseId).orElse(null);
        if (house == null) {
            return Answer.HOUSE_GONE;
        }
        if (house.owner().isPresent() && !house.owner().get().equals(player.getUUID())) {
            return Answer.NOT_YOURS;
        }
        if (level.isLoaded(BlockPos.of(house.anchor())) && house.dimension().equals(Housing.dimensionOf(level))) {
            Housing.rescan(level, house);
            if (registry.findHouse(houseId).isEmpty()) {
                return Answer.HOUSE_GONE;
            }
        }
        if (!house.valid()) {
            return Answer.HOUSE_INVALID;
        }
        if (!profile.isAdult(now)) {
            return Answer.CHILD;
        }
        if (house.residents().contains(profile.id())) {
            return Answer.ALREADY_HOME;
        }
        if (profile.reputationOf(player.getUUID()) < 25) {
            return Answer.NOT_FRIENDLY;
        }

        List<CitizenProfile> family = family(registry, profile, now);
        for (CitizenProfile member : family) {
            if (member != profile && member.levelOf(player.getUUID()).refusesTrade()) {
                return Answer.FAMILY_OBJECTS;
            }
        }
        if (!house.dimension().equals(Housing.dimensionOf(level))
                || !BlockPos.of(house.anchor()).closerThan(target.blockPosition(), MAX_DISTANCE)) {
            return Answer.TOO_FAR;
        }
        long moving = family.stream().filter(member -> !house.residents().contains(member.id())).count();
        if (house.freeBeds() < moving) {
            return Answer.NO_ROOM;
        }
        int current = Housing.houseOf(registry, profile).map(home -> home.scan().quality()).orElse(-1);
        if (current >= 0 && house.scan().quality() + profile.reputationOf(player.getUUID()) / FRIENDSHIP_WEIGHT < current) {
            return Answer.HAPPY_WHERE_IS;
        }

        for (CitizenProfile member : family) {
            Housing.moveIn(registry, member, house);
            // Quem está por perto já fica com a cama; quem não está recebe a dele na rodada de moradia.
            member.entityId().map(level::getEntity).ifPresent(entity -> {
                if (entity instanceof Villager villager) {
                    Beds.assign(level, villager, house);
                }
            });
        }
        return Answer.ACCEPTED;
    }

    /** Quem se muda junto: o cidadão, o cônjuge e os filhos que ainda são crianças. Só os vivos. */
    public static List<CitizenProfile> family(CitizenRegistry registry, CitizenProfile profile, long now) {
        List<CitizenProfile> family = new ArrayList<>();
        family.add(profile);
        profile.home().partner().flatMap(registry::find)
                .filter(partner -> partner.state() == VitalState.ALIVE).ifPresent(family::add);
        for (UUID child : profile.home().children()) {
            registry.find(child)
                    .filter(kid -> kid.state() == VitalState.ALIVE && !kid.isAdult(now) && !family.contains(kid))
                    .ifPresent(family::add);
        }
        return family;
    }

    public static boolean isInvitation(ItemStack stack) {
        return stack.is(VillageContent.HOUSE_INVITATION);
    }
}
