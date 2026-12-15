package pe.edu.sigfa.ocr.service;

import java.util.List;

import org.junit.jupiter.api.Test;

import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.Curso;
import pe.edu.sigfa.programa.domain.PlanCurso;
import pe.edu.sigfa.programa.domain.PlanEstudio;

import static org.assertj.core.api.Assertions.assertThat;

class ReconocedorFilasNotasTest {

    private static final Long SITUACION_APROBADO = 7L;

    private List<PlanCurso> planDeEjemplo() {
        PlanEstudio plan = new PlanEstudio(null, "PLAN-1", "Plan de prueba", null, null);
        Ciclo ciclo = new Ciclo(plan, 1, "I", 1);
        Curso matematica = new Curso("MAT-101", "Matematica Basica", 4, 4, "OBLIGATORIO");
        Curso comunicacion = new Curso("COM-101", "Comunicacion", 3, 3, "OBLIGATORIO");
        return List.of(
                new PlanCurso(plan, ciclo, matematica, 1, true),
                new PlanCurso(plan, ciclo, comunicacion, 2, true));
    }

    @Test
    void reconoceFilasConCursoYNotaAlFinalDeLaLinea() {
        String texto = """
                Matematica Basica 15
                Comunicacion 17.5
                """;

        var resultado = ReconocedorFilasNotas.reconocer(texto, planDeEjemplo(), SITUACION_APROBADO);

        assertThat(resultado.items()).hasSize(2);
        assertThat(resultado.advertencias()).isEmpty();
        assertThat(resultado.items().get(0).item().notaFinal()).isEqualTo(15.0);
        assertThat(resultado.items().get(0).item().situacionId()).isEqualTo(SITUACION_APROBADO);
        assertThat(resultado.items().get(1).item().notaFinal()).isEqualTo(17.5);
    }

    @Test
    void emparejaPorCodigoDeCursoIgnorandoMayusculasYTildes() {
        String texto = "mat-101: 12";

        var resultado = ReconocedorFilasNotas.reconocer(texto, planDeEjemplo(), SITUACION_APROBADO);

        assertThat(resultado.items()).hasSize(1);
        assertThat(resultado.items().get(0).curso()).contains("Matematica Basica");
    }

    @Test
    void reportaAdvertenciaCuandoNoHayNotaValida() {
        String texto = "Matematica Basica sin nota";

        var resultado = ReconocedorFilasNotas.reconocer(texto, planDeEjemplo(), SITUACION_APROBADO);

        assertThat(resultado.items()).isEmpty();
        assertThat(resultado.advertencias()).hasSize(1);
        assertThat(resultado.advertencias().get(0)).contains("no se encontro una nota");
    }

    @Test
    void reportaAdvertenciaCuandoLaNotaEstaFueraDeRango() {
        String texto = "Matematica Basica 25";

        var resultado = ReconocedorFilasNotas.reconocer(texto, planDeEjemplo(), SITUACION_APROBADO);

        assertThat(resultado.items()).isEmpty();
        assertThat(resultado.advertencias().get(0)).contains("fuera del rango");
    }

    @Test
    void reportaAdvertenciaCuandoNoIdentificaNingunCurso() {
        String texto = "Curso Inexistente 10";

        var resultado = ReconocedorFilasNotas.reconocer(texto, planDeEjemplo(), SITUACION_APROBADO);

        assertThat(resultado.items()).isEmpty();
        assertThat(resultado.advertencias().get(0)).contains("no se identifico ningun curso");
    }

    @Test
    void ignoraLineasVacias() {
        String texto = "\n\n   \nMatematica Basica 14\n\n";

        var resultado = ReconocedorFilasNotas.reconocer(texto, planDeEjemplo(), SITUACION_APROBADO);

        assertThat(resultado.items()).hasSize(1);
    }
}
