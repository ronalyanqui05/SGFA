package pe.edu.sigfa.carga;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.backup.service.BackupService;
import pe.edu.sigfa.dashboard.service.DashboardService;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.ficha.service.FichaService;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.nota.repository.SituacionAcademicaRepository;
import pe.edu.sigfa.nota.service.FilaRegistro;
import pe.edu.sigfa.nota.service.ItemNota;
import pe.edu.sigfa.nota.service.RegistroAcademicoService;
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
import pe.edu.sigfa.reporte.service.ExportadorExcel;
import pe.edu.sigfa.reporte.service.ExportadorPdf;
import pe.edu.sigfa.reporte.service.ReporteService;
import pe.edu.sigfa.reporte.service.ReporteService.AmbitoMerito;
import pe.edu.sigfa.reporte.service.TablaReporte;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prueba de carga: una institucion mediana (ESTUDIANTES x CICLOS x CURSOS_POR_CICLO notas).
 * Solo corre con {@code -Dsigfa.stress=true}; imprime los tiempos de cada operacion.
 */
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@EnabledIfSystemProperty(named = "sigfa.stress", matches = "true")
class CargaMasivaStressTest {

    static final int ESTUDIANTES = Integer.getInteger("sigfa.stress.estudiantes", 1500);
    static final int CICLOS = 10;
    static final int CURSOS_POR_CICLO = 6;

    @BeforeAll
    static void home() throws IOException {
        System.setProperty("sigfa.home-dir", Files.createTempDirectory("sigfa-stress-home-").toString());
    }

    @Autowired InstitucionService institucionService;
    @Autowired ProgramaEstudioService programaService;
    @Autowired PlanEstudioService planService;
    @Autowired CicloService cicloService;
    @Autowired CursoService cursoService;
    @Autowired PlanCursoService planCursoService;
    @Autowired PeriodoAcademicoService periodoService;
    @Autowired EstudianteService estudianteService;
    @Autowired TrayectoriaService trayectoriaService;
    @Autowired RegistroAcademicoService registroService;
    @Autowired SituacionAcademicaRepository situacionRepo;
    @Autowired FichaService fichaService;
    @Autowired ReporteService reporteService;
    @Autowired DashboardService dashboardService;
    @Autowired BackupService backupService;
    @Autowired ExportadorPdf exportadorPdf;
    @Autowired ExportadorExcel exportadorExcel;
    @Autowired AuthService authService;
    @Autowired AdminBootstrapResult adminBootstrapResult;

    static long t0;

    static void marca(String etiqueta) {
        long t = System.nanoTime();
        System.out.printf("STRESS | %-60s | %6d ms%n", etiqueta, (t - t0) / 1_000_000);
        t0 = System.nanoTime();
    }

    @Test
    void institucionMedianaBajoCarga() throws Exception {
        var cred = adminBootstrapResult.consumir().orElseThrow();
        authService.autenticar(cred.username(), cred.password());
        institucionService.guardar("IESPP Carga", "CARGA", "Av. Test 1", null, null);

        t0 = System.nanoTime();
        ProgramaEstudio programa = programaService.crear("STR", "Programa estres", null, 10);
        PlanEstudio plan = planService.crear(programa.getId(), "PSTR", "Plan estres", null, null);
        List<Ciclo> ciclos = new ArrayList<>();
        for (int c = 1; c <= CICLOS; c++) {
            Ciclo ciclo = cicloService.crear(plan.getId(), c, "Ciclo " + c, c);
            ciclos.add(ciclo);
            for (int k = 1; k <= CURSOS_POR_CICLO; k++) {
                Curso curso = cursoService.crear("C" + c + "-" + k, "Curso " + c + "." + k, 3, null, null);
                planCursoService.asignar(plan.getId(), ciclo.getId(), curso.getId(), k, true);
            }
        }
        PeriodoAcademico periodo = periodoService.crear("STR-P", 2026, "I", null, null);
        marca("estructura (1 plan, " + CICLOS + " ciclos, " + CICLOS * CURSOS_POR_CICLO + " cursos)");

        Long aprobado = situacionRepo.findAll().stream().filter(s -> s.getCodigo().equals("APROBADO")).findFirst().orElseThrow().getId();
        Long desaprobado = situacionRepo.findAll().stream().filter(s -> s.getCodigo().equals("DESAPROBADO")).findFirst().orElseThrow().getId();

        List<Trayectoria> trayectorias = new ArrayList<>();
        for (int i = 0; i < ESTUDIANTES; i++) {
            Estudiante e = estudianteService.crear("E%05d".formatted(i), "%08d".formatted(i), "Nombre" + i, "Apellido" + i,
                    "Materno" + i, null, null, null, null, null);
            trayectorias.add(trayectoriaService.iniciar(e.getId(), programa.getId(), plan.getId(), null, null));
        }
        marca("alta de " + ESTUDIANTES + " estudiantes + trayectorias");

        int notas = 0;
        long nsListar = 0;
        long nsGuardar = 0;
        for (Trayectoria t : trayectorias) {
            for (Ciclo ciclo : ciclos) {
                long a = System.nanoTime();
                List<FilaRegistro> filas = registroService.listarParaRegistro(t.getId(), ciclo.getId(), periodo.getId());
                nsListar += System.nanoTime() - a;
                List<ItemNota> items = new ArrayList<>();
                for (FilaRegistro f : filas) {
                    double nota = 5 + (notas * 7 % 16);
                    items.add(new ItemNota(f.planCurso().getId(), nota, nota >= 11 ? aprobado : desaprobado, null));
                    notas++;
                }
                long b = System.nanoTime();
                registroService.guardarMasivo(t.getId(), periodo.getId(), items);
                nsGuardar += System.nanoTime() - b;
            }
        }
        System.out.printf("STRESS | desglose: listar=%d ms, guardarMasivo=%d ms%n", nsListar / 1_000_000, nsGuardar / 1_000_000);
        marca("carga de " + notas + " notas");
        assertThat(notas).isEqualTo(ESTUDIANTES * CICLOS * CURSOS_POR_CICLO);

        estudianteService.listar(false);
        marca("listar estudiantes");
        assertThat(estudianteService.buscar("Apellido77")).isNotEmpty();
        marca("buscar estudiante");
        dashboardService.obtenerResumen();
        marca("dashboard");

        Path dir = Files.createTempDirectory("sigfa-stress-out-");
        TablaReporte merito = reporteService.ordenMerito(plan.getId(), AmbitoMerito.PLAN_ACUMULADO, null, null, null);
        marca("orden de merito plan acumulado (" + merito.filas().size() + " filas)");
        TablaReporte acta = reporteService.actaConsolidada(plan.getId(), ciclos.get(0).getId(), periodo.getId());
        marca("acta consolidada ciclo 1");
        reporteService.resultadosPorCurso(plan.getId(), ciclos.get(0).getId(), periodo.getId());
        marca("resultados por curso");
        reporteService.riesgoYPromocion(plan.getId(), ciclos.get(0).getId(), periodo.getId());
        marca("riesgo y promocion");
        reporteService.pendientes(plan.getId(), periodo.getId(), null);
        marca("pendientes");
        exportadorExcel.escribir(merito, "IESPP Carga", dir.resolve("merito.xlsx"));
        marca("export Excel merito");
        exportadorPdf.escribir(merito, "IESPP Carga", dir.resolve("merito.pdf"));
        marca("export PDF merito");
        exportadorExcel.escribir(acta, "IESPP Carga", dir.resolve("acta.xlsx"));
        marca("export Excel acta");

        fichaService.previsualizar(trayectorias.get(0).getId());
        marca("ficha (preview, 60 cursos)");
        for (int i = 0; i < 20; i++) fichaService.construirDatos(trayectorias.get(i).getId());
        marca("20 fichas datos");

        // Concurrencia: lecturas + escrituras simultaneas (SQLite WAL)
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Callable<Object>> tareas = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            final int n = i;
            tareas.add(() -> {
                if (n % 4 == 0) {
                    Trayectoria t = trayectorias.get(n);
                    List<FilaRegistro> filas = registroService.listarParaRegistro(t.getId(), ciclos.get(0).getId(), periodo.getId());
                    registroService.guardarMasivo(t.getId(), periodo.getId(), filas.stream()
                            .map(f -> new ItemNota(f.planCurso().getId(), 14.0, aprobado, "conc")).toList());
                } else if (n % 4 == 1) {
                    reporteService.actaConsolidada(plan.getId(), ciclos.get(0).getId(), periodo.getId());
                } else {
                    estudianteService.buscar("Apellido" + n);
                }
                return null;
            });
        }
        List<Future<Object>> res = pool.invokeAll(tareas);
        int fallos = 0;
        for (Future<Object> f : res) {
            try {
                f.get();
            } catch (Exception ex) {
                fallos++;
                System.out.println("STRESS | fallo concurrente: " + ex.getCause());
            }
        }
        pool.shutdown();
        marca("40 operaciones concurrentes (8 hilos), fallos=" + fallos);

        Path bk = backupService.respaldar();
        marca("backup (" + Files.size(bk) / 1024 + " KB)");
        System.out.println("STRESS | fallos concurrentes: " + fallos);
    }
}
