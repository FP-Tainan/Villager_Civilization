package net.villagercivilization.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.villagercivilization.VillagerCivilization;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Needs;
import net.villagercivilization.housing.HouseData;
import net.villagercivilization.memory.EventRecord;
import net.villagercivilization.memory.Memory;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.settlement.VillageData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * A ficha de um cidadão, do servidor para o jogador que pediu. Leva só o que esse jogador
 * pode ver: a opinião do cidadão sobre ele e o que o cidadão lembra dele, nunca dos outros.
 */
public record CitizenSheetPayload(String firstName, String surname, String gender, int age, String profession,
                                  String origin, List<String> traits, List<String> favoriteFoods,
                                  String favoriteActivity, Needs needs, int reputation,
                                  List<String> friends, List<MemoryLine> memories,
                                  int house, String partner, List<String> parents, List<String> children,
                                  String village, int entityId) implements CustomPacketPayload {

    /** Amizade mínima com outro cidadão para ele aparecer na ficha como amigo. */
    public static final int FRIEND_THRESHOLD = 10;
    public static final int MAX_FRIENDS = 3;
    public static final int MAX_MEMORIES = 12;
    /** O valor de {@link #house} para quem não tem casa. */
    public static final int HOMELESS = 0;

    /**
     * Uma lembrança sobre o jogador que está vendo a ficha.
     *
     * @param source como soube ({@code involved}, {@code witness}, {@code hearsay})
     * @param action o que o jogador fez (id da {@code ReputationAction})
     * @param victim nome da vítima; vazio se não foi um cidadão, e {@link #SELF} se foi o dono da ficha
     * @param teller primeiro nome de quem contou, para {@code hearsay}; senão vazio
     */
    public record MemoryLine(String source, String action, String victim, String teller) {
        public static final String SELF = "@self";
    }

    public static final Type<CitizenSheetPayload> TYPE = new Type<>(VillagerCivilization.id("citizen_sheet"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CitizenSheetPayload> CODEC =
            StreamCodec.ofMember(CitizenSheetPayload::write, CitizenSheetPayload::read);

    /** @param entityId o id de rede da entidade do cidadão, para o cliente desenhar o retrato dele */
    /** Do que criança gosta: brincar. O passatempo de adulto ela só mostra depois de crescer. */
    private static final List<String> PLAY = List.of("child_tag", "child_hide", "child_kite", "child_ball",
            "child_puddles", "child_drawing", "child_climbing", "child_stories");

    static String pastime(CitizenProfile profile, long gameTime) {
        return profile.isAdult(gameTime) ? profile.favoriteActivity() : PLAY.get(Math.floorMod(profile.id().hashCode(), PLAY.size()));
    }

    public static CitizenSheetPayload of(CitizenProfile profile, int entityId, UUID viewer, long gameTime, CitizenRegistry registry) {
        List<String> friends = profile.social().relations().entrySet().stream()
                .filter(entry -> entry.getValue() >= FRIEND_THRESHOLD)
                .sorted(Map.Entry.<UUID, Integer>comparingByValue(Comparator.reverseOrder()))
                .map(entry -> registry.find(entry.getKey()).map(CitizenProfile::fullName).orElse(null))
                .filter(name -> name != null)
                .limit(MAX_FRIENDS)
                .toList();

        // As lembranças mais recentes primeiro, só as que falam de quem está olhando.
        List<MemoryLine> lines = new ArrayList<>();
        List<Memory> memories = profile.social().memories();
        for (int n = memories.size() - 1; n >= 0 && lines.size() < MAX_MEMORIES; n--) {
            Memory memory = memories.get(n);
            EventRecord event = registry.findEvent(memory.event()).orElse(null);
            if (event == null || !event.author().equals(viewer)) {
                continue;
            }
            String victim = event.victim()
                    .map(id -> id.equals(profile.id()) ? MemoryLine.SELF : registry.find(id).map(CitizenProfile::fullName).orElse(""))
                    .orElse("");
            String teller = memory.toldBy().flatMap(registry::find).map(CitizenProfile::firstName).orElse("");
            lines.add(new MemoryLine(memory.source().id(), event.action().id(), victim, teller));
        }

        return new CitizenSheetPayload(profile.firstName(), profile.surname(), profile.gender().id(),
                profile.ageYears(gameTime), profile.profession(), profile.origin(),
                profile.personality().dominantTraits(3), profile.favoriteFoods(), pastime(profile, gameTime),
                profile.needs(), profile.reputationOf(viewer), friends, lines,
                profile.home().house().flatMap(registry::findHouse).map(HouseData::number).orElse(HOMELESS),
                profile.home().partner().flatMap(registry::find).map(CitizenProfile::fullName).orElse(""),
                names(registry, profile.home().parents()), names(registry, profile.home().children()),
                // A vila e, se ela é de um reino, o reino: "Vale Verde, Eldoria".
                profile.home().village().flatMap(registry::findVillage).map(village -> village.name()
                        + net.villagercivilization.kingdom.Kingdoms.kingdomOf(registry, village).map(kingdom -> ", " + kingdom.name()).orElse("")).orElse(""),
                entityId);
    }

    /** Só o primeiro nome: pais e filhos quase sempre têm o sobrenome do dono da ficha. */
    private static List<String> names(CitizenRegistry registry, List<UUID> citizens) {
        return citizens.stream().map(id -> registry.find(id).map(CitizenProfile::firstName).orElse(null))
                .filter(name -> name != null).limit(8).toList();
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeUtf(firstName);
        buf.writeUtf(surname);
        buf.writeUtf(gender);
        buf.writeVarInt(age);
        buf.writeUtf(profession);
        buf.writeUtf(origin);
        writeStrings(buf, traits);
        writeStrings(buf, favoriteFoods);
        buf.writeUtf(favoriteActivity);
        buf.writeByte(needs.hunger());
        buf.writeByte(needs.energy());
        buf.writeByte(needs.safety());
        buf.writeByte(needs.social());
        buf.writeByte(needs.satisfaction());
        buf.writeByte(reputation);
        writeStrings(buf, friends);
        buf.writeVarInt(memories.size());
        for (MemoryLine line : memories) {
            buf.writeUtf(line.source());
            buf.writeUtf(line.action());
            buf.writeUtf(line.victim());
            buf.writeUtf(line.teller());
        }
        buf.writeVarInt(house);
        buf.writeUtf(partner);
        writeStrings(buf, parents);
        writeStrings(buf, children);
        buf.writeUtf(village);
        buf.writeVarInt(entityId);
    }

    private static CitizenSheetPayload read(RegistryFriendlyByteBuf buf) {
        return new CitizenSheetPayload(buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readUtf(),
                buf.readUtf(), readStrings(buf), readStrings(buf), buf.readUtf(),
                new Needs(buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte()),
                buf.readByte(), readStrings(buf),
                readList(buf, b -> new MemoryLine(b.readUtf(), b.readUtf(), b.readUtf(), b.readUtf())),
                buf.readVarInt(), buf.readUtf(), readStrings(buf), readStrings(buf), buf.readUtf(), buf.readVarInt());
    }

    private static void writeStrings(RegistryFriendlyByteBuf buf, List<String> values) {
        buf.writeVarInt(values.size());
        for (String value : values) {
            buf.writeUtf(value);
        }
    }

    private static List<String> readStrings(RegistryFriendlyByteBuf buf) {
        return readList(buf, RegistryFriendlyByteBuf::readUtf);
    }

    private static <T> List<T> readList(RegistryFriendlyByteBuf buf, Function<RegistryFriendlyByteBuf, T> reader) {
        int size = Math.min(buf.readVarInt(), 32);
        List<T> values = new ArrayList<>(size);
        for (int n = 0; n < size; n++) {
            values.add(reader.apply(buf));
        }
        return List.copyOf(values);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
