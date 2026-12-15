package pe.edu.sigfa.ocr.ui;

import java.util.ArrayList;
import java.util.List;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

import pe.edu.sigfa.nota.domain.SituacionAcademica;
import pe.edu.sigfa.nota.service.ItemNota;
import pe.edu.sigfa.ocr.service.ReconocedorActa.FilaActaDetectada;

/**
 * Envoltorio editable (propiedades JavaFX) para una fila de estudiante de
 * un Acta Consolidada, precargada por OCR -- igual que {@code FilaNotaUI}
 * para el registro de notas manual, pero con una columna de situacion/nota
 * por cada uno de los N cursos del acta en vez de uno solo.
 */
public class FilaActaUI {

    private final StringProperty ordenNro = new SimpleStringProperty("");
    private final StringProperty matricula = new SimpleStringProperty("");
    private final StringProperty apellidoPaterno = new SimpleStringProperty("");
    private final StringProperty apellidoMaterno = new SimpleStringProperty("");
    private final StringProperty nombres = new SimpleStringProperty("");
    private final List<ObjectProperty<SituacionAcademica>> situaciones;
    private final List<StringProperty> notas;

    public FilaActaUI(int cantidadCursos) {
        situaciones = new ArrayList<>(cantidadCursos);
        notas = new ArrayList<>(cantidadCursos);
        for (int i = 0; i < cantidadCursos; i++) {
            situaciones.add(new SimpleObjectProperty<>());
            notas.add(new SimpleStringProperty(""));
        }
    }

    /** Arma la fila a partir de lo que detecto el OCR; {@code situacionDe} traduce el texto de la celda (letra o palabra). */
    public static FilaActaUI desde(FilaActaDetectada detectada,
                                    java.util.function.Function<String, SituacionAcademica> situacionDe) {
        FilaActaUI fila = new FilaActaUI(detectada.notasPorCurso().size());
        fila.ordenNro.set(vacioSiNulo(detectada.ordenNro()));
        fila.matricula.set(vacioSiNulo(detectada.matricula()));
        fila.apellidoPaterno.set(vacioSiNulo(detectada.apellidoPaterno()));
        fila.apellidoMaterno.set(vacioSiNulo(detectada.apellidoMaterno()));
        fila.nombres.set(vacioSiNulo(detectada.nombres()));
        for (int i = 0; i < detectada.notasPorCurso().size(); i++) {
            var notaCurso = detectada.notasPorCurso().get(i);
            if (notaCurso.situacionTexto() != null) {
                fila.situaciones.get(i).set(situacionDe.apply(notaCurso.situacionTexto()));
            }
            fila.notas.get(i).set(vacioSiNulo(notaCurso.notaTexto()));
        }
        return fila;
    }

    private static String vacioSiNulo(String texto) {
        return texto == null ? "" : texto;
    }

    public StringProperty ordenNroProperty() {
        return ordenNro;
    }

    public StringProperty matriculaProperty() {
        return matricula;
    }

    public StringProperty apellidoPaternoProperty() {
        return apellidoPaterno;
    }

    public StringProperty apellidoMaternoProperty() {
        return apellidoMaterno;
    }

    public StringProperty nombresProperty() {
        return nombres;
    }

    public ObjectProperty<SituacionAcademica> situacionProperty(int curso) {
        return situaciones.get(curso);
    }

    public StringProperty notaProperty(int curso) {
        return notas.get(curso);
    }

    public int cantidadCursos() {
        return notas.size();
    }

    public boolean tieneDatos() {
        return !matricula.get().isBlank() || !apellidoPaterno.get().isBlank() || !nombres.get().isBlank();
    }

    private Double notaComoNumero(int curso) {
        String texto = notas.get(curso).get();
        if (texto == null || texto.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(texto.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Un {@link ItemNota} por cada curso con situacion elegida (los que quedaron sin situacion se omiten). */
    public List<ItemNota> aItems(List<Long> planCursoIdPorColumna) {
        List<ItemNota> items = new ArrayList<>();
        for (int i = 0; i < cantidadCursos(); i++) {
            SituacionAcademica situacion = situaciones.get(i).get();
            if (situacion == null) {
                continue;
            }
            items.add(new ItemNota(planCursoIdPorColumna.get(i), notaComoNumero(i), situacion.getId(), null));
        }
        return items;
    }
}
