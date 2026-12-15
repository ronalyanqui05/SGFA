package pe.edu.sigfa.trayectoria.domain;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import pe.edu.sigfa.common.domain.BaseEntity;
import pe.edu.sigfa.common.persistence.LocalDateStringConverter;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;

/**
 * Un estudiante puede tener mas de una trayectoria a lo largo del tiempo
 * (cambio de plan de estudios, seccion 11 del pedido original). El
 * historial de trayectorias anteriores nunca se destruye ni se edita
 * retroactivamente -- TrayectoriaService.cambiarPlan() cierra la actual
 * (TRASLADADA) y crea una nueva (ACTIVA), nunca reescribe la anterior.
 */
@Entity
@Table(name = "trayectorias_academicas")
public class Trayectoria extends BaseEntity {

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "estudiante_id", nullable = false)
    private Estudiante estudiante;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "programa_id", nullable = false)
    private ProgramaEstudio programa;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "plan_estudio_id", nullable = false)
    private PlanEstudio planEstudio;

    @Column(name = "fecha_inicio")
    @Convert(converter = LocalDateStringConverter.class)
    private LocalDate fechaInicio;

    @Column(name = "fecha_fin")
    @Convert(converter = LocalDateStringConverter.class)
    private LocalDate fechaFin;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EstadoTrayectoria estado;

    private String observacion;

    protected Trayectoria() {
    }

    public Trayectoria(Estudiante estudiante, ProgramaEstudio programa, PlanEstudio planEstudio,
                        LocalDate fechaInicio, String observacion) {
        this.estudiante = estudiante;
        this.programa = programa;
        this.planEstudio = planEstudio;
        this.fechaInicio = fechaInicio;
        this.observacion = observacion;
        this.estado = EstadoTrayectoria.ACTIVA;
    }

    public Estudiante getEstudiante() {
        return estudiante;
    }

    public ProgramaEstudio getPrograma() {
        return programa;
    }

    public void setPrograma(ProgramaEstudio programa) {
        this.programa = programa;
    }

    public PlanEstudio getPlanEstudio() {
        return planEstudio;
    }

    public void setPlanEstudio(PlanEstudio planEstudio) {
        this.planEstudio = planEstudio;
    }

    public LocalDate getFechaInicio() {
        return fechaInicio;
    }

    public void setFechaInicio(LocalDate fechaInicio) {
        this.fechaInicio = fechaInicio;
    }

    public LocalDate getFechaFin() {
        return fechaFin;
    }

    public void setFechaFin(LocalDate fechaFin) {
        this.fechaFin = fechaFin;
    }

    public EstadoTrayectoria getEstado() {
        return estado;
    }

    public void setEstado(EstadoTrayectoria estado) {
        this.estado = estado;
    }

    public String getObservacion() {
        return observacion;
    }

    public void setObservacion(String observacion) {
        this.observacion = observacion;
    }

    /** Usado por controles JavaFX (p.ej. ChoiceDialog) que no aceptan un StringConverter propio. */
    @Override
    public String toString() {
        return "Plan " + planEstudio.getCodigo() + " (" + estado + ")";
    }
}
