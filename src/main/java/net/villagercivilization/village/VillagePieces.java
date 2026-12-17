package net.villagercivilization.village;

import com.mojang.datafixers.util.Pair;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.ProcessorLists;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;
import net.villagercivilization.VillagerCivilization;
import net.villagercivilization.mixin.StructureTemplatePoolAccessor;

import java.util.ArrayList;
import java.util.List;

/**
 * Os prédios de defesa que entram na aldeia do próprio jogo: a Torre de Vigia, o Forte e o marcador da
 * Muralha. Vieram do Codex Arcanum (a parte Ars Occulta, porte do Witchery), do mesmo autor.
 *
 * <p>No jogo de 2014 isto era uma chamada — o {@code registerVillageCreationHandler} —, e a peça entrava na
 * tabela de pesos do gerador de aldeia. Hoje a aldeia é um <b>salto-de-encaixe</b>: as peças vivem em piscinas
 * carregadas do disco, e cada uma é um molde {@code .nbt} com um bloco de encaixe que diz por onde ela se
 * prende à rua.
 *
 * <p><b>Os pesos são os do original</b>, da tabela {@code townParts} do Config dele.
 *
 * <p><b>Quando isto corre.</b> Ao servidor arrancar, antes de se gerar qualquer trecho — as piscinas já estão
 * carregadas do disco e ninguém ainda lhes perguntou nada. Mais cedo não há piscina; mais tarde a aldeia já
 * estaria desenhada.
 */
public final class VillagePieces {
    /**
     * A Torre de Vigia, com peso 20 — o do original.
     *
     * <p>Lá ela entra em <b>quatro grupos</b> de zero a um, que no gerador de então era o jeito de dizer "até
     * quatro torres, e talvez nenhuma". Aqui o peso faz o mesmo trabalho: a profundidade do salto é que decide
     * quantas peças cabem, e o peso decide quantas vezes esta é sorteada entre as candidatas.
     */
    private static final int PESO_TORRE = 20;

    /**
     * O Forte, com peso 5.
     *
     * <p><b>Desvio declarado, e é o maior desta fatia.</b> No original ele tem <b>peso 100 e no máximo um por
     * aldeia</b> — o gerador de 2014 sabia limitar quantidade, e o salto-de-encaixe de hoje não sabe: peso aqui
     * só diz quantas vezes a peça é sorteada entre as candidatas, e nada impede que saia duas vezes.
     *
     * <p>Peso 100 contra os 87 que a piscina de casas do jogo soma faria <b>quase toda</b> construção da aldeia
     * ser um forte de dezessete por vinte e sete. O número escolhido é o que faz a conta dar <b>cerca de um</b>
     * forte por aldeia, que é o que o original entrega. Não é o número dele; é o efeito dele.
     */
    private static final int PESO_FORTE = 5;

    /**
     * O marcador da Muralha, com peso 12.
     *
     * <p>No original ele tem <b>peso 100 e no máximo um por aldeia</b>, como o Forte — e pela mesma razão o
     * número não passa: o salto-de-encaixe não sabe limitar quantidade. Doze é o que faz sair <b>à volta de
     * uma</b> muralha por aldeia.
     *
     * <p><b>E duas não estragam nada</b>, que é por isso que aqui se pode arriscar um número mais alto que o do
     * Forte: desenhar a muralha outra vez é quase de graça — só se troca o que é trocável, e tijolo não é —, e
     * a guarnição não dobra porque cada guarda confere se já há um ali.
     */
    private static final int PESO_MURALHA = 12;

    /** As cinco variantes de aldeia, que são as cinco piscinas de casas a mexer. */
    private static final List<String> VARIANTES =
            List.of("plains", "desert", "savanna", "snowy", "taiga");

    private VillagePieces() {
    }

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTING.register(VillagePieces::junta);
    }

    private static void junta(MinecraftServer servidor) {
        // Com o Codex Arcanum instalado, a torre, o forte e a muralha dele já entram na aldeia:
        // pôr os nossos também dobraria os pesos e levantaria duas muralhas.
        if (FabricLoader.getInstance().isModLoaded("thaumcraft")) return;

        var registros = servidor.registryAccess();
        var piscinas = registros.lookupOrThrow(Registries.TEMPLATE_POOL);
        Holder<StructureProcessorList> semRetoque =
                registros.lookupOrThrow(Registries.PROCESSOR_LIST).getOrThrow(ProcessorLists.EMPTY);

        // um molde por variante: o material muda no deserto, e o encaixe aponta à rua da sua aldeia
        for (String variante : VARIANTES) {
            acrescenta(piscinas, variante, VillagerCivilization.id("village/watchtower_" + variante),
                    PESO_TORRE, semRetoque);
            acrescenta(piscinas, variante, VillagerCivilization.id("village/keep_" + variante),
                    PESO_FORTE, semRetoque);
            acrescenta(piscinas, variante, VillagerCivilization.id("village/wall_gen_" + variante),
                    PESO_MURALHA, semRetoque);
        }
    }

    /**
     * Soma uma peça à piscina de casas de uma variante.
     *
     * <p><b>As duas listas mudam.</b> A esticada pelo peso é de onde se sorteia; a de pares é a que o
     * {@code getMaxSize} lê para saber de quanto espaço a aldeia precisa. Mexer só na primeira faz a peça nascer
     * e ficar cortada ao meio.
     */
    private static void acrescenta(Registry<StructureTemplatePool> piscinas,
                                   String variante, Identifier molde, int peso,
                                   Holder<StructureProcessorList> processadores) {
        var chave = ResourceKey.create(Registries.TEMPLATE_POOL,
                Identifier.withDefaultNamespace("village/" + variante + "/houses"));
        StructureTemplatePool piscina = piscinas.getValueOrThrow(chave);

        StructurePoolElement peça = StructurePoolElement.single(molde.toString(), processadores)
                .apply(StructureTemplatePool.Projection.RIGID);

        var acesso = (StructureTemplatePoolAccessor) piscina;
        for (int i = 0; i < peso; i++) acesso.villagercivilization$templates().add(peça);

        List<Pair<StructurePoolElement, Integer>> pares =
                new ArrayList<>(acesso.villagercivilization$rawTemplates());
        pares.add(Pair.of(peça, peso));
        acesso.villagercivilization$setRawTemplates(pares);
    }

    /** Quantas vezes uma peça está numa piscina: serve às provas. */
    public static int quantas(StructureTemplatePool piscina, String molde) {
        return (int) ((StructureTemplatePoolAccessor) piscina).villagercivilization$templates().stream()
                .filter(peça -> peça.toString().contains(molde))
                .count();
    }
}
