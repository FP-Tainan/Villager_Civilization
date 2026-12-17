package net.villagercivilization.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.citizen.VitalState;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.request.RequestData;
import net.villagercivilization.request.Requests;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;
import net.villagercivilization.village.VillageContent;

/** O quadro de pedidos (0.5): gerar, aceitar, cumprir, validar, pagar e vencer. */
public class RequestGameTest {

    private static <T extends Mob> T spawn(GameTestHelper helper, net.minecraft.world.entity.EntityType<T> type, double x, double z) {
        T mob = type.create(helper.getLevel(), EntitySpawnReason.MOB_SUMMONED);
        helper.assertTrue(mob != null, "deveria criar a entidade");
        mob.setPos(helper.absoluteVec(new Vec3(x, 1, z)));
        mob.setNoAi(true);
        helper.getLevel().addFreshEntity(mob);
        return mob;
    }

    private static int count(ServerPlayer player, Item item) {
        int count = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(item)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    @GameTest(maxTicks = 20)
    public void requestsAreGeneratedFulfilledAndPaid(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        BlockPos marker = helper.absolutePos(new BlockPos(1, 1, 1));
        player.setPos(marker.getX() + 0.5, marker.getY(), marker.getZ() + 2.5);
        long now = level.getGameTime();

        VillageData village = Villages.found(level, marker, player, "").village();
        helper.assertTrue(village != null, "a vila é fundada");
        try {
            helper.assertTrue(Requests.generate(registry, village, level.getRandom(), now).isEmpty(), "vila vazia não pede nada");

            // ------------------------------------------------------ um pedido de itens
            Villager librarian = spawn(helper, EntityTypes.VILLAGER, 2.5, 2.5);
            Villages.assign(level, librarian, false);
            CitizenProfile asker = Citizens.resolve(level, librarian);
            asker.setProfession("minecraft:librarian");

            RequestData request = Requests.generate(registry, village, level.getRandom(), now).orElse(null);
            helper.assertTrue(request != null, "o bibliotecário pede alguma coisa");
            helper.assertValueEqual(request.kind(), RequestData.Kind.DELIVER, "tipo do pedido");
            helper.assertValueEqual(request.reason(), "librarian", "o motivo é o ofício dele");
            helper.assertValueEqual(request.requester(), asker.id(), "solicitante");
            helper.assertTrue(Requests.generate(registry, village, level.getRandom(), now).isEmpty(), "um pedido de cada vez por morador");
            helper.assertValueEqual(Requests.active(registry, village).size(), 1, "pedidos no quadro");

            Item wanted = BuiltInRegistries.ITEM.getValue(Identifier.parse(request.target()));
            helper.assertValueEqual(Requests.deliver(level, player, request), Requests.Result.NOT_YOURS, "entregar sem aceitar");
            helper.assertValueEqual(Requests.accept(level, player, request), Requests.Result.OK, "aceitar");
            helper.assertValueEqual(Requests.accept(level, player, request), Requests.Result.NOT_OPEN, "aceitar duas vezes");
            helper.assertValueEqual(Requests.deliver(level, player, request), Requests.Result.MISSING, "entregar de mãos vazias");

            // Falta um: não sai nada da mochila.
            player.getInventory().add(new ItemStack(wanted, request.amount() - 1));
            helper.assertValueEqual(Requests.deliver(level, player, request), Requests.Result.MISSING, "entregar faltando um");
            helper.assertValueEqual(count(player, wanted), request.amount() - 1, "a entrega incompleta não tira nada");

            player.getInventory().add(new ItemStack(wanted, 3));
            helper.assertValueEqual(Requests.deliver(level, player, request), Requests.Result.OK, "entregar tudo");
            helper.assertValueEqual(count(player, wanted), 2, "só sai da mochila o que foi pedido");
            helper.assertValueEqual(count(player, Items.EMERALD), request.emeralds(), "esmeraldas da recompensa");
            helper.assertValueEqual(asker.reputationOf(player.getUUID()), request.friendship(), "amizade da recompensa");
            helper.assertValueEqual(asker.social().memories().size(), 1, "o solicitante lembra do favor");
            helper.assertValueEqual(request.state(), RequestData.State.DONE, "estado");
            helper.assertValueEqual(Requests.deliver(level, player, request), Requests.Result.NOT_YOURS, "não se entrega duas vezes");

            // Atendido, ele pode pedir de novo. Desistir devolve o pedido ao quadro.
            RequestData other = Requests.generate(registry, village, level.getRandom(), now).orElseThrow();
            helper.assertValueEqual(Requests.accept(level, player, other), Requests.Result.OK, "aceitar o outro");
            helper.assertValueEqual(Requests.abandon(level, player, other), Requests.Result.OK, "desistir");
            helper.assertValueEqual(other.state(), RequestData.State.OPEN, "volta a ficar aberto");

            // Quem aceita e deixa vencer perde um pouco da confiança do solicitante.
            Requests.accept(level, player, other);
            Requests.expire(registry, other.deadline());
            helper.assertValueEqual(other.state(), RequestData.State.EXPIRED, "o prazo venceu");
            helper.assertValueEqual(asker.reputationOf(player.getUUID()), request.friendship() + Requests.BROKEN_PROMISE, "promessa quebrada");

            // ------------------------------------------------------ um pedido de abates
            asker.setState(VitalState.DEAD);
            Mob guard = spawn(helper, VillageContent.VILLAGE_GUARD, 3.5, 3.5);
            Villages.assign(level, guard, false);
            RequestData hunt = Requests.generate(registry, village, level.getRandom(), now).orElse(null);
            helper.assertTrue(hunt != null && hunt.kind() == RequestData.Kind.SLAY, "o guarda pede abates");
            // Para o teste não depender do sorteio: sorteia de novo até sair o pedido de zumbis.
            for (int tries = 0; tries < 60 && !hunt.target().equals("minecraft:zombie"); tries++) {
                hunt.setState(RequestData.State.CANCELLED);
                hunt = Requests.generate(registry, village, level.getRandom(), now).orElseThrow();
            }
            helper.assertValueEqual(hunt.target(), "minecraft:zombie", "alvo");

            kill(helper, player, 4.5, 4.5);
            helper.assertValueEqual(hunt.progress(), 0, "abate antes de aceitar não conta");
            Requests.accept(level, player, hunt);
            kill(helper, player, 4.5, 4.5);
            helper.assertValueEqual(hunt.progress(), 1, "abate depois de aceitar conta");
            Zombie far = spawn(helper, EntityTypes.ZOMBIE, 4.5, 4.5);
            far.setPos(far.getX() + village.radius() + Requests.SLAY_MARGIN + 20, far.getY(), far.getZ());
            far.hurtServer(level, level.damageSources().playerAttack(player), 1000.0f);
            helper.assertValueEqual(hunt.progress(), 1, "abate longe da vila não conta");
            far.discard();

            helper.assertValueEqual(Requests.deliver(level, player, hunt), Requests.Result.MISSING, "ainda faltam abates");
            hunt.setProgress(hunt.amount() - 1);
            kill(helper, player, 4.5, 4.5);
            helper.assertTrue(hunt.complete(), "o último abate fecha a conta");
            int before = count(player, Items.EMERALD);
            helper.assertValueEqual(Requests.deliver(level, player, hunt), Requests.Result.OK, "entregar os abates");
            helper.assertValueEqual(count(player, Items.EMERALD) - before, hunt.emeralds(), "esmeraldas dos abates");

            librarian.discard();
            guard.discard();
        } finally {
            registry.findVillage(village.id()).ifPresent(left -> Villages.dissolve(registry, left));
            Requests.expire(registry, now);
            player.discard();
        }
        helper.succeed();
    }

    private static void kill(GameTestHelper helper, ServerPlayer player, double x, double z) {
        Zombie zombie = spawn(helper, EntityTypes.ZOMBIE, x, z);
        zombie.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 1000.0f);
        zombie.discard();
    }
}
