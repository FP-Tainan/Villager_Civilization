package net.villagercivilization.intrigue;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.villagercivilization.citizen.CitizenProfile;
import net.villagercivilization.economy.VillageStock;
import net.villagercivilization.housing.Housing;
import net.villagercivilization.memory.EventRecord;
import net.villagercivilization.memory.MemorySource;
import net.villagercivilization.persistence.CitizenRegistry;
import net.villagercivilization.reputation.ReputationAction;
import net.villagercivilization.reputation.ReputationService;
import net.villagercivilization.request.Requests;
import net.villagercivilization.road.Bandits;
import net.villagercivilization.settlement.VillageData;
import net.villagercivilization.settlement.Villages;
import net.villagercivilization.social.Dialogue;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * As intrigas da vila (ver {@link Intrigue}): procura os marcos que existem em volta, para os
 * boatos falarem só do que há; faz o palerma furtar a despensa e os baús da vila até alguém o
 * convencer a parar, e ele volta a furtar dias depois; e some com a melhor peça do ferreiro, que
 * o jogador pode recuperar na vila onde foi vendida ou com os saqueadores da estrada.
 */
public final class Intrigues {

    public static final String NITWIT = "minecraft:nitwit";
    public static final Set<String> SMITHS = Set.of("minecraft:weaponsmith", "minecraft:toolsmith", "minecraft:armorer");

    public static final long DAY = 24000;
    /** O palerma furta uma vez por dia. */
    public static final long THEFT_INTERVAL = DAY;
    /** Por quanto tempo um furto continua sendo assunto na vila. */
    public static final long RECENT = 3 * DAY;
    /** Convencido, ele fica quieto de quatro a sete dias. */
    public static final int QUIET_DAYS = 4;
    public static final int QUIET_SPREAD = 3;
    /** Quantas refeições ele leva de cada vez. */
    public static final int LOOT_FOOD = 3;
    /** Depois de quantos furtos ele se anima a levar a peça do ferreiro, e com que chance por furto. */
    public static final int HEIST_AFTER = 2;
    public static final int HEIST_ODDS = 4;
    /** Com a estrada perigosa, a chance por dia de os saqueadores levarem a peça. */
    public static final int BANDIT_ODDS = 5;
    /** Ninguém indo atrás, a peça some de vez depois disto. */
    public static final long HEIST_LIFETIME = 12 * DAY;
    /** A que distância da vila um marco ainda é "aqui perto". */
    public static final int NEAR = 224;
    /** A que distância da vila um saqueador abatido ainda é o bando que levou a peça. */
    public static final int GANG_RANGE = 512;
    public static final int INTERVAL = 1200;
    public static final int SURVEY_INTERVAL = 100;

    /** A opinião mínima do palerma para ele ouvir um conselho, e a do comprador para devolver de graça. */
    public static final int PERSUADE_OPINION = 15;
    public static final int PLEAD_OPINION = 25;
    public static final int BRIBE = 5;
    public static final int BUYBACK = 6;
    public static final int REWARD = 8;
    /** O que cada morador passa a pensar de quem fez o palerma parar. */
    public static final int GRATITUDE = 2;

    private static final String LOOT_TAG = "villagercivilization_heist";

    /** Um tipo de marco: o id que vai para o diálogo, as estruturas e o raio da busca (em células de geração). */
    private record Landmark(String id, int radius, List<ResourceKey<Structure>> structures) {
    }

    private static final List<Landmark> LANDMARKS = List.of(
            new Landmark("mineshaft", 12, List.of(BuiltinStructures.MINESHAFT, BuiltinStructures.MINESHAFT_MESA)),
            new Landmark("outpost", 1, List.of(BuiltinStructures.PILLAGER_OUTPOST)),
            new Landmark("ruined_portal", 1, List.of(BuiltinStructures.RUINED_PORTAL_STANDARD, BuiltinStructures.RUINED_PORTAL_DESERT,
                    BuiltinStructures.RUINED_PORTAL_JUNGLE, BuiltinStructures.RUINED_PORTAL_SWAMP, BuiltinStructures.RUINED_PORTAL_MOUNTAIN,
                    BuiltinStructures.RUINED_PORTAL_OCEAN)),
            new Landmark("shipwreck", 1, List.of(BuiltinStructures.SHIPWRECK, BuiltinStructures.SHIPWRECK_BEACHED)),
            new Landmark("ancient_city", 1, List.of(BuiltinStructures.ANCIENT_CITY)),
            new Landmark("trial_chambers", 1, List.of(BuiltinStructures.TRIAL_CHAMBERS)),
            new Landmark("desert_pyramid", 1, List.of(BuiltinStructures.DESERT_PYRAMID)),
            new Landmark("jungle_temple", 1, List.of(BuiltinStructures.JUNGLE_TEMPLE)),
            new Landmark("ocean_monument", 1, List.of(BuiltinStructures.OCEAN_MONUMENT)),
            new Landmark("swamp_hut", 1, List.of(BuiltinStructures.SWAMP_HUT)),
            new Landmark("igloo", 1, List.of(BuiltinStructures.IGLOO)),
            new Landmark("trail_ruins", 1, List.of(BuiltinStructures.TRAIL_RUINS)),
            new Landmark("stronghold", 2, List.of(BuiltinStructures.STRONGHOLD)));

    /** Os ids dos marcos, para quem confere o livro de diálogos. */
    public static List<String> landmarkIds() {
        return LANDMARKS.stream().map(Landmark::id).toList();
    }

    private Intrigues() {
    }

    public static Intrigue of(CitizenRegistry registry, VillageData village) {
        return registry.intrigueOf(village.id());
    }

    /** O palerma da vila: o adulto sem ofício que não quer ter um. Se há mais de um, é sempre o mesmo. */
    public static Optional<CitizenProfile> thief(CitizenRegistry registry, VillageData village, long now) {
        return Villages.members(registry, village).stream()
                .filter(member -> NITWIT.equals(member.profession()) && member.isAdult(now))
                .min(Comparator.comparing(CitizenProfile::id));
    }

    public static Optional<CitizenProfile> smith(CitizenRegistry registry, VillageData village, long now) {
        return Villages.members(registry, village).stream()
                .filter(member -> SMITHS.contains(member.profession()) && member.isAdult(now))
                .min(Comparator.comparing(CitizenProfile::id));
    }

    /** Se os saqueadores estão com a peça do ferreiro desta vila: enquanto estiverem, rondam a estrada. */
    public static boolean banditsHold(CitizenRegistry registry, VillageData village) {
        Intrigue intrigue = registry.intrigue(village.id());
        return intrigue != null && intrigue.heist().filter(heist -> heist.bandits() && !heist.loose()).isPresent();
    }

    public static void tick(ServerLevel level) {
        if (!Villages.automatic) {
            return;
        }
        long now = level.getGameTime();
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        String dimension = Housing.dimensionOf(level);
        if (now % SURVEY_INTERVAL == 37) {
            for (VillageData village : registry.villages()) {
                if (village.dimension().equals(dimension) && level.isLoaded(village.centerPos())
                        && of(registry, village).surveyStep() < LANDMARKS.size()) {
                    survey(level, registry, village);
                    break;
                }
            }
        }
        if ((now + 900) % INTERVAL == 0) {
            for (VillageData village : List.copyOf(registry.villages())) {
                if (village.dimension().equals(dimension)) {
                    simulate(registry, village, level.getRandom(), now);
                }
            }
        }
    }

    /**
     * Procura mais um tipo de marco em volta da vila. Um tipo por vez, para a busca (que pode
     * ler pedaços do mundo) não pesar num tick só. O que fica longe demais não vira boato.
     */
    public static void survey(ServerLevel level, CitizenRegistry registry, VillageData village) {
        Intrigue intrigue = of(registry, village);
        if (intrigue.surveyStep() >= LANDMARKS.size()) {
            return;
        }
        Landmark landmark = LANDMARKS.get(intrigue.surveyStep());
        intrigue.setSurveyStep(intrigue.surveyStep() + 1);
        registry.setDirty();
        Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        List<Holder<Structure>> wanted = new ArrayList<>();
        for (ResourceKey<Structure> key : landmark.structures()) {
            structures.get(key).ifPresent(wanted::add);
        }
        if (wanted.isEmpty()) {
            return;
        }
        BlockPos center = village.centerPos();
        Pair<BlockPos, Holder<Structure>> found;
        try {
            found = level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(wanted), center, landmark.radius(), false);
        } catch (RuntimeException problem) {
            return;
        }
        if (found != null) {
            long dx = found.getFirst().getX() - center.getX();
            long dz = found.getFirst().getZ() - center.getZ();
            if (dx * dx + dz * dz <= (long) NEAR * NEAR) {
                intrigue.landmarks().put(landmark.id(), found.getFirst().asLong());
            }
        }
    }

    /** O dia a dia das intrigas de uma vila: o furto do palerma, o assalto ao ferreiro e a peça que some de vez. */
    public static void simulate(CitizenRegistry registry, VillageData village, RandomSource random, long now) {
        Intrigue intrigue = of(registry, village);
        List<CitizenProfile> members = Villages.members(registry, village);
        intrigue.heist().filter(heist -> now - heist.stolenAt() > HEIST_LIFETIME
                        || members.stream().noneMatch(member -> member.id().equals(heist.owner())))
                .ifPresent(heist -> {
                    intrigue.setHeist(Optional.empty());
                    registry.setDirty();
                });
        if (thief(registry, village, now).isPresent() && now >= intrigue.quietUntil()
                && (intrigue.lastTheft() == 0 || now - intrigue.lastTheft() >= THEFT_INTERVAL)) {
            steal(registry, village, random, now);
        }
        if (now - intrigue.lastRoll() >= DAY) {
            intrigue.setLastRoll(now);
            registry.setDirty();
            boolean road = village.links().all().stream().anyMatch(link -> !link.sea());
            if (intrigue.heist().isEmpty() && road && village.links().raided() && random.nextInt(BANDIT_ODDS) == 0) {
                startHeist(registry, village, random, now, true);
            }
        }
    }

    /**
     * Um furto do palerma: some comida da despensa e, às vezes, esmeraldas do baú da vila. Depois
     * de alguns furtos ele pode levar também a melhor peça do ferreiro, para vender na vila vizinha.
     */
    public static void steal(CitizenRegistry registry, VillageData village, RandomSource random, long now) {
        Intrigue intrigue = of(registry, village);
        int left = LOOT_FOOD;
        for (String food : new TreeSet<>(VillageStock.FOODS)) {
            if (left <= 0) {
                break;
            }
            left -= village.stock().take(food, left);
        }
        if (random.nextInt(3) == 0) {
            village.stock().takeEmeralds(1 + random.nextInt(2));
        }
        intrigue.stole(now);
        if (intrigue.heist().isEmpty() && intrigue.thefts() >= HEIST_AFTER && random.nextInt(HEIST_ODDS) == 0) {
            startHeist(registry, village, random, now, false);
        }
        registry.setDirty();
    }

    /**
     * Some com a melhor peça do ferreiro da vila. Pelos saqueadores, ela fica com o bando da
     * estrada; pelo palerma, é vendida a um morador de uma vila que esta conhece. Sem ferreiro,
     * ou sem vila vizinha com gente para comprar, não acontece.
     */
    public static boolean startHeist(CitizenRegistry registry, VillageData village, RandomSource random, long now, boolean bandits) {
        CitizenProfile owner = smith(registry, village, now).orElse(null);
        if (owner == null) {
            return false;
        }
        Optional<UUID> holder = Optional.empty();
        Optional<UUID> holderVillage = Optional.empty();
        if (!bandits) {
            List<CitizenProfile> buyers = new ArrayList<>();
            for (UUID known : village.known()) {
                registry.findVillage(known).ifPresent(other -> Villages.members(registry, other).stream()
                        .filter(member -> member.isAdult(now) && !NITWIT.equals(member.profession())).forEach(buyers::add));
            }
            if (buyers.isEmpty()) {
                return false;
            }
            buyers.sort(Comparator.comparing(CitizenProfile::id));
            CitizenProfile buyer = buyers.get(random.nextInt(buyers.size()));
            holder = Optional.of(buyer.id());
            holderVillage = buyer.home().village();
        }
        String item = switch (owner.profession()) {
            case "minecraft:weaponsmith" -> "sword";
            case "minecraft:toolsmith" -> "pickaxe";
            default -> "chestplate";
        };
        of(registry, village).setHeist(Optional.of(new Intrigue.Heist(UUID.randomUUID(), owner.id(), item, bandits, holder, holderVillage,
                now, Optional.empty(), false)));
        registry.setDirty();
        return true;
    }

    /** Um casamento na vila: vira assunto por uns dias. */
    public static void wedding(CitizenRegistry registry, CitizenProfile first, CitizenProfile second, long now) {
        first.home().village().flatMap(registry::findVillage).ifPresent(village -> {
            of(registry, village).wed(first.id(), second.id(), now);
            registry.setDirty();
        });
    }

    /** Uma morte na vila: vira assunto por uns dias. */
    public static void death(CitizenRegistry registry, CitizenProfile dead, long now) {
        dead.home().village().flatMap(registry::findVillage).ifPresent(village -> {
            of(registry, village).died(dead.id(), now);
            registry.setDirty();
        });
    }

    /** O bebê mais novo da vila, se nasceu há pouco. */
    private static Optional<CitizenProfile> newborn(CitizenRegistry registry, VillageData village, long now) {
        return Villages.members(registry, village).stream()
                .filter(member -> !member.isAdult(now) && member.birthTime() <= now && now - member.birthTime() <= RECENT)
                .max(Comparator.comparingLong(CitizenProfile::birthTime).thenComparing(CitizenProfile::id));
    }

    /** A intriga em que este cidadão é o comprador da peça roubada de outra vila, se ainda está com ela. */
    private static @Nullable Intrigue holding(CitizenRegistry registry, CitizenProfile profile) {
        for (Intrigue intrigue : registry.intrigues()) {
            if (intrigue.heist().filter(heist -> !heist.loose() && heist.holder().filter(profile.id()::equals).isPresent()).isPresent()) {
                return intrigue;
            }
        }
        return null;
    }

    /**
     * O que as intrigas dizem deste cidadão e da vila dele, para o livro de diálogos:
     * {@code near:<marco>}; {@code thefts} se há furtos recentes; para o palerma, {@code is_thief}
     * com {@code thief_fresh} ou {@code thief_relapsed}, ou {@code thief_quiet} se está cumprindo a
     * promessa; {@code quieted_by_player} para os vizinhos; e, da peça roubada, {@code heist_owner}
     * (com {@code heist_owner_sold} ou {@code heist_owner_bandits}, e {@code has_loot} se o jogador
     * a traz), {@code heist_news} para os vizinhos, {@code heist_by_me} para o palerma e
     * {@code heist_holder} para quem a comprou.
     */
    public static void flags(CitizenRegistry registry, @Nullable VillageData village, CitizenProfile profile, ServerPlayer player,
                             long now, Set<String> state) {
        if (holding(registry, profile) != null) {
            state.add("heist_holder");
        }
        Intrigue intrigue = village == null ? null : registry.intrigue(village.id());
        if (intrigue == null) {
            return;
        }
        intrigue.landmarks().keySet().forEach(id -> state.add("near:" + id));
        // O que aconteceu há pouco na vila; os próprios envolvidos não contam a novidade como fofoca.
        if (newborn(registry, village, now).filter(baby -> !baby.id().equals(profile.id())).isPresent()) {
            state.add("birth");
        }
        if (intrigue.weddingAt() > 0 && now - intrigue.weddingAt() <= RECENT && !intrigue.wedding().contains(profile.id())) {
            state.add("wedding");
        }
        if (intrigue.deathAt() > 0 && now - intrigue.deathAt() <= RECENT) {
            state.add("death");
        }
        CitizenProfile thief = thief(registry, village, now).orElse(null);
        boolean me = thief != null && thief.id().equals(profile.id());
        boolean active = thief != null && intrigue.thefts() > 0 && now >= intrigue.quietUntil();
        if (active && now - intrigue.lastTheft() <= RECENT && !me) {
            state.add("thefts");
        }
        if (me && active) {
            state.add("is_thief");
            state.add(intrigue.reforms() > 0 ? "thief_relapsed" : "thief_fresh");
        } else if (me && now < intrigue.quietUntil()) {
            state.add("thief_quiet");
        } else if (thief != null && now < intrigue.quietUntil() && intrigue.reformer().filter(player.getUUID()::equals).isPresent()) {
            state.add("quieted_by_player");
        }
        intrigue.heist().ifPresent(heist -> {
            if (heist.owner().equals(profile.id())) {
                state.add("heist_owner");
                state.add(heist.bandits() ? "heist_owner_bandits" : "heist_owner_sold");
                if (findLoot(player, heist) != null) {
                    state.add("has_loot");
                }
            } else if (me && !heist.bandits()) {
                state.add("heist_by_me");
            } else {
                state.add("heist_news");
            }
        });
    }

    /**
     * Os nomes que as falas das intrigas usam, depois dos nove de sempre: {@code %10$s} o palerma
     * da vila, {@code %11$s} o ferreiro roubado, {@code %12$s} a outra vila da história (onde a
     * peça foi vendida; para quem a comprou, a vila de onde ela veio), {@code %13$s} quem a comprou,
     * {@code %14$s} o bebê que nasceu há pouco, {@code %15$s} e {@code %16$s} os últimos que se
     * casaram e {@code %17$s} quem a vila perdeu por último.
     */
    public static String[] names(CitizenRegistry registry, @Nullable VillageData village, CitizenProfile profile, long now) {
        String[] names = {"", "", "", "", "", "", "", ""};
        Intrigue held = holding(registry, profile);
        Intrigue intrigue = held != null ? held : village == null ? null : registry.intrigue(village.id());
        if (village != null) {
            names[0] = thief(registry, village, now).map(CitizenProfile::firstName).orElse("");
            names[4] = newborn(registry, village, now).map(CitizenProfile::firstName).orElse("");
            Intrigue own = registry.intrigue(village.id());
            if (own != null) {
                if (own.wedding().size() == 2) {
                    names[5] = registry.find(own.wedding().get(0)).map(CitizenProfile::firstName).orElse("");
                    names[6] = registry.find(own.wedding().get(1)).map(CitizenProfile::firstName).orElse("");
                }
                names[7] = own.death().flatMap(registry::find).map(CitizenProfile::firstName).orElse("");
            }
        }
        if (intrigue == null || intrigue.heist().isEmpty()) {
            return names;
        }
        Intrigue.Heist heist = intrigue.heist().get();
        names[1] = registry.find(heist.owner()).map(CitizenProfile::firstName).orElse("");
        names[2] = (held != null ? Optional.of(intrigue.village()) : heist.holderVillage())
                .flatMap(registry::findVillage).map(VillageData::name).orElse("");
        names[3] = heist.holder().flatMap(registry::find).map(CitizenProfile::firstName).orElse("");
        return names;
    }

    /** Uma ação de diálogo destas intrigas: {@code landmark:<marco>}, {@code intrigue:suspect}, {@code reform:<como>} ou {@code heist:<o quê>}. */
    public static Component act(ServerPlayer player, ServerLevel level, CitizenProfile profile, String action) {
        int colon = action.indexOf(':');
        String what = action.substring(colon + 1);
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        VillageData village = profile.home().village().flatMap(registry::findVillage).orElse(null);
        return switch (action.substring(0, colon)) {
            case "landmark" -> landmark(player, registry, village, what);
            case "intrigue" -> suspect(player, level, registry, village, profile);
            case "reform" -> reform(player, level, registry, village, profile, what);
            case "heist" -> heist(player, level, registry, village, profile, what);
            case "request" -> switch (what) {
                case "discover" -> Dialogue.seekVillages(player, level, profile);
                case "deliver" -> Dialogue.deliverTasks(player, level, profile);
                default -> Dialogue.acceptOffer(player, level, profile);
            };
            default -> line("work.none");
        };
    }

    private static Component landmark(ServerPlayer player, CitizenRegistry registry, @Nullable VillageData village, String id) {
        Intrigue intrigue = village == null ? null : registry.intrigue(village.id());
        Long packed = intrigue == null ? null : intrigue.landmarks().get(id);
        if (packed == null) {
            return line("landmark.unknown");
        }
        return line("landmark.where", toward(player.blockPosition(), BlockPos.of(packed)), paces(player.blockPosition(), BlockPos.of(packed)));
    }

    private static Component toward(BlockPos from, BlockPos to) {
        return Component.translatable("villagercivilization.talk.direction." + Dialogue.direction(from, to));
    }

    /** A distância em blocos, arredondada como quem conta de cabeça. */
    private static int paces(BlockPos from, BlockPos to) {
        double distance = Math.sqrt(from.distSqr(new BlockPos(to.getX(), from.getY(), to.getZ())));
        return Math.max(10, (int) Math.round(distance / 10.0) * 10);
    }

    /** De quem a vila desconfia. Quem confia no jogador diz o nome; os outros só resmungam. */
    private static Component suspect(ServerPlayer player, ServerLevel level, CitizenRegistry registry, @Nullable VillageData village,
                                     CitizenProfile profile) {
        CitizenProfile thief = village == null ? null : thief(registry, village, level.getGameTime()).orElse(null);
        if (thief == null) {
            return line("thief.no_idea");
        }
        return profile.reputationOf(player.getUUID()) >= PLEAD_OPINION ? line("thief.suspect", thief.firstName()) : line("thief.no_names");
    }

    /**
     * A conversa para o palerma parar. Conselho só pega em quem gosta do jogador; ameaça só em
     * quem é medroso ou tímido, e custa a simpatia dele; esmeralda pega sempre. Dando certo, ele
     * fica quieto por alguns dias e a vila fica grata a quem resolveu.
     */
    private static Component reform(ServerPlayer player, ServerLevel level, CitizenRegistry registry, @Nullable VillageData village,
                                    CitizenProfile profile, String how) {
        long now = level.getGameTime();
        UUID who = player.getUUID();
        CitizenProfile thief = village == null ? null : thief(registry, village, now).orElse(null);
        if (thief == null || !thief.id().equals(profile.id())) {
            return line("thief.not_me");
        }
        Intrigue intrigue = of(registry, village);
        if (now < intrigue.quietUntil()) {
            return line("thief.already");
        }
        switch (how) {
            case "threaten" -> {
                profile.addReputation(who, -3);
                registry.setDirty();
                List<String> traits = profile.personality().dominantTraits(2);
                if (!traits.contains("cowardly") && !traits.contains("shy")) {
                    return line("thief.threaten_fail");
                }
            }
            case "bribe" -> {
                if (Requests.count(player, Items.EMERALD) < BRIBE) {
                    return line("thief.no_emeralds", BRIBE);
                }
                Requests.take(player, Items.EMERALD, BRIBE);
            }
            default -> {
                if (profile.reputationOf(who) < PERSUADE_OPINION) {
                    return line("thief.persuade_fail");
                }
            }
        }
        intrigue.reform(now + (QUIET_DAYS + level.getRandom().nextInt(QUIET_SPREAD + 1)) * DAY, who);
        for (CitizenProfile member : Villages.members(registry, village)) {
            if (!member.id().equals(profile.id()) && member.isAdult(now)) {
                member.addReputation(who, GRATITUDE);
            }
        }
        registry.setDirty();
        return line("thief.reform_" + (how.equals("threaten") || how.equals("bribe") ? how : "persuade"));
    }

    private static Component heist(ServerPlayer player, ServerLevel level, CitizenRegistry registry, @Nullable VillageData village,
                                   CitizenProfile profile, String what) {
        long now = level.getGameTime();
        UUID who = player.getUUID();
        if (what.equals("buy") || what.equals("plead")) {
            Intrigue held = holding(registry, profile);
            if (held == null) {
                return line("heist.gone");
            }
            Intrigue.Heist heist = held.heist().get();
            if (what.equals("buy")) {
                if (Requests.count(player, Items.EMERALD) < BUYBACK) {
                    return line("heist.no_emeralds", BUYBACK);
                }
                Requests.take(player, Items.EMERALD, BUYBACK);
            } else if (profile.reputationOf(who) < PLEAD_OPINION && !profile.personality().dominantTraits(2).contains("humble")) {
                return line("heist.plead_fail", BUYBACK);
            }
            held.setHeist(Optional.of(heist.released()));
            registry.setDirty();
            give(player, level, loot(level, registry, heist));
            return line(what.equals("buy") ? "heist.bought" : "heist.pleaded");
        }
        Intrigue intrigue = village == null ? null : registry.intrigue(village.id());
        Intrigue.Heist heist = intrigue == null ? null : intrigue.heist().orElse(null);
        if (heist == null) {
            return line("heist.gone");
        }
        switch (what) {
            case "accept" -> {
                intrigue.setHeist(Optional.of(heist.withHunter(who)));
                registry.setDirty();
                return line("heist.accepted").append(" ").append(where(player, registry, heist));
            }
            case "return" -> {
                ItemStack stack = findLoot(player, heist);
                if (stack == null || !heist.owner().equals(profile.id())) {
                    return line("heist.not_here");
                }
                stack.shrink(1);
                intrigue.setHeist(Optional.empty());
                // O ferreiro passa a lembrar do favor, como de um pedido cumprido.
                EventRecord event = new EventRecord(UUID.randomUUID(), ReputationAction.COMPLETE_QUEST, who, Optional.of(profile.id()),
                        Housing.dimensionOf(level), player.blockPosition().asLong(), now, List.of());
                registry.addEvent(event);
                ReputationService.learn(profile, event, MemorySource.INVOLVED, null, now);
                registry.setDirty();
                give(player, level, new ItemStack(Items.EMERALD, REWARD));
                return line("heist.returned", REWARD);
            }
            case "confess" -> {
                return heist.bandits() ? line("thief.not_me") : line("heist.confess", name(registry, heist.holderVillage()), holderName(registry, heist));
            }
            default -> {
                return where(player, registry, heist);
            }
        }
    }

    /** Onde a peça foi parar, até onde o ferreiro sabe. */
    private static MutableComponent where(ServerPlayer player, CitizenRegistry registry, Intrigue.Heist heist) {
        if (heist.loose()) {
            return line("heist.where_loose");
        }
        if (heist.bandits()) {
            return line("heist.where_bandits");
        }
        VillageData there = heist.holderVillage().flatMap(registry::findVillage).orElse(null);
        if (there == null) {
            return line("heist.where_lost");
        }
        return line("heist.where_village", there.name(), toward(player.blockPosition(), there.centerPos()), holderName(registry, heist));
    }

    private static String name(CitizenRegistry registry, Optional<UUID> village) {
        return village.flatMap(registry::findVillage).map(VillageData::name).orElse("?");
    }

    private static String holderName(CitizenRegistry registry, Intrigue.Heist heist) {
        return heist.holder().flatMap(registry::find).map(CitizenProfile::fullName).orElse("?");
    }

    /** A peça: de ferro, encantada, com o nome do ferreiro e a marca do roubo, para ser reconhecida na volta. */
    public static ItemStack loot(ServerLevel level, CitizenRegistry registry, Intrigue.Heist heist) {
        Item item = switch (heist.item()) {
            case "sword" -> Items.IRON_SWORD;
            case "pickaxe" -> Items.IRON_PICKAXE;
            default -> Items.IRON_CHESTPLATE;
        };
        ResourceKey<Enchantment> main = switch (heist.item()) {
            case "sword" -> Enchantments.SHARPNESS;
            case "pickaxe" -> Enchantments.EFFICIENCY;
            default -> Enchantments.PROTECTION;
        };
        ItemStack stack = new ItemStack(item);
        Registry<Enchantment> enchantments = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        enchantments.get(main).ifPresent(enchantment -> stack.enchant(enchantment, 2));
        enchantments.get(Enchantments.UNBREAKING).ifPresent(enchantment -> stack.enchant(enchantment, 2));
        String owner = registry.find(heist.owner()).map(CitizenProfile::firstName).orElse("?");
        stack.set(DataComponents.CUSTOM_NAME, Component.translatable("villagercivilization.heist.item." + heist.item(), owner)
                .withStyle(style -> style.withItalic(false)));
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(LOOT_TAG, heist.id().toString()));
        return stack;
    }

    public static boolean isLoot(ItemStack stack, Intrigue.Heist heist) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && heist.id().toString().equals(data.copyTag().getStringOr(LOOT_TAG, ""));
    }

    private static @Nullable ItemStack findLoot(ServerPlayer player, Intrigue.Heist heist) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!stack.isEmpty() && isLoot(stack, heist)) {
                return stack;
            }
        }
        return null;
    }

    private static void give(ServerPlayer player, ServerLevel level, ItemStack stack) {
        if (!player.getInventory().add(stack) && !stack.isEmpty()) {
            player.spawnAtLocation(level, stack);
        }
    }

    /** Um saqueador da estrada caiu: se o bando dele estava com a peça de uma vila próxima, ela cai junto. */
    public static void onKill(ServerPlayer player, LivingEntity victim) {
        if (!(victim.level() instanceof ServerLevel level) || !victim.entityTags().contains(Bandits.TAG)) {
            return;
        }
        CitizenRegistry registry = CitizenRegistry.get(level.getServer());
        String dimension = Housing.dimensionOf(level);
        for (Intrigue intrigue : registry.intrigues()) {
            Intrigue.Heist heist = intrigue.heist().filter(held -> held.bandits() && !held.loose()).orElse(null);
            VillageData village = heist == null ? null : registry.findVillage(intrigue.village()).orElse(null);
            if (village != null && village.dimension().equals(dimension)
                    && village.distanceSqr(victim.blockPosition()) <= (double) GANG_RANGE * GANG_RANGE) {
                intrigue.setHeist(Optional.of(heist.released()));
                registry.setDirty();
                victim.spawnAtLocation(level, loot(level, registry, heist));
                player.sendOverlayMessage(Component.translatable("villagercivilization.message.heist_dropped"));
                return;
            }
        }
    }

    private static MutableComponent line(String key, Object... args) {
        return Component.translatable("villagercivilization.talk." + key, args);
    }
}
