package net.villagercivilization.citizen;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.villagercivilization.VillagerCivilization;
import net.villagercivilization.persistence.CitizenRegistry;

import java.util.Optional;
import java.util.UUID;

/**
 * A ponte entre a entidade física e o cidadão lógico.
 * A entidade só guarda o UUID lógico (num attachment persistente); todo o resto mora no
 * {@link CitizenRegistry}.
 *
 * <p>Quem é cidadão é decidido pela tag de tipo de entidade {@code villagercivilization:citizens}.
 * Qualquer mod (ou datapack) pode pôr os seus aldeões nela; as profissões de outros mods já
 * funcionam sozinhas, porque são aldeões vanilla com outra profissão.
 */
public final class Citizens {

    public static final TagKey<EntityType<?>> CITIZENS = TagKey.create(Registries.ENTITY_TYPE, VillagerCivilization.id("citizens"));

    public static final AttachmentType<UUID> CITIZEN_ID =
            AttachmentRegistry.createPersistent(VillagerCivilization.id("citizen_id"), CitizenProfile.UUID_CODEC);

    private Citizens() {
    }

    /** Só carrega a classe, para o attachment ser registrado na inicialização. */
    public static void init() {
    }

    public static boolean isCitizen(Entity entity) {
        return entity instanceof LivingEntity && entity.getType().builtInRegistryHolder().is(CITIZENS);
    }

    /** O cidadão desta entidade, se ela já foi registrada. Não cria nada. */
    public static Optional<CitizenProfile> find(ServerLevel level, Entity entity) {
        UUID id = entity.getAttached(CITIZEN_ID);
        return id == null ? Optional.empty() : CitizenRegistry.get(level.getServer()).find(id);
    }

    /**
     * O cidadão desta entidade, criando a identidade na primeira vez. Também mantém em dia o que
     * o registro copia da entidade (o corpo atual e a profissão).
     */
    public static CitizenProfile resolve(ServerLevel level, LivingEntity entity) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        UUID id = entity.getAttached(CITIZEN_ID);
        CitizenProfile profile = id == null ? null : registry.find(id).orElse(null);

        if (profile == null) {
            // Entidade nova, ou registro perdido: a identidade sai do UUID da entidade, então é a mesma pessoa.
            profile = registry.add(IdentityGenerator.generate(entity.getUUID(), entity.isBaby(), professionOf(entity), level.getGameTime()));
            entity.setAttached(CITIZEN_ID, profile.id());
        }

        boolean changed = false;
        if (!profile.entityId().equals(Optional.of(entity.getUUID()))) {
            profile.setEntityId(entity.getUUID());
            changed = true;
        }
        // O corpo cresceu (regra vanilla) e o registro ainda diz criança: a maioridade passa a valer agora.
        long now = level.getGameTime();
        if (!entity.isBaby() && !profile.isAdult(now)) {
            profile.setBirthTime(now - CitizenProfile.ADULT_AGE * CitizenProfile.TICKS_PER_YEAR);
            changed = true;
        }
        String profession = professionOf(entity);
        if (!profession.equals(profile.profession())) {
            profile.setProfession(profession);
            changed = true;
        }
        if (changed) {
            registry.setDirty();
        }

        // O nome aparece ao olhar para o aldeão. Quem já foi batizado com uma etiqueta fica como está.
        if (!entity.hasCustomName()) {
            entity.setCustomName(Component.literal(profile.fullName()));
        }
        return profile;
    }

    /**
     * Id da profissão: a do registro de profissões para aldeões (vanilla ou de mods) e o próprio
     * tipo da entidade para os outros cidadãos, como o guarda.
     */
    public static String professionOf(Entity entity) {
        if (entity instanceof Villager villager) {
            return villager.getVillagerData().profession().unwrapKey()
                    .map(key -> key.identifier().toString())
                    .orElse("minecraft:none");
        }
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
    }
}
