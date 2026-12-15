package pe.edu.sigfa.periodo.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.EntidadNoEncontradaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.periodo.domain.EstadoPeriodoAcademico;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.repository.PeriodoAcademicoRepository;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.SesionActual;

@Service
public class PeriodoAcademicoService {

    private final PeriodoAcademicoRepository periodoAcademicoRepository;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;

    public PeriodoAcademicoService(PeriodoAcademicoRepository periodoAcademicoRepository,
                                    SesionActual sesionActual, AuditoriaService auditoriaService) {
        this.periodoAcademicoRepository = periodoAcademicoRepository;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    public List<PeriodoAcademico> listar() {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        return periodoAcademicoRepository.findAll();
    }

    @Transactional
    public PeriodoAcademico crear(String nombre, int anio, String tipo, LocalDate fechaInicio, LocalDate fechaFin) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        validarDatos(nombre, anio, fechaInicio, fechaFin);
        if (periodoAcademicoRepository.existsByNombre(nombre)) {
            throw new ValidacionException("Ya existe un periodo con el nombre '" + nombre + "'.");
        }

        PeriodoAcademico periodo = new PeriodoAcademico(nombre, anio, tipo, fechaInicio, fechaFin);
        periodoAcademicoRepository.save(periodo);
        registrarAuditoria("CREAR_PERIODO", periodo, "nombre=" + nombre);
        return periodo;
    }

    @Transactional
    public PeriodoAcademico editar(Long id, String nombre, int anio, String tipo, LocalDate fechaInicio, LocalDate fechaFin) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        validarDatos(nombre, anio, fechaInicio, fechaFin);
        PeriodoAcademico periodo = obtenerOLanzar(id);
        if (periodoAcademicoRepository.existsByNombreAndIdNot(nombre, id)) {
            throw new ValidacionException("Ya existe un periodo con el nombre '" + nombre + "'.");
        }

        periodo.setNombre(nombre);
        periodo.setAnio(anio);
        periodo.setTipo(tipo);
        periodo.setFechaInicio(fechaInicio);
        periodo.setFechaFin(fechaFin);
        registrarAuditoria("EDITAR_PERIODO", periodo, "nombre=" + nombre);
        return periodo;
    }

    @Transactional
    public PeriodoAcademico cambiarEstado(Long id, EstadoPeriodoAcademico estado) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        PeriodoAcademico periodo = obtenerOLanzar(id);
        periodo.setEstado(estado);
        registrarAuditoria("CAMBIAR_ESTADO_PERIODO", periodo, "estado=" + estado);
        return periodo;
    }

    private PeriodoAcademico obtenerOLanzar(Long id) {
        return periodoAcademicoRepository.findById(id)
                .orElseThrow(() -> new EntidadNoEncontradaException("Periodo academico no encontrado: id=" + id));
    }

    private void validarDatos(String nombre, int anio, LocalDate fechaInicio, LocalDate fechaFin) {
        if (nombre == null || nombre.isBlank()) {
            throw new ValidacionException("El nombre del periodo es obligatorio.");
        }
        if (anio <= 0) {
            throw new ValidacionException("El anio debe ser valido.");
        }
        if (fechaInicio != null && fechaFin != null && fechaFin.isBefore(fechaInicio)) {
            throw new ValidacionException("La fecha de fin no puede ser anterior a la fecha de inicio.");
        }
    }

    private void registrarAuditoria(String accion, PeriodoAcademico periodo, String detalle) {
        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        auditoriaService.registrar(actor, accion, "periodos_academicos", periodo.getId().toString(), detalle);
    }
}
