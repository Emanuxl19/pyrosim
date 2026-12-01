package io.github.emanuxl19.pyrosim.app;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** A ordem do primeiro quadro na abertura (fase 35). */
class FireViewerOpeningTest {

    @Test
    void noQuadro0OsPassosVemDepoisDoPrimeiroQuadro() {
        assertThat(FireViewer.stepsAfterFirstFrame(0, false, false, 120)).isTrue();
        assertThat(FireViewer.stepsAfterFirstFrame(0, false, true, 300)).isTrue();
        assertThat(FireViewer.stepsAfterFirstFrame(1, false, false, 120)).as("só o quadro 0").isFalse();
    }

    @Test
    void comAAberturaAntigaOuACapturaNoQuadro0OsPassosVemAntes() {
        assertThat(FireViewer.stepsAfterFirstFrame(0, true, false, 120)).isFalse();
        // com --frames=0, a captura sai no quadro 0 e tem de mostrar os passos dele, como antes da fase 35
        assertThat(FireViewer.stepsAfterFirstFrame(0, false, true, 0)).isFalse();
    }
}
