package io.github.emanuxl19.pyrosim.geo;

import java.time.LocalDateTime;

/**
 * Um foco de calor detectado por satélite. Um foco não é a área queimada: marca um pixel do sensor (375 m no VIIRS,
 * 1 km no MODIS) onde havia fogo na hora da passagem.
 *
 * @param frp             potência radiativa do fogo em MW, quando o sensor informa
 * @param daysWithoutRain dias sem chuva no local, estimados pelo INPE; {@code null} se o arquivo não traz
 * @param fireRisk        risco de fogo do INPE, de 0 a 1; {@code null} se o arquivo não traz
 * @param country         país, como o INPE escreve ({@value #BRAZIL}, Guyana, Bolivia...); os arquivos do Brasil, que
 *                        não têm a coluna, dão {@value #BRAZIL}
 */
public record FireDetection(double latitude, double longitude, LocalDateTime timeUtc, String satellite,
                            String municipality, Float frp, Float daysWithoutRain, Float fireRisk, String country) {

    public static final String BRAZIL = "Brasil";

    /** Foco do Brasil com dias sem chuva e risco de fogo. */
    public FireDetection(double latitude, double longitude, LocalDateTime timeUtc, String satellite,
                         String municipality, Float frp, Float daysWithoutRain, Float fireRisk) {
        this(latitude, longitude, timeUtc, satellite, municipality, frp, daysWithoutRain, fireRisk, BRAZIL);
    }

    /** Foco do Brasil sem dias sem chuva nem risco de fogo (arquivos anual e de referência, testes). */
    public FireDetection(double latitude, double longitude, LocalDateTime timeUtc, String satellite,
                         String municipality, Float frp) {
        this(latitude, longitude, timeUtc, satellite, municipality, frp, null, null);
    }

    /** Se o foco é de fora do Brasil (só o arquivo da América do Sul tem desses). */
    public boolean outsideBrazil() {
        return !BRAZIL.equals(country);
    }
}
