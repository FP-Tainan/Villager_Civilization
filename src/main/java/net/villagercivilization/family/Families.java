package net.villagercivilization.family;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.citizen.IdentityGenerator;
import net.villagercivilization.housing.HouseData;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.persistence.CitizenRegistry;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Famílias (seção 05): casamento, filhos e parentesco, tudo por UUID lógico.
 *
 * <p>Dois adultos solteiros que não são parentes se casam quando a amizade entre eles chega a
 * {@link #MARRIAGE_RELATION}, ou quando o jogo os põe para ter um filho. Um filho só nasce de um
 * casal e só se a casa da família tem cama sobrando: é isso que impede o crescimento sem limite.
 */
public final class Families {

    /** Amizade, dos dois lados, a partir da qual dois solteiros se casam. */
    public static final int MARRIAGE_RELATION = 15;

    private Families() {
    }

    /** Pai e filho, ou irmãos (um dos pais em comum). */
    public static boolean areKin(CitizenProfile a, CitizenProfile b) {
        if (a.home().parents().contains(b.id()) || b.home().parents().contains(a.id())) {
            return true;
        }
        for (UUID parent : a.home().parents()) {
            if (b.home().parents().contains(parent)) {
                return true;
            }
        }
        return false;
    }

    /** Casam-se um homem e uma mulher, adultos, solteiros e que não sejam parentes. */
    public static boolean canMarry(CitizenProfile a, CitizenProfile b, long now) {
        return a != b && a.gender() != b.gender() && a.isAdult(now) && b.isAdult(now)
                && a.home().partner().isEmpty() && b.home().partner().isEmpty() && !areKin(a, b);
    }

    /** Casa os dois, se podem e se já são amigos o bastante. Devolve se casaram. */
    public static boolean tryMarry(ServerLevel level, CitizenProfile a, CitizenProfile b) {
        if (!canMarry(a, b, level.getGameTime())
                || a.social().relationOf(b.id()) < MARRIAGE_RELATION || b.social().relationOf(a.id()) < MARRIAGE_RELATION) {
            return false;
        }
        marry(level, a, b);
        return true;
    }

    /**
     * O casamento: os dois viram cônjuges, quem é menos ambicioso adota o sobrenome do outro e,
     * se uma das casas tem cama sobrando, passam a morar juntos.
     */
    public static void marry(ServerLevel level, CitizenProfile a, CitizenProfile b) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        a.home().setPartner(Optional.of(b.id()));
        b.home().setPartner(Optional.of(a.id()));
        net.villagercivilization.intrigue.Intrigues.wedding(registry, a, b, level.getGameTime());

        CitizenProfile keeps = a.personality().ambition() >= b.personality().ambition() ? a : b;
        CitizenProfile adopts = keeps == a ? b : a;
        String oldName = adopts.fullName();
        adopts.setSurname(keeps.surname());
        rename(level, adopts, oldName);

        HouseData houseA = Housing.houseOf(registry, a).orElse(null);
        HouseData houseB = Housing.houseOf(registry, b).orElse(null);
        if (houseA != houseB) {
            boolean together = houseA != null && Housing.moveIn(registry, b, houseA);
            if (!together && houseB != null) {
                Housing.moveIn(registry, a, houseB);
            }
        }
        registry.setDirty();
    }

    /**
     * Se os dois podem ter um filho agora. Dois solteiros que podem se casar, casam-se aqui.
     * Exige que sejam um casal e que a casa de um deles tenha cama livre para a criança.
     */
    public static boolean mayHaveChild(ServerLevel level, LivingEntity first, LivingEntity second) {
        if (!Citizens.isCitizen(first) || !Citizens.isCitizen(second)) {
            return true; // não é assunto deste mod
        }
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        CitizenProfile a = Citizens.resolve(level, first);
        CitizenProfile b = Citizens.resolve(level, second);

        boolean couple = a.home().partner().filter(b.id()::equals).isPresent();
        if (!couple && !canMarry(a, b, level.getGameTime())) {
            return false;
        }
        if (familyHouseWithRoom(registry, a, b).isEmpty()) {
            return false;
        }
        if (!couple) {
            marry(level, a, b);
        }
        // Ao casar, um se muda para a casa do outro e pode ocupar a cama que seria da criança.
        return familyHouseWithRoom(registry, a, b).isPresent();
    }

    /** O nascimento: a criança ganha registro, o sobrenome da família, os pais anotados e a casa deles. */
    public static CitizenProfile born(ServerLevel level, LivingEntity first, LivingEntity second, LivingEntity child) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        CitizenProfile a = Citizens.resolve(level, first);
        CitizenProfile b = Citizens.resolve(level, second);

        CitizenProfile baby = registry.add(IdentityGenerator.newborn(child.getUUID(), a.surname(), List.of(a.id(), b.id()), level.getGameTime()));
        child.setAttached(Citizens.CITIZEN_ID, baby.id());
        a.home().addChild(baby.id());
        b.home().addChild(baby.id());
        familyHouseWithRoom(registry, a, b).ifPresent(house -> Housing.moveIn(registry, baby, house));
        registry.setDirty();
        return baby;
    }

    private static Optional<HouseData> familyHouseWithRoom(CitizenRegistry registry, CitizenProfile a, CitizenProfile b) {
        return Housing.houseOf(registry, a).filter(house -> house.valid() && house.freeBeds() > 0)
                .or(() -> Housing.houseOf(registry, b).filter(house -> house.valid() && house.freeBeds() > 0));
    }

    /** Põe o nome novo à vista, se o corpo está carregado e o nome à vista ainda era o antigo. */
    private static void rename(ServerLevel level, CitizenProfile profile, String oldName) {
        profile.entityId().map(level::getEntity).ifPresent(entity -> {
            if (entity.hasCustomName() && entity.getCustomName().getString().equals(oldName)) {
                entity.setCustomName(Component.literal(profile.fullName()));
            }
        });
    }
}
