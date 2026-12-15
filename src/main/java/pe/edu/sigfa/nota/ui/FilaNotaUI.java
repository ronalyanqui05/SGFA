package pe.edu.sigfa.nota.ui;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

import pe.edu.sigfa.nota.domain.RegistroAcademico;
import pe.edu.sigfa.nota.domain.SituacionAcademica;
import pe.edu.sigfa.nota.service.FilaRegistro;
import pe.edu.sigfa.nota.service.ItemNota;
import pe.edu.sigfa.programa.domain.PlanCurso;

/**
 * Envoltorio editable para una fila de la grilla de registro de notas.
 * A diferencia de las demas pantallas (que muestran entidades JPA
 * directamente en la TableView), aqui hace falta un modelo mutable con
 * propiedades JavaFX -- y una fila puede no tener entidad de respaldo
 * todavia ("sin registro").
 */
public class FilaNotaUI {

    private final PlanCurso planCurso;
    private final StringProperty nota = new SimpleStringProperty("");
    private final ObjectProperty<SituacionAcademica> situacion = new SimpleObjectProperty<>();
    private final StringProperty observacion = new SimpleStringProperty("");

    public FilaNotaUI(FilaRegistro fila) {
        this.planCurso = fila.planCurso();
        RegistroAcademico registro = fila.registro();
        if (registro != null) {
            if (registro.getNotaFinal() != null) {
                nota.set(formatearNota(registro.getNotaFinal()));
            }
            situacion.set(registro.getSituacion());
            observacion.set(registro.getObservacion() == null ? "" : registro.getObservacion());
        }
    }

    public PlanCurso getPlanCurso() {
        return planCurso;
    }

    public StringProperty notaProperty() {
        return nota;
    }

    public ObjectProperty<SituacionAcademica> situacionProperty() {
        return situacion;
    }

    public StringProperty observacionProperty() {
        return observacion;
    }

    public Double getNotaComoNumero() {
        String texto = nota.get();
        if (texto == null || texto.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(texto.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public String getPonderadoTexto() {
        Double valor = getNotaComoNumero();
        if (valor == null) {
            return "";
        }
        return formatearNota(valor * planCurso.getCurso().getCreditos());
    }

    public ItemNota aItem() {
        SituacionAcademica sit = situacion.get();
        String obs = observacion.get();
        return new ItemNota(planCurso.getId(), getNotaComoNumero(), sit == null ? null : sit.getId(),
                obs == null || obs.isBlank() ? null : obs.trim(), true);
    }

    private static String formatearNota(double valor) {
        if (valor == Math.rint(valor)) {
            return String.valueOf((long) valor);
        }
        return String.valueOf(valor);
    }
}
