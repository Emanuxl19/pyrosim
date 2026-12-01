package io.github.emanuxl19.pyrosim.vulkan;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MemoryLedgerTest {

    private static final long MB = 1024 * 1024;

    @Test
    void somaOQueFoiAlocadoPorTipoETiraOQueFoiLiberado() {
        MemoryLedger ledger = new MemoryLedger();
        ledger.allocated(11, MemoryLedger.Kind.DEVICE_BUFFER, 40 * MB);
        ledger.allocated(12, MemoryLedger.Kind.DEVICE_BUFFER, 10 * MB);
        ledger.allocated(13, MemoryLedger.Kind.HOST_BUFFER, 4 * MB);
        ledger.allocated(14, MemoryLedger.Kind.IMAGE, 8 * MB);

        assertThat(ledger.freed(12)).isTrue();

        assertThat(ledger.bytes(MemoryLedger.Kind.DEVICE_BUFFER)).isEqualTo(40 * MB);
        assertThat(ledger.bytes(MemoryLedger.Kind.HOST_BUFFER)).isEqualTo(4 * MB);
        assertThat(ledger.bytes(MemoryLedger.Kind.IMAGE)).isEqualTo(8 * MB);
        assertThat(ledger.totalBytes()).isEqualTo(52 * MB);
        assertThat(ledger.count()).isEqualTo(3);
    }

    @Test
    void liberarOQueNaoFoiContadoNaoMudaNada() {
        MemoryLedger ledger = new MemoryLedger();
        ledger.allocated(11, MemoryLedger.Kind.IMAGE, 8 * MB);

        assertThat(ledger.freed(99)).isFalse();
        assertThat(ledger.freed(11)).isTrue();
        assertThat(ledger.freed(11)).as("a mesma memória duas vezes").isFalse();
        assertThat(ledger.totalBytes()).isZero();
        assertThat(ledger.count()).isZero();
    }

    @Test
    void aDescricaoTrazOTotalEOsTresTipos() {
        MemoryLedger ledger = new MemoryLedger();
        ledger.allocated(1, MemoryLedger.Kind.DEVICE_BUFFER, 100 * MB);
        ledger.allocated(2, MemoryLedger.Kind.HOST_BUFFER, 12 * MB);
        ledger.allocated(3, MemoryLedger.Kind.IMAGE, 8 * MB + MB / 2);

        assertThat(ledger.describe()).isEqualTo(
                "vulkan: 120.5 MB em 3 alocacoes (buffers na GPU 100.0 MB, buffers do host 12.0 MB, imagens 8.5 MB)");
    }
}
