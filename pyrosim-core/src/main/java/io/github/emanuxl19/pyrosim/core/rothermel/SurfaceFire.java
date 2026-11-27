package io.github.emanuxl19.pyrosim.core.rothermel;

/**
 * O modelo de Rothermel (1972) para o fogo de superfície, com as correções de Albini (1976), passo a passo como na
 * biblioteca behave do Serviço Florestal dos Estados Unidos (domínio público: {@code surfaceFuelbedIntermediates.cpp},
 * {@code surfaceFireReactionIntensity.cpp}, {@code surfaceFire.cpp}). As contas são nas unidades inglesas da behave
 * (pés, libras, Btu, minutos); a entrada e a saída são em metros e segundos.
 * <p>
 * O leito tem duas categorias: morto (1, 10 e 100 horas) e vivo (herbáceo e lenhoso). O {@link Fuelbed} junta o que
 * depende só do combustível e da umidade; os fatores de vento e de encosta se somam como vetores, a velocidade da
 * cabeça sai da soma, e a elipse de Anderson (1983) dá as outras direções a partir do vento efetivo. O limite de vento
 * da behave fica desligado, como no padrão dela.
 * <p>
 * Uma diferença da behave, sem efeito nas encostas usadas: a behave corta o fator de encosta em 0,9 vez a intensidade
 * de reação mesmo com o limite de vento desligado (só pesa com tangente ao quadrado na casa das centenas).
 */
public final class SurfaceFire {

    private static final double PARTICLE_DENSITY = 32.0;
    private static final double TOTAL_SILICA = 0.0555;
    private static final double EFFECTIVE_SILICA = 0.01;
    private static final double FEET = 0.3048;
    private static final double[] SAV_BINS = {1200, 192, 96, 48, 16};
    /** 1 Btu/ft/s em kW/m. */
    public static final double KW_PER_M_PER_BTU_PER_FT_S = 1.05505585262 / FEET;

    /**
     * O fogo de um leito com um vento e uma encosta.
     *
     * @param baseRate          velocidade sem vento e sem encosta, m/s
     * @param headRate          velocidade na direção de máxima propagação, m/s
     * @param headAzimuth       direção de máxima propagação, em radianos, do norte no sentido horário
     * @param effectiveWind     vento efetivo (o que, sozinho, daria a mesma velocidade), m/s
     * @param lengthToBreadth   razão comprimento/largura da elipse
     * @param eccentricity      excentricidade da elipse
     * @param firelineIntensity intensidade da linha de fogo na cabeça (Byram, 1959), kW/m
     * @param flameLength       comprimento de chama na cabeça (0,45·I^0,46 em pés e Btu/ft/s), m
     */
    public record Spread(double baseRate, double headRate, double headAzimuth, double effectiveWind,
                         double lengthToBreadth, double eccentricity, double firelineIntensity,
                         double flameLength) {

        /** A velocidade numa direção qualquer (m/s), a partir do ponto de ignição. */
        public double rateAt(double azimuth) {
            return headRate <= 0 ? 0 : FireEllipse.rateAt(headRate, headAzimuth, eccentricity, azimuth);
        }
    }

    /**
     * O leito com a umidade do dia: a velocidade sem vento e sem encosta e os coeficientes dos fatores de vento e de
     * encosta. Calcula-se uma vez por modelo e por dia; o vento e a encosta de cada célula entram em {@link #spread}.
     *
     * @param baseRate         velocidade sem vento e sem encosta, m/s (zero se não propaga)
     * @param windB            expoente do fator de vento
     * @param windC            coeficiente do fator de vento
     * @param windE            expoente da razão de empacotamento no fator de vento
     * @param relativePacking   razão de empacotamento sobre a ótima
     * @param slopeCoefficient  fator de encosta por tangente ao quadrado (5,275 β^−0,3)
     * @param reactionIntensity intensidade de reação, Btu/ft²/min
     * @param residenceTime     tempo de residência da chama (384/σ), min
     */
    public record Fuelbed(double baseRate, double windB, double windC, double windE, double relativePacking,
                          double slopeCoefficient, double reactionIntensity, double residenceTime) {

        private static final Fuelbed NONE = new Fuelbed(0, 0, 0, 0, 0, 0, 0, 0);

        /**
         * @param midflameWind   vento a meia chama, m/s
         * @param windAzimuth    para onde o vento sopra, em radianos do norte no sentido horário
         * @param slopeTan       tangente da declividade
         * @param upslopeAzimuth direção morro acima, em radianos do norte no sentido horário
         */
        public Spread spread(double midflameWind, double windAzimuth, double slopeTan, double upslopeAzimuth) {
            if (baseRate <= 0) {
                return new Spread(0, 0, normalize(upslopeAzimuth), 0, 1, 0, 0, 0);
            }
            double midflame = midflameWind / FEET * 60; // ft/min
            double phiW = midflame < 1e-7 ? 0 : Math.pow(midflame, windB) * windC * Math.pow(relativePacking, -windE);
            double phiS = slopeCoefficient * slopeTan * slopeTan;
            // soma vetorial: o ângulo do vento contado a partir do morro acima
            double windRelative = windAzimuth - upslopeAzimuth;
            double x = phiS + phiW * Math.cos(windRelative);
            double y = phiW * Math.sin(windRelative);
            double phiEffective = Math.sqrt(x * x + y * y);
            double head = baseRate * (1 + phiEffective);
            double headAzimuth = upslopeAzimuth + Math.atan2(y, x);
            double effectiveWind = phiEffective <= 0 ? 0
                    : Math.pow(phiEffective * Math.pow(relativePacking, windE) / windC, 1.0 / windB) * FEET / 60;
            double lengthToBreadth = FireEllipse.lengthToBreadth(effectiveWind);
            // Byram em Btu/ft/s: velocidade em ft/min × intensidade de reação × tempo de residência / 60
            double intensity = head / FEET * 60 * reactionIntensity * residenceTime / 60;
            return new Spread(baseRate, head, normalize(headAzimuth), effectiveWind, lengthToBreadth,
                    FireEllipse.eccentricity(lengthToBreadth), intensity * KW_PER_M_PER_BTU_PER_FT_S,
                    0.45 * Math.pow(intensity, 0.46) * FEET);
        }
    }

    private SurfaceFire() {
    }

    /**
     * @param dead           umidade do combustível morto
     * @param liveHerb       umidade do vivo herbáceo, em fração
     * @param liveWoody      umidade do vivo lenhoso, em fração
     * @param midflameWind   vento a meia chama, m/s
     * @param windAzimuth    para onde o vento sopra, em radianos do norte no sentido horário
     * @param slopeTan       tangente da declividade
     * @param upslopeAzimuth direção morro acima, em radianos do norte no sentido horário
     */
    public static Spread spread(FuelModel fuel, DeadMoisture dead, double liveHerb, double liveWoody,
                                double midflameWind, double windAzimuth, double slopeTan, double upslopeAzimuth) {
        return fuelbed(fuel, dead, liveHerb, liveWoody).spread(midflameWind, windAzimuth, slopeTan, upslopeAzimuth);
    }

    /** O leito do modelo com a umidade dada. */
    public static Fuelbed fuelbed(FuelModel fuel, DeadMoisture dead, double liveHerb, double liveWoody) {
        double[] loadDead = {fuel.load1h(), fuel.load10h(), fuel.load100h(), 0};
        double[] savDead = {fuel.sav1h(), 109.0, 30.0, fuel.savHerb()};
        double[] moistDead = {dead.oneHour(), dead.tenHour(), dead.hundredHour(), dead.oneHour()};
        double[] loadLive = {fuel.loadHerb(), fuel.loadWoody(), 0, 0, 0};
        double[] savLive = {fuel.savHerb(), fuel.savWoody(), 0, 0, 0};
        double[] moistLive = {liveHerb, liveWoody, 0, 0, 0};
        double[] silicaLive = {EFFECTIVE_SILICA, EFFECTIVE_SILICA, 0, 0, 0};

        boolean anyDead = loadDead[0] + loadDead[1] + loadDead[2] > 0;
        boolean anyLive = loadLive[0] + loadLive[1] > 0;
        int deadCount = anyDead ? 4 : 0;
        int liveCount = anyLive ? 5 : 0;
        // cura (behave, dynamicLoadTransfer): depois de contar as classes, como lá; a carga curada vai para a
        // quarta classe morta, com a superfície do herbáceo e a umidade do morto de 1 hora
        if (fuel.dynamic()) {
            double cured = liveHerb < 0.30 ? 1 : liveHerb <= 1.20 ? 1.333 - 1.11 * liveHerb : 0;
            loadDead[3] = loadLive[0] * cured;
            loadLive[0] -= loadDead[3];
        }
        if (deadCount + liveCount == 0 || fuel.depthFeet() <= 0) {
            return Fuelbed.NONE;
        }

        double[] areaDead = new double[4];
        double[] areaLive = new double[5];
        double sumDead = 0;
        double sumLive = 0;
        for (int i = 0; i < deadCount; i++) {
            areaDead[i] = loadDead[i] * savDead[i] / PARTICLE_DENSITY;
            sumDead += areaDead[i];
        }
        for (int i = 0; i < liveCount; i++) {
            areaLive[i] = loadLive[i] * savLive[i] / PARTICLE_DENSITY;
            sumLive += areaLive[i];
        }
        double[] fDead = new double[4];
        double[] fLive = new double[5];
        for (int i = 0; i < deadCount; i++) {
            fDead[i] = sumDead > 1e-7 ? areaDead[i] / sumDead : 0;
        }
        for (int i = 0; i < liveCount; i++) {
            fLive[i] = sumLive > 1e-7 ? areaLive[i] / sumLive : 0;
        }
        double fractionDead = sumDead / (sumDead + sumLive);
        double fractionLive = 1.0 - fractionDead;
        double[] gDead = sizeClassWeights(fDead, savDead, deadCount);
        double[] gLive = sizeClassWeights(fLive, savLive, liveCount);

        // somas ponderadas de cada categoria
        double[] heat = new double[2];
        double[] silica = new double[2];
        double[] moisture = new double[2];
        double[] sav = new double[2];
        double[] netLoad = new double[2];
        double totalLoad = 0;
        double packingRatio = 0;
        double depth = fuel.depthFeet();
        for (int i = 0; i < deadCount; i++) {
            if (savDead[i] > 1e-7) {
                heat[0] += fDead[i] * fuel.heatDead();
                silica[0] += fDead[i] * EFFECTIVE_SILICA;
                moisture[0] += fDead[i] * moistDead[i];
                sav[0] += fDead[i] * savDead[i];
                totalLoad += loadDead[i];
                netLoad[0] += gDead[i] * loadDead[i] * (1.0 - TOTAL_SILICA);
            }
            packingRatio += loadDead[i] / (depth * PARTICLE_DENSITY);
        }
        for (int i = 0; i < liveCount; i++) {
            if (savLive[i] > 1e-7) {
                heat[1] += fLive[i] * fuel.heatLive();
                silica[1] += fLive[i] * silicaLive[i];
                moisture[1] += fLive[i] * moistLive[i];
                sav[1] += fLive[i] * savLive[i];
                totalLoad += loadLive[i];
                netLoad[1] += gLive[i] * loadLive[i] * (1.0 - TOTAL_SILICA);
            }
            packingRatio += loadLive[i] / (depth * PARTICLE_DENSITY);
        }
        double sigma = fractionDead * sav[0] + fractionLive * sav[1];
        double bulkDensity = totalLoad / depth;
        double optimumPacking = 3.348 / Math.pow(sigma, 0.8189);
        double relativePacking = packingRatio / optimumPacking;

        // calor para levar o leito à ignição
        double heatSink = 0;
        for (int i = 0; i < deadCount; i++) {
            if (savDead[i] > 1e-7) {
                heatSink += fractionDead * fDead[i] * (250.0 + 1116.0 * moistDead[i]) * Math.exp(-138.0 / savDead[i]);
            }
        }
        for (int i = 0; i < liveCount; i++) {
            if (savLive[i] > 1e-7) {
                heatSink += fractionLive * fLive[i] * (250.0 + 1116.0 * moistLive[i]) * Math.exp(-138.0 / savLive[i]);
            }
        }
        heatSink *= bulkDensity;

        // umidade de extinção do vivo
        double moistureOfExtinctionLive = 0;
        if (liveCount != 0) {
            double fineDead = 0;
            double fineDeadWater = 0;
            for (int i = 0; i < deadCount; i++) {
                if (savDead[i] > 1e-7) {
                    double w = loadDead[i] * Math.exp(-138.0 / savDead[i]);
                    fineDead += w;
                    fineDeadWater += w * moistDead[i];
                }
            }
            double fineLive = 0;
            for (int i = 0; i < liveCount; i++) {
                if (savLive[i] > 1e-7) {
                    fineLive += loadLive[i] * Math.exp(-500.0 / savLive[i]);
                }
            }
            double fineDeadMoisture = fineDead > 0 ? fineDeadWater / fineDead : 0;
            // sem vivo fino (o capim todo curado e nenhuma lenha), a behave zera a razão em vez de dividir por zero
            double fineRatio = fineLive > 1e-7 ? fineDead / fineLive : 0;
            moistureOfExtinctionLive = 2.9 * fineRatio * (1.0 - fineDeadMoisture / fuel.moistureOfExtinction())
                    - 0.226;
            moistureOfExtinctionLive = Math.max(moistureOfExtinctionLive, fuel.moistureOfExtinction());
        }

        double aa = 133.0 / Math.pow(sigma, 0.7913);
        double gammaMax = Math.pow(sigma, 1.5) / (495.0 + 0.0594 * Math.pow(sigma, 1.5));
        double gamma = gammaMax * Math.pow(relativePacking, aa) * Math.exp(aa * (1.0 - relativePacking));
        double[] extinction = {fuel.moistureOfExtinction(), moistureOfExtinctionLive};
        double reactionIntensity = 0;
        for (int j = 0; j < 2; j++) {
            reactionIntensity += gamma * netLoad[j] * heat[j] * moistureDamping(moisture[j], extinction[j])
                    * mineralDamping(silica[j]);
        }
        double propagatingFlux = Math.exp((0.792 + 0.681 * Math.sqrt(sigma)) * (packingRatio + 0.1))
                / (192.0 + 0.2595 * sigma);
        double r0 = heatSink < 1e-7 ? 0 : reactionIntensity * propagatingFlux / heatSink; // ft/min
        if (r0 <= 0) {
            return Fuelbed.NONE;
        }
        return new Fuelbed(r0 * FEET / 60, 0.02526 * Math.pow(sigma, 0.54),
                7.47 * Math.exp(-0.133 * Math.pow(sigma, 0.55)), 0.715 * Math.exp(-0.000359 * sigma),
                relativePacking, 5.275 * Math.pow(packingRatio, -0.3), reactionIntensity, 384.0 / sigma);
    }

    /** Peso de cada partícula pela classe de tamanho (as faixas de superfície por volume de Albini, 1976). */
    private static double[] sizeClassWeights(double[] f, double[] sav, int count) {
        double[] bins = new double[SAV_BINS.length];
        int[] binOf = new int[f.length];
        for (int i = 0; i < count; i++) {
            binOf[i] = -1;
            for (int b = 0; b < SAV_BINS.length; b++) {
                if (sav[i] >= SAV_BINS[b]) {
                    binOf[i] = b;
                    break;
                }
            }
            if (binOf[i] >= 0) {
                bins[binOf[i]] += f[i];
            }
        }
        double[] g = new double[f.length];
        for (int i = 0; i < count; i++) {
            g[i] = binOf[i] >= 0 ? bins[binOf[i]] : 0;
        }
        return g;
    }

    private static double moistureDamping(double moisture, double extinction) {
        if (extinction <= 0) {
            return 0;
        }
        double rm = moisture / extinction;
        if (moisture >= extinction) {
            return 0;
        }
        return 1.0 - 2.59 * rm + 5.11 * rm * rm - 3.52 * rm * rm * rm;
    }

    private static double mineralDamping(double silica) {
        return silica < 1e-6 ? 0 : Math.min(1.0, 0.174 / Math.pow(silica, 0.19));
    }

    private static double normalize(double azimuth) {
        double a = azimuth % (2 * Math.PI);
        return a < 0 ? a + 2 * Math.PI : a;
    }
}
