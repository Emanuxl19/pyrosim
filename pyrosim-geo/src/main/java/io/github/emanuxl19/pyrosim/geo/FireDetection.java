package io.github.emanuxl19.pyrosim.geo;

import java.time.LocalDateTime;

/**
 * Um foco de calor detectado por satélite. Um foco não é a área queimada: marca um pixel do sensor (375 m no VIIRS,
 * 1 km no MODIS) onde havia fogo na hora da passagem.
 *
 * @param frp             potência radiativa do fogo em MW, quando o sensor informa
 * @param daysWithoutRain dias sem chuva no local, estimados pelo INPE; {@code null} se o arquivo não traz
 * @param fireRisk        risco de fogo do INPE, de 0 a 1; {@code null} se o arquivo não traz
 */
public record FireDetection(double latitude, double longitude, LocalDateTime timeUtc, String satellite,
                            String municipality, Float frp, Float daysWithoutRain, Float fireRisk) {

    /** Foco sem dias sem chuva nem risco de fogo (arquivos anual e de referência, testes). */
    public FireDetection(double latitude, double longitude, LocalDateTime timeUtc, String satellite,
                         String municipality, Float frp) {
        this(latitude, longitude, timeUtc, satellite, municipality, frp, null, null);
    }
}
