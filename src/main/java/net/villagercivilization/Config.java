package net.villagercivilization;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A configuração do mod (seção 12), em {@code config/villagercivilization.json}. O arquivo é
 * criado com os valores padrão na primeira vez; o que faltar nele fica no padrão, e um valor fora
 * dos limites é trazido para dentro deles. Vale para o servidor: é ele que decide tudo.
 */
public final class Config {

    /** Com quantos habitantes uma vila independente funda um reino (2 a 200). */
    public int foundingPopulation = 8;
    /** A chance de uma viagem ou carga ser assaltada numa estrada sem patrulha (0 a 1). */
    public float ambushChance = 0.2f;
    /** Se saqueadores aparecem perto do jogador nas estradas sem patrulha. */
    public boolean banditSpawns = true;
    /** Quantos dias atrasados uma vila recupera de uma vez (1 a 30). */
    public int maxCatchUpDays = 3;
    /** Se as vilas comerciam entre si. */
    public boolean trade = true;
    /** Se famílias passando fome se mudam de vila. */
    public boolean migration = true;
    /** Se vilas fundam reinos e entram neles sozinhas. */
    public boolean kingdoms = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Config current = new Config();

    public static Config get() {
        return current;
    }

    /** Lê o arquivo, ou o cria com os padrões. Um arquivo ilegível é deixado como está, e valem os padrões. */
    public static void load() {
        load(FabricLoader.getInstance().getConfigDir().resolve(VillagerCivilization.MODID + ".json"));
    }

    static void load(Path file) {
        Config loaded = new Config();
        try {
            if (Files.exists(file)) {
                Config read = GSON.fromJson(Files.readString(file), Config.class);
                if (read != null) {
                    loaded = read;
                }
            }
            loaded.sanitize();
            Files.createDirectories(file.getParent());
            // Regrava: o arquivo passa a ter também as opções que uma versão nova trouxe.
            Files.writeString(file, GSON.toJson(loaded) + "\n");
        } catch (IOException | RuntimeException problem) {
            VillagerCivilization.LOGGER.warn("Não deu para ler {}: valem os padrões. ({})", file, problem.toString());
            loaded = new Config();
        }
        current = loaded;
    }

    void sanitize() {
        foundingPopulation = Math.clamp(foundingPopulation, 2, 200);
        ambushChance = Float.isNaN(ambushChance) ? 0.2f : Math.clamp(ambushChance, 0.0f, 1.0f);
        maxCatchUpDays = Math.clamp(maxCatchUpDays, 1, 30);
    }
}
