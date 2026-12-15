package pe.edu.sigfa.trayectoria;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.nota.domain.RegistroAcademico;
import pe.edu.sigfa.nota.domain.SituacionAcademica;
import pe.edu.sigfa.nota.repository.SituacionAcademicaRepository;
import pe.edu.sigfa.nota.service.FilaRegistro;
import pe.edu.sigfa.nota.service.ItemNota;
import pe.edu.sigfa.nota.service.RegistroAcademicoService;
import pe.edu.sigfa.nota.service.ResultadoPromedio;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.service.CicloService;
import pe.edu.sigfa.programa.service.CursoService;
import pe.edu.sigfa.programa.service.PlanCursoService;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.service.ConvalidacionService;
import pe.edu.sigfa.trayectoria.service.ConvalidacionService.Equivalencia;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ConvalidacionServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-convalidacion-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private InstitucionService institucionService;
    @Autowired
    private ProgramaEstudioService programaEstudioService;
    @Autowired
    private PlanEstudioService planEstudioService;
    @Autowired
    private CicloService cicloService;
    @Autowired
    private CursoService cursoService;
    @Autowired
    private PlanCursoService planCursoService;
    @Autowired
    private PeriodoAcademicoService periodoAcademicoService;
    @Autowired
    private EstudianteService estudianteService;
    @Autowired
    private TrayectoriaService trayectoriaService;
    @Autowired
    private ConvalidacionService convalidacionService;
    @Autowired
    private RegistroAcademicoService registroAcademicoService;
    @Autowired
    private SituacionAcademicaRepository situacionRepository;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

    @Test
    void trasladoInternoConvalidaLosAprobadosDeIgualNombreConLaRdYCuentanEnElPromedio() {
        var credenciales = adminBootstrapResult.consumir().orElseThrow();
        authService.autenticar(credenciales.username(), credenciales.password());
        if (institucionService.obtenerPrincipal().isEmpty()) {
            institucionService.guardar("IESPP Juliaca", "JULI", null, null, null);
        }
        long n = System.nanoTime();

        // dos especialidades con un curso comun aprobado, otro comun desaprobado y uno propio de cada una
        ProgramaEstudio progA = programaEstudioService.crear("A" + n, "Especialidad A", null, 10);
        PlanEstudio planA = planEstudioService.crear(progA.getId(), "PA" + n, "Plan A", null, null);
        Ciclo cicloA = cicloService.crear(planA.getId(), 1, "Ciclo I", 1);
        ProgramaEstudio progB = programaEstudioService.crear("B" + n, "Especialidad B", null, 10);
        PlanEstudio planB = planEstudioService.crear(progB.getId(), "PB" + n, "Plan B", null, null);
        Ciclo cicloB = cicloService.crear(planB.getId(), 1, "Ciclo I", 1);
        var aDesarrollo = cursoService.crear("AD" + n, "Desarrollo Personal I", 3, null, null);
        var aDidactica = cursoService.crear("AX" + n, "Didáctica general", 3, null, null);
        var aPropio = cursoService.crear("AP" + n, "Curso propio A", 3, null, null);
        var bDesarrollo = cursoService.crear("BD" + n, "DESARROLLO PERSONAL I", 3, null, null);
        var bDidactica = cursoService.crear("BX" + n, "Didactica general", 3, null, null);
        var bPropio = cursoService.crear("BP" + n, "Curso propio B", 3, null, null);
        planCursoService.asignar(planA.getId(), cicloA.getId(), aDesarrollo.getId(), 1, true);
        planCursoService.asignar(planA.getId(), cicloA.getId(), aDidactica.getId(), 2, true);
        planCursoService.asignar(planA.getId(), cicloA.getId(), aPropio.getId(), 3, true);
        planCursoService.asignar(planB.getId(), cicloB.getId(), bDesarrollo.getId(), 1, true);
        planCursoService.asignar(planB.getId(), cicloB.getId(), bDidactica.getId(), 2, true);
        planCursoService.asignar(planB.getId(), cicloB.getId(), bPropio.getId(), 3, true);
        PeriodoAcademico periodo = periodoAcademicoService.crear("2040-" + n, 2040, "I", null, null);

        Estudiante estudiante = estudianteService.crear(null, null, "Rosa", "Quispe" + n, null, null, null, null, null, null);
        Trayectoria origen = trayectoriaService.iniciar(estudiante.getId(), progA.getId(), planA.getId(), null, null);
        SituacionAcademica aprobado = situacionRepository.findByCodigo("APROBADO").orElseThrow();
        SituacionAcademica desaprobado = situacionRepository.findByCodigo("DESAPROBADO").orElseThrow();
        List<FilaRegistro> filasA = registroAcademicoService.listarParaRegistro(origen.getId(), cicloA.getId(), periodo.getId());
        registroAcademicoService.guardarMasivo(origen.getId(), periodo.getId(), List.of(
                new ItemNota(planCursoDe(filasA, aDesarrollo.getId()), 16.0, aprobado.getId(), null),
                new ItemNota(planCursoDe(filasA, aDidactica.getId()), 8.0, desaprobado.getId(), null),
                new ItemNota(planCursoDe(filasA, aPropio.getId()), 14.0, aprobado.getId(), null)));

        // el traslado interno: la trayectoria nueva queda sin notas propias
        Trayectoria destino = trayectoriaService.cambiarPlan(estudiante.getId(), progB.getId(), planB.getId(), null, null);

        // solo el curso aprobado de igual nombre (sin importar mayusculas ni tildes) es convalidable
        List<Equivalencia> propuestas = convalidacionService.proponer(origen.getId(), destino.getId());
        assertThat(propuestas).hasSize(1);
        assertThat(propuestas.get(0).cursoDestino()).isEqualTo("DESARROLLO PERSONAL I");
        assertThat(propuestas.get(0).nota()).isEqualTo(16.0);

        List<Long> elegidos = List.of(propuestas.get(0).planCursoDestinoId());
        assertThatThrownBy(() -> convalidacionService.convalidar(origen.getId(), destino.getId(), "sin numero", elegidos))
                .isInstanceOf(ValidacionException.class);
        assertThatThrownBy(() -> convalidacionService.convalidar(origen.getId(), destino.getId(), "RD N° 123-2026", List.of()))
                .isInstanceOf(ValidacionException.class);

        assertThat(convalidacionService.convalidar(origen.getId(), destino.getId(), "rd 123-2026", elegidos)).isEqualTo(1);

        List<RegistroAcademico> notasDestino = registroAcademicoService.listarTodasDeTrayectoria(destino.getId());
        assertThat(notasDestino).hasSize(1);
        RegistroAcademico conv = notasDestino.get(0);
        assertThat(conv.getSituacion().getCodigo()).isEqualTo("CONVALIDADO");
        assertThat(conv.getNotaFinal()).isEqualTo(16.0);
        assertThat(conv.getObservacion()).isEqualTo("RD N° 123-2026");
        assertThat(conv.getPeriodo().getId()).isEqualTo(periodo.getId());

        // la convalidada cuenta en el promedio ponderado del ciclo
        ResultadoPromedio promedio = registroAcademicoService.calcularPromedioCiclo(destino.getId(), cicloB.getId());
        assertThat(promedio.promedio()).isEqualTo(16.0);
        assertThat(promedio.totalCreditos()).isEqualTo(3);

        // no se vuelve a convalidar lo que ya tiene nota ni se pisa
        assertThat(convalidacionService.proponer(origen.getId(), destino.getId())).isEmpty();
        assertThatThrownBy(() -> convalidacionService.convalidar(origen.getId(), destino.getId(), "RD N° 124-2026", elegidos))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void laRdSeNormalizaYSeValida() {
        assertThat(ConvalidacionService.normalizarRd("RD N°00123-2026")).isEqualTo("RD N° 00123-2026");
        assertThat(ConvalidacionService.normalizarRd(" rd n° 123 - 2026 ")).isEqualTo("RD N° 123-2026");
        assertThat(ConvalidacionService.normalizarRd("R.D. 014262-2023")).isEqualTo("RD N° 014262-2023");
        assertThatThrownBy(() -> ConvalidacionService.normalizarRd("123-2026")).isInstanceOf(ValidacionException.class);
        assertThatThrownBy(() -> ConvalidacionService.normalizarRd("RD N° 123")).isInstanceOf(ValidacionException.class);
        assertThatThrownBy(() -> ConvalidacionService.normalizarRd("")).isInstanceOf(ValidacionException.class);
    }

    private static Long planCursoDe(List<FilaRegistro> filas, Long cursoId) {
        return filas.stream().filter(f -> f.planCurso().getCurso().getId().equals(cursoId)).findFirst().orElseThrow()
                .planCurso().getId();
    }
}
