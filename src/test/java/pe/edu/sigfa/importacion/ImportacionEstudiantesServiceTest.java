package pe.edu.sigfa.importacion;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.repository.EstudianteRepository;
import pe.edu.sigfa.importacion.service.ImportacionEstudiantesService;
import pe.edu.sigfa.importacion.service.ResultadoImportacion;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ImportacionEstudiantesServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-importacion-estudiantes-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private InstitucionService institucionService;
    @Autowired
    private ImportacionEstudiantesService importacionEstudiantesService;
    @Autowired
    private EstudianteRepository estudianteRepository;
    @Autowired
    private ProgramaEstudioService programaEstudioService;
    @Autowired
    private PlanEstudioService planEstudioService;
    @Autowired
    private TrayectoriaService trayectoriaService;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

    private static AdminBootstrapResult.Credenciales credencialesAdmin;

    @BeforeEach
    void autenticarComoAdmin() {
        if (credencialesAdmin == null) {
            credencialesAdmin = adminBootstrapResult.consumir()
                    .orElseThrow(() -> new IllegalStateException("El admin inicial no se genero"));
        }
        authService.cerrarSesion();
        authService.autenticar(credencialesAdmin.username(), credencialesAdmin.password());

        if (institucionService.obtenerPrincipal().isEmpty()) {
            institucionService.guardar("IESPP Juliaca", "JULI", "Av. Principal 123", null, null);
        }
    }

    @Test
    void importaFilasValidasYReportaErroresPorFila() throws IOException {
        long marca = System.nanoTime();
        String[] cabecera = {"Codigo", "DNI", "Apellido Paterno", "Apellido Materno", "Nombres", "Sexo",
                "Fecha Nacimiento", "Direccion", "Telefono", "Correo"};
        Object[][] filas = {
                {"IMP" + marca + "A", null, "Quispe", "Mamani", "Ana", "F", "2001-05-14", null, null, null},
                {"IMP" + marca + "B", null, "Torres", "Apaza", "Luis", "M", null, null, null, null},
                {null, null, null, "Materno sin obligatorios", "", null, null, null, null, null},
                {"IMP" + marca + "A", null, "Quispe", "Mamani", "Duplicado", "F", null, null, null, null},
        };
        Path archivo = escribirWorkbook(cabecera, filas);

        ResultadoImportacion resultado = importacionEstudiantesService.importar(archivo);

        assertThat(resultado.totalFilas()).isEqualTo(4);
        assertThat(resultado.exitosas()).isEqualTo(2);
        assertThat(resultado.errores()).hasSize(2);
        assertThat(resultado.errores().get(0).fila()).isEqualTo(4);
        assertThat(resultado.errores().get(1).fila()).isEqualTo(5);

        assertThat(estudianteRepository.findByCodigo("IMP" + marca + "A")).isPresent();
        assertThat(estudianteRepository.findByCodigo("IMP" + marca + "B")).isPresent();
    }

    @Test
    void siLaFilaTraeProgramaYPlanElEstudianteQuedaMatriculadoDeUnaVez() throws IOException {
        long marca = System.nanoTime();
        ProgramaEstudio programa = programaEstudioService.crear("PROG" + marca, "Programa import", null, 10);
        PlanEstudio plan = planEstudioService.crear(programa.getId(), "PLAN" + marca, "Plan import", null, null);

        String codigoConPlan = "IMP" + marca + "CONPLAN";
        String codigoSinPlan = "IMP" + marca + "SINPLAN";
        String[] cabecera = {"Codigo", "DNI", "Apellido Paterno", "Apellido Materno", "Nombres", "Sexo",
                "Fecha Nacimiento", "Direccion", "Telefono", "Correo", "Programa", "Plan", "Fecha Inicio Trayectoria"};
        Object[][] filas = {
                // trae Programa/Plan: debe quedar matriculado con esa fecha de inicio exacta.
                {codigoConPlan, null, "Quispe", "Mamani", "Ana", "F", null, null, null, null,
                        programa.getCodigo(), plan.getCodigo(), "2024-03-01"},
                // sin Programa/Plan: se crea el estudiante pero sin trayectoria, como antes de este cambio.
                {codigoSinPlan, null, "Torres", "Apaza", "Luis", "M", null, null, null, null, null, null, null},
        };
        Path archivo = escribirWorkbook(cabecera, filas);

        ResultadoImportacion resultado = importacionEstudiantesService.importar(archivo);

        assertThat(resultado.exitosas()).isEqualTo(2);
        assertThat(resultado.errores()).isEmpty();

        Estudiante conPlan = estudianteRepository.findByCodigo(codigoConPlan).orElseThrow();
        Trayectoria trayectoria = trayectoriaService.obtenerActiva(conPlan.getId()).orElseThrow();
        assertThat(trayectoria.getPlanEstudio().getId()).isEqualTo(plan.getId());
        assertThat(trayectoria.getFechaInicio()).isEqualTo(java.time.LocalDate.of(2024, 3, 1));

        Estudiante sinPlan = estudianteRepository.findByCodigo(codigoSinPlan).orElseThrow();
        assertThat(trayectoriaService.obtenerActiva(sinPlan.getId())).isEmpty();
    }

    @Test
    void informaElAvanceCrecienteHastaElFinal() throws IOException {
        long marca = System.nanoTime();
        String[] cabecera = {"Codigo", "DNI", "Apellido Paterno", "Apellido Materno", "Nombres", "Sexo",
                "Fecha Nacimiento", "Direccion", "Telefono", "Correo"};
        Object[][] filas = new Object[25][];
        for (int i = 0; i < filas.length; i++) {
            filas[i] = new Object[] {"PRG" + marca + "-" + i, null, "Apellido" + i, "Materno", "Nombre" + i, "F",
                    null, null, null, null};
        }
        Path archivo = escribirWorkbook(cabecera, filas);

        java.util.List<Double> fracciones = new java.util.ArrayList<>();
        java.util.List<String> mensajes = new java.util.ArrayList<>();
        ResultadoImportacion resultado = importacionEstudiantesService.importar(archivo, (fraccion, mensaje) -> {
            fracciones.add(fraccion);
            mensajes.add(mensaje);
        });

        assertThat(resultado.exitosas()).isEqualTo(25);
        // Un aviso inicial, otro por fila, nunca hacia atras y terminando en 100%.
        assertThat(fracciones).hasSize(26);
        assertThat(fracciones.get(0)).isZero();
        assertThat(fracciones).isSorted();
        assertThat(fracciones.get(fracciones.size() - 1)).isEqualTo(1.0);
        assertThat(mensajes.get(mensajes.size() - 1)).contains("25 importadas");
    }

    private Path escribirWorkbook(String[] cabecera, Object[][] filas) throws IOException {
        Path archivo = Files.createTempFile("sigfa-import-estudiantes-", ".xlsx");
        try (XSSFWorkbook libro = new XSSFWorkbook()) {
            Sheet hoja = libro.createSheet("Estudiantes");
            Row filaCabecera = hoja.createRow(0);
            for (int i = 0; i < cabecera.length; i++) {
                filaCabecera.createCell(i).setCellValue(cabecera[i]);
            }
            for (int f = 0; f < filas.length; f++) {
                Row fila = hoja.createRow(f + 1);
                Object[] datos = filas[f];
                for (int c = 0; c < datos.length; c++) {
                    if (datos[c] != null) {
                        fila.createCell(c).setCellValue(datos[c].toString());
                    }
                }
            }
            try (OutputStream salida = Files.newOutputStream(archivo)) {
                libro.write(salida);
            }
        }
        return archivo;
    }
}
