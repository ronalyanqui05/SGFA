package pe.edu.sigfa.institucion.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.institucion.domain.Institucion;
import pe.edu.sigfa.institucion.repository.InstitucionRepository;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Todas las operaciones de escritura son exclusivas del rol ADMIN, igual
 * que UsuarioService. De momento SIGFA opera con una sola institucion
 * activa: {@link #obtenerPrincipal()} devuelve la primera (y unica) fila.
 */
@Service
public class InstitucionService {

    private static final List<String> EXTENSIONES_LOGO_PERMITIDAS = List.of(".png", ".jpg", ".jpeg");

    private final InstitucionRepository institucionRepository;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;
    private final Path configDir;

    public InstitucionService(InstitucionRepository institucionRepository, SesionActual sesionActual,
                               AuditoriaService auditoriaService, @Value("${sigfa.config-dir}") String configDir) {
        this.institucionRepository = institucionRepository;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
        this.configDir = Path.of(configDir);
    }

    public Optional<Institucion> obtenerPrincipal() {
        return institucionRepository.findAll().stream().findFirst();
    }

    @Transactional
    public Institucion guardar(String nombre, String siglas, String direccion, String telefono, String correo) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        validarNombre(nombre);

        Institucion institucion = obtenerPrincipal().orElseGet(() -> new Institucion(nombre));
        institucion.setNombre(nombre);
        institucion.setSiglas(siglas);
        institucion.setDireccion(direccion);
        institucion.setTelefono(telefono);
        institucion.setCorreo(correo);
        institucionRepository.save(institucion);

        registrarAuditoria("CONFIGURAR_INSTITUCION", institucion, "nombre=" + nombre);
        return institucion;
    }

    @Transactional
    public Institucion actualizarLogo(Path archivoOrigen) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        String extension = extensionDe(archivoOrigen)
                .filter(EXTENSIONES_LOGO_PERMITIDAS::contains)
                .orElseThrow(() -> new ValidacionException(
                        "El logo debe ser una imagen " + EXTENSIONES_LOGO_PERMITIDAS + "."));

        Institucion institucion = obtenerPrincipal()
                .orElseThrow(() -> new ValidacionException("Configure primero los datos de la institucion."));

        Path destino = configDir.resolve("logo" + extension);
        try {
            Files.copy(archivoOrigen, destino, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo guardar el logo en " + destino, e);
        }

        institucion.setLogoPath(destino.toString());
        institucionRepository.save(institucion);

        registrarAuditoria("CAMBIAR_LOGO_INSTITUCION", institucion, "logoPath=" + destino);
        return institucion;
    }

    /** Una foto de fondo sana pesa poco; esto evita cargar por error un archivo enorme que ralentice el arranque. */
    private static final long TAMANO_MAXIMO_FONDO = 15L * 1024 * 1024;
    private static final int ANCHO_MINIMO_FONDO = 640;
    private static final int ALTO_MINIMO_FONDO = 360;

    /**
     * Guarda la imagen de fondo de la pantalla de inicio de sesion (copia en la carpeta de configuracion, como el logo).
     * Debe ser png/jpg/jpeg, de hasta 15 MB y de al menos 640 x 360 px (una imagen mas chica se veria borrosa).
     */
    @Transactional
    public Institucion actualizarFondoLogin(Path archivoOrigen) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        String extension = extensionDe(archivoOrigen)
                .filter(EXTENSIONES_LOGO_PERMITIDAS::contains)
                .orElseThrow(() -> new ValidacionException(
                        "El fondo debe ser una imagen " + EXTENSIONES_LOGO_PERMITIDAS + "."));
        try {
            if (Files.size(archivoOrigen) > TAMANO_MAXIMO_FONDO) {
                throw new ValidacionException("La imagen de fondo pesa mas de 15 MB: use una mas liviana.");
            }
            java.awt.image.BufferedImage imagen = javax.imageio.ImageIO.read(archivoOrigen.toFile());
            if (imagen == null) {
                throw new ValidacionException("El archivo no es una imagen valida.");
            }
            if (imagen.getWidth() < ANCHO_MINIMO_FONDO || imagen.getHeight() < ALTO_MINIMO_FONDO) {
                throw new ValidacionException("La imagen de fondo es muy chica (" + imagen.getWidth() + " x "
                        + imagen.getHeight() + "): debe medir al menos " + ANCHO_MINIMO_FONDO + " x " + ALTO_MINIMO_FONDO + " px.");
            }
        } catch (IOException e) {
            throw new ValidacionException("No se pudo leer la imagen de fondo.");
        }

        Institucion institucion = obtenerPrincipal()
                .orElseThrow(() -> new ValidacionException("Configure primero los datos de la institucion."));
        borrarArchivosDeFondo();
        Path destino = configDir.resolve("fondo-login" + extension);
        try {
            Files.copy(archivoOrigen, destino, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo guardar el fondo en " + destino, e);
        }
        institucion.setFondoLoginPath(destino.toString());
        institucionRepository.save(institucion);
        registrarAuditoria("CAMBIAR_FONDO_LOGIN", institucion, "fondoLoginPath=" + destino);
        return institucion;
    }

    /** Vuelve al fondo oscuro por defecto. */
    @Transactional
    public Institucion quitarFondoLogin() {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        Institucion institucion = obtenerPrincipal()
                .orElseThrow(() -> new ValidacionException("Configure primero los datos de la institucion."));
        borrarArchivosDeFondo();
        institucion.setFondoLoginPath(null);
        institucionRepository.save(institucion);
        registrarAuditoria("QUITAR_FONDO_LOGIN", institucion, "fondo por defecto");
        return institucion;
    }

    private void borrarArchivosDeFondo() {
        for (String extension : EXTENSIONES_LOGO_PERMITIDAS) {
            try {
                Files.deleteIfExists(configDir.resolve("fondo-login" + extension));
            } catch (IOException e) {
                throw new UncheckedIOException("No se pudo reemplazar el fondo anterior.", e);
            }
        }
    }

    private Optional<String> extensionDe(Path archivo) {
        String nombreArchivo = archivo.getFileName().toString().toLowerCase(Locale.ROOT);
        int puntoIdx = nombreArchivo.lastIndexOf('.');
        return puntoIdx < 0 ? Optional.empty() : Optional.of(nombreArchivo.substring(puntoIdx));
    }

    private void validarNombre(String nombre) {
        if (nombre == null || nombre.isBlank()) {
            throw new ValidacionException("El nombre de la institucion es obligatorio.");
        }
    }

    private void registrarAuditoria(String accion, Institucion institucion, String detalle) {
        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        auditoriaService.registrar(actor, accion, "instituciones", institucion.getId().toString(), detalle);
    }
}
