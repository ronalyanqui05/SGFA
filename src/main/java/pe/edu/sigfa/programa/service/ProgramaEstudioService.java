package pe.edu.sigfa.programa.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.EntidadNoEncontradaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.institucion.domain.Institucion;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.repository.ProgramaEstudioRepository;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Restringido a ADMIN, igual que UsuarioService/InstitucionService. El
 * programa se asocia automaticamente a la institucion principal (Fase 4):
 * SIGFA todavia no pide elegir institucion en la UI porque solo hay una.
 */
@Service
public class ProgramaEstudioService {

    private final ProgramaEstudioRepository programaEstudioRepository;
    private final InstitucionService institucionService;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;

    public ProgramaEstudioService(ProgramaEstudioRepository programaEstudioRepository,
                                   InstitucionService institucionService, SesionActual sesionActual,
                                   AuditoriaService auditoriaService) {
        this.programaEstudioRepository = programaEstudioRepository;
        this.institucionService = institucionService;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    public List<ProgramaEstudio> listar() {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        return programaEstudioRepository.findAll();
    }

    @Transactional
    public ProgramaEstudio crear(String codigo, String nombre, String descripcion, int duracionCiclos) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        Institucion institucion = institucionPrincipalOLanzar();
        validarDatos(codigo, nombre, duracionCiclos);
        if (programaEstudioRepository.existsByInstitucionIdAndCodigo(institucion.getId(), codigo)) {
            throw new ValidacionException("Ya existe un programa con el codigo '" + codigo + "'.");
        }

        ProgramaEstudio programa = new ProgramaEstudio(institucion, codigo, nombre, descripcion, duracionCiclos);
        programaEstudioRepository.save(programa);
        registrarAuditoria("CREAR_PROGRAMA", programa, "codigo=" + codigo);
        return programa;
    }

    @Transactional
    public ProgramaEstudio editar(Long id, String codigo, String nombre, String descripcion, int duracionCiclos) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        validarDatos(codigo, nombre, duracionCiclos);
        ProgramaEstudio programa = obtenerOLanzar(id);
        if (programaEstudioRepository.existsByInstitucionIdAndCodigoAndIdNot(
                programa.getInstitucion().getId(), codigo, id)) {
            throw new ValidacionException("Ya existe un programa con el codigo '" + codigo + "'.");
        }

        programa.setCodigo(codigo);
        programa.setNombre(nombre);
        programa.setDescripcion(descripcion);
        programa.setDuracionCiclos(duracionCiclos);
        registrarAuditoria("EDITAR_PROGRAMA", programa, "codigo=" + codigo);
        return programa;
    }

    @Transactional
    public ProgramaEstudio activarDesactivar(Long id, boolean activo) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        ProgramaEstudio programa = obtenerOLanzar(id);
        programa.setActivo(activo);
        registrarAuditoria(activo ? "ACTIVAR_PROGRAMA" : "DESACTIVAR_PROGRAMA", programa, null);
        return programa;
    }

    private Institucion institucionPrincipalOLanzar() {
        return institucionService.obtenerPrincipal()
                .orElseThrow(() -> new ValidacionException("Configure primero los datos de la institucion."));
    }

    private ProgramaEstudio obtenerOLanzar(Long id) {
        return programaEstudioRepository.findById(id)
                .orElseThrow(() -> new EntidadNoEncontradaException("Programa no encontrado: id=" + id));
    }

    private void validarDatos(String codigo, String nombre, int duracionCiclos) {
        if (codigo == null || codigo.isBlank()) {
            throw new ValidacionException("El codigo del programa es obligatorio.");
        }
        if (nombre == null || nombre.isBlank()) {
            throw new ValidacionException("El nombre del programa es obligatorio.");
        }
        if (duracionCiclos <= 0) {
            throw new ValidacionException("La duracion en ciclos debe ser mayor que cero.");
        }
    }

    private void registrarAuditoria(String accion, ProgramaEstudio programa, String detalle) {
        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        auditoriaService.registrar(actor, accion, "programas_estudio", programa.getId().toString(), detalle);
    }
}
