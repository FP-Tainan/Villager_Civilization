package net.villagercivilization.citizen;

import com.mojang.serialization.Codec;

/** Estado vital. O registro de um cidadão morto fica guardado: a história dele ainda conta. */
public enum VitalState {
    ALIVE("alive"),
    DEAD("dead");

    public static final Codec<VitalState> CODEC = Codec.STRING.xmap(VitalState::byId, VitalState::id);

    private final String id;

    VitalState(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static VitalState byId(String id) {
        return DEAD.id.equals(id) ? DEAD : ALIVE;
    }
}
