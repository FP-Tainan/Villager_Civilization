package net.villagercivilization.request;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.VitalState;
import net.villagercivilization.economy.Economy;
import net.villagercivilization.economy.VillageStock;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.memory.EventRecord;
import net.villagercivilization.memory.MemorySource;
import net.villagercivilization.migration.Exploration;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.reputation.ReputationAction;
import net.villagercivilization.road.Bandits;
import net.villagercivilization.road.Roads;
import net.villagercivilization.reputation.ReputationService;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * O quadro de pedidos (seção 10): os moradores pedem o que a profissão deles gasta, o jogador
 * aceita, cumpre e entrega, e tudo é conferido no servidor.
 *
 * <p>O ciclo é o do documento: pedido gerado, aceito por um jogador (e só dele enquanto estiver
 * aceito), cumprido, validado e pago. A recompensa tem lastro: sai do tesouro da vila quando o
 * pedido é gerado ("reserva de recompensa") e volta para lá se ele vence. O que o jogador entrega
 * entra no estoque da vila, e a vila com pouca comida guardada pede comida antes de tudo.
 */
public final class Requests {

    /** Um pedido aberto fica no quadro por três dias de jogo. */
    public static final long OPEN_LIFETIME = 72000;
    /** Depois de aceito, o jogador tem dois dias de jogo para cumprir. */
    public static final long ACCEPTED_LIFETIME = 48000;
    /** De quanto em quanto tempo o quadro de cada vila é revisto: um minuto. */
    public static final int INTERVAL = 1200;
    /** Quantos pedidos um jogador pode ter aceitos ao mesmo tempo. */
    public static final int MAX_PER_PLAYER = 3;
    /** Quantos pedidos encerrados o mundo guarda; os mais antigos somem. */
    public static final int KEEP_FINISHED = 64;
    /** Um abate conta até esta distância além da borda do território. */
    public static final int SLAY_MARGIN = 32;
    /** O que o solicitante perde de confiança em quem aceitou e deixou vencer. */
    public static final int BROKEN_PROMISE = -5;
    /** O motivo do pedido de comida da vila, quando a reserva está baixa. */
    public static final String RESERVE = "reserve";
    /** Os motivos dos pedidos de estrada e de patrulha, que são da vila e não de uma profissão. */
    public static final String ROAD = "road";
    public static final String PATROL = "patrol";
    private static final String PILLAGER = "minecraft:pillager";
    private static final String GUARD = "villagercivilization:village_guard";
    /** Um abate da patrulha conta se foi a até esta distância de um bloco de estrada. */
    public static final int ROAD_MARGIN = 6;
    /** As estradas que estão sendo conferidas agora, para um clique repetido não começar outra conferência. */
    private static final java.util.Set<UUID> CHECKING = new java.util.HashSet<>();
    private static final String BREAD = "minecraft:bread";
    public static final String HOUSING = "housing";
    /** Se a vila com gente sem casa pede uma casa nova. Os testes desligam, e ligam no cenário que prova isso. */
    public static boolean housingRequests = true;
    public static final String HOUSEHOLD = "household";
    /** O que a casa de qualquer um gasta: pede quem não tem ofício, além da comida de que gosta. */
    private static final List<Template> HOUSEHOLD_ITEMS = List.of(
            Template.deliver("torch", 16, 3, 10), Template.deliver("oak_planks", 32, 4, 10), Template.deliver("cobblestone", 32, 4, 10),
            Template.deliver("white_wool", 6, 4, 10), Template.deliver("lantern", 2, 5, 10), Template.deliver("bucket", 1, 4, 10),
            Template.deliver("glass_pane", 8, 4, 10), Template.deliver("flower_pot", 2, 3, 10), Template.deliver("chest", 1, 3, 10));
    /** Feras do Wild Animals que rondam vilas: o guarda pede que sejam afastadas, se o mod estiver instalado. */
    private static final List<String> PREDATORS = List.of("lion", "tiger", "leopard", "panther", "bear", "black_bear", "boar",
            "crocodile", "alligator", "snake", "komodo_dragon", "lynx");
    /** Caça do Wild Animals: o que o coureiro e o açougueiro pedem, se o mod estiver instalado. */
    private static final List<String> GAME = List.of("deer", "roe_deer", "moose", "bison", "reindeer", "turkey", "duck");

    /** O resultado de uma ação no quadro; o id é o sufixo de {@code villagercivilization.request.result.<id>}. */
    public enum Result {
        OK, NOT_OPEN, TOO_MANY, NOT_YOURS, MISSING, NOT_HERE, CHECKING;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Um pedido possível de uma profissão. */
    private record Template(RequestData.Kind kind, String target, int amount, int emeralds, int friendship) {
        static Template deliver(String item, int amount, int emeralds, int friendship) {
            return new Template(RequestData.Kind.DELIVER, "minecraft:" + item, amount, emeralds, friendship);
        }

        static Template slay(String entity, int amount, int emeralds, int friendship) {
            return new Template(RequestData.Kind.SLAY, "minecraft:" + entity, amount, emeralds, friendship);
        }
    }

    /**
     * O que cada profissão pede: o que ela gasta para trabalhar. A chave é o id da profissão, e o
     * caminho dele é também o motivo do pedido. Fica aqui na 0.5; a seção 12 prevê datapacks.
     */
    private static final Map<String, List<Template>> TEMPLATES = Map.ofEntries(
            Map.entry("minecraft:librarian", List.of(Template.deliver("sugar_cane", 25, 8, 10), Template.deliver("paper", 16, 6, 10))),
            Map.entry("minecraft:cartographer", List.of(Template.deliver("paper", 24, 8, 10), Template.deliver("compass", 1, 6, 10),
                    new Template(RequestData.Kind.DISCOVER, "", 1, 20, 10))),
            Map.entry("minecraft:farmer", List.of(Template.deliver("bone_meal", 16, 5, 10), Template.deliver("wheat_seeds", 32, 4, 10))),
            Map.entry("minecraft:fisherman", List.of(Template.deliver("string", 12, 6, 10), Template.deliver("oak_boat", 1, 4, 10))),
            Map.entry("minecraft:butcher", List.of(Template.deliver("coal", 16, 6, 10), Template.deliver("porkchop", 12, 6, 10))),
            Map.entry("minecraft:shepherd", List.of(Template.deliver("white_wool", 16, 6, 10), Template.deliver("shears", 1, 4, 10))),
            Map.entry("minecraft:toolsmith", List.of(Template.deliver("iron_ingot", 12, 10, 12), Template.deliver("coal", 24, 8, 10))),
            Map.entry("minecraft:weaponsmith", List.of(Template.deliver("iron_ingot", 12, 10, 12), Template.deliver("flint", 16, 6, 10))),
            Map.entry("minecraft:armorer", List.of(Template.deliver("iron_ingot", 16, 12, 12), Template.deliver("coal", 24, 8, 10))),
            Map.entry("minecraft:cleric", List.of(Template.deliver("redstone", 16, 8, 10), Template.deliver("glass_bottle", 8, 5, 10))),
            Map.entry("minecraft:fletcher", List.of(Template.deliver("stick", 32, 4, 10), Template.deliver("feather", 16, 6, 10))),
            Map.entry("minecraft:leatherworker", List.of(Template.deliver("leather", 10, 8, 10), Template.deliver("rabbit_hide", 8, 6, 10))),
            Map.entry("minecraft:mason", List.of(Template.deliver("clay_ball", 20, 6, 10), Template.deliver("stone", 32, 6, 10))),
            Map.entry("villagercivilization:village_guard", List.of(Template.slay("zombie", 10, 16, 20), Template.slay("skeleton", 8, 16, 20))));

    private Requests() {
    }

    // ------------------------------------------------------------------ o quadro

    /** Os pedidos abertos ou aceitos de uma vila, do mais antigo para o mais novo. */
    public static List<RequestData> active(CitizenRegistry registry, VillageData village) {
        return registry.requests().stream()
                .filter(request -> request.state().active() && request.village().equals(village.id()))
                .toList();
    }

    /** Quantos pedidos a vila mantém no quadro: um, mais um a cada quatro habitantes, até cinco. */
    public static int capacity(int population) {
        return Math.clamp(1 + population / 4, 1, 5);
    }

    /**
     * Gera um pedido novo para a vila: sorteia um morador adulto e pede algo que a profissão dele
     * gasta. Quem não tem profissão pede a comida de que mais gosta. Cada morador tem um pedido
     * de cada vez, e a vila não repete o que já está no quadro (seção 10: "evitar missões duplicadas para a mesma demanda"),
     * nem pede o que já tem de sobra no estoque. Antes de tudo isso, a vila com menos comida que a
     * reserva pede pão. A recompensa é o que o tesouro puder pagar, até o valor de tabela.
     */
    public static Optional<RequestData> generate(CitizenRegistry registry, VillageData village, RandomSource random, long now) {
        List<CitizenProfile> members = Villages.members(registry, village);
        List<CitizenProfile> adults = new ArrayList<>(members.stream().filter(member -> member.isAdult(now)).toList());
        VillageStock stock = village.stock();
        List<RequestData> active = active(registry, village);
        // Cada morador tem um pedido de cada vez no quadro. O de estrada não conta: ele é da vila e não
        // tem prazo, e prenderia quem o assinou para sempre.
        adults.removeIf(adult -> active.stream().anyMatch(request -> request.kind() != RequestData.Kind.ROAD
                && request.kind() != RequestData.Kind.BUILD && request.requester().equals(adult.id())));
        if (!adults.isEmpty() && stock.food() < Economy.reserve(members.size())
                && active.stream().noneMatch(request -> request.reason().equals(RESERVE))) {
            int amount = Math.clamp(members.size() * 4, 16, 64);
            return Optional.of(create(registry, village, adults.get(random.nextInt(adults.size())),
                    new Template(RequestData.Kind.DELIVER, BREAD, amount, Math.max(6, amount * 24 / 64), 15), RESERVE, now));
        }
        // A estrada assaltada pede patrulha; quem pede é um guarda, se houver.
        boolean roads = village.links().all().stream().anyMatch(link -> !link.sea());
        if (!adults.isEmpty() && roads && village.links().raided()
                && active.stream().noneMatch(request -> request.kind() == RequestData.Kind.PATROL)) {
            CitizenProfile requester = adults.stream().filter(adult -> adult.profession().equals(GUARD)).findFirst()
                    .orElseGet(() -> adults.get(random.nextInt(adults.size())));
            return Optional.of(create(registry, village, requester, new Template(RequestData.Kind.PATROL, PILLAGER, 4, 20, 20), PATROL, now));
        }
        // Uma vila conhecida, na mesma dimensão e ainda sem ligação: a vila pede a estrada, uma de cada vez.
        if (!adults.isEmpty() && active.stream().noneMatch(request -> request.kind() == RequestData.Kind.ROAD)) {
            VillageData unlinked = village.known().stream().map(registry::findVillage).flatMap(Optional::stream)
                    .filter(other -> other.dimension().equals(village.dimension()) && !Roads.linked(village, other))
                    .min(java.util.Comparator.comparingDouble(other -> village.distanceSqr(other.centerPos()))).orElse(null);
            if (unlinked != null) {
                return Optional.of(create(registry, village, adults.get(random.nextInt(adults.size())),
                        new Template(RequestData.Kind.ROAD, unlinked.id().toString(), 1, 32, 20), ROAD, now));
            }
        }
        // Gente sem casa: a vila pede uma casa nova, uma de cada vez. Quem assina é quem está sem teto.
        if (housingRequests && !adults.isEmpty() && active.stream().noneMatch(request -> request.kind() == RequestData.Kind.BUILD)) {
            CitizenProfile roofless = adults.stream()
                    .filter(adult -> adult.home().house().isEmpty() && adult.home().travel().isEmpty()).findFirst().orElse(null);
            if (roofless != null) {
                return Optional.of(create(registry, village, roofless, new Template(RequestData.Kind.BUILD, HOUSING, 1, 24, 25), HOUSING, now));
            }
        }
        while (!adults.isEmpty()) {
            CitizenProfile requester = adults.remove(random.nextInt(adults.size()));
            List<Template> options = new ArrayList<>(templates(requester, random));
            while (!options.isEmpty()) {
                Template template = options.remove(random.nextInt(options.size()));
                boolean plenty = template.kind() == RequestData.Kind.DELIVER && stock.amount(template.target()) >= template.amount() * 2;
                // Só há o que descobrir se existe alguma vila que esta ainda não conhece.
                boolean nothingNew = template.kind() == RequestData.Kind.DISCOVER && registry.villages().stream()
                        .noneMatch(other -> other != village && !village.knows(other.id()));
                if (!plenty && !nothingNew && active.stream().noneMatch(request -> request.target().equals(template.target()))) {
                    return Optional.of(create(registry, village, requester, template, reason(requester), now));
                }
            }
        }
        return Optional.empty();
    }

    /** Põe o pedido no quadro, já com a recompensa separada do tesouro da vila. */
    private static RequestData create(CitizenRegistry registry, VillageData village, CitizenProfile requester,
                                      Template template, String reason, long now) {
        int reserved = village.stock().takeEmeralds(template.emeralds());
        RequestData request = new RequestData(UUID.randomUUID(), village.id(), requester.id(), template.kind(),
                template.target(), template.amount(), 0, reserved, template.friendship(),
                reason, RequestData.State.OPEN, Optional.empty(), now,
                // A estrada e a casa levam o tempo que levarem (não têm prazo).
                template.kind() == RequestData.Kind.ROAD || template.kind() == RequestData.Kind.BUILD
                        ? RequestData.NO_DEADLINE : now + OPEN_LIFETIME);
        registry.addRequest(request);
        return request;
    }

    private static List<Template> templates(CitizenProfile requester, RandomSource random) {
        List<Template> byProfession = TEMPLATES.get(requester.profession());
        if (byProfession != null) {
            List<Template> all = new ArrayList<>(byProfession);
            all.addAll(fromMods(requester.profession(), random));
            return all;
        }
        // Sem ofício que gaste alguma coisa: pede a comida preferida, ou alguma coisa para a casa.
        List<Template> all = new ArrayList<>(requester.favoriteFoods().stream()
                .map(food -> new Template(RequestData.Kind.DELIVER, food, 8, 4, 15)).toList());
        all.add(HOUSEHOLD_ITEMS.get(random.nextInt(HOUSEHOLD_ITEMS.size())));
        all.add(HOUSEHOLD_ITEMS.get(random.nextInt(HOUSEHOLD_ITEMS.size())));
        return all;
    }

    /**
     * O que os outros mods instalados acrescentam ao ofício: o lavrador pede colheitas e o pescador
     * peixes que não são do jogo (pelas tags comuns, então vale para qualquer mod de plantação), o
     * açougueiro carnes, e o guarda, o coureiro e o açougueiro conhecem os bichos do Wild Animals.
     */
    private static List<Template> fromMods(String profession, RandomSource random) {
        if (!net.villagercivilization.economy.Foods.ready()) {
            return List.of();
        }
        List<Template> extra = new ArrayList<>();
        switch (profession) {
            case "minecraft:farmer" -> {
                tagged("c", "crops", random).ifPresent(item -> extra.add(new Template(RequestData.Kind.DELIVER, item, 16, 6, 10)));
                tagged("c", "seeds", random).ifPresent(item -> extra.add(new Template(RequestData.Kind.DELIVER, item, 16, 4, 10)));
            }
            case "minecraft:fisherman" ->
                    tagged("minecraft", "fishes", random).ifPresent(item -> extra.add(new Template(RequestData.Kind.DELIVER, item, 6, 6, 10)));
            case "minecraft:butcher" -> {
                tagged("minecraft", "meat", random).ifPresent(item -> extra.add(new Template(RequestData.Kind.DELIVER, item, 8, 6, 10)));
                animal(GAME, random).ifPresent(animal -> extra.add(new Template(RequestData.Kind.SLAY, animal, 4, 8, 12)));
            }
            case "minecraft:leatherworker" ->
                    animal(GAME, random).ifPresent(animal -> extra.add(new Template(RequestData.Kind.SLAY, animal, 4, 8, 12)));
            case GUARD -> {
                animal(PREDATORS, random).ifPresent(animal -> extra.add(new Template(RequestData.Kind.SLAY, animal, 3, 16, 20)));
                animal(PREDATORS, random).ifPresent(animal -> extra.add(new Template(RequestData.Kind.SLAY, animal, 3, 16, 20)));
            }
            default -> {
            }
        }
        return extra;
    }

    /** Um item de outro mod que esteja na tag, sorteado. Vazio se nenhum mod instalado a preenche. */
    private static Optional<String> tagged(String namespace, String path, RandomSource random) {
        net.minecraft.tags.TagKey<Item> tag = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                Identifier.fromNamespaceAndPath(namespace, path));
        List<String> found = new ArrayList<>();
        for (net.minecraft.core.Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
            Identifier id = BuiltInRegistries.ITEM.getKey(holder.value());
            if (!id.getNamespace().equals("minecraft")) {
                found.add(id.toString());
            }
        }
        found.sort(null);
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(random.nextInt(found.size())));
    }

    /** Um bicho do Wild Animals da lista, sorteado entre os que existem nesta instalação. */
    private static Optional<String> animal(List<String> names, RandomSource random) {
        List<String> found = names.stream().map(name -> "wildanimals:" + name)
                .filter(id -> BuiltInRegistries.ENTITY_TYPE.containsKey(Identifier.parse(id))).toList();
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(random.nextInt(found.size())));
    }

    /** O pedido de descoberta feito na conversa: a vila quer saber que outras vilas há por perto. */
    public static RequestData openDiscover(CitizenRegistry registry, VillageData village, CitizenProfile requester, long now) {
        return active(registry, village).stream().filter(request -> request.kind() == RequestData.Kind.DISCOVER).findFirst()
                .orElseGet(() -> create(registry, village, requester, new Template(RequestData.Kind.DISCOVER, "", 1, 20, 10), "explore", now));
    }

    /** A casa que cumpre o pedido de construção: na vila, com escritura do jogador, válida e com cama livre. */
    public static Optional<net.villagercivilization.housing.HouseData> builtHouse(CitizenRegistry registry, VillageData village, ServerPlayer player) {
        return registry.houses().stream()
                .filter(house -> house.registered() && house.valid() && house.freeBeds() > 0
                        && house.owner().filter(player.getUUID()::equals).isPresent()
                        && village.contains(house.dimension(), BlockPos.of(house.anchor())))
                .min(java.util.Comparator.comparingInt(net.villagercivilization.housing.HouseData::number));
    }

    /** A casa nova recebe quem pediu, se ainda está sem teto, ou outra família sem casa da vila que caiba nela. */
    private static void houseWarming(CitizenRegistry registry, VillageData village, RequestData request,
                                     net.villagercivilization.housing.HouseData house, long now) {
        List<CitizenProfile> roofless = new ArrayList<>();
        registry.find(request.requester()).ifPresent(roofless::add);
        roofless.addAll(Villages.members(registry, village));
        for (CitizenProfile head : roofless) {
            if (!head.isAdult(now) || head.home().house().isPresent() || head.home().travel().isPresent()) {
                continue;
            }
            List<CitizenProfile> family = net.villagercivilization.housing.Invitations.family(registry, head, now);
            if (family.size() <= house.freeBeds()) {
                family.forEach(member -> Housing.moveIn(registry, member, house));
                return;
            }
        }
    }

    private static String reason(CitizenProfile requester) {
        if (!TEMPLATES.containsKey(requester.profession())) {
            return "hungry";
        }
        Identifier profession = Identifier.tryParse(requester.profession());
        return profession == null ? "hungry" : profession.getPath();
    }

    // ------------------------------------------------------------------ aceitar, desistir, entregar

    /** O jogador aceita um pedido aberto. Passa a ser só dele, com prazo novo. */
    public static Result accept(ServerLevel level, ServerPlayer player, RequestData request) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        if (!atVillage(level, registry, player, request)) {
            return Result.NOT_HERE;
        }
        if (request.state() != RequestData.State.OPEN) {
            return Result.NOT_OPEN;
        }
        long mine = registry.requests().stream()
                .filter(other -> other.state() == RequestData.State.ACCEPTED && other.acceptedBy().filter(player.getUUID()::equals).isPresent())
                .count();
        if (mine >= MAX_PER_PLAYER) {
            return Result.TOO_MANY;
        }
        request.setState(RequestData.State.ACCEPTED);
        request.setAcceptedBy(Optional.of(player.getUUID()));
        request.setProgress(0);
        if (!request.timeless()) {
            request.setDeadline(level.getGameTime() + ACCEPTED_LIFETIME);
        }
        registry.setDirty();
        return Result.OK;
    }

    /** O jogador desiste: o pedido volta ao quadro, aberto, e o progresso se perde. */
    public static Result abandon(ServerLevel level, ServerPlayer player, RequestData request) {
        if (!isMine(player, request)) {
            return Result.NOT_YOURS;
        }
        request.setState(RequestData.State.OPEN);
        request.setAcceptedBy(Optional.empty());
        request.setProgress(0);
        if (!request.timeless()) {
            request.setDeadline(level.getGameTime() + OPEN_LIFETIME);
        }
        CitizenRegistry.get(level.getServer()).setDirty();
        return Result.OK;
    }

    /**
     * A entrega (seção 10: "validar entregas atomicamente"). Para um pedido de itens, o jogador
     * precisa ter tudo na mochila: ou sai tudo de uma vez, ou não sai nada. Para um pedido de
     * abates, os abates já foram contados um a um. Cumprido, o jogador recebe a recompensa.
     */
    public static Result deliver(ServerLevel level, ServerPlayer player, RequestData request) {
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        if (!isMine(player, request)) {
            return Result.NOT_YOURS;
        }
        if (!atVillage(level, registry, player, request)) {
            return Result.NOT_HERE;
        }
        if (request.kind() == RequestData.Kind.DELIVER) {
            Item item = itemOf(request);
            if (item == null || count(player, item) < request.amount()) {
                return Result.MISSING;
            }
            take(player, item, request.amount());
            request.setProgress(request.amount());
            // O que foi entregue entra no estoque da vila.
            registry.findVillage(request.village()).ifPresent(village -> village.stock().add(request.target(), request.amount()));
        } else if (request.kind() == RequestData.Kind.DISCOVER) {
            // A descoberta: uma vila em que o jogador esteve e que esta ainda não conhecia.
            VillageData village = registry.findVillage(request.village()).orElse(null);
            VillageData found = village == null ? null : Exploration.visitedUnknown(registry, village, player).orElse(null);
            if (found == null) {
                return Result.MISSING;
            }
            Exploration.meet(registry, village, found);
            request.setProgress(request.amount());
            giveMap(level, player, found);
        } else if (request.kind() == RequestData.Kind.BUILD) {
            VillageData village = registry.findVillage(request.village()).orElse(null);
            net.villagercivilization.housing.HouseData house = village == null ? null : builtHouse(registry, village, player).orElse(null);
            if (house == null) {
                return Result.MISSING;
            }
            request.setProgress(request.amount());
            houseWarming(registry, village, request, house, level.getGameTime());
        } else if (request.kind() == RequestData.Kind.ROAD) {
            Result road = checkRoad(level, registry, player, request);
            if (road != Result.OK) {
                return road;
            }
            request.setProgress(request.amount());
        } else if (!request.complete()) {
            return Result.MISSING;
        } else if (request.kind() == RequestData.Kind.PATROL) {
            registry.findVillage(request.village()).ifPresent(village -> Bandits.patrolled(registry, village, level.getGameTime()));
        }
        request.setState(RequestData.State.DONE);
        reward(level, registry, player, request);
        registry.setDirty();
        return Result.OK;
    }

    /**
     * A conferência do pedido de estrada. Se as vilas já estão ligadas, ou as duas têm porto, está
     * cumprido. Senão, a estrada é conferida aos poucos, e o jogador é avisado quando acabar: se
     * ela liga as duas vilas, o pedido é pago; se não, ele fica sabendo onde ela para.
     */
    private static Result checkRoad(ServerLevel level, CitizenRegistry registry, ServerPlayer player, RequestData request) {
        VillageData village = registry.findVillage(request.village()).orElse(null);
        VillageData other = otherVillage(registry, request).orElse(null);
        if (village == null || other == null) {
            return Result.MISSING;
        }
        if (Roads.linked(village, other)) {
            return Result.OK;
        }
        if (Roads.bothHavePorts(village, other)) {
            Roads.link(registry, village, other, true, Roads.distance(village, other), List.of());
            return Result.OK;
        }
        if (CHECKING.add(request.id())) {
            UUID asker = player.getUUID();
            Roads.survey(level, village, other, (world, survey) -> roadChecked(world, request, village, other, asker, survey));
        }
        return Result.CHECKING;
    }

    private static void roadChecked(ServerLevel level, RequestData request, VillageData village, VillageData other,
                                    UUID asker, Roads.Survey survey) {
        CHECKING.remove(request.id());
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(asker);
        if (!survey.complete()) {
            if (player != null) {
                BlockPos stop = survey.closest();
                player.sendSystemMessage(survey.noStart()
                        ? Component.translatable("villagercivilization.road.no_start", village.name(), Roads.REACH)
                        : Component.translatable("villagercivilization.road.incomplete", other.name(), stop.getX(), stop.getY(), stop.getZ()));
            }
            return;
        }
        Roads.link(registry, village, other, false, survey.length(), survey.path());
        if (player != null) {
            player.sendSystemMessage(Component.translatable("villagercivilization.road.complete", village.name(), other.name(), survey.length()));
            // Quem pediu a conferência ainda tem o pedido: ele é pago agora. Senão, fica pronto para quando voltar.
            if (isMine(player, request)) {
                request.setProgress(request.amount());
                request.setState(RequestData.State.DONE);
                reward(level, registry, player, request);
                registry.setDirty();
            }
        }
    }

    /** A vila do alvo de um pedido de estrada. */
    public static Optional<VillageData> otherVillage(CitizenRegistry registry, RequestData request) {
        try {
            return request.kind() == RequestData.Kind.ROAD ? registry.findVillage(UUID.fromString(request.target())) : Optional.empty();
        } catch (IllegalArgumentException malformed) {
            return Optional.empty();
        }
    }

    /** O mapa da vila descoberta, que o cartógrafo dá junto com a recompensa (na mesma dimensão). */
    private static void giveMap(ServerLevel level, ServerPlayer player, VillageData found) {
        if (!found.dimension().equals(Housing.dimensionOf(level))) {
            return;
        }
        ItemStack map = net.minecraft.world.item.MapItem.create(level, found.centerPos().getX(), found.centerPos().getZ(), (byte) 1, true, true);
        map.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                Component.translatable("villagercivilization.request.map", found.name()));
        if (!player.getInventory().add(map) && !map.isEmpty()) {
            player.spawnAtLocation(level, map);
        }
    }

    private static void reward(ServerLevel level, CitizenRegistry registry, ServerPlayer player, RequestData request) {
        int left = request.emeralds();
        while (left > 0) {
            ItemStack stack = new ItemStack(Items.EMERALD, Math.min(left, 64));
            left -= stack.getCount();
            if (!player.getInventory().add(stack) && !stack.isEmpty()) {
                player.spawnAtLocation(level, stack);
            }
        }
        CitizenProfile requester = registry.find(request.requester()).orElse(null);
        if (requester == null || requester.state() != VitalState.ALIVE) {
            return;
        }
        // O solicitante passa a lembrar do favor; a lembrança vale o que a tabela diz, e o resto é do pedido.
        long now = level.getGameTime();
        EventRecord event = new EventRecord(UUID.randomUUID(), ReputationAction.COMPLETE_QUEST, player.getUUID(),
                Optional.of(requester.id()), Housing.dimensionOf(level), player.blockPosition().asLong(), now, List.of());
        registry.addEvent(event);
        ReputationService.learn(requester, event, MemorySource.INVOLVED, null, now);
        requester.addReputation(player.getUUID(), request.friendship() - ReputationAction.COMPLETE_QUEST.delta());
    }

    /**
     * Um abate do jogador (seção 10: "abates registrados por jogador, localização e período"):
     * só conta para um pedido que ele já aceitou, do tipo certo, e perto da vila que pediu.
     */
    public static void onKill(ServerPlayer player, LivingEntity victim) {
        ServerLevel level = player.level();
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        String type = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()).toString();
        for (RequestData request : registry.requests()) {
            boolean patrol = request.kind() == RequestData.Kind.PATROL;
            if ((request.kind() != RequestData.Kind.SLAY && !patrol) || request.complete() || !isMine(player, request)
                    || !request.target().equals(type)) {
                continue;
            }
            VillageData village = registry.findVillage(request.village()).orElse(null);
            if (village == null || !village.dimension().equals(Housing.dimensionOf(level))) {
                continue;
            }
            if (patrol) {
                // A patrulha conta os saqueadores de estrada, e qualquer um abatido à beira de uma.
                if (!victim.entityTags().contains(Bandits.TAG) && !nearRoad(level, victim.blockPosition())) {
                    continue;
                }
            } else {
                double reach = village.radius() + SLAY_MARGIN;
                if (village.distanceSqr(victim.blockPosition()) > reach * reach) {
                    continue;
                }
            }
            request.setProgress(request.progress() + 1);
            registry.setDirty();
            player.sendOverlayMessage(Component.translatable(
                    request.complete() ? "villagercivilization.request.slay_ready" : "villagercivilization.request.slay_progress",
                    request.progress(), request.amount()));
        }
    }

    private static boolean nearRoad(ServerLevel level, BlockPos pos) {
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-ROAD_MARGIN, -3, -ROAD_MARGIN), pos.offset(ROAD_MARGIN, 1, ROAD_MARGIN))) {
            if (level.getBlockState(near).is(Roads.ROAD)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMine(ServerPlayer player, RequestData request) {
        return request.state() == RequestData.State.ACCEPTED && request.acceptedBy().filter(player.getUUID()::equals).isPresent();
    }

    /** O quadro só atende quem está na vila do pedido. */
    private static boolean atVillage(ServerLevel level, CitizenRegistry registry, ServerPlayer player, RequestData request) {
        return registry.findVillage(request.village())
                .filter(village -> village.contains(Housing.dimensionOf(level), player.blockPosition())).isPresent();
    }

    // ------------------------------------------------------------------ itens

    private static Item itemOf(RequestData request) {
        Identifier id = Identifier.tryParse(request.target());
        return id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
    }

    /** Quanto do pedido o jogador já tem: os itens na mochila, os abates contados, ou a vila visitada. */
    public static int have(CitizenRegistry registry, ServerPlayer player, RequestData request) {
        return switch (request.kind()) {
            case DELIVER -> count(player, request);
            case SLAY, PATROL -> request.progress();
            case ROAD -> registry.findVillage(request.village())
                    .filter(village -> otherVillage(registry, request).filter(other -> Roads.linked(village, other)).isPresent()).isPresent() ? 1 : 0;
            case DISCOVER -> registry.findVillage(request.village())
                    .flatMap(village -> Exploration.visitedUnknown(registry, village, player)).isPresent() ? 1 : 0;
            case BUILD -> registry.findVillage(request.village())
                    .flatMap(village -> builtHouse(registry, village, player)).isPresent() ? 1 : 0;
        };
    }

    /** Quantos itens do pedido o jogador tem na mochila. */
    public static int count(ServerPlayer player, RequestData request) {
        Item item = request.kind() == RequestData.Kind.DELIVER ? itemOf(request) : null;
        return item == null ? 0 : count(player, item);
    }

    public static int count(ServerPlayer player, Item item) {
        Inventory inventory = player.getInventory();
        int count = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(item)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    public static void take(ServerPlayer player, Item item, int amount) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize() && amount > 0; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(item)) {
                int taken = Math.min(amount, stack.getCount());
                stack.shrink(taken);
                amount -= taken;
            }
        }
    }

    // ------------------------------------------------------------------ a rodada

    /** Uma rodada por dimensão: vence e cancela o que passou, e renova o quadro das vilas carregadas. */
    public static void tick(ServerLevel level) {
        if ((level.getGameTime() + 600) % INTERVAL != 0) {
            return;
        }
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        long now = level.getGameTime();
        // Os pedidos valem para o mundo todo; uma dimensão só cuida deles, para não contar duas vezes.
        if (level == level.getServer().overworld()) {
            expire(registry, now);
        }
        if (!Villages.automatic) {
            return;
        }
        String dimension = Housing.dimensionOf(level);
        for (VillageData village : List.copyOf(registry.villages())) {
            if (village.dimension().equals(dimension) && level.isLoaded(village.centerPos())
                    && active(registry, village).size() < capacity(Villages.members(registry, village).size())) {
                generate(registry, village, level.getRandom(), now);
            }
        }
    }

    /**
     * Encerra o que não vale mais: o pedido cujo solicitante morreu ou cuja vila sumiu é
     * cancelado; o aberto que passou do prazo vence; o aceito que passou do prazo vence e custa
     * um pouco da confiança do solicitante. A recompensa separada volta ao tesouro da vila. Os
     * encerrados mais antigos são esquecidos.
     */
    public static void expire(CitizenRegistry registry, long now) {
        for (RequestData request : registry.requests()) {
            if (!request.state().active()) {
                continue;
            }
            CitizenProfile requester = registry.find(request.requester()).orElse(null);
            // Morreu, a vila sumiu, ou ele se mudou para outra vila: o pedido não tem mais dono.
            if (requester == null || requester.state() != VitalState.ALIVE || registry.findVillage(request.village()).isEmpty()
                    || requester.home().village().filter(request.village()::equals).isEmpty()) {
                request.setState(RequestData.State.CANCELLED);
                refund(registry, request);
                registry.setDirty();
            } else if (request.kind() == RequestData.Kind.ROAD && request.state() == RequestData.State.OPEN
                    && otherVillage(registry, request).filter(other -> !registry.findVillage(request.village())
                    .filter(village -> Roads.linked(village, other)).isPresent()).isEmpty()) {
                // A outra vila sumiu, ou alguém já fez a ligação: não há mais o que pedir.
                request.setState(RequestData.State.CANCELLED);
                refund(registry, request);
                registry.setDirty();
            } else if (now >= request.deadline()) {
                if (request.state() == RequestData.State.ACCEPTED) {
                    request.acceptedBy().ifPresent(player -> requester.addReputation(player, BROKEN_PROMISE));
                }
                request.setState(RequestData.State.EXPIRED);
                refund(registry, request);
                registry.setDirty();
            }
        }
        List<RequestData> finished = registry.requests().stream().filter(request -> !request.state().active()).toList();
        for (int n = 0; n < finished.size() - KEEP_FINISHED; n++) {
            registry.removeRequest(finished.get(n).id());
        }
    }

    private static void refund(CitizenRegistry registry, RequestData request) {
        registry.findVillage(request.village()).ifPresent(village -> village.stock().addEmeralds(request.emeralds()));
    }
}
