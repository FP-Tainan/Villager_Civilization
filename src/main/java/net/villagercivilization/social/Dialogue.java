package net.villagercivilization.social;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.kingdom.Kingdoms;
import net.villagercivilization.network.CitizenActionPayload;
import net.villagercivilization.network.CitizenSheetPayload;
import net.villagercivilization.network.DialoguePayload;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.reputation.ReputationLevel;
import net.villagercivilization.request.Requests;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A conversa do jogador com um cidadão (seção 04: a opinião muda como ele trata você). O que ele
 * diz e o que ele topa dependem do nível da opinião:
 *
 * <ul>
 *   <li><b>Inimigo e hostil</b>: manda embora, não conta nada, não faz favor.</li>
 *   <li><b>Neutro</b>: cumprimenta e conta uma novidade da vila. Um dedo de prosa por dia rende +1
 *       de opinião, até {@link #SMALL_TALK_CAP}: conversa abre a porta, mas amizade se ganha com atos.</li>
 *   <li><b>Amigável</b>: conta duas novidades, e passa a dizer onde ficam as vilas que conhece.</li>
 *   <li><b>Amigo</b>: conta três, e faz um favor por dia: dá uma das comidas de que gosta.</li>
 *   <li><b>Amigo próximo</b>: o favor vem em dobro, com uma esmeralda.</li>
 * </ul>
 *
 * <p>Além disso ele fala de si ({@link #about}), dos outros ({@link #gossip}) e do que o jogador
 * pode fazer por ele ({@link #advice}); quanto melhor a opinião, mais ele conta. As falas têm
 * variantes sorteadas, para a mesma pergunta não render sempre a mesma frase.
 */
public final class Dialogue {

    /** As ações de {@link CitizenActionPayload}. */
    public static final int SHEET = 0;
    public static final int GREET = 1;
    public static final int NEWS = 2;
    public static final int FAVOR = 3;
    public static final int ABOUT = 4;
    public static final int GOSSIP = 5;
    public static final int ADVICE = 6;

    /** Amizade ou desafeto com outro cidadão a partir do qual ele comenta. */
    public static final int GOSSIP_THRESHOLD = 10;

    /** Até onde o jogador alcança um cidadão para ver a ficha ou conversar. */
    public static final double REACH = 8.0;
    /** Só de conversa, a opinião não passa disto. */
    public static final int SMALL_TALK_CAP = 30;
    /** Um dia de jogo entre duas conversas que contam, e entre dois favores. */
    public static final long COOLDOWN = 24000;
    /** Com menos comida que isto por morador, a vila está com a despensa curta. */
    public static final int LOW_FOOD_DAYS = 2;

    private Dialogue() {
    }

    /** O pedido chegou do cliente: confere o cidadão e responde com a ficha ou com a fala. */
    public static void handle(ServerPlayer player, CitizenActionPayload payload) {
        ServerLevel level = player.level();
        Entity entity = level.getEntity(payload.entityId());
        if (!(entity instanceof LivingEntity target) || !target.isAlive() || !Citizens.isCitizen(target)
                || player.isSpectator() || player.distanceToSqr(target) > REACH * REACH) {
            return;
        }
        CitizenProfile profile = Citizens.resolve(level, target);
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        if (payload.action() == SHEET) {
            if (ServerPlayNetworking.canSend(player, CitizenSheetPayload.TYPE)) {
                ServerPlayNetworking.send(player, CitizenSheetPayload.of(profile, target.getId(), player.getUUID(), level.getGameTime(), registry));
            }
            return;
        }
        Component line = switch (payload.action()) {
            case NEWS -> news(player, level, profile);
            case FAVOR -> favor(player, level, profile);
            case ABOUT -> about(player, level, profile);
            case GOSSIP -> gossip(player, level, profile);
            case ADVICE -> advice(player, level, profile);
            default -> greet(player, level, profile);
        };
        if (target instanceof Mob mob) {
            mob.getLookControl().setLookAt(player, 30.0f, 30.0f);
        }
        level.playSound(null, target.blockPosition(), voice(profile.levelOf(player.getUUID())), SoundSource.NEUTRAL, 1.0f, 1.0f);
        if (ServerPlayNetworking.canSend(player, DialoguePayload.TYPE)) {
            ServerPlayNetworking.send(player, new DialoguePayload(target.getId(), profile.fullName(), profile.profession(),
                    profile.reputationOf(player.getUUID()), line));
        } else {
            player.sendSystemMessage(Component.literal("<" + profile.firstName() + "> ").append(line));
        }
    }

    private static SoundEvent voice(ReputationLevel opinion) {
        return opinion.refusesTrade() ? SoundEvents.VILLAGER_NO
                : opinion == ReputationLevel.NEUTRAL ? SoundEvents.VILLAGER_AMBIENT : SoundEvents.VILLAGER_YES;
    }

    /**
     * O cumprimento. Do neutro para cima, a primeira conversa do dia rende +1 de opinião, enquanto
     * ela estiver abaixo de {@link #SMALL_TALK_CAP}. Depois do cumprimento vem como ele está.
     */
    public static Component greet(ServerPlayer player, ServerLevel level, CitizenProfile profile) {
        UUID who = player.getUUID();
        ReputationLevel opinion = profile.levelOf(who);
        if (opinion.refusesTrade()) {
            return pick(level, "greet." + opinion.id(), 3, player.getName());
        }
        long now = level.getGameTime();
        long last = profile.social().lastTalkWith(who);
        if ((last == Long.MIN_VALUE || now - last >= COOLDOWN) && profile.reputationOf(who) < SMALL_TALK_CAP) {
            profile.social().setLastTalk(who, now);
            profile.addReputation(who, 1);
            CitizenRegistry.get(level.getServer()).setDirty();
        }
        MutableComponent text = pick(level, "greet." + profile.levelOf(who).id(), 3, player.getName(), profile.firstName());
        text.append(" ").append(pick(level, "mood." + mood(profile, now), 2));
        // De vez em quando, uma frase do jeito dele.
        List<String> traits = profile.personality().dominantTraits(2);
        if (!traits.isEmpty() && profile.isAdult(now) && level.getRandom().nextInt(3) == 0) {
            text.append(" ").append(line("trait." + traits.get(level.getRandom().nextInt(traits.size()))));
        }
        return text;
    }

    /** Ele fala de si: o ofício e a origem para o neutro; a idade, o gosto e o jeito para o amigável; a família para o amigo. */
    public static Component about(ServerPlayer player, ServerLevel level, CitizenProfile profile) {
        ReputationLevel opinion = profile.levelOf(player.getUUID());
        if (opinion.refusesTrade()) {
            return pick(level, "about.refuse", 2);
        }
        long now = level.getGameTime();
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        VillageData village = profile.home().village().flatMap(registry::findVillage).orElse(null);
        boolean adult = profile.isAdult(now);
        List<Component> facts = new ArrayList<>();
        if (!adult) {
            facts.add(line("about.child_self", profile.ageYears(now)));
        } else {
            Identifier job = Identifier.tryParse(profile.profession());
            Component work = job == null ? Component.literal(profile.profession())
                    : Component.translatable("entity." + job.getNamespace() + ".villager." + job.getPath());
            facts.add(village == null ? line("about.work_alone", work) : line("about.work", work, village.name()));
        }
        if (!profile.origin().isEmpty() && (village == null || !profile.origin().equals(village.name()))) {
            facts.add(line("about.origin", profile.origin()));
        }
        if (opinion.ordinal() >= ReputationLevel.FRIENDLY.ordinal()) {
            if (adult) {
                facts.add(line("about.age", profile.ageYears(now)));
            }
            facts.add(line("about.activity", Component.translatable("villagercivilization.activity." + profile.favoriteActivity())));
            profile.personality().dominantTraits(1).forEach(trait -> facts.add(line("about.trait." + trait)));
        }
        if (opinion.ordinal() >= ReputationLevel.FRIEND.ordinal() && adult) {
            CitizenProfile partner = profile.home().partner().flatMap(registry::find).orElse(null);
            facts.add(partner == null ? line("about.single") : line("about.married." + profile.gender().id(), partner.firstName()));
            int children = profile.home().children().size();
            if (children > 0) {
                facts.add(line(children == 1 ? "about.child" : "about.children", children));
            }
            if (profile.home().house().isEmpty()) {
                facts.add(line("about.homeless"));
            }
        }
        return join(facts, facts.size());
    }

    /** Ele fala dos outros: só do amigável para cima, um comentário; do amigo para cima, dois. */
    public static Component gossip(ServerPlayer player, ServerLevel level, CitizenProfile profile) {
        ReputationLevel opinion = profile.levelOf(player.getUUID());
        if (opinion.refusesTrade()) {
            return pick(level, "about.refuse", 2);
        }
        if (opinion.ordinal() < ReputationLevel.FRIENDLY.ordinal()) {
            return pick(level, "gossip.stranger", 2);
        }
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        List<Component> facts = new ArrayList<>();
        UUID liked = null;
        UUID disliked = null;
        for (var relation : profile.social().relations().entrySet()) {
            CitizenProfile other = registry.find(relation.getKey()).orElse(null);
            if (other == null || other.state() != net.villagercivilization.citizen.VitalState.ALIVE) {
                continue;
            }
            if (relation.getValue() >= GOSSIP_THRESHOLD && (liked == null || relation.getValue() > profile.social().relationOf(liked))) {
                liked = relation.getKey();
            }
            if (relation.getValue() <= -GOSSIP_THRESHOLD && (disliked == null || relation.getValue() < profile.social().relationOf(disliked))) {
                disliked = relation.getKey();
            }
        }
        if (liked != null) {
            facts.add(line("gossip.friend", registry.find(liked).orElseThrow().fullName()));
        }
        if (disliked != null) {
            facts.add(line("gossip.dislike", registry.find(disliked).orElseThrow().fullName()));
        }
        VillageData village = profile.home().village().flatMap(registry::findVillage).orElse(null);
        if (village != null) {
            List<CitizenProfile> members = Villages.members(registry, village);
            UUID ruler = Kingdoms.kingdomOf(registry, village).flatMap(kingdom -> kingdom.ruler()).orElse(null);
            if (ruler != null) {
                facts.add(ruler.equals(profile.id()) ? line("gossip.ruler_self")
                        : line("gossip.ruler", registry.find(ruler).map(CitizenProfile::fullName).orElse("?")));
            }
            long homeless = members.stream().filter(member -> member.home().house().isEmpty()).count();
            if (homeless > 0) {
                facts.add(line(homeless == 1 ? "gossip.homeless_one" : "gossip.homeless", homeless));
            }
            facts.add(line(members.size() == 1 ? "gossip.population_one" : "gossip.population", members.size(), village.name()));
        }
        if (facts.isEmpty()) {
            return pick(level, "gossip.nothing", 2);
        }
        // Começa de um ponto sorteado, para não ser sempre o mesmo comentário.
        java.util.Collections.rotate(facts, level.getRandom().nextInt(facts.size()));
        return join(facts, opinion.ordinal() >= ReputationLevel.FRIEND.ordinal() ? 2 : 1);
    }

    /** O que o jogador pode fazer por ele ou pela vila: o que mais aperta agora. O amigável já diz do que gosta. */
    public static Component advice(ServerPlayer player, ServerLevel level, CitizenProfile profile) {
        ReputationLevel opinion = profile.levelOf(player.getUUID());
        if (opinion == ReputationLevel.ENEMY) {
            return line("advice.enemy");
        }
        if (opinion == ReputationLevel.HOSTILE) {
            return line("advice.hostile");
        }
        boolean trusted = opinion.ordinal() >= ReputationLevel.FRIENDLY.ordinal();
        Component food = new ItemStack(favorite(profile)).getHoverName();
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        VillageData village = profile.home().village().flatMap(registry::findVillage).orElse(null);
        int population = village == null ? 0 : Villages.members(registry, village).size();
        boolean lowFood = village != null && population > 0 && village.stock().food() < population * LOW_FOOD_DAYS;
        if (profile.needs().hunger() < 40 || lowFood) {
            return trusted ? line("advice.food_favorite", food) : line("advice.food");
        }
        if (profile.home().house().isEmpty() && profile.isAdult(level.getGameTime())) {
            return line("advice.home");
        }
        if (village != null && village.links().raided()) {
            return line("advice.patrol");
        }
        if (village != null && Requests.active(registry, village).stream().anyMatch(request -> request.acceptedBy().isEmpty())) {
            return line("advice.board");
        }
        return trusted ? line("advice.gift_favorite", food) : pick(level, "advice.visit", 2);
    }

    private static Component join(List<Component> facts, int limit) {
        MutableComponent text = Component.empty();
        for (int n = 0; n < Math.min(limit, facts.size()); n++) {
            text.append(n == 0 ? "" : " ").append(facts.get(n));
        }
        return text;
    }

    /** Uma das {@code count} variantes da fala, sorteada: {@code <key>.1} a {@code <key>.<count>}. */
    private static MutableComponent pick(ServerLevel level, String key, int count, Object... args) {
        return line(key + "." + (1 + level.getRandom().nextInt(count)), args);
    }

    /** Como o cidadão está, pela necessidade que mais aperta. */
    static String mood(CitizenProfile profile, long now) {
        if (!profile.isAdult(now)) {
            return "child";
        }
        if (profile.needs().hunger() < 40) {
            return "hungry";
        }
        if (profile.needs().safety() < 40) {
            return "afraid";
        }
        if (profile.home().house().isEmpty()) {
            return "homeless";
        }
        if (profile.needs().energy() < 40) {
            return "tired";
        }
        if (profile.needs().social() < 40) {
            return "lonely";
        }
        return profile.needs().satisfaction() >= 70 ? "happy" : "fine";
    }

    /** As novidades da vila: uma para o neutro, duas para o amigável, três do amigo para cima. */
    public static Component news(ServerPlayer player, ServerLevel level, CitizenProfile profile) {
        ReputationLevel opinion = profile.levelOf(player.getUUID());
        if (opinion.refusesTrade()) {
            return line("news.refuse");
        }
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        VillageData village = profile.home().village().flatMap(registry::findVillage).orElse(null);
        if (village == null) {
            return line("news.no_village");
        }
        boolean trusted = opinion.ordinal() >= ReputationLevel.FRIENDLY.ordinal();
        List<Component> facts = new ArrayList<>();

        // Primeiro o que aperta a vila; depois o que o jogador pode fazer; por fim o que ela sabe do mundo.
        int population = Villages.members(registry, village).size();
        if (population > 0 && village.stock().food() < population * LOW_FOOD_DAYS) {
            facts.add(line("news.low_food"));
        }
        if (village.links().raided()) {
            facts.add(line("news.raided"));
        }
        long open = Requests.active(registry, village).stream().filter(request -> request.acceptedBy().isEmpty()).count();
        if (open > 0) {
            facts.add(line(open == 1 ? "news.request" : "news.requests", open));
        }
        if (trusted) {
            Kingdoms.kingdomOf(registry, village).ifPresent(kingdom -> facts.add(line("news.kingdom", kingdom.name())));
            List<VillageData> known = village.known().stream().map(registry::findVillage).flatMap(java.util.Optional::stream)
                    .filter(other -> other.dimension().equals(village.dimension())).toList();
            if (!known.isEmpty()) {
                VillageData other = known.get(level.getRandom().nextInt(known.size()));
                facts.add(line("news.known", other.name(), distance(village.centerPos(), other.centerPos()),
                        line("direction." + direction(village.centerPos(), other.centerPos()))));
            } else {
                facts.add(line("news.alone"));
            }
        }
        if (facts.isEmpty()) {
            facts.add(line("news.calm", village.name()));
        }
        int limit = opinion.ordinal() >= ReputationLevel.FRIEND.ordinal() ? 3 : trusted ? 2 : 1;
        MutableComponent text = Component.empty();
        for (int n = 0; n < Math.min(limit, facts.size()); n++) {
            text.append(n == 0 ? "" : " ").append(facts.get(n));
        }
        return text;
    }

    /** O favor: do amigo para cima, uma vez por dia, uma das comidas de que ele gosta. */
    public static Component favor(ServerPlayer player, ServerLevel level, CitizenProfile profile) {
        UUID who = player.getUUID();
        ReputationLevel opinion = profile.levelOf(who);
        if (opinion.refusesTrade()) {
            return line("favor.refuse");
        }
        long now = level.getGameTime();
        if (!profile.isAdult(now)) {
            return line("favor.child");
        }
        if (opinion.ordinal() < ReputationLevel.FRIEND.ordinal()) {
            return line("favor.stranger");
        }
        long last = profile.social().lastFavorTo(who);
        if (last != Long.MIN_VALUE && now - last < COOLDOWN) {
            return line("favor.too_soon");
        }
        profile.social().setLastFavor(who, now);
        CitizenRegistry.get(level.getServer()).setDirty();

        boolean close = opinion == ReputationLevel.CLOSE_FRIEND;
        ItemStack food = new ItemStack(favorite(profile), close ? 2 : 1);
        Component name = food.getHoverName();
        give(player, food);
        if (close) {
            give(player, new ItemStack(Items.EMERALD));
        }
        return line(close ? "favor.close" : "favor.friend", name);
    }

    private static Item favorite(CitizenProfile profile) {
        for (String id : profile.favoriteFoods()) {
            Identifier identifier = Identifier.tryParse(id);
            Item item = identifier == null ? null : BuiltInRegistries.ITEM.getOptional(identifier).orElse(null);
            if (item != null && item != Items.AIR) {
                return item;
            }
        }
        return Items.BREAD;
    }

    private static void give(ServerPlayer player, ItemStack stack) {
        if (!player.getInventory().add(stack) && !stack.isEmpty()) {
            player.spawnAtLocation(player.level(), stack);
        }
    }

    private static int distance(BlockPos from, BlockPos to) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        // Ninguém diz "a 487 blocos": arredonda para a dezena.
        return (int) Math.round(Math.sqrt(dx * dx + dz * dz) / 10.0) * 10;
    }

    /** Para que lado fica {@code to}, em oito direções. O norte é o Z negativo. */
    static String direction(BlockPos from, BlockPos to) {
        double angle = Math.toDegrees(Math.atan2(to.getX() - from.getX(), -(to.getZ() - from.getZ())));
        String[] names = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"};
        return names[(int) Math.floorMod(Math.round(angle / 45.0), 8)];
    }

    private static MutableComponent line(String key, Object... args) {
        return Component.translatable("villagercivilization.talk." + key, args);
    }
}
