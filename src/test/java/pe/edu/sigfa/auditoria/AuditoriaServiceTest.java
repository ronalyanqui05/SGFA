package pe.edu.sigfa.auditoria;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.auditoria.domain.Auditoria;
import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.AccesoDenegadoException;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.AdminBootstrapResult;
import pe.edu.sigfa.usuario.service.AuthService;
import pe.edu.sigfa.usuario.service.UsuarioService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AuditoriaServiceTest {

    @BeforeAll
    static void useIsolatedHomeDir() throws IOException {
        Path tempHome = Files.createTempDirectory("sigfa-auditoria-test-home-");
        System.setProperty("sigfa.home-dir", tempHome.toString());
    }

    @Autowired
    private InstitucionService institucionService;
    @Autowired
    private EstudianteService estudianteService;
    @Autowired
    private ProgramaEstudioService programaEstudioService;
    @Autowired
    private AuditoriaService auditoriaService;
    @Autowired
    private UsuarioService usuarioService;
    @Autowired
    private AuthService authService;
    @Autowired
    private AdminBootstrapResult adminBootstrapResult;

    private static AdminBootstrapResult.Credenciales credencialesAdmin;

    private Estudiante estudiante;
    private ProgramaEstudio programa;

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

        long marca = System.nanoTime();
        estudiante = estudianteService.crear("AUD" + marca, null, "Carla", "Rios", null, null, null, null, null, null);
        programa = programaEstudioService.crear("AUDP" + marca, "Programa auditoria", null, 10);
    }

    @Test
    void buscarSinFiltrosIncluyeLosRegistrosRecienCreados() {
        Page<Auditoria> pagina = auditoriaService.buscar(null, null, null, null, null, 0, 50);

        assertThat(pagina.getContent()).anySatisfy(a -> assertThat(a.getAccion()).isEqualTo("CREAR_ESTUDIANTE"));
        assertThat(pagina.getContent()).anySatisfy(a -> assertThat(a.getAccion()).isEqualTo("CREAR_PROGRAMA"));
        // orden descendente por fecha: el mas reciente primero.
        List<Auditoria> contenido = pagina.getContent();
        for (int i = 0; i + 1 < contenido.size(); i++) {
            assertThat(contenido.get(i).getFecha()).isAfterOrEqualTo(contenido.get(i + 1).getFecha());
        }
    }

    @Test
    void filtraPorAccionEntidadYRangoDeFechas() {
        Page<Auditoria> porAccion = auditoriaService.buscar(null, null, null, "CREAR_ESTUDIANTE", null, 0, 50);
        assertThat(porAccion.getContent()).allSatisfy(a -> assertThat(a.getAccion()).isEqualTo("CREAR_ESTUDIANTE"));
        assertThat(porAccion.getContent()).anySatisfy(a -> assertThat(a.getEntidadId()).isEqualTo(estudiante.getId().toString()));

        Page<Auditoria> porEntidad = auditoriaService.buscar(null, null, null, null, "programas_estudio", 0, 50);
        assertThat(porEntidad.getContent()).allSatisfy(a -> assertThat(a.getEntidad()).isEqualTo("programas_estudio"));

        Instant futuro = Instant.now().plusSeconds(3600);
        Page<Auditoria> fueraDeRango = auditoriaService.buscar(futuro, null, null, null, null, 0, 50);
        assertThat(fueraDeRango.getContent()).isEmpty();
    }

    @Test
    void listarAccionesYEntidadesIncluyeLoRecienGenerado() {
        assertThat(auditoriaService.listarAcciones()).contains("CREAR_ESTUDIANTE", "CREAR_PROGRAMA");
        assertThat(auditoriaService.listarEntidades()).contains("estudiantes", "programas_estudio");
    }

    @Test
    void soloAdminPuedeLeerElLog() {
        String usernameOperador = "operador" + System.nanoTime();
        usuarioService.crear(usernameOperador, "clave1234", "Operador de prueba", RolUsuario.OPERADOR);
        authService.cerrarSesion();
        authService.autenticar(usernameOperador, "clave1234");

        assertThatThrownBy(() -> auditoriaService.buscar(null, null, null, null, null, 0, 50))
                .isInstanceOf(AccesoDenegadoException.class);
        assertThatThrownBy(auditoriaService::listarAcciones).isInstanceOf(AccesoDenegadoException.class);
        assertThatThrownBy(auditoriaService::listarEntidades).isInstanceOf(AccesoDenegadoException.class);
    }

    @Test
    void registrarFuncionaSinSesionActiva() {
        authService.cerrarSesion();

        auditoriaService.registrar(null, "LOGIN_FALLIDO", "usuarios", "alguien", "Credenciales invalidas");

        authService.autenticar(credencialesAdmin.username(), credencialesAdmin.password());
        Page<Auditoria> pagina = auditoriaService.buscar(null, null, null, "LOGIN_FALLIDO", null, 0, 50);
        assertThat(pagina.getContent()).anySatisfy(a -> assertThat(a.getUsuarioId()).isNull());
    }
}
