package net.villagercivilization.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.villagercivilization.family.Families;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * O nascimento de um aldeão passa pelas famílias: só um casal com cama sobrando em casa tem
 * filho, e a criança já nasce com registro, sobrenome e pais (seção 05).
 *
 * <p>O jogo aceita o filho nulo: o {@code VillagerMakeLove} desiste da tentativa e solta a cama
 * que tinha reservado.
 */
@Mixin(Villager.class)
public abstract class VillagerBreedingMixin {

    private static final String OFFSPRING =
            "getBreedOffspring(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/AgeableMob;)Lnet/minecraft/world/entity/npc/villager/Villager;";

    @Inject(method = OFFSPRING, at = @At("HEAD"), cancellable = true)
    private void villagercivilization$onlyFamiliesHaveChildren(ServerLevel level, AgeableMob partner, CallbackInfoReturnable<Villager> cir) {
        if (!Families.mayHaveChild(level, (Villager) (Object) this, partner)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(method = OFFSPRING, at = @At("RETURN"))
    private void villagercivilization$registerNewborn(ServerLevel level, AgeableMob partner, CallbackInfoReturnable<Villager> cir) {
        Villager child = cir.getReturnValue();
        if (child != null) {
            Families.born(level, (Villager) (Object) this, partner, child);
        }
    }
}
