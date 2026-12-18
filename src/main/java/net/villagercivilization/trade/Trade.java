package net.villagercivilization.trade;

import net.minecraft.server.level.ServerLevel;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.economy.Economy;
import net.villagercivilization.economy.VillageStock;
import net.villagercivilization.kingdom.Kingdoms;
import net.villagercivilization.kingdom.Relation;
import net.villagercivilization.migration.Migration;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.road.Bandits;
import net.villagercivilization.road.Roads;
import net.villagercivilization.road.VillageLinks;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * O comércio entre vilas (seções 06 e 09). Uma vez por dia, a vila a que falta alguma coisa (a
 * comida da reserva, ou o que um ofício dela gasta) compra de uma vila a que está ligada por
 * estrada ou por mar e que tem aquilo sobrando. Sem ligação não há comércio.
 *
 * <p>Nada é criado nem duplicado: os itens saem do estoque de quem vende, viajam como uma carga
 * pelo tempo do caminho e entram no estoque de quem compra; as esmeraldas vão de um tesouro para
 * o outro. O preço varia dentro de limites: mais caro quando o vendedor tem pouco, mais barato
 * quando tem muito, e com desconto entre aliados. Reinos rivais não comerciam. A carga que vai
 * por uma estrada sem patrulha pode ser roubada.
 */
public final class Trade {

    /** De quantos dias de uso a vila quer ter estoque, e quanto disso ela não vende. */
    public static final int STOCK_DAYS = 4;
    /** O máximo de itens numa carga. */
    public static final int MAX_CARGO = 64;
    /** O preço padrão, em esmeraldas por 16 itens. */
    public static final int DEFAULT_PRICE = 4;
    public static final float SCARCE = 1.5f;
    public static final float PLENTY = 0.75f;
    public static final float ALLY = 0.8f;
    /** De quanto em quanto tempo as cargas que chegaram são entregues. */
    public static final int INTERVAL = 100;

    /** O que a vila quer comprar quando o que falta é comida: qualquer coisa que se coma. */
    public static final String FOOD = "food";

    /** O preço de alguns itens, em esmeraldas por 16. Fica aqui na 0.8; a seção 12 prevê datapacks. */
    private static final Map<String, Integer> PRICES = Map.ofEntries(
            Map.entry("minecraft:bread", 4), Map.entry("minecraft:wheat", 2), Map.entry("minecraft:paper", 3),
            Map.entry("minecraft:book", 12), Map.entry("minecraft:map", 16), Map.entry("minecraft:iron_ingot", 16),
            Map.entry("minecraft:coal", 4), Map.entry("minecraft:redstone", 8), Map.entry("minecraft:leather", 8),
            Map.entry("minecraft:white_wool", 4), Map.entry("minecraft:stick", 1), Map.entry("minecraft:feather", 4),
            Map.entry("minecraft:arrow", 4), Map.entry("minecraft:clay_ball", 3), Map.entry("minecraft:brick", 4),
            Map.entry("minecraft:cooked_cod", 5), Map.entry("minecraft:cooked_porkchop", 6), Map.entry("minecraft:cooked_mutton", 6));

    /**
     * Uma compra fechada.
     *
     * @param shipment a carga que saiu
     * @param robbed   se ela foi roubada na estrada: foi paga e não vai chegar
     */
    public record Deal(Shipment shipment, boolean robbed) {
    }

    private record Offer(VillageData seller, String item, int amount, int cost) {
    }

    private Trade() {
    }

    // ------------------------------------------------------------------ o que falta e o que sobra

    /** O que os ofícios da vila gastam num dia, somado. */
    public static Map<String, Integer> dailyUse(CitizenRegistry registry, VillageData village, long now) {
        Map<String, Integer> use = new LinkedHashMap<>();
        for (CitizenProfile member : Villages.members(registry, village)) {
            Economy.Work work = member.isAdult(now) ? Economy.workOf(member.profession()) : null;
            if (work != null) {
                work.inputs().forEach((item, amount) -> use.merge(item, amount, Integer::sum));
            }
        }
        return use;
    }

    /**
     * O que a vila quer comprar, do mais urgente para o menos: primeiro a comida, se há menos que
     * a reserva; depois o que os ofícios gastam e não há nem para um dia. O que já está a caminho
     * conta como se tivesse chegado, para a vila não comprar duas vezes a mesma falta.
     */
    public static Map<String, Integer> wants(CitizenRegistry registry, VillageData village, long now) {
        Map<String, Integer> wants = new LinkedHashMap<>();
        VillageStock stock = village.stock();
        Map<String, Integer> coming = new LinkedHashMap<>();
        int foodComing = 0;
        for (Shipment shipment : registry.shipments()) {
            if (shipment.to().equals(village.id())) {
                coming.merge(shipment.item(), shipment.amount(), Integer::sum);
                foodComing += net.villagercivilization.economy.Foods.is(shipment.item()) ? shipment.amount() : 0;
            }
        }
        int reserve = Economy.reserve(Villages.members(registry, village).size());
        int food = stock.food() + foodComing;
        if (food < reserve) {
            wants.put(FOOD, Math.min(MAX_CARGO, reserve * 2 - food));
        }
        dailyUse(registry, village, now).forEach((item, use) -> {
            int have = stock.amount(item) + coming.getOrDefault(item, 0);
            if (have < use) {
                wants.put(item, Math.min(MAX_CARGO, use * STOCK_DAYS - have));
            }
        });
        return wants;
    }

    /**
     * Quanto de um item a vila pode vender: o que passa do que ela mesma gasta em alguns dias. Da
     * comida, só o que passa do dobro da reserva.
     */
    public static int surplus(CitizenRegistry registry, VillageData village, String item, long now) {
        VillageStock stock = village.stock();
        if (stock.amount(item) <= 0) {
            // Não tem: nem vale contar o que a vila gasta.
            return 0;
        }
        int spare = stock.amount(item) - dailyUse(registry, village, now).getOrDefault(item, 0) * STOCK_DAYS;
        if (net.villagercivilization.economy.Foods.is(item)) {
            spare = Math.min(spare, stock.food() - Economy.reserve(Villages.members(registry, village).size()) * 2);
        }
        return Math.max(0, spare);
    }

    /** O preço de {@code amount} itens: o de tabela, vezes a escassez e a relação, e nunca menos que uma esmeralda. */
    public static int price(String item, int amount, int wanted, int surplus, Relation relation) {
        float factor = surplus < wanted ? SCARCE : surplus >= wanted * 2 ? PLENTY : 1.0f;
        if (relation == Relation.ALLIANCE) {
            factor *= ALLY;
        }
        return Math.max(1, (int) Math.ceil(amount * PRICES.getOrDefault(item, DEFAULT_PRICE) * factor / 16.0));
    }

    // ------------------------------------------------------------------ a compra do dia

    /**
     * A compra do dia da vila: a necessidade mais urgente que alguma vila ligada pode atender e
     * que o tesouro pode pagar, do vendedor mais barato. No máximo uma por dia.
     */
    public static Optional<Deal> daily(CitizenRegistry registry, VillageData buyer, long now) {
        if (buyer.stock().emeralds() <= 0 || buyer.links().all().isEmpty()) {
            return Optional.empty();
        }
        for (Map.Entry<String, Integer> want : wants(registry, buyer, now).entrySet()) {
            Offer best = null;
            for (VillageLinks.Link link : buyer.links().all()) {
                VillageData seller = registry.findVillage(link.to()).orElse(null);
                Relation relation = seller == null ? null : Kingdoms.between(registry, buyer, seller);
                if (seller == null || !relation.trades()) {
                    continue;
                }
                // Para a comida, só o que o vendedor tem no estoque e se come.
                List<String> items = want.getKey().equals(FOOD)
                        ? seller.stock().items().keySet().stream().filter(net.villagercivilization.economy.Foods::is).toList() : List.of(want.getKey());
                for (String item : items) {
                    Offer offer = offer(registry, buyer, seller, item, want.getValue(), relation, now);
                    // A melhor oferta é a que traz mais; no empate, a mais barata.
                    if (offer != null && (best == null || offer.amount() > best.amount()
                            || (offer.amount() == best.amount() && offer.cost() < best.cost()))) {
                        best = offer;
                    }
                }
            }
            if (best != null) {
                return Optional.of(dispatch(registry, best.seller(), buyer, best.item(), best.amount(), best.cost(), now));
            }
        }
        return Optional.empty();
    }

    /** O que o vendedor pode mandar desse item, cabendo no tesouro de quem compra; {@code null} se nada. */
    private static Offer offer(CitizenRegistry registry, VillageData buyer, VillageData seller, String item, int wanted,
                               Relation relation, long now) {
        int surplus = surplus(registry, seller, item, now);
        int amount = Math.min(wanted, surplus);
        int treasury = buyer.stock().emeralds();
        while (amount > 0 && price(item, amount, wanted, surplus, relation) > treasury) {
            amount = amount > 8 ? amount - 8 : amount - 1;
        }
        return amount <= 0 ? null : new Offer(seller, item, amount, price(item, amount, wanted, surplus, relation));
    }

    /**
     * Fecha a compra: os itens saem do vendedor, as esmeraldas mudam de tesouro e a carga parte.
     * Na estrada sem patrulha ela pode ser roubada: o comprador pagou e não recebe, as duas vilas
     * ficam sabendo do assalto, e a relação entre os reinos piora. A carga que parte bem melhora-a.
     */
    public static Deal dispatch(CitizenRegistry registry, VillageData seller, VillageData buyer, String item, int amount,
                                int cost, long now) {
        int sent = seller.stock().take(item, amount);
        int paid = buyer.stock().takeEmeralds(cost);
        seller.stock().addEmeralds(paid);
        long time = Math.clamp(Migration.travelTime(seller, buyer), Migration.MIN_TRAVEL, Migration.MAX_TRAVEL);
        Shipment shipment = new Shipment(UUID.randomUUID(), seller.id(), buyer.id(), item, sent, paid, now + time);
        boolean robbed = Roads.route(seller, buyer) == Roads.Route.ROAD && Bandits.ambushed(seller, buyer, now);
        if (robbed) {
            seller.links().setRaided(true);
            buyer.links().setRaided(true);
            Kingdoms.adjust(registry, seller, buyer, Kingdoms.RAID_PENALTY);
        } else {
            registry.addShipment(shipment);
            Kingdoms.adjust(registry, seller, buyer, Kingdoms.TRADE_BONUS);
        }
        registry.setDirty();
        return new Deal(shipment, robbed);
    }

    // ------------------------------------------------------------------ a chegada

    /** Entrega as cargas que chegaram. Vale para o mundo todo, então só uma dimensão cuida disso. */
    public static void tick(ServerLevel level) {
        if (level == level.getServer().overworld() && (level.getGameTime() + 15) % INTERVAL == 0) {
            deliver(CitizenRegistry.get(level.getServer()), level.getGameTime());
        }
    }

    /**
     * Põe no estoque de quem comprou as cargas cuja hora chegou. Se a vila compradora sumiu no
     * meio do caminho, a carga volta para quem vendeu. Devolve quantas cargas foram entregues.
     */
    public static int deliver(CitizenRegistry registry, long now) {
        int delivered = 0;
        for (Shipment shipment : registry.shipments()) {
            if (now < shipment.arrival()) {
                continue;
            }
            VillageData target = registry.findVillage(shipment.to()).or(() -> registry.findVillage(shipment.from())).orElse(null);
            if (target != null) {
                target.stock().add(shipment.item(), shipment.amount());
            }
            registry.removeShipment(shipment.id());
            delivered++;
        }
        return delivered;
    }

    /** As cargas a caminho da vila ou saídas dela. */
    public static List<Shipment> inTransit(CitizenRegistry registry, VillageData village) {
        return registry.shipments().stream()
                .filter(shipment -> shipment.to().equals(village.id()) || shipment.from().equals(village.id())).toList();
    }
}
