package net.villagercivilization.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.villagercivilization.VillagerCivilization;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Needs;

import java.util.List;
import java.util.UUID;

/**
 * A ficha de um cidadão, do servidor para o jogador que pediu. Leva só o que esse jogador
 * pode ver: a opinião do cidadão sobre ele, nunca sobre os outros.
 */
public record CitizenSheetPayload(String firstName, String surname, String gender, int age, String profession,
                                  String origin, List<String> traits, List<String> favoriteFoods,
                                  String favoriteActivity, Needs needs, int reputation) implements CustomPacketPayload {

    public static final Type<CitizenSheetPayload> TYPE = new Type<>(VillagerCivilization.id("citizen_sheet"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CitizenSheetPayload> CODEC =
            StreamCodec.ofMember(CitizenSheetPayload::write, CitizenSheetPayload::read);

    public static CitizenSheetPayload of(CitizenProfile profile, UUID viewer, long gameTime) {
        return new CitizenSheetPayload(profile.firstName(), profile.surname(), profile.gender().id(),
                profile.ageYears(gameTime), profile.profession(), profile.origin(),
                profile.personality().dominantTraits(3), profile.favoriteFoods(), profile.favoriteActivity(),
                profile.needs(), profile.reputationOf(viewer));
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
    }

    private static CitizenSheetPayload read(RegistryFriendlyByteBuf buf) {
        return new CitizenSheetPayload(buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readUtf(),
                buf.readUtf(), readStrings(buf), readStrings(buf), buf.readUtf(),
                new Needs(buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte()),
                buf.readByte());
    }

    private static void writeStrings(RegistryFriendlyByteBuf buf, List<String> values) {
        buf.writeVarInt(values.size());
        for (String value : values) {
            buf.writeUtf(value);
        }
    }

    private static List<String> readStrings(RegistryFriendlyByteBuf buf) {
        int size = Math.min(buf.readVarInt(), 32);
        String[] values = new String[size];
        for (int n = 0; n < size; n++) {
            values[n] = buf.readUtf();
        }
        return List.of(values);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
