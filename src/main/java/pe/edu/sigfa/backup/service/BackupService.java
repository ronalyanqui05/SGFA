package pe.edu.sigfa.backup.service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import javax.sql.DataSource;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Respaldo y restauracion de la base SQLite completa (Fase 14). Al usar
 * {@code journal_mode=WAL} (ver SigfaEnvironmentPostProcessor), los
 * cambios mas recientes pueden vivir todavia en el archivo {@code -wal}
 * en vez del archivo principal: copiar solo {@code sigfa.db} sin mas
 * podria perder esos cambios. Por eso {@link #respaldar} fuerza un
 * checkpoint completo (vuelca el WAL al archivo principal) antes de
 * copiar, y {@link #restaurar} borra los {@code -wal}/{@code -shm}
 * existentes despues de reemplazar el archivo principal para que no
 * queden apuntando a offsets de una version anterior de la base.
 *
 * <p>{@link #restaurar} cierra el pool de conexiones (Hikari) antes de
 * sobreescribir el archivo -- en Windows no se puede reemplazar un
 * archivo que otro proceso (o el propio JDBC) todavia tiene abierto. Por
 * eso la UI debe cerrar la aplicacion inmediatamente despues: no hay
 * forma de "reabrir" un DataSource de Spring ya cerrado en caliente: el
 * usuario debe volver a iniciar SIGFA para obtener un pool nuevo.</p>
 */
@Service
public class BackupService {

    private static final DateTimeFormatter FORMATO_ARCHIVO = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmssSSS");
    private static final DateTimeFormatter FORMATO_DIA = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** Prefijo de los respaldos automaticos: son los unicos que la rotacion puede borrar. */
    static final String PREFIJO_AUTO = "sigfa_auto_";
    /** Cuantos respaldos automaticos se conservan; los mas antiguos se borran. */
    public static final int AUTO_CONSERVAR = 10;

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;
    private final Path backupsDir;
    private final Path dbFile;

    public BackupService(DataSource dataSource, JdbcTemplate jdbcTemplate, SesionActual sesionActual,
                          AuditoriaService auditoriaService, @Value("${sigfa.backups-dir}") String backupsDir,
                          @Value("${sigfa.data-dir}") String dataDir) {
        this.dataSource = dataSource;
        this.jdbcTemplate = jdbcTemplate;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
        this.backupsDir = Path.of(backupsDir);
        this.dbFile = Path.of(dataDir).resolve("sigfa.db");
    }

    public List<InfoBackup> listar() {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        try (Stream<Path> archivos = Files.list(backupsDir)) {
            return archivos.filter(p -> p.getFileName().toString().endsWith(".db"))
                    .map(this::describir)
                    .sorted(Comparator.comparing(InfoBackup::fecha).reversed())
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo listar los respaldos.", e);
        }
    }

    /** Crea un respaldo con marca de tiempo y devuelve su ruta. */
    public Path respaldar() {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        checkpoint();

        // Sufijo de nanoTime para evitar colisiones cuando dos respaldos se
        // crean muy seguido (p.ej. el respaldo de seguridad automatico que
        // hace restaurar() justo antes de sobreescribir, ver mas abajo).
        String nombre = "sigfa_" + java.time.LocalDateTime.now().format(FORMATO_ARCHIVO)
                + "_" + (System.nanoTime() % 1_000_000) + ".db";
        Path destino = backupsDir.resolve(nombre);
        try {
            Files.copy(dbFile, destino, StandardCopyOption.COPY_ATTRIBUTES);
        } catch (IOException e) {
            throw new SigfaException("No se pudo crear el respaldo.", e);
        }

        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        auditoriaService.registrar(actor, "CREAR_BACKUP", "sistema", null, "archivo=" + nombre);
        return destino;
    }

    /**
     * Respaldo automatico (al abrir y al cerrar la aplicacion). A diferencia de {@link #respaldar} no pide sesion:
     * se ejecuta cuando todavia no hay nadie autenticado o ya cerro sesion. Despues de crearlo conserva solo los
     * ultimos {@link #AUTO_CONSERVAR} automaticos; los manuales nunca se borran.
     *
     * @param soloSiNoHayDeHoy si es true y ya existe un automatico de la fecha actual, no hace nada.
     * @return la ruta creada, o vacio si no hizo falta o la base no esta disponible.
     */
    public Optional<Path> respaldarAutomatico(boolean soloSiNoHayDeHoy) {
        if (!Files.exists(dbFile) || (dataSource instanceof HikariDataSource h && h.isClosed())) {
            return Optional.empty();
        }
        String hoy = java.time.LocalDate.now().format(FORMATO_DIA);
        try {
            Files.createDirectories(backupsDir);
            if (soloSiNoHayDeHoy && hayAutomaticoDeDia(hoy)) {
                return Optional.empty();
            }
            checkpoint();
            String nombre = PREFIJO_AUTO + java.time.LocalDateTime.now().format(FORMATO_ARCHIVO)
                    + "_" + "%06d".formatted(System.nanoTime() % 1_000_000) + ".db";
            Path destino = backupsDir.resolve(nombre);
            Files.copy(dbFile, destino, StandardCopyOption.COPY_ATTRIBUTES);
            rotarAutomaticos();
            auditoriaService.registrar(null, "BACKUP_AUTOMATICO", "sistema", null, "archivo=" + nombre);
            return Optional.of(destino);
        } catch (IOException e) {
            throw new SigfaException("No se pudo crear el respaldo automatico.", e);
        }
    }

    private boolean hayAutomaticoDeDia(String dia) throws IOException {
        try (Stream<Path> archivos = Files.list(backupsDir)) {
            return archivos.anyMatch(p -> p.getFileName().toString().startsWith(PREFIJO_AUTO + dia));
        }
    }

    private void rotarAutomaticos() throws IOException {
        List<Path> automaticos;
        try (Stream<Path> archivos = Files.list(backupsDir)) {
            automaticos = archivos.filter(p -> p.getFileName().toString().startsWith(PREFIJO_AUTO)
                            && p.getFileName().toString().endsWith(".db"))
                    .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                    .toList();
        }
        for (Path viejo : automaticos.stream().skip(AUTO_CONSERVAR).toList()) {
            Files.deleteIfExists(viejo);
        }
    }

    /**
     * Reemplaza la base actual por el contenido del archivo indicado.
     * Antes de sobreescribir crea un respaldo de seguridad del estado
     * actual (para poder deshacer una restauracion equivocada) y cierra
     * el pool de conexiones -- despues de este metodo la aplicacion ya
     * no puede usar la base de datos y debe cerrarse.
     */
    public void restaurar(Path archivoBackup) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        if (!Files.exists(archivoBackup) || !archivoBackup.getFileName().toString().endsWith(".db")) {
            throw new ValidacionException("El archivo seleccionado no es un respaldo valido (.db).");
        }

        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        respaldar();
        auditoriaService.registrar(actor, "RESTAURAR_BACKUP", "sistema", null,
                "archivo=" + archivoBackup.getFileName());

        cerrarConexiones();
        try {
            Files.copy(archivoBackup, dbFile, StandardCopyOption.REPLACE_EXISTING);
            Files.deleteIfExists(Path.of(dbFile + "-wal"));
            Files.deleteIfExists(Path.of(dbFile + "-shm"));
        } catch (IOException e) {
            throw new SigfaException("No se pudo restaurar el respaldo. Cierre SIGFA y, si el problema persiste, "
                    + "copie manualmente el archivo de respaldo sobre " + dbFile, e);
        }
    }

    private void checkpoint() {
        jdbcTemplate.execute("PRAGMA wal_checkpoint(FULL);");
    }

    private void cerrarConexiones() {
        if (dataSource instanceof HikariDataSource hikari) {
            hikari.close();
        }
    }

    private InfoBackup describir(Path archivo) {
        try {
            Instant fecha = Files.getLastModifiedTime(archivo).toInstant();
            long tamano = Files.size(archivo);
            return new InfoBackup(archivo, fecha, tamano);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer el respaldo " + archivo, e);
        }
    }
}
