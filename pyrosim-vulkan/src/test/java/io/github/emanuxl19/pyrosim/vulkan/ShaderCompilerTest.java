package io.github.emanuxl19.pyrosim.vulkan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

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
}
