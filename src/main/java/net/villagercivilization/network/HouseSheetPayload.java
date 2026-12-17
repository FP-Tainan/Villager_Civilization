package net.villagercivilization.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.villagercivilization.VillagerCivilization;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.housing.HouseData;
import net.villagercivilization.housing.HouseScan;
import net.villagercivilization.persistence.CitizenRegistry;

import java.util.ArrayList;
import java.util.List;

/**
 * O registro de uma casa (seção 13), do servidor para quem clicou no bloco: área, camas,
 * validação, capacidade e moradores.
 *
 * @param problems o que falta para a casa valer, como chaves de {@code villagercivilization.house.problem.<chave>}
 */
public record HouseSheetPayload(int number, List<String> problems, int beds, int doors, int storage, int area,
                                boolean lit, int quality, List<String> residents) implements CustomPacketPayload {

    public static final Type<HouseSheetPayload> TYPE = new Type<>(VillagerCivilization.id("house_sheet"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HouseSheetPayload> CODEC =
            StreamCodec.ofMember(HouseSheetPayload::write, HouseSheetPayload::read);

    public static HouseSheetPayload of(HouseData house, CitizenRegistry registry) {
        HouseScan scan = house.scan();
        List<String> residents = house.residents().stream()
                .map(id -> registry.find(id).map(CitizenProfile::fullName).orElse(null))
                .filter(name -> name != null).toList();
        // A tela sempre mostra as exigências completas, mesmo de uma casa reconhecida.
        return new HouseSheetPayload(house.number(), scan.problems(true), scan.beds().size(), scan.doors(),
                scan.storage(), scan.area(), scan.lit(), scan.quality(), residents);
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(number);
        writeStrings(buf, problems);
        buf.writeVarInt(beds);
        buf.writeVarInt(doors);
        buf.writeVarInt(storage);
        buf.writeVarInt(area);
        buf.writeBoolean(lit);
        buf.writeVarInt(quality);
        writeStrings(buf, residents);
    }

    private static HouseSheetPayload read(RegistryFriendlyByteBuf buf) {
        return new HouseSheetPayload(buf.readVarInt(), readStrings(buf), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readVarInt(), readStrings(buf));
    }

    private static void writeStrings(RegistryFriendlyByteBuf buf, List<String> values) {
        buf.writeVarInt(values.size());
        for (String value : values) {
            buf.writeUtf(value);
        }
    }

    private static List<String> readStrings(RegistryFriendlyByteBuf buf) {
        int size = Math.min(buf.readVarInt(), 64);
        List<String> values = new ArrayList<>(size);
        for (int n = 0; n < size; n++) {
            values.add(buf.readUtf());
        }
        return List.copyOf(values);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
