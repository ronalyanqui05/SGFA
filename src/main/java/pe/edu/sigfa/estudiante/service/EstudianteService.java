package pe.edu.sigfa.estudiante.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.EntidadNoEncontradaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.domain.EstadoEstudiante;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.domain.Sexo;
import pe.edu.sigfa.estudiante.repository.EstudianteRepository;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * A diferencia de UsuarioService/InstitucionService/los catalogos de la
 * Fase 5 (todos ADMIN-only), la gestion de estudiantes esta abierta a
 * cualquier usuario autenticado: es la operacion diaria explicita del rol
 * OPERADOR (secciones 8 y 21 del pedido original), no configuracion
 * estructural.
 */
@Service
public class EstudianteService {

    private final EstudianteRepository estudianteRepository;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;

    public EstudianteService(EstudianteRepository estudianteRepository, SesionActual sesionActual,
                              AuditoriaService auditoriaService) {
        this.estudianteRepository = estudianteRepository;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    public List<Estudiante> listar(boolean incluirInactivos) {
        sesionActual.requerirAutenticacion();
        return incluirInactivos
                ? estudianteRepository.findAllByOrderByApellidoPaternoAscApellidoMaternoAscNombresAsc()
                : estudianteRepository.findByEstadoOrderByApellidoPaternoAscApellidoMaternoAscNombresAsc(EstadoEstudiante.ACTIVO);
    }

    public List<Estudiante> buscar(String termino) {
        sesionActual.requerirAutenticacion();
        if (termino == null || termino.isBlank()) {
            return listar(true);
        }
        // Cada palabra escrita debe aparecer en algun dato del estudiante (nombres, apellidos, DNI o codigo), sin importar
        // mayusculas, tildes ni el orden: "perez juan", "JUAN PEREZ" o "7691" encuentran al mismo estudiante. Se filtra en
        // memoria porque la busqueda se ejecuta mientras se escribe.
        List<String> palabras = java.util.Arrays.stream(paraBuscar(termino).split("\\s+")).filter(p -> !p.isEmpty()).toList();
        return listar(true).stream().filter(e -> {
            String datos = paraBuscar(e.getNombres() + " " + e.getApellidoPaterno() + " " + e.getApellidoMaterno() + " "
                    + e.getDni() + " " + e.getCodigo());
            return palabras.stream().allMatch(datos::contains);
        }).toList();
    }

    /** Minusculas y sin tildes ("Pérez" -> "perez"); null se trata como vacio. */
    static String paraBuscar(String texto) {
        if (texto == null) {
            return "";
        }
        return java.text.Normalizer.normalize(texto, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(java.util.Locale.ROOT).trim();
    }

    @Transactional
    public Estudiante crear(String codigo, String dni, String nombres, String apellidoPaterno, String apellidoMaterno,
                             LocalDate fechaNacimiento, Sexo sexo, String direccion, String telefono, String correo) {
        sesionActual.requerirAutenticacion();
        validarDatos(nombres, apellidoPaterno, dni);
        validarDuplicados(codigo, dni, null);

        Estudiante estudiante = new Estudiante(normalizar(codigo), normalizar(dni), nombres.trim(),
                apellidoPaterno.trim(), normalizar(apellidoMaterno), fechaNacimiento, sexo,
                normalizar(direccion), normalizar(telefono), normalizar(correo));
        estudianteRepository.save(estudiante);
        registrarAuditoria("CREAR_ESTUDIANTE", estudiante, "nombres=" + nombres + " " + apellidoPaterno);
        return estudiante;
    }

    @Transactional
    public Estudiante editar(Long id, String codigo, String dni, String nombres, String apellidoPaterno,
                              String apellidoMaterno, LocalDate fechaNacimiento, Sexo sexo, String direccion,
                              String telefono, String correo) {
        sesionActual.requerirAutenticacion();
        validarDatos(nombres, apellidoPaterno, dni);
        validarDuplicados(codigo, dni, id);

        Estudiante estudiante = obtenerOLanzar(id);
        estudiante.setCodigo(normalizar(codigo));
        estudiante.setDni(normalizar(dni));
        estudiante.setNombres(nombres.trim());
        estudiante.setApellidoPaterno(apellidoPaterno.trim());
        estudiante.setApellidoMaterno(normalizar(apellidoMaterno));
        estudiante.setFechaNacimiento(fechaNacimiento);
        estudiante.setSexo(sexo);
        estudiante.setDireccion(normalizar(direccion));
        estudiante.setTelefono(normalizar(telefono));
        estudiante.setCorreo(normalizar(correo));
        registrarAuditoria("EDITAR_ESTUDIANTE", estudiante, null);
        return estudiante;
    }

    @Transactional
    public Estudiante cambiarEstado(Long id, EstadoEstudiante estado) {
        sesionActual.requerirAutenticacion();
        Estudiante estudiante = obtenerOLanzar(id);
        estudiante.setEstado(estado);
        registrarAuditoria("CAMBIAR_ESTADO_ESTUDIANTE", estudiante, "estado=" + estado);
        return estudiante;
    }

    private Estudiante obtenerOLanzar(Long id) {
        return estudianteRepository.findById(id)
                .orElseThrow(() -> new EntidadNoEncontradaException("Estudiante no encontrado: id=" + id));
    }

    private void validarDatos(String nombres, String apellidoPaterno, String dni) {
        if (nombres == null || nombres.isBlank()) {
            throw new ValidacionException("Los nombres son obligatorios.");
        }
        if (apellidoPaterno == null || apellidoPaterno.isBlank()) {
            throw new ValidacionException("El apellido paterno es obligatorio.");
        }
        if (dni != null && !dni.isBlank() && !dni.trim().matches("\\d{8}")) {
            throw new ValidacionException("El DNI debe tener 8 digitos numericos.");
        }
    }

    private void validarDuplicados(String codigo, String dni, Long idActual) {
        String codigoNormalizado = normalizar(codigo);
        if (codigoNormalizado != null) {
            boolean duplicado = idActual == null
                    ? estudianteRepository.existsByCodigo(codigoNormalizado)
                    : estudianteRepository.existsByCodigoAndIdNot(codigoNormalizado, idActual);
            if (duplicado) {
                throw new ValidacionException("Ya existe un estudiante con el codigo '" + codigoNormalizado + "'.");
            }
        }

        String dniNormalizado = normalizar(dni);
        if (dniNormalizado != null) {
            boolean duplicado = idActual == null
                    ? estudianteRepository.existsByDni(dniNormalizado)
                    : estudianteRepository.existsByDniAndIdNot(dniNormalizado, idActual);
            if (duplicado) {
                throw new ValidacionException("Ya existe un estudiante con el DNI '" + dniNormalizado + "'.");
            }
        }
    }

    private String normalizar(String texto) {
        return texto == null || texto.isBlank() ? null : texto.trim();
    }

    private void registrarAuditoria(String accion, Estudiante estudiante, String detalle) {
        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        auditoriaService.registrar(actor, accion, "estudiantes", estudiante.getId().toString(), detalle);
    }
}
