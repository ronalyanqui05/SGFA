package pe.edu.sigfa.programa.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.service.AuditoriaService;
import pe.edu.sigfa.common.exception.EntidadNoEncontradaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.programa.domain.Curso;
import pe.edu.sigfa.programa.repository.CursoRepository;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.service.SesionActual;

@Service
public class CursoService {

    private final CursoRepository cursoRepository;
    private final SesionActual sesionActual;
    private final AuditoriaService auditoriaService;

    public CursoService(CursoRepository cursoRepository, SesionActual sesionActual,
                         AuditoriaService auditoriaService) {
        this.cursoRepository = cursoRepository;
        this.sesionActual = sesionActual;
        this.auditoriaService = auditoriaService;
    }

    public List<Curso> listar() {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        return cursoRepository.findAll();
    }

    @Transactional
    public Curso crear(String codigo, String nombre, int creditos, Integer horas, String tipo) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        validarDatos(codigo, nombre, creditos);
        if (cursoRepository.existsByCodigo(codigo)) {
            throw new ValidacionException("Ya existe un curso con el codigo '" + codigo + "'.");
        }

        Curso curso = new Curso(codigo, nombre, creditos, horas, tipo);
        cursoRepository.save(curso);
        registrarAuditoria("CREAR_CURSO", curso, "codigo=" + codigo);
        return curso;
    }

    @Transactional
    public Curso editar(Long id, String codigo, String nombre, int creditos, Integer horas, String tipo) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        validarDatos(codigo, nombre, creditos);
        Curso curso = obtenerOLanzar(id);
        if (cursoRepository.existsByCodigoAndIdNot(codigo, id)) {
            throw new ValidacionException("Ya existe un curso con el codigo '" + codigo + "'.");
        }

        curso.setCodigo(codigo);
        curso.setNombre(nombre);
        curso.setCreditos(creditos);
        curso.setHoras(horas);
        curso.setTipo(tipo);
        registrarAuditoria("EDITAR_CURSO", curso, "codigo=" + codigo);
        return curso;
    }

    @Transactional
    public Curso activarDesactivar(Long id, boolean activo) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        Curso curso = obtenerOLanzar(id);
        curso.setActivo(activo);
        registrarAuditoria(activo ? "ACTIVAR_CURSO" : "DESACTIVAR_CURSO", curso, null);
        return curso;
    }

    private Curso obtenerOLanzar(Long id) {
        return cursoRepository.findById(id)
                .orElseThrow(() -> new EntidadNoEncontradaException("Curso no encontrado: id=" + id));
    }

    private void validarDatos(String codigo, String nombre, int creditos) {
        if (codigo == null || codigo.isBlank()) {
            throw new ValidacionException("El codigo del curso es obligatorio.");
        }
        if (nombre == null || nombre.isBlank()) {
            throw new ValidacionException("El nombre del curso es obligatorio.");
        }
        if (creditos <= 0) {
            throw new ValidacionException("Los creditos deben ser mayores que cero.");
        }
    }

    private void registrarAuditoria(String accion, Curso curso, String detalle) {
        var actor = sesionActual.obtenerUsuarioActual().orElse(null);
        auditoriaService.registrar(actor, accion, "cursos", curso.getId().toString(), detalle);
    }
}
