package io.github.emanuxl19.pyrosim.geo;

import java.time.LocalDateTime;

/**
 * Um foco de calor detectado por satélite. Um foco não é a área queimada: marca um pixel do sensor (375 m no VIIRS,
 * 1 km no MODIS) onde havia fogo na hora da passagem.
 *
 * @param frp potência radiativa do fogo em MW, quando o sensor informa
 */
public record FireDetection(double latitude, double longitude, LocalDateTime timeUtc, String satellite,
                            String municipality, Float frp) {
}
