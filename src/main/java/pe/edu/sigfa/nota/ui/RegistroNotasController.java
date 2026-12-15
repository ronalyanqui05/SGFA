package pe.edu.sigfa.nota.ui;

import java.util.List;

import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.cell.ComboBoxTableCell;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.util.StringConverter;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.nota.domain.SituacionAcademica;
import pe.edu.sigfa.nota.service.EscalaLiteral;
import pe.edu.sigfa.nota.service.RegistroAcademicoService;
import pe.edu.sigfa.nota.service.ResultadoPromedio;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.service.CicloService;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;

@Component
public class RegistroNotasController {

    private final TrayectoriaService trayectoriaService;
    private final PeriodoAcademicoService periodoAcademicoService;
    private final CicloService cicloService;
    private final RegistroAcademicoService registroAcademicoService;
    private final pe.edu.sigfa.nota.service.ClaveEdicionNotasService claveEdicionService;

    private Estudiante estudiante;
    private List<SituacionAcademica> situaciones;

    @FXML
    private javafx.scene.control.Label estudianteLabel;
    @FXML
    private ComboBox<Trayectoria> trayectoriaCombo;
    @FXML
    private ComboBox<PeriodoAcademico> periodoCombo;
    @FXML
    private ComboBox<Ciclo> cicloCombo;
    @FXML
    private TableView<FilaNotaUI> tabla;
    @FXML
    private TableColumn<FilaNotaUI, String> colCurso;
    @FXML
    private TableColumn<FilaNotaUI, String> colCreditos;
    @FXML
    private TableColumn<FilaNotaUI, String> colNota;
    @FXML
    private TableColumn<FilaNotaUI, SituacionAcademica> colSituacion;
    @FXML
    private TableColumn<FilaNotaUI, String> colObservacion;
    @FXML
    private TableColumn<FilaNotaUI, String> colPonderado;
    @FXML
    private javafx.scene.control.Label totalesLabel;

    public RegistroNotasController(TrayectoriaService trayectoriaService, PeriodoAcademicoService periodoAcademicoService,
                                    CicloService cicloService, RegistroAcademicoService registroAcademicoService,
                                    pe.edu.sigfa.nota.service.ClaveEdicionNotasService claveEdicionService) {
        this.claveEdicionService = claveEdicionService;
        this.trayectoriaService = trayectoriaService;
        this.periodoAcademicoService = periodoAcademicoService;
        this.cicloService = cicloService;
        this.registroAcademicoService = registroAcademicoService;
    }

    @FXML
    public void initialize() {
        trayectoriaCombo.setConverter(convertidor(t -> t.getPlanEstudio().getCodigo() + " (" + t.getEstado() + ")"));
        periodoCombo.setConverter(convertidor(PeriodoAcademico::getNombre));
        cicloCombo.setConverter(convertidor(c -> "Ciclo " + c.getNumero() + " - " + c.getNombre()));

        colCurso.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getPlanCurso().getCurso().getCodigo() + " - " + d.getValue().getPlanCurso().getCurso().getNombre()));
        colCreditos.setCellValueFactory(d -> new SimpleStringProperty(
                String.valueOf(d.getValue().getPlanCurso().getCurso().getCreditos())));
        colPonderado.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getPonderadoTexto()));

        colNota.setCellValueFactory(d -> d.getValue().notaProperty());
        colNota.setCellFactory(columna -> new CeldaTextoConfirmaAlPerderFoco<>());
        colNota.setOnEditCommit(evento -> {
            FilaNotaUI fila = evento.getRowValue();
            fila.notaProperty().set(evento.getNewValue());
            autocompletarSituacion(fila);
            actualizarTotales();
        });

        colObservacion.setCellValueFactory(d -> d.getValue().observacionProperty());
        colObservacion.setCellFactory(columna -> new CeldaTextoConfirmaAlPerderFoco<>());
        colObservacion.setOnEditCommit(evento -> evento.getRowValue().observacionProperty().set(evento.getNewValue()));

        periodoCombo.getItems().setAll(periodoAcademicoService.listar());

        trayectoriaCombo.valueProperty().addListener((obs, anterior, nuevo) -> cargarCiclos());
        cicloCombo.valueProperty().addListener((obs, anterior, nuevo) -> cargarGrilla());
        periodoCombo.valueProperty().addListener((obs, anterior, nuevo) -> cargarGrilla());
    }

    public void setEstudiante(Estudiante estudiante) {
        this.estudiante = estudiante;
        estudianteLabel.setText(estudiante.getApellidoPaterno()
                + (estudiante.getApellidoMaterno() == null ? "" : " " + estudiante.getApellidoMaterno())
                + ", " + estudiante.getNombres());

        situaciones = registroAcademicoService.listarSituaciones();
        colSituacion.setCellValueFactory(d -> d.getValue().situacionProperty());
        colSituacion.setCellFactory(ComboBoxTableCell.forTableColumn(
                convertidor(SituacionAcademica::getNombre), FXCollections.observableArrayList(situaciones)));
        colSituacion.setOnEditCommit(evento -> {
            evento.getRowValue().situacionProperty().set(evento.getNewValue());
            actualizarTotales();
        });

        trayectoriaCombo.getItems().setAll(trayectoriaService.listarPorEstudiante(estudiante.getId()));
        if (!trayectoriaCombo.getItems().isEmpty()) {
            trayectoriaCombo.getSelectionModel().selectFirst();
        }
        if (!periodoCombo.getItems().isEmpty()) {
            periodoCombo.getSelectionModel().selectFirst();
        }
    }

    private void cargarCiclos() {
        Trayectoria trayectoria = trayectoriaCombo.getValue();
        List<Ciclo> ciclos = trayectoria == null
                ? List.of() : cicloService.listarPorPlan(trayectoria.getPlanEstudio().getId());
        cicloCombo.getItems().setAll(ciclos);
        if (!ciclos.isEmpty()) {
            cicloCombo.getSelectionModel().selectFirst();
        } else {
            cargarGrilla();
        }
    }

    private void cargarGrilla() {
        Trayectoria trayectoria = trayectoriaCombo.getValue();
        Ciclo ciclo = cicloCombo.getValue();
        PeriodoAcademico periodo = periodoCombo.getValue();
        if (trayectoria == null || ciclo == null || periodo == null) {
            tabla.getItems().clear();
            totalesLabel.setText("");
            return;
        }
        tabla.getItems().setAll(registroAcademicoService
                .listarParaRegistro(trayectoria.getId(), ciclo.getId(), periodo.getId())
                .stream().map(FilaNotaUI::new).toList());
        actualizarTotales();
    }

    /**
     * Apenas se tipea la nota, la Situacion se autocompleta sola segun la
     * escala literal (Destacado/Logrado/En proceso/Inicio/Previo al
     * inicio, ver EscalaLiteral) -- el usuario puede igual elegir otra
     * situacion a mano despues (p.ej. Retirado, Convalidado) desde la
     * misma celda, que no se vuelve a tocar sola mientras no cambie la nota.
     */
    private void autocompletarSituacion(FilaNotaUI fila) {
        String codigo = EscalaLiteral.codigoPara(fila.getNotaComoNumero());
        situaciones.stream().filter(s -> s.getCodigo().equals(codigo)).findFirst()
                .ifPresent(s -> fila.situacionProperty().set(s));
    }

    private void actualizarTotales() {
        tabla.refresh();
        Trayectoria trayectoria = trayectoriaCombo.getValue();
        Ciclo ciclo = cicloCombo.getValue();
        PeriodoAcademico periodo = periodoCombo.getValue();
        if (trayectoria == null || ciclo == null || periodo == null) {
            return;
        }
        ResultadoPromedio resultado = registroAcademicoService.calcularPromedio(
                trayectoria.getId(), ciclo.getId(), periodo.getId());
        String promedioTexto = resultado.promedio() == null ? "sin cursos registrados aun"
                : String.format("%.2f", resultado.promedio());
        totalesLabel.setText("Total creditos: " + resultado.totalCreditos()
                + "  |  Suma ponderada: " + resultado.sumaPonderada()
                + "  |  Promedio ponderado: " + promedioTexto);
    }

    @FXML
    public void onGuardar() {
        Trayectoria trayectoria = trayectoriaCombo.getValue();
        PeriodoAcademico periodo = periodoCombo.getValue();
        if (trayectoria == null || periodo == null) {
            mostrarAdvertencia("Seleccione trayectoria y periodo.");
            return;
        }
        // Lo que no se puede guardar se avisa, en vez de ignorarlo en silencio: una nota que no es un numero se guardaria en blanco
        // y una fila con nota u observacion pero sin situacion se descartaria.
        java.util.List<String> problemas = new java.util.ArrayList<>();
        for (FilaNotaUI fila : tabla.getItems()) {
            String curso = fila.getPlanCurso().getCurso().getNombre();
            String nota = fila.notaProperty().get();
            String obs = fila.observacionProperty().get();
            boolean hayNota = nota != null && !nota.isBlank();
            boolean hayObs = obs != null && !obs.isBlank();
            if (hayNota && fila.getNotaComoNumero() == null) {
                problemas.add(curso + ": la nota \"" + nota + "\" no es un numero.");
            } else if ((hayNota || hayObs) && fila.situacionProperty().get() == null) {
                problemas.add(curso + ": tiene " + (hayNota ? "nota" : "observacion") + " pero falta elegir la situacion.");
            }
        }
        if (!problemas.isEmpty()) {
            mostrarAdvertencia("No se guardo. Corrija esto y vuelva a guardar:\n\n" + String.join("\n", problemas));
            return;
        }
        List<pe.edu.sigfa.nota.service.ItemNota> items = tabla.getItems().stream().map(FilaNotaUI::aItem).toList();
        try {
            // Agregar notas nuevas no pide contrasena; modificar una nota ya registrada, si.
            int ediciones = registroAcademicoService.contarEdiciones(trayectoria.getId(), periodo.getId(), items);
            String clave = null;
            if (ediciones > 0) {
                if (!claveEdicionService.estaDefinida()) {
                    mostrarAdvertencia("La clave de edicion de notas aun no esta definida.\n"
                            + "El administrador debe definirla en Administracion > Clave de edicion de notas.");
                    return;
                }
                clave = pedirClave(ediciones);
                if (clave == null) {
                    return;   // cancelo: no se guarda nada
                }
            }
            registroAcademicoService.guardarMasivoVerificado(trayectoria.getId(), periodo.getId(), items, clave);
            cargarGrilla();
            mostrarInfo("Notas guardadas.");
        } catch (ValidacionException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    /** Pide la clave de edicion de notas (no la contrasena de acceso). Devuelve null si se cancela. */
    private String pedirClave(int ediciones) {
        javafx.scene.control.Dialog<String> dialogo = new javafx.scene.control.Dialog<>();
        dialogo.setTitle("Confirmar edicion de notas");
        dialogo.setHeaderText("Va a modificar " + ediciones + (ediciones == 1 ? " nota ya registrada" : " notas ya registradas")
                + ".\nIngrese la clave de edicion de notas para continuar.");
        dialogo.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        javafx.scene.control.PasswordField campo = new javafx.scene.control.PasswordField();
        campo.setPromptText("Clave de edicion de notas");
        javafx.scene.layout.VBox contenido = new javafx.scene.layout.VBox(8, campo);
        contenido.setPadding(new javafx.geometry.Insets(12));
        dialogo.getDialogPane().setContent(contenido);
        javafx.application.Platform.runLater(campo::requestFocus);
        dialogo.setResultConverter(boton -> boton == ButtonType.OK ? campo.getText() : null);
        return dialogo.showAndWait().orElse(null);
    }

    private <T> StringConverter<T> convertidor(java.util.function.Function<T, String> textoDe) {
        return new StringConverter<>() {
            @Override
            public String toString(T objeto) {
                return objeto == null ? "" : textoDe.apply(objeto);
            }

            @Override
            public T fromString(String s) {
                return null;
            }
        };
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }

    private void mostrarInfo(String mensaje) {
        new Alert(Alert.AlertType.INFORMATION, mensaje, ButtonType.OK).showAndWait();
    }
}
