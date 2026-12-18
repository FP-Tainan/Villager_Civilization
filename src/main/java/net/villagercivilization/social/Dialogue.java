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
    /** O jogador fechou a ficha ou a conversa: o cidadão pode voltar a andar. */
    public static final int RELEASE = 7;

    /** Sem notícia do jogador por este tempo, o cidadão desiste de esperar e segue a vida. */
    public static final int HOLD_TIME = 2400;

    /** Quem está parado, atendendo um jogador: o jogador e até quando espera. */
    private record Hold(UUID player, long until) {
    }

    private static final java.util.Map<UUID, Hold> HOLDS = new java.util.HashMap<>();

    /** O nó das perguntas gerais, para onde a conversa volta depois de uma ação. */
    public static final String HUB = "hub";
    /** O nó com as respostas a um pedido oferecido na conversa. */
    public static final String WORK_OFFER = "work_offer";
    /** O nó que oferece a busca por outras vilas, quando a vila não conhece nenhuma. */
    public static final String DISCOVER_OFFER = "discover_offer";
    /** O máximo que uma resposta gentil rende de uma vez. */
    public static final int MAX_KINDNESS = 3;
    /** Com esta comida por morador ou mais, a vila está de despensa cheia. */
    public static final int PLENTY_FOOD_DAYS = 8;
    /** Com esta gente ou mais, os moradores comentam que a vila cresceu. */
    public static final int GROWING_VILLAGE = 12;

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
        if (payload.action() == RELEASE) {
            if (entity instanceof LivingEntity held) {
                release(player, held);
            }
            return;
        }
        if (!(entity instanceof LivingEntity target) || !target.isAlive() || !Citizens.isCitizen(target)
                || player.isSpectator() || player.distanceToSqr(target) > REACH * REACH) {
            return;
        }
        CitizenProfile profile = Citizens.resolve(level, target);
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        hold(player, target, level.getGameTime());
        if (payload.action() == SHEET) {
            if (ServerPlayNetworking.canSend(player, CitizenSheetPayload.TYPE)) {
                ServerPlayNetworking.send(player, CitizenSheetPayload.of(profile, target.getId(), player.getUUID(), level.getGameTime(), registry));
            }
            return;
        }
        open(player, level, target, profile);
    }

    /** O jogador escolheu uma resposta na tela de conversa. */
    public static void handle(ServerPlayer player, net.villagercivilization.network.DialogueChoicePayload payload) {
        ServerLevel level = player.level();
        Entity entity = level.getEntity(payload.entityId());
        if (!(entity instanceof LivingEntity target) || !target.isAlive() || !Citizens.isCitizen(target)
                || player.isSpectator() || player.distanceToSqr(target) > REACH * REACH) {
            return;
        }
        hold(player, target, level.getGameTime());
        choose(player, level, target, Citizens.resolve(level, target), payload.node(), payload.response());
    }

    /**
     * O cidadão para onde está para atender o jogador, com a ficha ou a conversa aberta. Sem isso
     * ele seguia andando, saía do alcance e as respostas deixavam de valer.
     */
    public static void hold(ServerPlayer player, LivingEntity target, long now) {
        HOLDS.put(target.getUUID(), new Hold(player.getUUID(), now + HOLD_TIME));
    }

    /** O jogador que o prendia o solta; outro jogador não o solta por ele. */
    public static void release(ServerPlayer player, LivingEntity target) {
        Hold hold = HOLDS.get(target.getUUID());
        if (hold != null && hold.player().equals(player.getUUID())) {
            HOLDS.remove(target.getUUID());
        }
    }

    public static boolean held(LivingEntity target) {
        return HOLDS.containsKey(target.getUUID());
    }

    public static void clear() {
        HOLDS.clear();
    }

    /**
     * Mantém parado, olhando para o jogador, quem o está atendendo. Solta sozinho se o jogador
     * some, se afasta ou fica tempo demais sem dar notícia.
     */
    public static void tick(ServerLevel level) {
        if (HOLDS.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        double reach = REACH + 2;
        HOLDS.entrySet().removeIf(entry -> {
            Hold hold = entry.getValue();
            if (now >= hold.until()) {
                return true;
            }
            if (!(level.getEntity(entry.getKey()) instanceof Mob mob)) {
                return false;
            }
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(hold.player());
            if (player == null || player.level() != level || !mob.isAlive() || player.distanceToSqr(mob) > reach * reach) {
                return true;
            }
            mob.getNavigation().stop();
            mob.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
            mob.setDeltaMovement(0.0, Math.min(mob.getDeltaMovement().y, 0.0), 0.0);
            mob.getLookControl().setLookAt(player, 30.0f, 30.0f);
            return false;
        });
    }

    /** O que se sabe do cidadão e do momento, para o livro escolher a fala. */
    public static DialogueBook.Facts facts(ServerPlayer player, ServerLevel level, CitizenProfile profile) {
        UUID who = player.getUUID();
        long now = level.getGameTime();
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        VillageData village = profile.home().village().flatMap(registry::findVillage).orElse(null);
        java.util.Set<String> state = new java.util.HashSet<>();
        if (village != null) {
            List<CitizenProfile> members = Villages.members(registry, village);
            int population = members.size();
            if (members.stream().anyMatch(member -> member.isAdult(now) && member.home().house().isEmpty())) {
                state.add("housing_short");
            }
            if (population >= GROWING_VILLAGE) {
                state.add("growing");
            }
            if (Kingdoms.kingdomOf(registry, village).flatMap(kingdom -> kingdom.ruler()).filter(profile.id()::equals).isPresent()) {
                state.add("is_ruler");
            }
            if (village.founder().filter(who::equals).isPresent()) {
                state.add("player_founder");
            }
            if (population > 0 && village.stock().food() < population * LOW_FOOD_DAYS) {
                state.add("low_food");
            }
            if (population > 0 && village.stock().food() >= population * PLENTY_FOOD_DAYS) {
                state.add("plenty_food");
            }
            if (village.links().raided()) {
                state.add("raided");
            }
            if (Requests.active(registry, village).stream().anyMatch(request -> request.acceptedBy().isEmpty())) {
                state.add("requests");
            }
            if (!village.known().isEmpty()) {
                state.add("knows_village");
            } else {
                state.add("knows_none");
            }
            if (Requests.active(registry, village).stream().anyMatch(request -> request.acceptedBy().filter(who::equals).isPresent())) {
                state.add("player_task");
            }
            if (village.kingdom().isPresent()) {
                state.add("kingdom");
            }
        }
        if (profile.social().relations().values().stream().anyMatch(relation -> relation >= GOSSIP_THRESHOLD)) {
            state.add("has_friend");
        }
        net.villagercivilization.intrigue.Intrigues.flags(registry, village, profile, player, now, state);
        // O que ele lembra deste jogador: o que viu, o que sofreu e o que lhe contaram.
        java.util.Set<String> remembers = new java.util.HashSet<>();
        for (net.villagercivilization.memory.Memory memory : profile.social().memories()) {
            registry.findEvent(memory.event()).filter(event -> event.author().equals(who)).ifPresent(event -> {
                remembers.add(event.action().id());
                if (memory.source() == net.villagercivilization.memory.MemorySource.INVOLVED) {
                    remembers.add("victim:" + event.action().id());
                }
                if (memory.source() == net.villagercivilization.memory.MemorySource.HEARSAY && event.action().isCrime()) {
                    remembers.add("heard_crime");
                }
            });
        }
        boolean snow = level.isRaining() && level.getBiome(player.blockPosition()).value()
                .getPrecipitationAt(player.blockPosition(), level.getSeaLevel()) == net.minecraft.world.level.biome.Biome.Precipitation.SNOW;
        long seen = profile.social().lastSeen(who);
        long gift = profile.social().lastGiftFrom(who);
        long clock = Math.floorMod(level.getOverworldClockTime(), 24000L);
        String time = clock < 1000 ? "dawn" : clock < 5000 ? "morning" : clock < 7000 ? "noon" : clock < 11500 ? "afternoon"
                : clock < 13000 ? "dusk" : clock < 23000 ? "night" : "dawn";
        return new DialogueBook.Facts(profile.profession(), profile.reputationOf(who), seen == Long.MIN_VALUE,
                profile.personality().dominantTraits(2), time, snow ? "snow" : level.isThundering() ? "thunder" : level.isRaining() ? "rain" : "clear",
                profile.isAdult(now), profile.home().partner().isPresent(), !profile.home().children().isEmpty(),
                profile.home().house().isEmpty(), village != null, state,
                seen == Long.MIN_VALUE ? -1 : (int) ((now - seen) / COOLDOWN),
                gift != Long.MIN_VALUE && now - gift < COOLDOWN * 3, remembers);
    }

    /**
     * Os valores que toda fala do livro recebe, nesta ordem: {@code %1$s} o jogador, {@code %2$s} o
     * nome do cidadão, {@code %3$s} a vila dele, {@code %4$s} a profissão, {@code %5$s} o cônjuge,
     * {@code %6$s} o melhor amigo, {@code %7$s} uma vila conhecida, {@code %8$s} a idade e
     * {@code %9$s} há quantos dias não se falam; depois, os nomes das intrigas da vila
     * ({@link net.villagercivilization.intrigue.Intrigues#names}). O que não existe vem vazio.
     */
    static Object[] arguments(ServerPlayer player, ServerLevel level, CitizenProfile profile, DialogueBook.Facts facts) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        VillageData village = profile.home().village().flatMap(registry::findVillage).orElse(null);
        Identifier job = Identifier.tryParse(profile.profession());
        Component work = job == null ? Component.literal(profile.profession())
                : Component.translatable("entity." + job.getNamespace() + ".villager." + job.getPath());
        String spouse = profile.home().partner().flatMap(registry::find).map(CitizenProfile::firstName).orElse("");
        String friend = profile.social().relations().entrySet().stream()
                .filter(relation -> relation.getValue() >= GOSSIP_THRESHOLD)
                .max(java.util.Map.Entry.comparingByValue())
                .flatMap(relation -> registry.find(relation.getKey())).map(CitizenProfile::firstName).orElse("");
        String nearby = village == null ? "" : village.known().stream().map(registry::findVillage)
                .flatMap(java.util.Optional::stream).map(VillageData::name).findFirst().orElse("");
        String[] intrigue = net.villagercivilization.intrigue.Intrigues.names(registry, village, profile, level.getGameTime());
        List<Object> all = new ArrayList<>(List.of(player.getName(), profile.firstName(), village == null ? "" : village.name(), work, spouse,
                friend, nearby, profile.ageYears(level.getGameTime()), Math.max(0, facts.absentDays())));
        all.addAll(List.of(intrigue));
        return all.toArray();
    }

    /** Abre a conversa: o livro escolhe a fala de entrada. Sem nenhuma que sirva, o cumprimento simples. */
    public static void open(ServerPlayer player, ServerLevel level, LivingEntity target, CitizenProfile profile) {
        DialogueBook.Facts facts = facts(player, level, profile);
        java.util.Map<String, DialogueBook.Node> book = DialogueBook.all();
        DialogueBook.Node node = DialogueBook.entry(book, facts, new java.util.Random(level.getRandom().nextLong()));
        profile.social().setLastSeen(player.getUUID(), level.getGameTime());
        CitizenRegistry.get(level.getServer()).setDirty();
        if (node == null) {
            say(player, level, target, profile, greet(player, level, profile), book.get(HUB), facts);
        } else {
            say(player, level, target, profile, spoken(node, level, arguments(player, level, profile, facts)), node, facts);
        }
    }

    /**
     * A resposta escolhida: mexe na opinião, faz a ação e manda a fala seguinte. Uma resposta que
     * o nó não oferece a este jogador agora (outro nó, condição que deixou de valer) é ignorada.
     */
    public static void choose(ServerPlayer player, ServerLevel level, LivingEntity target, CitizenProfile profile,
                              String nodeId, String responseId) {
        java.util.Map<String, DialogueBook.Node> book = DialogueBook.all();
        DialogueBook.Node node = book.get(nodeId);
        if (node == null) {
            return;
        }
        DialogueBook.Facts facts = facts(player, level, profile);
        DialogueBook.Response response = DialogueBook.responses(book, node, facts).stream()
                .filter(offered -> offered.id().equals(responseId)).findFirst().orElse(null);
        if (response == null) {
            return;
        }
        affinity(player, level, profile, response.affinity());
        DialogueBook.Node next = response.next().isEmpty() ? book.get(HUB) : book.get(response.next());
        // Quem pergunta por trabalho ouve o pedido em aberto e pode aceitá-lo ali mesmo.
        java.util.Optional<net.villagercivilization.request.RequestData> offer = response.action().equals("work")
                ? offer(level, profile) : java.util.Optional.empty();
        if (offer.isPresent() && book.get(WORK_OFFER) != null) {
            next = book.get(WORK_OFFER);
        }
        // Quem ouve que a vila não conhece nenhuma outra já pode se oferecer para procurar.
        if (response.action().equals("news") && facts.village().contains("knows_none") && profile.reputationOf(player.getUUID()) >= 0
                && book.get(DISCOVER_OFFER) != null) {
            next = book.get(DISCOVER_OFFER);
        }
        Component line = response.action().contains(":") ? net.villagercivilization.intrigue.Intrigues.act(player, level, profile, response.action())
                : switch (response.action()) {
            case "news" -> news(player, level, profile);
            case "about" -> about(player, level, profile);
            case "gossip" -> gossip(player, level, profile);
            case "advice" -> advice(player, level, profile);
            case "favor" -> favor(player, level, profile);
            case "mood" -> pick(level, "mood." + mood(profile, level.getGameTime()), 2);
            case "work" -> offer.isPresent() ? describe(level, profile, offer.get())
                    : facts.village().contains("requests") ? line("advice.board") : line("work.none");
            case "apologize" -> apologize(player, level, profile);
            case "trade" -> trade(player, level, target, profile);
            case "close" -> null;
            default -> next == null ? null : spoken(next, level, arguments(player, level, profile, facts));
        };
        if (line == null || next == null) {
            close(player, target, profile);
            return;
        }
        // A opinião pode ter mudado com a resposta: as respostas seguintes são as de agora.
        say(player, level, target, profile, line, next, facts(player, level, profile));
    }

    /**
     * Mexe na opinião por uma resposta. Grosseria sempre pesa. Gentileza conta uma vez por dia
     * por cidadão, no máximo {@link #MAX_KINDNESS} de cada vez, e só até {@link #SMALL_TALK_CAP}:
     * conversa abre a porta, mas amizade se ganha com atos.
     *
     * @return quanto a opinião mudou de fato
     */
    public static int affinity(ServerPlayer player, ServerLevel level, CitizenProfile profile, int delta) {
        UUID who = player.getUUID();
        if (delta == 0) {
            return 0;
        }
        long now = level.getGameTime();
        int before = profile.reputationOf(who);
        if (delta > 0) {
            long last = profile.social().lastTalkWith(who);
            if ((last != Long.MIN_VALUE && now - last < COOLDOWN) || before >= SMALL_TALK_CAP) {
                return 0;
            }
            profile.social().setLastTalk(who, now);
            delta = Math.min(Math.min(delta, MAX_KINDNESS), SMALL_TALK_CAP - before);
        }
        profile.addReputation(who, delta);
        CitizenRegistry.get(level.getServer()).setDirty();
        return profile.reputationOf(who) - before;
    }

    /**
     * O pedido que este cidadão oferece na conversa: de entrega, de caça ou de patrulha, ainda em
     * aberto no quadro da vila dele. O dele mesmo vem primeiro; depois, o mais antigo.
     */
    public static java.util.Optional<net.villagercivilization.request.RequestData> offer(ServerLevel level, CitizenProfile profile) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        VillageData village = profile.home().village().flatMap(registry::findVillage).orElse(null);
        if (village == null) {
            return java.util.Optional.empty();
        }
        return Requests.active(registry, village).stream()
                .filter(request -> request.state() == net.villagercivilization.request.RequestData.State.OPEN && switch (request.kind()) {
                    case DELIVER -> !Requests.RESERVE.equals(request.target());
                    case SLAY, PATROL, DISCOVER, BUILD -> true;
                    default -> false;
                })
                .min(java.util.Comparator.comparing((net.villagercivilization.request.RequestData request) -> !request.requester().equals(profile.id()))
                        .thenComparing(net.villagercivilization.request.RequestData::createdAt)
                        .thenComparing(net.villagercivilization.request.RequestData::id));
    }

    /** O pedido, dito por ele: o que é, quanto e o que paga. */
    private static Component describe(ServerLevel level, CitizenProfile profile, net.villagercivilization.request.RequestData request) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        Identifier id = Identifier.tryParse(request.target());
        Component thing = switch (request.kind()) {
            case DELIVER -> id == null ? Component.literal(request.target()) : net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(id)
                    .map(item -> new net.minecraft.world.item.ItemStack(item).getHoverName()).orElse(Component.literal(request.target()));
            case SLAY -> id == null ? Component.literal(request.target()) : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(id)
                    .map(net.minecraft.world.entity.EntityType::getDescription).orElse(Component.literal(request.target()));
            case DISCOVER, BUILD -> Component.empty();
            default -> net.minecraft.world.entity.EntityTypes.PILLAGER.getDescription();
        };
        boolean mine = request.requester().equals(profile.id());
        String who = registry.find(request.requester()).map(CitizenProfile::firstName).orElse("?");
        return line("work." + (mine ? "mine." : "offer.") + request.kind().id(), who, request.amount(), thing, request.emeralds());
    }

    /** O jogador aceitou, na conversa, o pedido oferecido: vale como aceitar no quadro. */
    public static Component acceptOffer(ServerPlayer player, ServerLevel level, CitizenProfile profile) {
        net.villagercivilization.request.RequestData request = offer(level, profile).orElse(null);
        if (request == null) {
            return line("work.none");
        }
        Requests.Result result = Requests.accept(level, player, request);
        return result == Requests.Result.OK ? line("work.accepted")
                : Component.translatable("villagercivilization.request.result." + result.id());
    }

    /**
     * O jogador se oferece, na conversa, para procurar outras vilas: a vila abre o pedido de
     * descoberta (se ainda não tem) e ele já sai aceito.
     */
    public static Component seekVillages(ServerPlayer player, ServerLevel level, CitizenProfile profile) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        VillageData village = profile.home().village().flatMap(registry::findVillage).orElse(null);
        if (village == null) {
            return line("news.no_village");
        }
        net.villagercivilization.request.RequestData request = Requests.openDiscover(registry, village, profile, level.getGameTime());
        if (request.acceptedBy().filter(player.getUUID()::equals).isPresent()) {
            return line("work.discover.already");
        }
        Requests.Result result = Requests.accept(level, player, request);
        return result == Requests.Result.OK ? line("work.discover.accepted")
                : Component.translatable("villagercivilization.request.result." + result.id());
    }

    /**
     * O jogador diz, na conversa, que cumpriu o que aceitou: vale como entregar no quadro. Confere
     * todos os pedidos que ele aceitou nesta vila e paga os que estão cumpridos.
     */
    public static Component deliverTasks(ServerPlayer player, ServerLevel level, CitizenProfile profile) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        VillageData village = profile.home().village().flatMap(registry::findVillage).orElse(null);
        List<net.villagercivilization.request.RequestData> mine = village == null ? List.of() : Requests.active(registry, village).stream()
                .filter(request -> request.acceptedBy().filter(player.getUUID()::equals).isPresent()).toList();
        if (mine.isEmpty()) {
            return line("work.no_task");
        }
        Requests.Result first = null;
        int done = 0;
        for (net.villagercivilization.request.RequestData request : mine) {
            Requests.Result result = Requests.deliver(level, player, request);
            if (result == Requests.Result.OK) {
                done++;
            } else if (first == null) {
                first = result;
            }
        }
        if (done > 0) {
            return line("work.delivered");
        }
        return first == Requests.Result.MISSING ? line("work.missing")
                : Component.translatable("villagercivilization.request.result." + first.id());
    }

    /** O pedido de desculpas: o inimigo não aceita, o esquentado também não; os outros que estão de mal cedem um pouco por dia. */
    public static Component apologize(ServerPlayer player, ServerLevel level, CitizenProfile profile) {
        ReputationLevel opinion = profile.levelOf(player.getUUID());
        if (!opinion.refusesTrade() && profile.reputationOf(player.getUUID()) >= 0) {
            return line("apology.unneeded");
        }
        if (opinion == ReputationLevel.ENEMY || profile.personality().dominantTraits(2).contains("short_tempered")) {
            return line("apology.reject");
        }
        return affinity(player, level, profile, 2) > 0 ? line("apology.accept") : line("apology.later");
    }

    /** Abre o comércio do aldeão, se ele negocia com este jogador; a conversa fecha. */
    private static Component trade(ServerPlayer player, ServerLevel level, LivingEntity target, CitizenProfile profile) {
        if (profile.levelOf(player.getUUID()).refusesTrade()) {
            return Component.translatable("villagercivilization.message.refuses_trade", profile.firstName());
        }
        if (!(target instanceof net.minecraft.world.entity.npc.villager.AbstractVillager merchant) || merchant.isBaby()
                || merchant.getOffers().isEmpty() || merchant.isTrading()) {
            return line("trade.none");
        }
        close(player, target, profile);
        merchant.interact(player, net.minecraft.world.InteractionHand.MAIN_HAND, merchant.position());
        return null;
    }

    private static Component spoken(DialogueBook.Node node, ServerLevel level, Object[] arguments) {
        String key = node.key(new java.util.Random(level.getRandom().nextLong()));
        return node.text().isEmpty() ? Component.translatable(key, arguments) : Component.translatableWithFallback(key, node.text(), arguments);
    }

    /** Manda a fala e as respostas que o jogador pode dar agora. */
    private static void say(ServerPlayer player, ServerLevel level, LivingEntity target, CitizenProfile profile, Component line,
                            DialogueBook.Node node, DialogueBook.Facts facts) {
        if (target instanceof Mob mob) {
            mob.getLookControl().setLookAt(player, 30.0f, 30.0f);
        }
        level.playSound(null, target.blockPosition(), voice(profile.levelOf(player.getUUID())), SoundSource.NEUTRAL, 1.0f, 1.0f);
        if (!ServerPlayNetworking.canSend(player, DialoguePayload.TYPE)) {
            player.sendSystemMessage(Component.literal("<" + profile.firstName() + "> ").append(line));
            return;
        }
        Object[] arguments = arguments(player, level, profile, facts);
        List<DialoguePayload.Option> options = new ArrayList<>();
        if (node != null) {
            for (DialogueBook.Response response : DialogueBook.responses(DialogueBook.all(), node, facts)) {
                options.add(new DialoguePayload.Option(response.id(), response.text().isEmpty()
                        ? Component.translatable(response.key(), arguments)
                        : Component.translatableWithFallback(response.key(), response.text(), arguments)));
            }
        }
        ServerPlayNetworking.send(player, new DialoguePayload(target.getId(), profile.fullName(), profile.profession(),
                profile.reputationOf(player.getUUID()), line, node == null ? "" : node.id(), options));
    }

    private static void close(ServerPlayer player, LivingEntity target, CitizenProfile profile) {
        release(player, target);
        if (ServerPlayNetworking.canSend(player, DialoguePayload.TYPE)) {
            ServerPlayNetworking.send(player, new DialoguePayload(target.getId(), profile.fullName(), profile.profession(),
                    profile.reputationOf(player.getUUID()), Component.empty(), "", List.of()));
        }
    }

    /** Lê o livro de diálogos de todos os pacotes de dados. */
    public static void load(net.minecraft.server.packs.resources.ResourceManager resources) {
        java.util.Map<String, DialogueBook.Node> book = new java.util.LinkedHashMap<>();
        resources.listResources("villagercivilization/dialogue", id -> id.getPath().endsWith(".json")).forEach((id, resource) -> {
            try (java.io.Reader reader = resource.openAsReader()) {
                DialogueBook.parse(reader, book);
            } catch (Exception problem) {
                net.villagercivilization.VillagerCivilization.LOGGER.error("Diálogo ilegível em {}: {}", id, problem.toString());
            }
        });
        DialogueBook.problems(book).forEach(problem -> net.villagercivilization.VillagerCivilization.LOGGER.warn("Diálogo: {}", problem));
        DialogueBook.set(book);
        net.villagercivilization.VillagerCivilization.LOGGER.info("Diálogos: {} nós", book.size());
    }

    private static SoundEvent voice(ReputationLevel opinion) {
        return opinion.refusesTrade() ? SoundEvents.VILLAGER_NO
                : opinion == ReputationLevel.NEUTRAL ? SoundEvents.VILLAGER_AMBIENT : SoundEvents.VILLAGER_YES;
    }

    /**
     * O cumprimento simples, para quando o livro não tem fala de entrada que sirva: a saudação
     * do nível de opinião e, depois, como ele está.
     */
    public static Component greet(ServerPlayer player, ServerLevel level, CitizenProfile profile) {
        UUID who = player.getUUID();
        ReputationLevel opinion = profile.levelOf(who);
        if (opinion.refusesTrade()) {
            return pick(level, "greet." + opinion.id(), 3, player.getName());
        }
        long now = level.getGameTime();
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
    public static String direction(BlockPos from, BlockPos to) {
        double angle = Math.toDegrees(Math.atan2(to.getX() - from.getX(), -(to.getZ() - from.getZ())));
        String[] names = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"};
        return names[(int) Math.floorMod(Math.round(angle / 45.0), 8)];
    }

    private static MutableComponent line(String key, Object... args) {
        return Component.translatable("villagercivilization.talk." + key, args);
    }
}
