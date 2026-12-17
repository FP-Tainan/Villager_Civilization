package net.villagercivilization.memory;

import com.mojang.serialization.Codec;

/** Como o cidadão ficou sabendo de um acontecimento. */
public enum MemorySource {
    /** Foi com ele: é a vítima ou o beneficiado. */
    INVOLVED("involved"),
    /** Viu acontecer. */
    WITNESS("witness"),
    /** Ouviu de outro cidadão, numa conversa. */
    HEARSAY("hearsay");

    public static final Codec<MemorySource> CODEC = Codec.STRING.xmap(MemorySource::byId, MemorySource::id);

    private final String id;

    MemorySource(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static MemorySource byId(String id) {
        for (MemorySource source : values()) {
            if (source.id.equals(id)) {
                return source;
            }
        }
        return HEARSAY;
    }
}
