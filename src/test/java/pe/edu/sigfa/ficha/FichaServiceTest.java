package pe.edu.sigfa.ficha;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import net.sf.jasperreports.engine.JasperPrint;

import pe.edu.sigfa.common.exception.AccesoDenegadoException;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.ficha.domain.EstadoFicha;
import pe.edu.sigfa.ficha.domain.FichaGenerada;
import pe.edu.sigfa.ficha.service.DatosFicha;
import pe.edu.sigfa.ficha.service.FichaConfirmada;
import pe.edu.sigfa.ficha.service.FichaService;
import pe.edu.sigfa.ficha.service.FilaFichaCiclo;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.nota.repository.SituacionAcademicaRepository;
import pe.edu.sigfa.nota.service.ItemNota;
import pe.edu.sigfa.nota.service.RegistroAcademicoService;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.Curso;
import pe.edu.sigfa.programa.domain.PlanCurso;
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
class FichaServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-ficha-test-home-");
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
    private FichaService fichaService;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;
    @Autowired
    private pe.edu.sigfa.usuario.service.UsuarioService usuarioService;

    private static AdminBootstrapResult.Credenciales credencialesAdmin;

    private Trayectoria trayectoria;
    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;
    private Ciclo ciclo1;
    private Ciclo ciclo2;
    private Curso cursoRepetido;
    private Curso cursoSinRegistro;
    private Curso cursoCiclo2;
    private Long aprobadoId;
    private Long desaprobadoId;

    @BeforeEach
    void prepararDatosBase() {
        if (credencialesAdmin == null) {
            credencialesAdmin = adminBootstrapResult.consumir()
                    .orElseThrow(() -> new IllegalStateException("El admin inicial no se genero"));
        }
        authService.cerrarSesion();
        authService.autenticar(credencialesAdmin.username(), credencialesAdmin.password());

        if (institucionService.obtenerPrincipal().isEmpty()) {
            institucionService.guardar("IESPP Juliaca", "JULI", "Av. Principal 123", null, null);
        }

        ProgramaEstudio programa = programaEstudioService.crear("FIC" + System.nanoTime(), "Comunicacion", null, 10);
        PlanEstudio plan = planEstudioService.crear(programa.getId(), "PF" + System.nanoTime(), "Plan ficha", null, null);
        ciclo1 = cicloService.crear(plan.getId(), 1, "Primer ciclo", 1);
        ciclo2 = cicloService.crear(plan.getId(), 2, "Segundo ciclo", 2);

        cursoRepetido = cursoService.crear("REP" + System.nanoTime(), "Curso con recuperacion", 4, null, null);
        cursoSinRegistro = cursoService.crear("SIN" + System.nanoTime(), "Curso sin nota", 3, null, null);
        cursoCiclo2 = cursoService.crear("C2C" + System.nanoTime(), "Curso ciclo dos", 5, null, null);

        planCursoService.asignar(plan.getId(), ciclo1.getId(), cursoRepetido.getId(), 1, true);
        planCursoService.asignar(plan.getId(), ciclo1.getId(), cursoSinRegistro.getId(), 2, true);
        planCursoService.asignar(plan.getId(), ciclo2.getId(), cursoCiclo2.getId(), 1, true);

        PeriodoAcademico periodoViejo = periodoAcademicoService.crear("FICV" + System.nanoTime(), 2025, "II", null, null);
        PeriodoAcademico periodoNuevo = periodoAcademicoService.crear("FICN" + System.nanoTime(), 2026, "I", null, null);

        Estudiante estudiante = estudianteService.crear("EST" + System.nanoTime(), null, "Maria", "Condori" + System.nanoTime(),
                null, null, null, null, null, null);
        trayectoria = trayectoriaService.iniciar(estudiante.getId(), programa.getId(), plan.getId(), null, null);

        aprobadoId = idSituacion("APROBADO");
        desaprobadoId = idSituacion("DESAPROBADO");

        // Curso desaprobado en el periodo viejo, luego recuperado (aprobado) en el nuevo:
        // la ficha debe mostrar solo la nota de la recuperacion.
        Long planCursoRepetidoId = planCursoIdDe(ciclo1, cursoRepetido);
        registroAcademicoService.guardarMasivo(trayectoria.getId(), periodoViejo.getId(),
                List.of(new ItemNota(planCursoRepetidoId, 8.0, desaprobadoId, "primer intento")));
        registroAcademicoService.guardarMasivo(trayectoria.getId(), periodoNuevo.getId(),
                List.of(new ItemNota(planCursoRepetidoId, 16.0, aprobadoId, "recuperacion")));

        // Curso del segundo ciclo, con nota normal.
        Long planCursoCiclo2Id = planCursoIdDe(ciclo2, cursoCiclo2);
        registroAcademicoService.guardarMasivo(trayectoria.getId(), periodoNuevo.getId(),
                List.of(new ItemNota(planCursoCiclo2Id, 18.0, aprobadoId, null)));

        // cursoSinRegistro deliberadamente sin ninguna nota.
    }

    private Long idSituacion(String codigo) {
        return situacionAcademicaRepository.findAll().stream()
                .filter(s -> s.getCodigo().equals(codigo)).findFirst().orElseThrow().getId();
    }

    private Long planCursoIdDe(Ciclo ciclo, Curso curso) {
        List<PlanCurso> planCursos = registroAcademicoService.listarVigentesPorCiclo(trayectoria.getId(), ciclo.getId())
                .stream().map(f -> f.planCurso()).toList();
        return planCursos.stream()
                .filter(pc -> pc.getCurso().getId().equals(curso.getId()))
                .findFirst().orElseThrow().getId();
    }

    @Test
    void construirDatosAgrupaPorCicloEnOrden() {
        DatosFicha datos = fichaService.construirDatos(trayectoria.getId());

        assertThat(datos.ciclos()).hasSize(2);
        assertThat(datos.ciclos().get(0).numero()).isEqualTo(1);
        assertThat(datos.ciclos().get(1).numero()).isEqualTo(2);
        assertThat(datos.estudianteNombreCompleto()).contains("Condori");
    }

    @Test
    void cursoSinNotaApareceSinNota() {
        DatosFicha datos = fichaService.construirDatos(trayectoria.getId());

        FilaFichaCiclo filaSinRegistro = datos.ciclos().get(0).filas().stream()
                .filter(f -> f.getCursoCodigo().equals(cursoSinRegistro.getCodigo()))
                .findFirst().orElseThrow();

        assertThat(filaSinRegistro.getNotaFinal()).isNull();
    }

    @Test
    void cursoConRecuperacionMuestraSoloLaNotaMasReciente() {
        DatosFicha datos = fichaService.construirDatos(trayectoria.getId());

        List<FilaFichaCiclo> filasCursoRepetido = datos.ciclos().get(0).filas().stream()
                .filter(f -> f.getCursoCodigo().equals(cursoRepetido.getCodigo()))
                .toList();

        assertThat(filasCursoRepetido).hasSize(1);
        assertThat(filasCursoRepetido.get(0).getNotaFinal()).isEqualTo(16.0);
        assertThat(filasCursoRepetido.get(0).getObservacion()).isEqualTo("recuperacion");
    }

    @Test
    void laFechaDeCadaFilaEsLaDeFinDePeriodoNoLaDeHoy() {
        PeriodoAcademico periodoConFechas = periodoAcademicoService.crear("FICF" + System.nanoTime(), 2026, "I",
                LocalDate.of(2026, 3, 1), LocalDate.of(2026, 7, 15));
        Long planCursoCiclo2Id = planCursoIdDe(ciclo2, cursoCiclo2);
        registroAcademicoService.guardarMasivo(trayectoria.getId(), periodoConFechas.getId(),
                List.of(new ItemNota(planCursoCiclo2Id, 14.0, aprobadoId, null)));

        DatosFicha datos = fichaService.construirDatos(trayectoria.getId());
        FilaFichaCiclo fila = datos.ciclos().get(1).filas().get(0);

        assertThat(fila.getFechaRegistro()).isEqualTo("15/07/2026");
    }

    @Test
    void siLaFilaTieneObservacionNoMuestraFecha() {
        PeriodoAcademico periodoConFechas = periodoAcademicoService.crear("FICO" + System.nanoTime(), 2026, "I",
                LocalDate.of(2026, 3, 1), LocalDate.of(2026, 7, 15));
        Long planCursoCiclo2Id = planCursoIdDe(ciclo2, cursoCiclo2);
        registroAcademicoService.guardarMasivo(trayectoria.getId(), periodoConFechas.getId(),
                List.of(new ItemNota(planCursoCiclo2Id, 14.0, aprobadoId, "nota del docente")));

        DatosFicha datos = fichaService.construirDatos(trayectoria.getId());
        FilaFichaCiclo fila = datos.ciclos().get(1).filas().get(0);

        assertThat(fila.getObservacion()).isEqualTo("nota del docente");
        assertThat(fila.getFechaRegistro()).isNull();
    }

    @Test
    void promedioDelPrimerCicloExcluyeElCursoSinRegistro() {
        DatosFicha datos = fichaService.construirDatos(trayectoria.getId());

        var promedioCiclo1 = datos.ciclos().get(0).promedio();

        // Solo cursoRepetido (4 creditos, nota vigente 16) cuenta; cursoSinRegistro no tiene nota.
        assertThat(promedioCiclo1.totalCreditos()).isEqualTo(cursoRepetido.getCreditos());
        assertThat(promedioCiclo1.promedio()).isEqualTo(16.0);
    }

    @Test
    void elPieDelCicloTrae_laSumaDePuntajeYSusCreditos() {
        DatosFicha datos = fichaService.construirDatos(trayectoria.getId());

        FilaFichaCiclo fila = datos.ciclos().get(0).filas().get(0);

        // Solo cursoRepetido cuenta: 4 creditos x nota 16 = 64 de puntaje.
        assertThat(fila.getTotalCreditosCiclo()).isEqualTo(cursoRepetido.getCreditos());
        assertThat(fila.getSumaPonderadaCiclo()).isEqualTo(16.0 * cursoRepetido.getCreditos());
    }

    @Test
    void laFichaImpresaUsaLaFechaDeHoyYLosRotulosNuevos() {
        String texto = textoDe(fichaService.previsualizar(trayectoria.getId()));

        assertThat(texto).contains("Fecha de emision: "
                + LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        assertThat(texto).contains("Puntaje", "Secretario Académico", "Director General");
        assertThat(texto).doesNotContain("Situacion", "Ponderado\n", "Firma del responsable", "Sello");
        assertThat(texto).doesNotContain(cursoRepetido.getCodigo() + " - ");
    }

    private static String textoDe(JasperPrint print) {
        StringBuilder texto = new StringBuilder();
        for (var pagina : print.getPages()) {
            for (var elemento : pagina.getElements()) {
                if (elemento instanceof net.sf.jasperreports.engine.JRPrintText t) {
                    texto.append(t.getFullText()).append('\n');
                }
            }
        }
        return texto.toString();
    }

    @Test
    void previsualizarNoDejaRastroNiConsumeCorrelativo() {
        JasperPrint print = fichaService.previsualizar(trayectoria.getId());

        assertThat(print).isNotNull();
        assertThat(print.getPages()).isNotEmpty();
        assertThat(fichaService.listarPorTrayectoria(trayectoria.getId())).isEmpty();

        // Repetible: dos previsualizaciones seguidas no dejan ningun registro.
        fichaService.previsualizar(trayectoria.getId());
        assertThat(fichaService.listarPorTrayectoria(trayectoria.getId())).isEmpty();
    }

    @Test
    void laFichaSaleAunqueElLogoGuardadoNoExistaEnEstaPC() {
        // la base puede venir de otra PC (otro usuario de Windows): la ruta del logo no existe aqui
        String original = jdbcTemplate.queryForObject("SELECT logo_path FROM instituciones LIMIT 1", String.class);
        jdbcTemplate.update("UPDATE instituciones SET logo_path = ?", "Z:\\otra-pc\\logo.png");
        try {
            assertThat(fichaService.previsualizar(trayectoria.getId()).getPages()).isNotEmpty();
            assertThat(fichaService.confirmarYGuardar(trayectoria.getId()).registro().getCorrelativo()).isNotBlank();
        } finally {
            jdbcTemplate.update("UPDATE instituciones SET logo_path = ?", original);
        }
    }

    @Test
    void confirmarYGuardarProduceUnPdfValidoYUnaFilaDeHistorial() throws IOException {
        FichaConfirmada confirmada = fichaService.confirmarYGuardar(trayectoria.getId());
        FichaGenerada registro = confirmada.registro();

        assertThat(registro.getId()).isNotNull();
        assertThat(registro.getEstado()).isEqualTo(EstadoFicha.GENERADA);
        assertThat(registro.getCorrelativo()).isNotBlank();
        assertThat(registro.getAnio()).isEqualTo(LocalDate.now().getYear());

        Path archivo = Path.of(registro.getArchivoPath());
        assertThat(Files.exists(archivo)).isTrue();
        assertThat(Files.size(archivo)).isGreaterThan(0);
        byte[] contenido = Files.readAllBytes(archivo);
        String firma = new String(contenido, 0, 4, StandardCharsets.US_ASCII);
        assertThat(firma).isEqualTo("%PDF");

        assertThat(confirmada.print()).isNotNull();
        assertThat(confirmada.print().getPages()).isNotEmpty();

        List<FichaGenerada> historial = fichaService.listarPorTrayectoria(trayectoria.getId());
        assertThat(historial).hasSize(1);
        assertThat(historial.get(0).getId()).isEqualTo(registro.getId());
    }

    @Test
    void correlativoEsSecuencialDentroDelMismoAnio() {
        FichaGenerada primera = fichaService.confirmarYGuardar(trayectoria.getId()).registro();
        FichaGenerada segunda = fichaService.confirmarYGuardar(trayectoria.getId()).registro();

        assertThat(segunda.getNumeroSecuencial()).isEqualTo(primera.getNumeroSecuencial() + 1);
        assertThat(segunda.getAnio()).isEqualTo(primera.getAnio());
        assertThat(segunda.getCorrelativo()).isNotEqualTo(primera.getCorrelativo());
    }

    @Test
    void anularCambiaEstadoYRegistraElMotivo() {
        FichaGenerada registro = fichaService.confirmarYGuardar(trayectoria.getId()).registro();

        FichaGenerada anulada = fichaService.anular(registro.getId(), "Duplicada por error");

        assertThat(anulada.getEstado()).isEqualTo(EstadoFicha.ANULADA);
        assertThat(anulada.getObservacion()).isEqualTo("Duplicada por error");
    }

    @Test
    void anularRequiereRolAdmin() {
        FichaGenerada registro = fichaService.confirmarYGuardar(trayectoria.getId()).registro();

        String usernameOperador = "operador" + System.nanoTime();
        usuarioService.crear(usernameOperador, "clave1234", "Operador de prueba", RolUsuario.OPERADOR);
        authService.cerrarSesion();
        authService.autenticar(usernameOperador, "clave1234");

        assertThatThrownBy(() -> fichaService.anular(registro.getId(), "intento no autorizado"))
                .isInstanceOf(AccesoDenegadoException.class);
    }
}
