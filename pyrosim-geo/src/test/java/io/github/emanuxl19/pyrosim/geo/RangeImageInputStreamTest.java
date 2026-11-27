package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class RangeImageInputStreamTest {

    /** Arquivo remoto de mentira: guarda os pedidos e devolve os bytes do pedaço, menos só no fim. */
    static final class FakeRemote implements RangeImageInputStream.Source {
        final byte[] bytes;
        final List<long[]> requests = new ArrayList<>();

        FakeRemote(byte[] bytes) {
            this.bytes = bytes;
        }

        @Override
        public RangeImageInputStream.Chunk read(long offset, int length) {
            requests.add(new long[] {offset, length});
            int from = (int) Math.min(offset, bytes.length);
            int to = (int) Math.min(offset + length, bytes.length);
            return new RangeImageInputStream.Chunk(Arrays.copyOfRange(bytes, from, to), bytes.length);
        }
    }

    private static byte[] counting(int size) {
        byte[] bytes = new byte[size];
        for (int i = 0; i < size; i++) {
            bytes[i] = (byte) (i * 7 + 3);
        }
        return bytes;
    }

    @Test
    void leOsBytesNaOrdemAtravessandoOsPedacos() throws IOException {
        byte[] bytes = counting(100);
        var remote = new FakeRemote(bytes);
        try (var in = new RangeImageInputStream(remote, 16)) {
            byte[] read = new byte[100];
            in.readFully(read, 0, 5);
            in.readFully(read, 5, 40);
            for (int i = 45; i < 100; i++) {
                read[i] = (byte) in.read();
            }

            assertThat(read).isEqualTo(bytes);
            assertThat(in.read()).as("fim do arquivo").isEqualTo(-1);
            assertThat(in.read(new byte[4], 0, 4)).isEqualTo(-1);
            assertThat(in.length()).isEqualTo(100);
        }
        assertThat(remote.requests).as("um pedido por pedaço de 16 bytes")
                .extracting(r -> r[0]).containsExactly(0L, 16L, 32L, 48L, 64L, 80L, 96L);
    }

    @Test
    void pedacoJaLidoNaoEPedidoDeNovo() throws IOException {
        var remote = new FakeRemote(counting(1000));
        try (var in = new RangeImageInputStream(remote, 64)) {
            in.seek(700);
            int first = in.read();
            in.seek(10);
            in.read(new byte[20], 0, 20);
            in.seek(702);
            in.read();
            in.seek(700);

            assertThat(in.read()).isEqualTo(first);
            assertThat(first).isEqualTo(counting(1000)[700] & 0xFF);
            assertThat(in.requests()).isEqualTo(2);
        }
        assertThat(remote.requests).extracting(r -> r[0]).containsExactly(640L, 0L);
        assertThat(remote.requests).extracting(r -> r[1]).containsOnly(64L);
    }

    @Test
    void tamanhoSaiDoPrimeiroPedidoMesmoSemLerNada() throws IOException {
        var remote = new FakeRemote(counting(50));
        try (var in = new RangeImageInputStream(remote, 16)) {
            assertThat(in.length()).isEqualTo(50);
            in.seek(48);
            byte[] tail = new byte[10];

            assertThat(in.read(tail, 0, 10)).as("só os 2 bytes que faltam").isEqualTo(2);
        }
    }
}
