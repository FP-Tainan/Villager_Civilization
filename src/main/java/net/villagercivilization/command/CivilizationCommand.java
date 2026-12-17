package net.villagercivilization.command;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.LivingEntity;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.citizen.Citizens;
import net.villagercivilization.citizen.Personality;
import net.villagercivilization.citizen.VitalState;
import net.villagercivilization.housing.HouseData;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.kingdom.KingdomData;
import net.villagercivilization.kingdom.Kingdoms;
import net.villagercivilization.kingdom.Relation;
import net.villagercivilization.memory.EventRecord;
import net.villagercivilization.memory.Memory;
import net.villagercivilization.network.RequestBoardPayload;
import net.villagercivilization.network.VillageSheetPayload;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.reputation.ReputationLevel;
import net.villagercivilization.request.RequestData;
import net.villagercivilization.request.Requests;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;
import net.villagercivilization.trade.Shipment;
import net.villagercivilization.trade.Trade;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * {@code /vc}: o comando de diagnóstico pedido na "próxima ação" do documento de projeto.
 * <ul>
 *   <li>{@code /vc info}: o registro completo do cidadão mais próximo (até 8 blocos);</li>
 *   <li>{@code /vc memories}: o que o cidadão mais próximo lembra, e as amizades dele;</li>
 *   <li>{@code /vc home}: a casa e a família do cidadão mais próximo;</li>
 *   <li>{@code /vc village}: a vila onde você está; {@code list} mostra todas, {@code name <nome>} dá o nome;</li>
 *   <li>{@code /vc requests}: o quadro de pedidos da vila onde você está; {@code new} gera um pedido (operador);</li>
 *   <li>{@code /vc kingdom}: o reino da vila onde você está; {@code list} lista os reinos; {@code found [nome]} funda um com
 *       esta vila por capital e {@code relation <valor> <reino>} acerta a relação com outro (operador);</li>
 *   <li>{@code /vc map}: o mapa territorial da vila onde você está;</li>
 *   <li>{@code /vc trade}: o que a vila onde você está quer comprar e as cargas em viagem;</li>
 *   <li>{@code /vc roads}: as estradas e ligações por mar da vila onde você está;</li>
 *   <li>{@code /vc stock}: o estoque e o tesouro da vila onde você está; {@code day} roda um dia da economia (operador);</li>
 *   <li>{@code /vc census}: quantos cidadãos o mundo tem, vivos e mortos;</li>
 *   <li>{@code /vc reputation <valor>}: define a opinião do cidadão mais próximo sobre você (operador).</li>
 * </ul>
 */
public final class CivilizationCommand {

    private static final double REACH = 8.0;

    /** O 26.4 só aceita o verificador da Mojang em {@code requires}; uma lambda derruba o carregamento dos comandos. */
    private static final PermissionCheck GAMEMASTER = new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER);

    private static final SimpleCommandExceptionType NO_CITIZEN =
            new SimpleCommandExceptionType(Component.translatable("villagercivilization.command.no_citizen"));

    private static final SimpleCommandExceptionType NO_VILLAGE =
            new SimpleCommandExceptionType(Component.translatable("villagercivilization.command.no_village"));
    private static final SimpleCommandExceptionType NO_KINGDOM =
            new SimpleCommandExceptionType(Component.translatable("villagercivilization.command.no_kingdom"));
    private static final SimpleCommandExceptionType HAS_KINGDOM =
            new SimpleCommandExceptionType(Component.translatable("villagercivilization.command.has_kingdom"));
    private static final SimpleCommandExceptionType NO_REQUEST =
            new SimpleCommandExceptionType(Component.translatable("villagercivilization.command.no_request"));
    private static final SimpleCommandExceptionType NOT_FOUNDER =
            new SimpleCommandExceptionType(Component.translatable("villagercivilization.command.not_founder"));
    private static final SimpleCommandExceptionType NAME_TAKEN =
            new SimpleCommandExceptionType(Component.translatable("villagercivilization.command.name_taken"));

    private CivilizationCommand() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(
                Commands.literal("vc")
                        .then(Commands.literal("info").executes(CivilizationCommand::info))
                        .then(Commands.literal("census").executes(CivilizationCommand::census))
                        .then(Commands.literal("home").executes(CivilizationCommand::home))
                        .then(Commands.literal("requests").executes(CivilizationCommand::requests)
                                .then(Commands.literal("new").requires(Commands.hasPermission(GAMEMASTER))
                                        .executes(CivilizationCommand::newRequest)))
                        .then(Commands.literal("stock").executes(CivilizationCommand::stock)
                                .then(Commands.literal("day").requires(Commands.hasPermission(GAMEMASTER))
                                        .executes(CivilizationCommand::economyDay)))
                        .then(Commands.literal("roads").executes(CivilizationCommand::roads))
                        .then(Commands.literal("trade").executes(CivilizationCommand::trade))
                        .then(Commands.literal("map").executes(CivilizationCommand::map))
                        .then(Commands.literal("kingdom").executes(CivilizationCommand::kingdom)
                                .then(Commands.literal("list").executes(CivilizationCommand::kingdoms))
                                .then(Commands.literal("found").requires(Commands.hasPermission(GAMEMASTER))
                                        .executes(ctx -> foundKingdom(ctx, ""))
                                        .then(Commands.argument("name", StringArgument.greedyString())
                                                .executes(ctx -> foundKingdom(ctx, StringArgument.getString(ctx, "name")))))
                                .then(Commands.literal("relation").requires(Commands.hasPermission(GAMEMASTER))
                                        .then(Commands.argument("value", IntegerArgument.integer(Relation.MIN, Relation.MAX))
                                                .then(Commands.argument("name", StringArgument.greedyString())
                                                        .executes(CivilizationCommand::setRelation)))))
                        .then(Commands.literal("village").executes(CivilizationCommand::village)
                                .then(Commands.literal("list").executes(CivilizationCommand::villages))
                                .then(Commands.literal("name")
                                        .then(Commands.argument("name", StringArgument.greedyString())
                                                .executes(CivilizationCommand::nameVillage))))
                        .then(Commands.literal("memories").executes(CivilizationCommand::memories))
                        .then(Commands.literal("reputation").requires(Commands.hasPermission(GAMEMASTER))
                                .then(Commands.argument("value", IntegerArgument.integer(ReputationLevel.MIN, ReputationLevel.MAX))
                                        .executes(CivilizationCommand::setReputation)))));
    }

    private static int info(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = ctx.getSource().getLevel();
        CitizenProfile profile = Citizens.resolve(level, nearest(player, level));
        Personality p = profile.personality();
        int reputation = profile.reputationOf(player.getUUID());

        StringBuilder text = new StringBuilder();
        text.append(profile.fullName()).append(" (").append(profile.gender().id()).append(", ")
                .append(profile.ageYears(level.getGameTime())).append(")\n");
        text.append("id: ").append(profile.id()).append('\n');
        text.append("entity: ").append(profile.entityId().map(Object::toString).orElse("-")).append('\n');
        text.append("profession: ").append(profile.profession()).append(" | state: ").append(profile.state().id()).append('\n');
        text.append("personality: courage ").append(p.courage()).append(", sociability ").append(p.sociability())
                .append(", curiosity ").append(p.curiosity()).append(", diligence ").append(p.diligence())
                .append(", ambition ").append(p.ambition()).append(", temperament ").append(p.temperament()).append('\n');
        text.append("likes: ").append(String.join(", ", profile.favoriteFoods())).append("; ").append(profile.favoriteActivity()).append('\n');
        text.append("reputation: ").append(reputation).append(" (").append(ReputationLevel.of(reputation).id()).append(')');

        ctx.getSource().sendSuccess(() -> Component.literal(text.toString()), false);
        return 1;
    }

    private static int memories(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = ctx.getSource().getLevel();
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        CitizenProfile profile = Citizens.resolve(level, nearest(player, level));

        StringBuilder text = new StringBuilder(profile.fullName()).append(": ")
                .append(profile.social().memories().size()).append(" memories");
        for (Memory memory : profile.social().memories()) {
            EventRecord event = registry.findEvent(memory.event()).orElse(null);
            if (event == null) {
                continue;
            }
            text.append("\n- ").append(memory.source().id()).append(": ").append(event.action().id())
                    .append(" by ").append(event.author())
                    .append(event.victim().flatMap(registry::find).map(victim -> " on " + victim.fullName()).orElse(""))
                    .append(memory.toldBy().flatMap(registry::find).map(teller -> " (told by " + teller.fullName() + ")").orElse(""))
                    .append(" @ ").append(event.time());
        }
        profile.social().relations().forEach((id, value) -> registry.find(id).ifPresent(other ->
                text.append("\n").append(value > 0 ? "+" : "").append(value).append(' ').append(other.fullName())));

        ctx.getSource().sendSuccess(() -> Component.literal(text.toString()), false);
        return profile.social().memories().size();
    }

    private static int home(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = ctx.getSource().getLevel();
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        CitizenProfile profile = Citizens.resolve(level, nearest(player, level));
        HouseData house = Housing.houseOf(registry, profile).orElse(null);

        StringBuilder text = new StringBuilder(profile.fullName()).append('\n');
        if (house == null) {
            text.append("house: none");
        } else {
            BlockPos anchor = BlockPos.of(house.anchor());
            text.append("house: #").append(house.number()).append(house.registered() ? " (registered)" : " (recognized)")
                    .append(" at ").append(anchor.getX()).append(' ').append(anchor.getY()).append(' ').append(anchor.getZ())
                    .append(", beds ").append(house.capacity()).append(", residents ").append(house.residents().size())
                    .append(", quality ").append(house.scan().quality());
        }
        text.append("\npartner: ").append(profile.home().partner().flatMap(registry::find).map(CitizenProfile::fullName).orElse("-"));
        text.append("\nparents: ").append(names(registry, profile.home().parents()));
        text.append("\nchildren: ").append(names(registry, profile.home().children()));

        ctx.getSource().sendSuccess(() -> Component.literal(text.toString()), false);
        return 1;
    }

    private static VillageData villageHere(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        return Villages.villageAt(ctx.getSource().getLevel(), player.blockPosition()).orElseThrow(NO_VILLAGE::create);
    }

    private static int village(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        CitizenRegistry registry = CitizenRegistry.get(ctx.getSource().getServer());
        VillageData village = villageHere(ctx);
        VillageSheetPayload sheet = VillageSheetPayload.of(village, registry, player, ctx.getSource().getServer());
        BlockPos center = village.centerPos();
        ctx.getSource().sendSuccess(() -> Component.empty().append(sheet.asText()).append("\n" + (village.marked() ? "marker" : "center")
                + " at " + center.getX() + " " + center.getY() + " " + center.getZ() + ", radius " + village.radius()
                + (village.founderName().isEmpty() ? "" : ", founder " + village.founderName())), false);
        return sheet.population();
    }

    private static int requests(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        CitizenRegistry registry = CitizenRegistry.get(ctx.getSource().getServer());
        RequestBoardPayload board = RequestBoardPayload.of(villageHere(ctx), registry, player, ctx.getSource().getLevel().getGameTime());
        ctx.getSource().sendSuccess(board::asText, false);
        return board.entries().size();
    }

    /** O mapa territorial da vila onde você está: a tela, para quem tem o mod no cliente; senão, em texto. */
    private static int map(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        villageHere(ctx);
        net.villagercivilization.network.TerritoryMapPayload.send(ctx.getSource().getPlayerOrException());
        return 1;
    }

    private static KingdomData kingdomHere(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return Kingdoms.kingdomOf(CitizenRegistry.get(ctx.getSource().getServer()), villageHere(ctx)).orElseThrow(NO_KINGDOM::create);
    }

    /** O reino da vila onde você está: capital, governante, vilas e relações. */
    private static int kingdom(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CitizenRegistry registry = CitizenRegistry.get(ctx.getSource().getServer());
        KingdomData kingdom = kingdomHere(ctx);
        List<VillageData> villages = Kingdoms.villagesOf(registry, kingdom);
        StringBuilder text = new StringBuilder(kingdom.name()).append(": ruler ")
                .append(kingdom.ruler().flatMap(registry::find).map(CitizenProfile::fullName).orElse("none"))
                .append(", villages ").append(String.join(", ", villages.stream().map(VillageData::name).toList()));
        kingdom.relations().forEach((other, score) -> registry.findKingdom(other).ifPresent(found ->
                text.append("\n- ").append(found.name()).append(": ").append(Relation.of(score).id()).append(" (").append(score).append(")")));
        ctx.getSource().sendSuccess(() -> Component.literal(text.toString()), false);
        return villages.size();
    }

    private static int kingdoms(CommandContext<CommandSourceStack> ctx) {
        CitizenRegistry registry = CitizenRegistry.get(ctx.getSource().getServer());
        StringBuilder text = new StringBuilder("kingdoms: ").append(registry.kingdoms().size());
        for (KingdomData kingdom : registry.kingdoms()) {
            text.append("\n- ").append(kingdom.name()).append(": ")
                    .append(String.join(", ", Kingdoms.villagesOf(registry, kingdom).stream().map(VillageData::name).toList()));
        }
        ctx.getSource().sendSuccess(() -> Component.literal(text.toString()), false);
        return registry.kingdoms().size();
    }

    /** Funda um reino com a vila onde você está por capital, sem esperar ela crescer. */
    private static int foundKingdom(CommandContext<CommandSourceStack> ctx, String name) throws CommandSyntaxException {
        CitizenRegistry registry = CitizenRegistry.get(ctx.getSource().getServer());
        VillageData village = villageHere(ctx);
        if (village.kingdom().isPresent()) {
            throw HAS_KINGDOM.create();
        }
        KingdomData kingdom = Kingdoms.found(registry, village, name, ctx.getSource().getLevel().getGameTime());
        ctx.getSource().sendSuccess(() -> Component.literal("kingdom: " + kingdom.name() + ", capital " + village.name()), true);
        return 1;
    }

    /** Acerta a relação do reino daqui com o reino de nome dado. */
    private static int setRelation(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CitizenRegistry registry = CitizenRegistry.get(ctx.getSource().getServer());
        KingdomData kingdom = kingdomHere(ctx);
        String name = StringArgument.getString(ctx, "name");
        KingdomData other = registry.kingdoms().stream().filter(found -> found != kingdom && found.name().equalsIgnoreCase(name))
                .findFirst().orElseThrow(NO_KINGDOM::create);
        int value = IntegerArgument.getInteger(ctx, "value");
        Kingdoms.adjust(registry, kingdom, other, value - kingdom.score(other.id()));
        ctx.getSource().sendSuccess(() -> Component.literal(kingdom.name() + " / " + other.name() + ": " + Relation.of(value).id() + " (" + value + ")"), true);
        return value;
    }

    /** As cargas a caminho da vila onde você está, ou saídas dela. */
    private static int trade(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CitizenRegistry registry = CitizenRegistry.get(ctx.getSource().getServer());
        VillageData village = villageHere(ctx);
        long now = ctx.getSource().getLevel().getGameTime();
        List<Shipment> shipments = Trade.inTransit(registry, village);
        StringBuilder text = new StringBuilder(village.name()).append(": shipments ").append(shipments.size());
        text.append(", wants ").append(Trade.wants(registry, village, now));
        for (Shipment shipment : shipments) {
            text.append("\n- ").append(shipment.amount()).append("x ").append(shipment.item()).append(" ")
                    .append(registry.findVillage(shipment.from()).map(VillageData::name).orElse("?")).append(" -> ")
                    .append(registry.findVillage(shipment.to()).map(VillageData::name).orElse("?"))
                    .append(", ").append(shipment.cost()).append(" emeralds, arrives in ").append(Math.max(0, shipment.arrival() - now)).append(" ticks");
        }
        ctx.getSource().sendSuccess(() -> Component.literal(text.toString()), false);
        return shipments.size();
    }

    /** As ligações da vila onde você está: estradas conferidas, mar, e se as estradas estão seguras. */
    private static int roads(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        VillageData village = villageHere(ctx);
        CitizenRegistry registry = CitizenRegistry.get(ctx.getSource().getServer());
        long now = ctx.getSource().getLevel().getGameTime();
        net.villagercivilization.road.VillageLinks links = village.links();
        StringBuilder text = new StringBuilder(village.name()).append(": port ").append(links.port().isPresent() ? "yes" : "no")
                .append(", roads ").append(net.villagercivilization.road.Bandits.safe(village, now) ? "patrolled" : links.raided() ? "raided" : "unpatrolled");
        links.all().forEach(link -> text.append("\n- ").append(registry.findVillage(link.to()).map(VillageData::name).orElse("?"))
                .append(link.sea() ? ": sea, " : ": road, ").append(link.length()).append(" blocks"));
        ctx.getSource().sendSuccess(() -> Component.literal(text.toString()), false);
        return links.all().size();
    }

    private static int stock(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        VillageData village = villageHere(ctx);
        net.villagercivilization.economy.VillageStock stock = village.stock();
        StringBuilder text = new StringBuilder(village.name()).append(": emeralds ").append(stock.emeralds())
                .append(", food ").append(stock.food());
        stock.items().forEach((item, amount) -> text.append("\n- ").append(amount).append("x ").append(item));
        ctx.getSource().sendSuccess(() -> Component.literal(text.toString()), false);
        return stock.items().size();
    }

    /** Roda um dia da economia da vila agora, sem esperar o dia virar. */
    private static int economyDay(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        VillageData village = villageHere(ctx);
        CitizenRegistry registry = CitizenRegistry.get(ctx.getSource().getServer());
        net.villagercivilization.economy.Economy.DayReport report =
                net.villagercivilization.economy.Economy.day(registry, village, ctx.getSource().getLevel().getGameTime());
        // O dia inteiro, como na virada: a política e a compra do dia também.
        Kingdoms.daily(registry, village, ctx.getSource().getLevel().getGameTime());
        Optional<Trade.Deal> deal = Trade.daily(registry, village, ctx.getSource().getLevel().getGameTime());
        ctx.getSource().sendSuccess(() -> Component.literal("day: " + report + deal.map(made -> ", bought " + made.shipment().amount() + "x "
                + made.shipment().item() + " for " + made.shipment().cost() + (made.robbed() ? " (robbed)" : "")).orElse("")), true);
        return report.fed();
    }

    /** Põe um pedido novo no quadro da vila agora, sem esperar a rodada. */
    private static int newRequest(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerLevel level = ctx.getSource().getLevel();
        CitizenRegistry registry = CitizenRegistry.get(ctx.getSource().getServer());
        RequestData request = Requests.generate(registry, villageHere(ctx), level.getRandom(), level.getGameTime())
                .orElseThrow(NO_REQUEST::create);
        ctx.getSource().sendSuccess(() -> Component.literal("request: " + request.kind().id() + " " + request.amount() + "x " + request.target()), true);
        return 1;
    }

    private static int villages(CommandContext<CommandSourceStack> ctx) {
        CitizenRegistry registry = CitizenRegistry.get(ctx.getSource().getServer());
        StringBuilder text = new StringBuilder("villages: ").append(registry.villages().size());
        for (VillageData village : registry.villages()) {
            BlockPos center = village.centerPos();
            text.append("\n- ").append(village.name()).append(" @ ").append(center.getX()).append(' ').append(center.getZ())
                    .append(" (").append(village.dimension()).append("), radius ").append(village.radius())
                    .append(", population ").append(Villages.members(registry, village).size());
        }
        ctx.getSource().sendSuccess(() -> Component.literal(text.toString()), false);
        return registry.villages().size();
    }

    /** O fundador dá o nome à vila dele; um operador, a qualquer vila. */
    private static int nameVillage(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        CitizenRegistry registry = CitizenRegistry.get(ctx.getSource().getServer());
        VillageData village = villageHere(ctx);
        boolean founder = village.founder().filter(player.getUUID()::equals).isPresent();
        if (!founder && !Commands.hasPermission(GAMEMASTER).test(ctx.getSource())) {
            throw NOT_FOUNDER.create();
        }
        String old = village.name();
        if (!Villages.rename(registry, village, StringArgument.getString(ctx, "name"))) {
            throw NAME_TAKEN.create();
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("villagercivilization.command.village_renamed", old, village.name()), true);
        return 1;
    }

    private static String names(CitizenRegistry registry, java.util.List<java.util.UUID> citizens) {
        String names = citizens.stream().map(id -> registry.find(id).map(CitizenProfile::fullName).orElse("?"))
                .collect(java.util.stream.Collectors.joining(", "));
        return names.isEmpty() ? "-" : names;
    }

    private static int census(CommandContext<CommandSourceStack> ctx) {
        CitizenRegistry registry = CitizenRegistry.get(ctx.getSource().getServer());
        int dead = (int) registry.all().stream().filter(profile -> profile.state() == VitalState.DEAD).count();
        int alive = registry.size() - dead;
        ctx.getSource().sendSuccess(() -> Component.translatable("villagercivilization.command.census", alive, dead, registry.houses().size(),
                registry.villages().size()), false);
        return alive;
    }

    private static int setReputation(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = ctx.getSource().getLevel();
        CitizenProfile profile = Citizens.resolve(level, nearest(player, level));
        int value = profile.setReputation(player.getUUID(), IntegerArgument.getInteger(ctx, "value"));
        CitizenRegistry.get(level.getServer()).setDirty();
        ctx.getSource().sendSuccess(() -> Component.translatable("villagercivilization.command.reputation_set", profile.fullName(), value), true);
        return 1;
    }

    private static LivingEntity nearest(ServerPlayer player, ServerLevel level) throws CommandSyntaxException {
        return level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(REACH), Citizens::isCitizen).stream()
                .min(Comparator.comparingDouble(player::distanceToSqr))
                .orElseThrow(NO_CITIZEN::create);
    }
}
