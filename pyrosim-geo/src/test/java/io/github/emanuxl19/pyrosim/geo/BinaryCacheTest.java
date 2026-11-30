package io.github.emanuxl19.pyrosim.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BinaryCacheTest {

    private static BinaryCache.Sections exemplo() {
        return new BinaryCache.Sections()
                .put("classes", new byte[] {0, 10, -1, 127})
                .put("relevo", new float[] {1.5f, -0f, Float.NaN, Float.MAX_VALUE})
                .put("latitudes", new double[] {-3.119, -0.0, Double.MIN_VALUE, 1e300})
                .put("indices", new int[] {Integer.MIN_VALUE, 0, 7})
                .put("segundos", new long[] {Long.MAX_VALUE, -1})
                .put("nomes", new String[] {"Manaus", "", "Careiro da Várzea", "Ñ"})
                .put("vazio", new float[0]);
    }

    @Test
    void devolveAsSecoesQueGravouBitABit(@TempDir Path pasta) throws IOException {
        Path arquivo = pasta.resolve("a.bin");

        BinaryCache.write(arquivo, "teste", "chave 1", exemplo());
        BinaryCache.Sections lido = BinaryCache.read(arquivo, "teste", "chave 1");

        assertThat(lido).isNotNull();
        assertThat(lido.bytes("classes")).containsExactly(0, 10, -1, 127);
        float[] relevo = lido.floats("relevo");
        int[] bitsRelevo = new int[relevo.length];
        for (int i = 0; i < relevo.length; i++) {
            bitsRelevo[i] = Float.floatToRawIntBits(relevo[i]);
        }
        assertThat(bitsRelevo).containsExactly(Float.floatToRawIntBits(1.5f), Float.floatToRawIntBits(-0f),
                Float.floatToRawIntBits(Float.NaN), Float.floatToRawIntBits(Float.MAX_VALUE));
        double[] latitudes = lido.doubles("latitudes");
        assertThat(Arrays.stream(latitudes).mapToLong(Double::doubleToRawLongBits).toArray()).containsExactly(
                Double.doubleToRawLongBits(-3.119), Double.doubleToRawLongBits(-0.0),
                Double.doubleToRawLongBits(Double.MIN_VALUE), Double.doubleToRawLongBits(1e300));
        assertThat(lido.ints("indices")).containsExactly(Integer.MIN_VALUE, 0, 7);
        assertThat(lido.longs("segundos")).containsExactly(Long.MAX_VALUE, -1);
        assertThat(lido.strings("nomes")).containsExactly("Manaus", "", "Careiro da Várzea", "Ñ");
        assertThat(lido.floats("vazio")).isEmpty();
    }

    @Test
    void secaoAusenteOuDeOutroTipoEErro(@TempDir Path pasta) throws IOException {
        Path arquivo = pasta.resolve("a.bin");
        BinaryCache.write(arquivo, "teste", "k", exemplo());
        BinaryCache.Sections lido = BinaryCache.read(arquivo, "teste", "k");

        assertThatThrownBy(() -> lido.floats("nao existe")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> lido.ints("relevo")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void chaveOuTipoDiferenteDevolveNulo(@TempDir Path pasta) throws IOException {
        Path arquivo = pasta.resolve("a.bin");
        BinaryCache.write(arquivo, "teste", "chave 1", exemplo());

        assertThat(BinaryCache.read(arquivo, "teste", "chave 2")).isNull();
        assertThat(BinaryCache.read(arquivo, "outro", "chave 1")).isNull();
    }

    @Test
    void arquivoAusenteDevolveNulo(@TempDir Path pasta) {
        assertThat(BinaryCache.read(pasta.resolve("nao-existe.bin"), "teste", "k")).isNull();
    }

    @Test
    void arquivoCortadoOuDeOutraVersaoDevolveNulo(@TempDir Path pasta) throws IOException {
        Path arquivo = pasta.resolve("a.bin");
        BinaryCache.write(arquivo, "teste", "k", exemplo());
        byte[] inteiro = Files.readAllBytes(arquivo);

        Path cortado = pasta.resolve("cortado.bin");
        Files.write(cortado, Arrays.copyOf(inteiro, inteiro.length - 3));
        Path cabecalhoCortado = pasta.resolve("cabecalho.bin");
        Files.write(cabecalhoCortado, Arrays.copyOf(inteiro, 6));
        Path outraVersao = pasta.resolve("versao.bin");
        byte[] versao = inteiro.clone();
        versao[4]++;
        Files.write(outraVersao, versao);
        Path outraMarca = pasta.resolve("marca.bin");
        byte[] marca = inteiro.clone();
        marca[0]++;
        Files.write(outraMarca, marca);

        assertThat(BinaryCache.read(cortado, "teste", "k")).isNull();
        assertThat(BinaryCache.read(cabecalhoCortado, "teste", "k")).isNull();
        assertThat(BinaryCache.read(outraVersao, "teste", "k")).isNull();
        assertThat(BinaryCache.read(outraMarca, "teste", "k")).isNull();
    }

    @Test
    void depoisDeLidoOArquivoPodeSerTrocadoEApagado(@TempDir Path pasta) throws IOException {
        Path arquivo = pasta.resolve("a.bin");
        BinaryCache.write(arquivo, "teste", "k", exemplo());
        assertThat(BinaryCache.read(arquivo, "teste", "k")).isNotNull();

        // no Windows, um arquivo ainda mapeado não pode ser trocado nem apagado
        Path novo = pasta.resolve("novo.bin");
        BinaryCache.write(novo, "teste", "k2", exemplo());
        Files.move(novo, arquivo, StandardCopyOption.REPLACE_EXISTING);
        assertThat(BinaryCache.read(arquivo, "teste", "k2")).isNotNull();
        Files.delete(arquivo);
        assertThat(arquivo).doesNotExist();
    }

    @Test
    void gravarDeNovoTrocaOArquivoSemDeixarTemporario(@TempDir Path pasta) throws IOException {
        Path arquivo = pasta.resolve("a.bin");
        BinaryCache.write(arquivo, "teste", "k1", exemplo());

        BinaryCache.write(arquivo, "teste", "k2", new BinaryCache.Sections().put("x", new int[] {1}));

        assertThat(BinaryCache.read(arquivo, "teste", "k1")).isNull();
        assertThat(BinaryCache.read(arquivo, "teste", "k2").ints("x")).containsExactly(1);
        try (var arquivos = Files.list(pasta)) {
            assertThat(arquivos).containsExactly(arquivo);
        }
    }

    @Test
    void nomeDeSecaoRepetidoERecusado() {
        BinaryCache.Sections secoes = new BinaryCache.Sections().put("x", new int[] {1});

        assertThatThrownBy(() -> secoes.put("x", new float[] {1})).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void secaoDeTextosComContagemImpossivelDevolveNulo(@TempDir Path pasta) throws IOException {
        Path arquivo = pasta.resolve("t.bin");
        BinaryCache.write(arquivo, "teste", "k", new BinaryCache.Sections().put("t", new String[] {"ab"}));
        byte[] bytes = Files.readAllBytes(arquivo);
        // o número de textos da seção: depois da marca e da versão (8), do tipo "teste" e da chave "k" (4 + tamanho
        // cada), do número de seções (4), do nome "t" (4 + 1) e do byte do tipo
        int elementos = 8 + (4 + 5) + (4 + 1) + 4 + (4 + 1) + 1;
        ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        assertThat(buffer.getLong(elementos)).as("a posição do número de textos").isEqualTo(1);

        buffer.putLong(elementos, 1L << 30);
        Files.write(arquivo, bytes);

        assertThat(BinaryCache.read(arquivo, "teste", "k")).isNull();
    }

    @Test
    void semPastaAGravacaoFalhaComIOException() {
        Path raiz = Path.of("").toAbsolutePath().getRoot();

        assertThatThrownBy(() -> BinaryCache.write(raiz, "teste", "k", exemplo()))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("pasta");
    }

    @Test
    void oCarimboMudaComOTamanhoOuADataEMarcaOArquivoAusente(@TempDir Path pasta) throws IOException {
        Path a = pasta.resolve("a.csv");
        Files.writeString(a, "lat,lon\n");
        Files.setLastModifiedTime(a, FileTime.fromMillis(1_000_000_000_000L));
        String antes = BinaryCache.stamp(a);

        Files.writeString(a, "lat,lon\n1,2\n");
        Files.setLastModifiedTime(a, FileTime.fromMillis(1_000_000_000_000L));
        String maior = BinaryCache.stamp(a);
        Files.setLastModifiedTime(a, FileTime.fromMillis(1_000_000_001_000L));
        String depois = BinaryCache.stamp(a);

        assertThat(maior).isNotEqualTo(antes);
        assertThat(depois).isNotEqualTo(maior);
        assertThat(BinaryCache.stamp(a)).isEqualTo(depois);
        assertThat(BinaryCache.stamp(pasta.resolve("nao-existe.csv"))).contains("ausente");
    }

    @Test
    void desligadoQuandoAPropriedadeDizOff() {
        assertThat(BinaryCache.enabled("off")).isFalse();
        assertThat(BinaryCache.enabled(null)).isTrue();
        assertThat(BinaryCache.enabled("on")).isTrue();
    }
}
