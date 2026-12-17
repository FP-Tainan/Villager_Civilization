package net.villagercivilization.citizen;

import com.mojang.serialization.Codec;

/** Gênero do cidadão; decide a lista de nomes e, mais tarde, a formação de famílias. */
public enum Gender {
    MALE("male"),
    FEMALE("female");

    public static final Codec<Gender> CODEC = Codec.STRING.xmap(Gender::byId, Gender::id);

    private final String id;

    Gender(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static Gender byId(String id) {
        return FEMALE.id.equals(id) ? FEMALE : MALE;
    }
}
