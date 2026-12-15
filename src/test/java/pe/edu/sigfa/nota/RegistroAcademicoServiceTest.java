package pe.edu.sigfa.nota;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.nota.domain.SituacionAcademica;
import pe.edu.sigfa.nota.repository.SituacionAcademicaRepository;
import pe.edu.sigfa.nota.service.FilaRegistro;
import pe.edu.sigfa.nota.service.ItemNota;
import pe.edu.sigfa.nota.service.RegistroAcademicoService;
import pe.edu.sigfa.nota.service.ResultadoPromedio;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.Curso;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.service.CicloService;
import pe.edu.sigfa.programa.service.CursoService;
import pe.edu.sigfa.programa.service.PlanCursoService;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class RegistroAcademicoServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-nota-test-home-");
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
    private RegistroAcademicoService registroAcademicoService;
    @Autowired
    private SituacionAcademicaRepository situacionAcademicaRepository;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static AdminBootstrapResult.Credenciales credencialesAdmin;

    private Ciclo ciclo;
    private Curso curso1;
    private Curso curso2;
    private Trayectoria trayectoria;
    private PeriodoAcademico periodo;
    private SituacionAcademica aprobado;
    private SituacionAcademica retirado;

    @BeforeEach
    void prepararDatosBase() {
        if (credencialesAdmin == null) {
            credencialesAdmin = adminBootstrapResult.consumir()
                    .orElseThrow(() -> new IllegalStateException("El admin inicial no se genero"));
        }
        authService.cerrarSesion();
        authService.autenticar(credencialesAdmin.username(), credencialesAdmin.password());

        if (institucionService.obtenerPrincipal().isEmpty()) {
            institucionService.guardar("IESPP Juliaca", "JULI", null, null, null);
        }

        ProgramaEstudio programa = programaEstudioService.crear("COM" + System.nanoTime(), "Comunicacion", null, 10);
        PlanEstudio plan = planEstudioService.crear(programa.getId(), "P" + System.nanoTime(), "Plan", null, null);
        ciclo = cicloService.crear(plan.getId(), 1, "Primer ciclo", 1);
        curso1 = cursoService.crear("MAT" + System.nanoTime(), "Matematica", 4, null, null);
        curso2 = cursoService.crear("COM" + System.nanoTime(), "Comunicacion", 3, null, null);
        planCursoService.asignar(plan.getId(), ciclo.getId(), curso1.getId(), 1, true);
        planCursoService.asignar(plan.getId(), ciclo.getId(), curso2.getId(), 2, true);

        periodo = periodoAcademicoService.crear("PER" + System.nanoTime(), 2026, "I", null, null);

        Estudiante estudiante = estudianteService.crear(null, null, "Juan", "Perez" + System.nanoTime(),
                null, null, null, null, null, null);
        trayectoria = trayectoriaService.iniciar(estudiante.getId(), programa.getId(), plan.getId(), null, null);

        aprobado = situacionAcademicaRepository.findAll().stream()
                .filter(s -> s.getCodigo().equals("APROBADO")).findFirst().orElseThrow();
        retirado = situacionAcademicaRepository.findAll().stream()
                .filter(s -> s.getCodigo().equals("RETIRADO")).findFirst().orElseThrow();
    }

    @Test
    void listarParaRegistroDevuelveFilasSinRegistroCuandoNoHayNotas() {
        List<FilaRegistro> filas = registroAcademicoService.listarParaRegistro(
                trayectoria.getId(), ciclo.getId(), periodo.getId());

        assertThat(filas).hasSize(2);
        assertThat(filas).allSatisfy(f -> assertThat(f.registro()).isNull());
    }

    @Test
    void guardarMasivoSoloCreaFilasConSituacionElegida() {
        registroAcademicoService.guardarMasivo(trayectoria.getId(), periodo.getId(), List.of(
                new ItemNota(planCursoIdDe(curso1), 15.0, aprobado.getId(), null),
                new ItemNota(planCursoIdDe(curso2), null, null, null)));

        List<FilaRegistro> filas = registroAcademicoService.listarParaRegistro(
                trayectoria.getId(), ciclo.getId(), periodo.getId());

        assertThat(filas).filteredOn(f -> f.planCurso().getCurso().getId().equals(curso1.getId()))
                .allSatisfy(f -> assertThat(f.registro()).isNotNull());
        assertThat(filas).filteredOn(f -> f.planCurso().getCurso().getId().equals(curso2.getId()))
                .allSatisfy(f -> assertThat(f.registro()).isNull());
    }

    @Test
    void notaFueraDeRangoFalla() {
        Long planCursoId = planCursoIdDe(curso1);

        assertThatThrownBy(() -> registroAcademicoService.guardarMasivo(trayectoria.getId(), periodo.getId(),
                List.of(new ItemNota(planCursoId, 21.0, aprobado.getId(), null))))
                .isInstanceOf(ValidacionException.class);
    }

    @Test
    void editarUnaNotaYaGuardadaQuedaAuditadaConValorAnteriorYNuevo() {
        Long planCursoId = planCursoIdDe(curso1);
        registroAcademicoService.guardarMasivo(trayectoria.getId(), periodo.getId(),
                List.of(new ItemNota(planCursoId, 12.0, aprobado.getId(), null)));

        registroAcademicoService.guardarMasivo(trayectoria.getId(), periodo.getId(),
                List.of(new ItemNota(planCursoId, 17.0, aprobado.getId(), "correccion")));

        Integer countEditar = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auditoria WHERE accion = 'EDITAR_NOTA' AND detalle LIKE '%nota_anterior=12.0%nota_nueva=17.0%'",
                Integer.class);
        assertThat(countEditar).isEqualTo(1);
    }

    @Test
    void calcularPromedioExcluyeSituacionesQueNoCuentan() {
        registroAcademicoService.guardarMasivo(trayectoria.getId(), periodo.getId(), List.of(
                new ItemNota(planCursoIdDe(curso1), 16.0, aprobado.getId(), null),
                new ItemNota(planCursoIdDe(curso2), 18.0, retirado.getId(), null)));

        ResultadoPromedio resultado = registroAcademicoService.calcularPromedio(
                trayectoria.getId(), ciclo.getId(), periodo.getId());

        // Solo curso1 (4 creditos, nota 16) cuenta; curso2 es RETIRADO (cuenta_para_promedio=0).
        assertThat(resultado.totalCreditos()).isEqualTo(curso1.getCreditos());
        assertThat(resultado.promedio()).isEqualTo(16.0);
    }

    @Test
    void guardarNotaDeUnPlanCursoDeOtroPlanFalla() {
        ProgramaEstudio otroPrograma = programaEstudioService.crear("OTR" + System.nanoTime(), "Otro programa", null, 6);
        PlanEstudio otroPlan = planEstudioService.crear(otroPrograma.getId(), "OP" + System.nanoTime(), "Otro plan", null, null);
        Ciclo otroCiclo = cicloService.crear(otroPlan.getId(), 1, "Ciclo otro plan", 1);
        Curso otroCurso = cursoService.crear("OTC" + System.nanoTime(), "Curso de otro plan", 3, null, null);
        var otraAsignacion = planCursoService.asignar(otroPlan.getId(), otroCiclo.getId(), otroCurso.getId(), 1, true);

        assertThatThrownBy(() -> registroAcademicoService.guardarMasivo(trayectoria.getId(), periodo.getId(),
                List.of(new ItemNota(otraAsignacion.getId(), 15.0, aprobado.getId(), null))))
                .isInstanceOf(ValidacionException.class);
    }

    private Long planCursoIdDe(Curso curso) {
        return registroAcademicoService.listarParaRegistro(trayectoria.getId(), ciclo.getId(), periodo.getId())
                .stream()
                .filter(f -> f.planCurso().getCurso().getId().equals(curso.getId()))
                .findFirst()
                .orElseThrow()
                .planCurso()
                .getId();
    }

    @Autowired
    private pe.edu.sigfa.nota.service.ClaveEdicionNotasService claveEdicionService;

    @Test
    void editarUnaNotaYaRegistradaExigeLaClaveDeEdicionPeroAgregarNuevasNo() {
        // notas nuevas: no piden clave (ni siquiera hace falta que este definida)
        List<ItemNota> nuevas = List.of(new ItemNota(planCursoIdDe(curso1), 15.0, aprobado.getId(), null, true));
        assertThat(registroAcademicoService.contarEdiciones(trayectoria.getId(), periodo.getId(), nuevas)).isZero();
        registroAcademicoService.guardarMasivoVerificado(trayectoria.getId(), periodo.getId(), nuevas, null);
        assertThat(registroAcademicoService.contarEdiciones(trayectoria.getId(), periodo.getId(), nuevas)).isZero();

        List<ItemNota> cambio = List.of(new ItemNota(planCursoIdDe(curso1), 18.0, aprobado.getId(), null, true),
                new ItemNota(planCursoIdDe(curso2), 12.0, aprobado.getId(), null, true));
        assertThat(registroAcademicoService.contarEdiciones(trayectoria.getId(), periodo.getId(), cambio)).isEqualTo(1);

        // sin clave definida no se puede editar
        assertThat(claveEdicionService.estaDefinida()).isFalse();
        assertThatThrownBy(() -> registroAcademicoService.guardarMasivoVerificado(
                trayectoria.getId(), periodo.getId(), cambio, credencialesAdmin.password()))
                .isInstanceOf(ValidacionException.class).hasMessageContaining("aun no esta definida");

        // definirla: exige la contrasena de acceso, 8+ caracteres, confirmacion y que sea distinta de la de acceso
        assertThatThrownBy(() -> claveEdicionService.definir("claveEdit12345", "claveEdit12345", "no-es-la-de-acceso"))
                .hasMessageContaining("acceso");
        assertThatThrownBy(() -> claveEdicionService.definir("corta", "corta", credencialesAdmin.password()))
                .hasMessageContaining("al menos");
        assertThatThrownBy(() -> claveEdicionService.definir("claveEdit12345", "otra-distinta", credencialesAdmin.password()))
                .hasMessageContaining("no coinciden");
        assertThatThrownBy(() -> claveEdicionService.definir(credencialesAdmin.password(), credencialesAdmin.password(),
                credencialesAdmin.password())).hasMessageContaining("distinta");
        claveEdicionService.definir("claveEdit12345", "claveEdit12345", credencialesAdmin.password());
        assertThat(claveEdicionService.estaDefinida()).isTrue();

        // la contrasena de acceso NO sirve como clave de edicion; sin clave o con una incorrecta no se guarda nada
        for (String mala : new String[] {null, "equivocada", credencialesAdmin.password()}) {
            assertThatThrownBy(() -> registroAcademicoService.guardarMasivoVerificado(
                    trayectoria.getId(), periodo.getId(), cambio, mala)).isInstanceOf(ValidacionException.class);
        }
        assertThat(registroAcademicoService.listarParaRegistro(trayectoria.getId(), ciclo.getId(), periodo.getId()).get(0)
                .registro().getNotaFinal()).isEqualTo(15.0);
        assertThat(jdbcTemplate.queryForObject("select count(*) from auditoria where accion='CLAVE_INCORRECTA'", Integer.class))
                .isGreaterThanOrEqualTo(3);

        // con la clave de edicion correcta se edita lo existente y se agrega lo nuevo
        registroAcademicoService.guardarMasivoVerificado(trayectoria.getId(), periodo.getId(), cambio, "claveEdit12345");
        List<FilaRegistro> filas = registroAcademicoService.listarParaRegistro(trayectoria.getId(), ciclo.getId(), periodo.getId());
        assertThat(filas.get(0).registro().getNotaFinal()).isEqualTo(18.0);
        assertThat(filas.get(1).registro().getNotaFinal()).isEqualTo(12.0);
    }
}
