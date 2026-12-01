package io.github.emanuxl19.pyrosim.vulkan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Compila os shaders na CPU (shaderc): erro de GLSL aparece no teste, não ao abrir a janela. */
class ShaderCompilerTest {

    private static final int SPIRV_MAGIC = 0x07230203;

    @Test
    void shadersDoTerrenoCompilamParaSpirv() {
        for (String nome : new String[] {"terrain.vert", "terrain.frag", "overlay.vert", "overlay.frag"}) {
            ByteBuffer spirv = ShaderCompiler.compileResource("shaders/" + nome);

            assertThat(spirv.remaining()).as(nome).isPositive().isEqualTo(spirv.remaining() / 4 * 4);
            assertThat(spirv.duplicate().order(ByteOrder.LITTLE_ENDIAN).getInt()).as(nome).isEqualTo(SPIRV_MAGIC);
        }
    }

    @Test
    void glslInvalidoLancaExcecaoComAMensagemDoCompilador() {
        assertThatThrownBy(() -> ShaderCompiler.compile("#version 450\nvoid main() { x = 1; }", "quebrado.frag"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("quebrado.frag");
    }

    private static byte[] bytes(ByteBuffer buffer) {
        byte[] b = new byte[buffer.remaining()];
        buffer.duplicate().get(b);
        return b;
    }

    private static long arquivos(Path pasta) throws IOException {
        try (var lista = Files.list(pasta)) {
            return lista.filter(p -> p.toString().endsWith(".spv")).count();
        }
    }

    @Test
    void comPastaOSpirvVaiParaOCacheESaiIgualSemCompilarDeNovo(@TempDir Path pasta) throws IOException {
        int antes = ShaderCompiler.compilations();
        byte[] primeiro = bytes(ShaderCompiler.compileResource("shaders/terrain.vert", pasta));
        byte[] segundo = bytes(ShaderCompiler.compileResource("shaders/terrain.vert", pasta));

        assertThat(ShaderCompiler.compilations() - antes).as("só o primeiro compila").isEqualTo(1);
        assertThat(segundo).containsExactly(primeiro);
        assertThat(primeiro).containsExactly(bytes(ShaderCompiler.compileResource("shaders/terrain.vert")));
        assertThat(arquivos(pasta)).isEqualTo(1);
    }

    @Test
    void cadaShaderTemOSeuArquivo(@TempDir Path pasta) throws IOException {
        ShaderCompiler.compileResource("shaders/terrain.vert", pasta);
        ShaderCompiler.compileResource("shaders/terrain.frag", pasta);
        ShaderCompiler.compileResource("shaders/overlay.vert", pasta);

        assertThat(arquivos(pasta)).isEqualTo(3);
    }

    @Test
    void spirvEstragadoNoCacheECompiladoDeNovo(@TempDir Path pasta) throws IOException {
        byte[] certo = bytes(ShaderCompiler.compileResource("shaders/overlay.frag", pasta));
        Path arquivo;
        try (var lista = Files.list(pasta)) {
            arquivo = lista.filter(p -> p.toString().endsWith(".spv")).findFirst().orElseThrow();
        }
        // o tamanho de um SPIR-V (24 bytes, múltiplo de 4), mas sem a marca no começo
        Files.write(arquivo, new byte[24]);

        assertThat(bytes(ShaderCompiler.compileResource("shaders/overlay.frag", pasta))).containsExactly(certo);
        assertThat(Files.readAllBytes(arquivo)).containsExactly(certo);
    }

    @Test
    void oMesmoNomeComOutroTextoGanhaOutroArquivo(@TempDir Path pasta) throws IOException {
        String vermelho = "#version 450\nlayout(location = 0) out vec4 cor;\nvoid main() { cor = vec4(1, 0, 0, 1); }\n";
        String azul = "#version 450\nlayout(location = 0) out vec4 cor;\nvoid main() { cor = vec4(0, 0, 1, 1); }\n";

        byte[] a = bytes(ShaderCompiler.compileCached(vermelho, "cor.frag", pasta));
        byte[] b = bytes(ShaderCompiler.compileCached(azul, "cor.frag", pasta));

        assertThat(arquivos(pasta)).as("um shader mudado não lê o SPIR-V velho").isEqualTo(2);
        assertThat(b).isNotEqualTo(a);
    }

    @Test
    void semPastaCompilaSempre() {
        int antes = ShaderCompiler.compilations();
        ShaderCompiler.compileResource("shaders/overlay.vert", null);
        ShaderCompiler.compileResource("shaders/overlay.vert", null);

        assertThat(ShaderCompiler.compilations() - antes).isEqualTo(2);
    }
}
