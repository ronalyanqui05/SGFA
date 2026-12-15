package pe.edu.sigfa.ocr.service;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReconocedorActaTest {

    /** Arma palabras sinteticas en una sola fila, separadas en X, todas a la misma Y. */
    private List<PalabraReconocida> fila(int y, String... tokens) {
        List<PalabraReconocida> palabras = new ArrayList<>();
        int x = 10;
        for (String token : tokens) {
            palabras.add(new PalabraReconocida(token, x, y, token.length() * 10, 20));
            x += token.length() * 10 + 15;
        }
        return palabras;
    }

    @Test
    void separaOrdenMatriculaApellidosYNombresDeUnaFilaReal() {
        // Fila real del acta: "1 | 73821063 | CALCINA AGUILAR ALAIN UBALDO | L 15 45 | ..."
        List<PalabraReconocida> palabras = fila(100,
                "1", "73821063", "CALCINA", "AGUILAR", "ALAIN", "UBALDO",
                "L", "15", "45", "D", "20", "60");

        var filas = ReconocedorActa.agrupar(palabras, 2);

        assertThat(filas).hasSize(1);
        var detectada = filas.get(0);
        assertThat(detectada.ordenNro()).isEqualTo("1");
        assertThat(detectada.matricula()).isEqualTo("73821063");
        assertThat(detectada.apellidoPaterno()).isEqualTo("CALCINA");
        assertThat(detectada.apellidoMaterno()).isEqualTo("AGUILAR");
        assertThat(detectada.nombres()).isEqualTo("ALAIN UBALDO");
        assertThat(detectada.notasPorCurso()).hasSize(2);
        assertThat(detectada.notasPorCurso().get(0).situacionTexto()).isEqualTo("L");
        assertThat(detectada.notasPorCurso().get(0).notaTexto()).isEqualTo("15");
        assertThat(detectada.notasPorCurso().get(1).situacionTexto()).isEqualTo("D");
        assertThat(detectada.notasPorCurso().get(1).notaTexto()).isEqualTo("20");
    }

    @Test
    void separaDosFilasDistintasPorSuCoordenadaY() {
        List<PalabraReconocida> todas = new ArrayList<>();
        todas.addAll(fila(100, "1", "73821063", "CALCINA", "AGUILAR", "ALAIN", "UBALDO", "L", "15"));
        todas.addAll(fila(140, "2", "75978654", "CALSIN", "SUCASCA", "SOLEDAD", "YOVANA", "D", "20"));

        var filas = ReconocedorActa.agrupar(todas, 1);

        assertThat(filas).hasSize(2);
        assertThat(filas.get(0).matricula()).isEqualTo("73821063");
        assertThat(filas.get(1).matricula()).isEqualTo("75978654");
    }

    @Test
    void noFallaConUnaFilaIncompleta() {
        List<PalabraReconocida> palabras = fila(100, "LIPA", "CONDOR", "MACLODIA");

        var filas = ReconocedorActa.agrupar(palabras, 3);

        assertThat(filas).hasSize(1);
        var detectada = filas.get(0);
        assertThat(detectada.ordenNro()).isNull();
        assertThat(detectada.matricula()).isNull();
        assertThat(detectada.apellidoPaterno()).isEqualTo("LIPA");
        assertThat(detectada.apellidoMaterno()).isEqualTo("CONDOR");
        assertThat(detectada.nombres()).isEqualTo("MACLODIA");
        assertThat(detectada.notasPorCurso()).hasSize(3);
        assertThat(detectada.notasPorCurso().get(0).situacionTexto()).isNull();
    }

    @Test
    void listaVaciaNoProduceFilas() {
        assertThat(ReconocedorActa.agrupar(List.of(), 7)).isEmpty();
    }
}
