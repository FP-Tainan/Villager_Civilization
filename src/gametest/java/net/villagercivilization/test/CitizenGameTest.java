package net.villagercivilization.test;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.villagercivilization.memory.Memory;
import net.villagercivilization.memory.MemorySource;
import net.villagercivilization.network.CitizenSheetPayload;
import net.villagercivilization.reputation.ReputationAction;
import net.villagercivilization.reputation.ReputationService;
import net.villagercivilization.social.Conversations;
import net.villagercivilization.social.Gifts;
import net.minecraft.world.phys.Vec3;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.citizen.VitalState;
import net.villagercivilization.persistence.CitizenRegistry;

import java.util.UUID;

/** O critério da primeira entrega (seção 14), no mundo de verdade. */
public class CitizenGameTest {

    private static Villager villager(GameTestHelper helper) {
        Villager villager = EntityTypes.VILLAGER.create(helper.getLevel(), EntitySpawnReason.MOB_SUMMONED);
        helper.assertTrue(villager != null, "deveria criar o aldeão");
        villager.setPos(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        villager.setNoAi(true);
        helper.getLevel().addFreshEntity(villager);
        return villager;
    }

    /** Um aldeão que entra no mundo vira cidadão, com nome à vista e registro ligado à entidade. */
    @GameTest(maxTicks = 20)
    public void villagerBecomesCitizen(GameTestHelper helper) {
        Villager villager = villager(helper);
        CitizenProfile profile = Citizens.find(helper.getLevel(), villager).orElse(null);

        helper.assertTrue(profile != null, "o aldeão deveria ter um cidadão no registro");
        helper.assertTrue(profile.entityId().filter(villager.getUUID()::equals).isPresent(), "o registro deveria apontar para a entidade");
        helper.assertTrue(villager.hasCustomName(), "o aldeão deveria mostrar o nome");
        helper.assertValueEqual(villager.getCustomName().getString(), profile.fullName(), "nome à vista");
        helper.assertValueEqual(profile.profession(), "minecraft:none", "profissão");

        // Resolver de novo não cria outra pessoa.
        int before = CitizenRegistry.get(helper.getLevel().getServer()).size();
        helper.assertTrue(Citizens.resolve(helper.getLevel(), villager) == profile, "deveria ser o mesmo cidadão");
        helper.assertValueEqual(CitizenRegistry.get(helper.getLevel().getServer()).size(), before, "tamanho do registro");
        helper.succeed();
    }

    /** O registro inteiro sobrevive a salvar e reabrir: identidade e opinião por jogador. */
    @GameTest(maxTicks = 20)
    public void registrySurvivesSaving(GameTestHelper helper) {
        Villager villager = villager(helper);
        UUID player = UUID.randomUUID();
        CitizenProfile profile = Citizens.resolve(helper.getLevel(), villager);
        profile.setReputation(player, -80);

        CitizenRegistry registry = CitizenRegistry.get(helper.getLevel().getServer());
        JsonElement saved = CitizenRegistry.CODEC.encodeStart(JsonOps.INSTANCE, registry).getOrThrow();
        CitizenRegistry reopened = CitizenRegistry.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();

        CitizenProfile loaded = reopened.find(profile.id()).orElse(null);
        helper.assertTrue(loaded != null, "o cidadão deveria voltar do arquivo");
        helper.assertValueEqual(loaded.fullName(), profile.fullName(), "nome");
        helper.assertValueEqual(loaded.gender(), profile.gender(), "gênero");
        helper.assertValueEqual(loaded.birthTime(), profile.birthTime(), "nascimento");
        helper.assertValueEqual(loaded.personality(), profile.personality(), "personalidade");
        helper.assertValueEqual(loaded.favoriteFoods(), profile.favoriteFoods(), "preferências");
        helper.assertValueEqual(loaded.reputationOf(player), -80, "opinião sobre o jogador");
        helper.assertValueEqual(reopened.size(), registry.size(), "tamanho do registro");
        helper.succeed();
    }

    /** Quem morre continua no registro, como morto. */
    @GameTest(maxTicks = 20)
    public void deathIsRecorded(GameTestHelper helper) {
        Villager villager = villager(helper);
        CitizenProfile profile = Citizens.resolve(helper.getLevel(), villager);
        villager.kill(helper.getLevel());
        helper.assertValueEqual(profile.state(), VitalState.DEAD, "estado vital");
        helper.succeed();
    }

    /** Agredir um aldeão: a vítima sente -25, quem viu sente -13, e a vítima passa a recusar comércio. */
    @GameTest(maxTicks = 20)
    public void attackHasConsequences(GameTestHelper helper) {
        Villager victim = villager(helper);
        Villager witness = villager(helper);
        witness.setPos(helper.absoluteVec(new Vec3(3.5, 1, 1.5)));
        Player player = helper.makeMockServerPlayerInLevel();
        player.setPos(helper.absoluteVec(new Vec3(2.5, 1, 3.5)));

        victim.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 1.0f);

        CitizenProfile hurt = Citizens.resolve(helper.getLevel(), victim);
        CitizenProfile saw = Citizens.resolve(helper.getLevel(), witness);
        helper.assertValueEqual(hurt.reputationOf(player.getUUID()), -25, "opinião da vítima");
        helper.assertValueEqual(saw.reputationOf(player.getUUID()), -13, "opinião da testemunha");
        helper.assertTrue(hurt.levelOf(player.getUUID()).refusesTrade(), "a vítima deveria recusar comércio");
        helper.assertTrue(!saw.levelOf(player.getUUID()).refusesTrade(), "a testemunha ainda negocia");
        player.discard();
        helper.succeed();
    }

    /** Vários golpes seguidos são uma agressão só; e a notícia chega por boato a quem não estava lá. */
    @GameTest(maxTicks = 20)
    public void crimeSpreadsAsGossip(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Villager victim = villager(helper);
        Villager witness = villager(helper);
        witness.setPos(helper.absoluteVec(new Vec3(3.5, 1, 1.5)));
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setPos(helper.absoluteVec(new Vec3(2.5, 1, 3.5)));

        victim.hurtServer(level, level.damageSources().playerAttack(player), 1.0f);
        // o segundo golpe, sem esperar o meio segundo em que o aldeão não sofre dano
        ReputationService.apply(player, ReputationAction.ATTACK_VILLAGER, victim, victim);

        CitizenProfile hurt = Citizens.resolve(level, victim);
        CitizenProfile saw = Citizens.resolve(level, witness);
        helper.assertValueEqual(hurt.reputationOf(player.getUUID()), -25, "dois golpes seguidos, uma agressão");
        helper.assertValueEqual(hurt.social().memories().size(), 1, "memórias da vítima");
        helper.assertValueEqual(saw.social().memories().getFirst().source(), MemorySource.WITNESS, "fonte da testemunha");

        // Chega depois e não viu nada.
        Villager latecomer = villager(helper);
        CitizenProfile heard = Citizens.resolve(level, latecomer);
        helper.assertValueEqual(heard.reputationOf(player.getUUID()), 0, "quem não viu ainda não sabe");

        helper.assertTrue(Conversations.converse(level, witness, latecomer), "a testemunha deveria contar");
        helper.assertValueEqual(heard.reputationOf(player.getUUID()), -7, "opinião de quem ouviu falar");
        Memory memory = heard.social().memories().getFirst();
        helper.assertValueEqual(memory.source(), MemorySource.HEARSAY, "fonte do boato");
        helper.assertTrue(memory.toldBy().filter(saw.id()::equals).isPresent(), "quem contou");
        helper.assertValueEqual(heard.social().relationOf(saw.id()), 1, "conversar aproxima");

        // Contar de novo não pesa de novo, e ninguém conta à vítima o que fizeram com ela.
        helper.assertTrue(!Conversations.converse(level, witness, latecomer), "boato repetido não conta");
        helper.assertTrue(!Conversations.converse(level, witness, victim), "a vítima já sabe");
        helper.assertValueEqual(heard.reputationOf(player.getUUID()), -7, "opinião não muda duas vezes");
        helper.assertValueEqual(hurt.reputationOf(player.getUUID()), -25, "opinião da vítima não muda");

        // A ficha de quem ouviu mostra a lembrança, com quem contou.
        CitizenSheetPayload sheet = CitizenSheetPayload.of(heard, 0, player.getUUID(), level.getGameTime(), CitizenRegistry.get(level.getServer()));
        helper.assertValueEqual(sheet.memories().size(), 1, "lembranças na ficha");
        helper.assertValueEqual(sheet.memories().getFirst().teller(), saw.firstName(), "quem contou, na ficha");
        helper.assertValueEqual(sheet.memories().getFirst().victim(), hurt.fullName(), "vítima, na ficha");
        player.discard();
        helper.succeed();
    }

    /** Presente: a comida preferida vale +5, é consumida, e o segundo presente do dia é recusado. */
    @GameTest(maxTicks = 20)
    public void giftsRepairTrust(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Villager villager = villager(helper);
        CitizenProfile profile = Citizens.resolve(level, villager);
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL); // no criativo o presente não gasta a comida

        ItemStack favorite = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(profile.favoriteFoods().getFirst())), 3);
        helper.assertTrue(Gifts.isGift(favorite, profile), "a comida preferida deveria servir de presente");
        helper.assertTrue(!Gifts.isGift(new ItemStack(Items.STICK), profile), "graveto não é presente");

        helper.assertTrue(Gifts.give(player, level, villager, profile, favorite), "deveria aceitar o presente");
        helper.assertValueEqual(profile.reputationOf(player.getUUID()), 5, "opinião depois do presente");
        helper.assertValueEqual(favorite.getCount(), 2, "uma unidade consumida");

        helper.assertTrue(!Gifts.give(player, level, villager, profile, favorite), "segundo presente no mesmo dia");
        helper.assertValueEqual(profile.reputationOf(player.getUUID()), 5, "opinião não muda");
        helper.assertValueEqual(favorite.getCount(), 2, "nada consumido");
        player.discard();
        helper.succeed();
    }
}
