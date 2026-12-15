package pe.edu.sigfa.auditoria.service;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pe.edu.sigfa.auditoria.domain.Auditoria;
import pe.edu.sigfa.auditoria.repository.AuditoriaRepository;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.domain.Usuario;
import pe.edu.sigfa.usuario.service.SesionActual;

@Service
public class AuditoriaService {

    private final AuditoriaRepository auditoriaRepository;
    private final SesionActual sesionActual;

    public AuditoriaService(AuditoriaRepository auditoriaRepository, SesionActual sesionActual) {
        this.auditoriaRepository = auditoriaRepository;
        this.sesionActual = sesionActual;
    }

    /**
     * @param actor usuario que ejecuta la accion, o null cuando la accion
     *              la origina el propio sistema (p.ej. inicializacion del
     *              administrador, o un intento de login fallido). A
     *              proposito no exige sesion (se llama, entre otros,
     *              desde un login fallido sin sesion activa) -- solo la
     *              lectura del log queda restringida a ADMIN, ver
     *              {@link #buscar}.
     */
    @Transactional
    public void registrar(Usuario actor, String accion, String entidad, String entidadId, String detalle) {
        Long usuarioId = actor != null ? actor.getId() : null;
        auditoriaRepository.save(new Auditoria(usuarioId, accion, entidad, entidadId, detalle, Instant.now()));
    }

    /**
     * @param desde,hasta rango de fechas inclusive, o null para no acotar.
     * @param usuarioId,accion,entidad filtros exactos, o null para no acotar.
     */
    public Page<Auditoria> buscar(Instant desde, Instant hasta, Long usuarioId, String accion, String entidad,
                                   int pagina, int tamanoPagina) {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        PageRequest pageable = PageRequest.of(pagina, tamanoPagina, Sort.by(Sort.Direction.DESC, "fecha"));
        return auditoriaRepository.buscar(desde, hasta, usuarioId, accion, entidad, pageable);
    }

    public List<String> listarAcciones() {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        return auditoriaRepository.listarAcciones();
    }

    public List<String> listarEntidades() {
        sesionActual.requerirRol(RolUsuario.ADMIN);
        return auditoriaRepository.listarEntidades();
    }
}
