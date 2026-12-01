package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class DetectionColumnsTest {

    private static final List<FireDetection> FOCOS = List.of(
            new FireDetection(-3.4, -60.1, LocalDateTime.of(2026, 11, 3, 17, 42), "NPP-375", "CAREIRO", 12.5f, 8f, 0.9f),
            new FireDetection(-12.2, -68.9, LocalDateTime.of(2026, 11, 4, 5, 10, 30), "NOAA-20", "GUAYARAMERIN", null,
                    null, null, "Bolivia"),
            new FireDetection(-3.5, -60.2, LocalDateTime.of(2026, 11, 3, 17, 42, 0, 123_000_000), "NPP-375", "CAREIRO",
                    0f),
            new FireDetection(2.1, -55.0, LocalDateTime.of(2026, 11, 30, 23, 59, 59), null, null, 3f, null, 0.2f,
                    "Suriname"));

    @Test
    void asColunasDevolvemOsMesmosFocosNaMesmaOrdem() {
        DetectionColumns colunas = DetectionColumns.of(FOCOS);

        assertThat(colunas).hasSize(4).containsExactlyElementsOf(FOCOS);
        for (int i = 0; i < FOCOS.size(); i++) {
            FireDetection f = FOCOS.get(i);
            assertThat(colunas.latitude(i)).isEqualTo(f.latitude());
            assertThat(colunas.longitude(i)).isEqualTo(f.longitude());
            assertThat(colunas.epochSecond(i)).isEqualTo(f.timeUtc().toEpochSecond(ZoneOffset.UTC));
            assertThat(colunas.outsideBrazil(i)).isEqualTo(f.outsideBrazil());
        }
    }

    @Test
    void recorteEJuncaoPreservamAOrdem() {
        DetectionColumns colunas = DetectionColumns.of(FOCOS);

        assertThat(colunas.subset(new int[] {3, 0})).containsExactly(FOCOS.get(3), FOCOS.get(0));
        assertThat(DetectionColumns.concat(colunas.subset(new int[] {1}), colunas.subset(new int[] {2, 0})))
                .containsExactly(FOCOS.get(1), FOCOS.get(2), FOCOS.get(0));
        assertThat(DetectionColumns.concat(DetectionColumns.of(List.of()), colunas)).containsExactlyElementsOf(FOCOS);
    }

    @Test
    void aJuncaoDeColunasComTabelasDeTextosDiferentesGuardaOsTextosCertos() {
        DetectionColumns a = DetectionColumns.of(List.of(FOCOS.get(1)));
        DetectionColumns b = DetectionColumns.of(List.of(FOCOS.get(0), FOCOS.get(3)));

        assertThat(DetectionColumns.concat(a, b)).containsExactly(FOCOS.get(1), FOCOS.get(0), FOCOS.get(3));
    }

    @Test
    void aVistaMostraOsFocosPedidosSemCopiarAsColunas() {
        DetectionColumns colunas = DetectionColumns.of(FOCOS);

        DetectionColumns vista = colunas.view(new int[] {3, 1, 2});

        assertThat(vista).containsExactly(FOCOS.get(3), FOCOS.get(1), FOCOS.get(2));
        assertThat(vista.latitude(0)).isEqualTo(FOCOS.get(3).latitude());
        assertThat(vista.outsideBrazil(1)).isTrue();
        assertThat(vista.epochSecond(2)).isEqualTo(FOCOS.get(2).timeUtc().toEpochSecond(ZoneOffset.UTC));
        // a vista de uma vista, o recorte e a junção dela continuam pelos índices certos
        assertThat(vista.view(new int[] {2, 0})).containsExactly(FOCOS.get(2), FOCOS.get(3));
        assertThat(vista.subset(new int[] {1})).containsExactly(FOCOS.get(1));
        assertThat(DetectionColumns.concat(vista, colunas.view(new int[] {0}))).containsExactly(FOCOS.get(3),
                FOCOS.get(1), FOCOS.get(2), FOCOS.get(0));
    }

    @Test
    void ordenarPelaHoraEEstavelEContaOsNanos() {
        FireDetection tarde = new FireDetection(-3, -60, LocalDateTime.of(2026, 11, 5, 18, 0), "NPP-375", "B", 1f);
        FireDetection cedoA = new FireDetection(-3, -60, LocalDateTime.of(2026, 11, 5, 6, 0), "NPP-375", "A", 1f);
        FireDetection cedoB = new FireDetection(-3, -60, LocalDateTime.of(2026, 11, 5, 6, 0), "NOAA-20", "C", 2f);
        FireDetection meio = new FireDetection(-3, -60, LocalDateTime.of(2026, 11, 5, 6, 0, 0, 5), "NOAA-20", "D", 3f);
        FireDetection ontem = new FireDetection(-3, -60, LocalDateTime.of(2026, 11, 4, 23, 0), "NOAA-21", "E", 4f);

        // a mesma ordem do sort da lista pela hora: estável entre horas iguais, com os nanos desempatando
        assertThat(DetectionColumns.of(List.of(tarde, cedoA, meio, cedoB, ontem)).sortedByTime())
                .containsExactly(ontem, cedoA, cedoB, meio, tarde);
        assertThat(DetectionColumns.of(List.of(tarde, cedoB, cedoA)).sortedByTime()).containsExactly(cedoB, cedoA, tarde);
    }

    @Test
    void focosSeparadosPorMaisDeDoisElevadoAQuarentaEDoisSegundosSaemEmOrdem() {
        // a chave long (hora << 20 | posição) estouraria: o intervalo vai pelo comparador
        FireDetection longe = new FireDetection(-3, -60, LocalDateTime.of(400_000, 1, 1, 0, 0), "NPP-375", "A", 1f);
        FireDetection cedoA = new FireDetection(-3, -60, LocalDateTime.of(1970, 1, 1, 0, 0), "NPP-375", "B", 2f);
        FireDetection cedoB = new FireDetection(-3, -60, LocalDateTime.of(1970, 1, 1, 0, 0), "NOAA-20", "C", 3f);

        assertThat(DetectionColumns.of(List.of(longe, cedoA, cedoB)).sortedByTime())
                .containsExactly(cedoA, cedoB, longe);
    }

    @Test
    void indiceForaDosFocosFalhaNaHoraDaVista() {
        DetectionColumns colunas = DetectionColumns.of(FOCOS);

        assertThatThrownBy(() -> colunas.view(new int[] {FOCOS.size()}))
                .isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> colunas.view(new int[] {-1})).isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> colunas.view(new int[] {1}).get(1)).isInstanceOf(IndexOutOfBoundsException.class);
    }

    @Test
    void colunasProntasNaoSaoCopiadasDeNovo() {
        DetectionColumns colunas = DetectionColumns.of(FOCOS);

        assertThat(DetectionColumns.of(colunas)).isSameAs(colunas);
        assertThat(DetectionColumns.of(List.of())).isEmpty();
    }
}
