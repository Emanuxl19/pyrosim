package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class WebMercatorTest {

    @Test
    void noZoomZeroOMundoInteiroCabeNumTileDe256() {
        assertThat(WebMercator.pixelX(-180, 0)).isCloseTo(0, within(1e-9));
        assertThat(WebMercator.pixelX(0, 0)).isCloseTo(128, within(1e-9));
        assertThat(WebMercator.pixelY(0, 0)).isCloseTo(128, within(1e-9));
    }

    @Test
    void norteTemYMenor() {
        assertThat(WebMercator.pixelY(10, 5)).isLessThan(WebMercator.pixelY(-10, 5));
    }

    @Test
    void manausNoZoom12CaiNoTile1365_2083() {
        // conferido baixando https://s3.amazonaws.com/elevation-tiles-prod/terrarium/12/1365/2083.png
        assertThat((int) (WebMercator.pixelX(-60.022, 12) / 256)).isEqualTo(1365);
        assertThat((int) (WebMercator.pixelY(-3.119, 12) / 256)).isEqualTo(2083);
    }

    @Test
    void pixelNoZoom13NoEquadorTemUns19Metros() {
        assertThat(WebMercator.metersPerPixel(0, 13)).isCloseTo(19.11, within(0.01));
    }
}
