package io.github.emanuxl19.pyrosim.geo;

import java.util.Arrays;

/**
 * Como cada classe de cobertura do solo vira combustível, umidade e barreira na simulação.
 * <p>
 * <b>Valores provisórios, não calibrados.</b> Seguem a lógica da Amazônia: a floresta úmida tem muito combustível
 * mas pouca secura e, com os parâmetros padrão, fica abaixo do limiar de percolação sem seca forte, vento ou
 * declive; o pasto seca e sustenta o fogo. A calibração contra queimadas reais fica para as fases 5 e 6.
 */
public final class FuelTable {

    /** Combustível e umidade de 0 a 1; barreira nunca queima (água, área urbana). */
    public record Fuel(String name, float fuel, float moisture, boolean barrier) {
    }

    private static final Fuel NO_DATA = new Fuel("sem dado", 0f, 1f, false);

    private final Fuel[] byClass;

    private FuelTable(Fuel[] byClass) {
        this.byClass = byClass;
    }

    /** Classes do ESA WorldCover 2021. */
    public static FuelTable worldCover() {
        Fuel[] table = new Fuel[256];
        Arrays.fill(table, NO_DATA);
        table[10] = new Fuel("floresta", 0.90f, 0.50f, false);
        table[20] = new Fuel("arbusto", 0.70f, 0.25f, false);
        table[30] = new Fuel("campo e pasto", 0.85f, 0.15f, false);
        table[40] = new Fuel("agricultura", 0.60f, 0.30f, false);
        table[50] = new Fuel("área urbana", 0f, 0f, true);
        table[60] = new Fuel("solo exposto", 0.05f, 0f, false);
        table[70] = new Fuel("neve e gelo", 0f, 1f, true);
        table[80] = new Fuel("água", 0f, 1f, true);
        table[90] = new Fuel("área alagável herbácea", 0.60f, 0.55f, false);
        table[95] = new Fuel("mangue", 0.70f, 0.70f, false);
        table[100] = new Fuel("musgo e líquen", 0.30f, 0.40f, false);
        return new FuelTable(table);
    }

    public Fuel of(int landCoverClass) {
        return byClass[landCoverClass & 0xFF];
    }

    /** Mesma tabela com a umidade multiplicada por {@code factor}: abaixo de 1 representa um período de seca. */
    public FuelTable withMoistureFactor(float factor) {
        if (!(factor >= 0f && factor <= 1f)) {
            throw new IllegalArgumentException("fator de umidade deve estar entre 0 e 1: " + factor);
        }
        Fuel[] table = new Fuel[256];
        for (int i = 0; i < table.length; i++) {
            Fuel f = byClass[i];
            table[i] = f.barrier ? f : new Fuel(f.name, f.fuel, f.moisture * factor, false);
        }
        return new FuelTable(table);
    }
}
