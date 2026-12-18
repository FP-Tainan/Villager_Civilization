package net.villagercivilization.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.villagercivilization.VillagerCivilization;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.housing.HouseData;
import net.villagercivilization.kingdom.KingdomData;
import net.villagercivilization.kingdom.Kingdoms;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.settlement.SettlementTier;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;

import java.util.List;

/**
 * O painel de uma vila (seção 13), do servidor para quem clicou no Marco da Vila: população,
 * moradia, empregos, segurança, a comida e o tesouro do estoque, e o que a vila pensa de quem
 * está olhando.
 *
 * @param tier       id da {@link SettlementTier}
 * @param founder    nome do jogador fundador; vazio para a vila reconhecida
 * @param reputation a reputação comunitária de quem está olhando
 * @param food       quantas refeições há no estoque
 * @param emeralds   o tesouro da vila
 * @param kingdom    o nome do reino da vila; vazio para a independente
 * @param capital    se a vila é a capital do reino
 * @param ruler      o nome de quem governa o reino
 * @param known      os nomes das vilas de que esta sabe; com "=" na frente, há estrada até ela, e com "~", ligação por mar
 */
public record VillageSheetPayload(String name, String tier, String founder, int radius, int population, int children,
                                  int houses, int beds, int homeless, int employed, int guards,
                                  int reputation, int food, int emeralds, String kingdom, boolean capital, String ruler,
                                  List<String> known) implements CustomPacketPayload {

    public static final Type<VillageSheetPayload> TYPE = new Type<>(VillagerCivilization.id("village_sheet"));

    public static final StreamCodec<RegistryFriendlyByteBuf, VillageSheetPayload> CODEC =
            StreamCodec.ofMember(VillageSheetPayload::write, VillageSheetPayload::read);

    private static final String GUARD = "villagercivilization:village_guard";

    public static VillageSheetPayload of(VillageData village, CitizenRegistry registry, ServerPlayer viewer, MinecraftServer server) {
        List<CitizenProfile> members = Villages.members(registry, village);
        long now = server.overworld().getGameTime();
        int children = 0;
        int homeless = 0;
        int employed = 0;
        int guards = 0;
        for (CitizenProfile member : members) {
            boolean adult = member.isAdult(now);
            if (!adult) {
                children++;
            }
            if (member.home().house().isEmpty()) {
                homeless++;
            }
            if (member.profession().equals(GUARD)) {
                guards++;
            } else if (adult && hasJob(member.profession())) {
                employed++;
            }
        }
        List<HouseData> houses = Villages.houses(registry, village);
        KingdomData kingdom = Kingdoms.kingdomOf(registry, village).orElse(null);
        int beds = houses.stream().filter(HouseData::valid).mapToInt(HouseData::capacity).sum();
        return new VillageSheetPayload(village.name(), SettlementTier.of(members.size()).id(), village.founderName(), village.radius(),
                members.size(), children, (int) houses.stream().filter(HouseData::valid).count(), beds, homeless, employed, guards,
                Villages.communityReputation(registry, village, viewer.getUUID()),
                village.stock().food(), village.stock().emeralds(),
                kingdom == null ? "" : kingdom.name(), kingdom != null && kingdom.capital().equals(village.id()),
                kingdom == null ? "" : kingdom.ruler().flatMap(registry::find).map(CitizenProfile::fullName).orElse(""),
                village.known().stream().map(registry::findVillage).flatMap(java.util.Optional::stream)
                        .map(other -> village.links().to(other.id()).map(link -> link.sea() ? "~" : "=").orElse("") + other.name()).limit(16).toList());
    }

    private static boolean hasJob(String profession) {
        return !profession.isEmpty() && !profession.equals("minecraft:none") && !profession.equals("minecraft:nitwit");
    }

    /** O mesmo painel em texto, para quem não tem o mod no cliente. */
    public Component asText() {
        MutableComponent text = Component.literal(name).append(" (")
                .append(Component.translatable("villagercivilization.tier." + tier)).append(")");
        text.append("\n").append(Component.translatable("villagercivilization.village.stats",
                population, children, houses, beds, homeless, employed, guards, reputation));
        text.append("\n").append(Component.translatable("villagercivilization.village.stock_line", food, emeralds));
        if (!kingdom.isEmpty()) {
            text.append("\n").append(Component.translatable("villagercivilization.village.label.kingdom")).append(": ").append(kingdom)
                    .append(ruler.isEmpty() ? "" : " (" + ruler + ")");
        }
        text.append("\n").append(Component.translatable("villagercivilization.village.label.known")).append(": ")
                .append(known.isEmpty() ? Component.translatable("villagercivilization.village.knows_none") : Component.literal(String.join(", ", known)));
        return text;
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeUtf(name);
        buf.writeUtf(tier);
        buf.writeUtf(founder);
        buf.writeVarInt(radius);
        buf.writeVarInt(population);
        buf.writeVarInt(children);
        buf.writeVarInt(houses);
        buf.writeVarInt(beds);
        buf.writeVarInt(homeless);
        buf.writeVarInt(employed);
        buf.writeVarInt(guards);
        buf.writeByte(reputation);
        buf.writeVarInt(food);
        buf.writeVarInt(emeralds);
        buf.writeUtf(kingdom);
        buf.writeBoolean(capital);
        buf.writeUtf(ruler);
        buf.writeVarInt(known.size());
        known.forEach(buf::writeUtf);
    }

    private static VillageSheetPayload read(RegistryFriendlyByteBuf buf) {
        return new VillageSheetPayload(buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readByte(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(), buf.readBoolean(), buf.readUtf(), readNames(buf));
    }

    private static List<String> readNames(RegistryFriendlyByteBuf buf) {
        int size = Math.min(buf.readVarInt(), 32);
        List<String> names = new java.util.ArrayList<>(size);
        for (int n = 0; n < size; n++) {
            names.add(buf.readUtf());
        }
        return List.copyOf(names);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
