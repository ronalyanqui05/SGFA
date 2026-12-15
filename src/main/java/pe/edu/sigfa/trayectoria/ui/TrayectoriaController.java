package pe.edu.sigfa.trayectoria.ui;

import java.time.LocalDate;
import java.util.List;

import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextField;
import javafx.scene.control.cell.CheckBoxTableCell;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.util.StringConverter;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.trayectoria.domain.EstadoTrayectoria;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.service.ConvalidacionService;
import pe.edu.sigfa.trayectoria.service.ConvalidacionService.Equivalencia;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;

@Component
public class TrayectoriaController {

    private final TrayectoriaService trayectoriaService;
    private final ProgramaEstudioService programaEstudioService;
    private final PlanEstudioService planEstudioService;
    private final ConvalidacionService convalidacionService;

    private Estudiante estudiante;

    @FXML
    private Label estudianteLabel;
    @FXML
    private TableView<Trayectoria> tabla;
    @FXML
    private TableColumn<Trayectoria, String> colPrograma;
    @FXML
    private TableColumn<Trayectoria, String> colPlan;
    @FXML
    private TableColumn<Trayectoria, String> colFechas;
    @FXML
    private TableColumn<Trayectoria, String> colEstado;
    @FXML
    private TableColumn<Trayectoria, String> colObservacion;

    public TrayectoriaController(TrayectoriaService trayectoriaService, ProgramaEstudioService programaEstudioService,
                                  PlanEstudioService planEstudioService, ConvalidacionService convalidacionService) {
        this.convalidacionService = convalidacionService;
        this.trayectoriaService = trayectoriaService;
        this.programaEstudioService = programaEstudioService;
        this.planEstudioService = planEstudioService;
    }

    @FXML
    public void initialize() {
        colPrograma.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getPrograma().getNombre()));
        colPlan.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getPlanEstudio().getCodigo()));
        colFechas.setCellValueFactory(d -> new SimpleStringProperty(
                textoFecha(d.getValue().getFechaInicio()) + " - " + textoFecha(d.getValue().getFechaFin())));
        colEstado.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().getEstado().name()));
        colObservacion.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getObservacion() == null ? "" : d.getValue().getObservacion()));
    }

    /** Llamado por NavigationService justo despues de cargar el FXML (ver EstudiantesController.onTrayectoria). */
    public void setEstudiante(Estudiante estudiante) {
        this.estudiante = estudiante;
        estudianteLabel.setText(estudiante.getApellidoPaterno()
                + (estudiante.getApellidoMaterno() == null ? "" : " " + estudiante.getApellidoMaterno())
                + ", " + estudiante.getNombres());
        recargar();
    }

    private void recargar() {
        tabla.getItems().setAll(trayectoriaService.listarPorEstudiante(estudiante.getId()));
    }

    @FXML
    public void onIniciar() {
        mostrarFormularioPlan("Iniciar trayectoria", (programa, plan, fecha, observacion) -> {
            trayectoriaService.iniciar(estudiante.getId(), programa.getId(), plan.getId(), fecha, observacion);
            recargar();
        });
    }

    @FXML
    public void onCambiarPlan() {
        Trayectoria anterior = trayectoriaService.obtenerActiva(estudiante.getId()).orElse(null);
        mostrarFormularioPlan("Cambiar de plan", (programa, plan, fecha, observacion) -> {
            Trayectoria nueva = trayectoriaService.cambiarPlan(estudiante.getId(), programa.getId(), plan.getId(), fecha, observacion);
            recargar();
            // traslado interno: los cursos que ya aprobo y que tambien estan en el plan nuevo se convalidan con la RD
            if (anterior != null && !convalidacionService.proponer(anterior.getId(), nueva.getId()).isEmpty()) {
                abrirConvalidacion(nueva, anterior);
            }
        });
    }

    /** Convalida cursos en una trayectoria ya existente (la fila seleccionada es la de destino). */
    @FXML
    public void onConvalidar() {
        Trayectoria destino = tabla.getSelectionModel().getSelectedItem();
        if (destino == null) {
            mostrarAdvertencia("Seleccione en la tabla la trayectoria NUEVA (la que recibe las convalidaciones).");
            return;
        }
        if (tabla.getItems().stream().noneMatch(t -> !t.getId().equals(destino.getId()))) {
            mostrarAdvertencia("El estudiante no tiene otra trayectoria de la cual convalidar cursos.");
            return;
        }
        abrirConvalidacion(destino, null);
    }

    private static final class FilaEquivalencia {
        final SimpleBooleanProperty marcada = new SimpleBooleanProperty(true);
        final Equivalencia equivalencia;

        FilaEquivalencia(Equivalencia equivalencia) {
            this.equivalencia = equivalencia;
        }
    }

    private void abrirConvalidacion(Trayectoria destino, Trayectoria origenInicial) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Convalidar cursos");
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        ((Button) dialog.getDialogPane().lookupButton(ButtonType.OK)).setText("Convalidar");

        ComboBox<Trayectoria> origenCombo = new ComboBox<>();
        origenCombo.setConverter(convertidor(t -> t.getPrograma().getNombre() + " - " + t.getPlanEstudio().getCodigo()
                + " (" + t.getEstado().name() + ")"));
        origenCombo.getItems().setAll(trayectoriaService.listarPorEstudiante(estudiante.getId()).stream()
                .filter(t -> !t.getId().equals(destino.getId())).toList());
        TextField rdField = new TextField();
        rdField.setPromptText("RD N° 00123-2026");

        TableView<FilaEquivalencia> tablaEq = new TableView<>();
        tablaEq.setEditable(true);
        tablaEq.setPrefHeight(300);
        TableColumn<FilaEquivalencia, Boolean> colMarca = new TableColumn<>("");
        colMarca.setCellValueFactory(d -> d.getValue().marcada);
        colMarca.setCellFactory(CheckBoxTableCell.forTableColumn(colMarca));
        colMarca.setEditable(true);
        colMarca.setPrefWidth(36);
        TableColumn<FilaEquivalencia, String> colCurso = new TableColumn<>("Curso del plan nuevo");
        colCurso.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().equivalencia.cursoDestino()));
        colCurso.setPrefWidth(330);
        TableColumn<FilaEquivalencia, String> colCiclo = new TableColumn<>("Ciclo");
        colCiclo.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(d.getValue().equivalencia.cicloDestino())));
        colCiclo.setPrefWidth(50);
        TableColumn<FilaEquivalencia, String> colNota = new TableColumn<>("Nota");
        colNota.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(Math.round(d.getValue().equivalencia.nota()))));
        colNota.setPrefWidth(50);
        TableColumn<FilaEquivalencia, String> colPeriodo = new TableColumn<>("Periodo");
        colPeriodo.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().equivalencia.periodoOrigen()));
        colPeriodo.setPrefWidth(110);
        tablaEq.getColumns().add(colMarca);
        tablaEq.getColumns().add(colCurso);
        tablaEq.getColumns().add(colCiclo);
        tablaEq.getColumns().add(colNota);
        tablaEq.getColumns().add(colPeriodo);
        Label conteo = new Label("Seleccione la trayectoria de origen.");

        origenCombo.valueProperty().addListener((obs, antes, ahora) -> {
            tablaEq.getItems().clear();
            if (ahora != null) {
                convalidacionService.proponer(ahora.getId(), destino.getId())
                        .forEach(e -> tablaEq.getItems().add(new FilaEquivalencia(e)));
                conteo.setText(tablaEq.getItems().isEmpty()
                        ? "No hay cursos aprobados en esa trayectoria que coincidan por nombre con el plan nuevo."
                        : tablaEq.getItems().size() + " cursos aprobados coinciden por nombre. Solo se convalidan los marcados.");
            }
        });
        if (origenInicial != null) {
            origenCombo.getItems().stream().filter(t -> t.getId().equals(origenInicial.getId())).findFirst()
                    .ifPresent(origenCombo.getSelectionModel()::select);
        } else if (origenCombo.getItems().size() == 1) {
            origenCombo.getSelectionModel().selectFirst();
        }

        VBox contenido = new VBox(10,
                new Label("Plan nuevo: " + destino.getPrograma().getNombre() + " - " + destino.getPlanEstudio().getCodigo()),
                new HBox(8, new Label("Trayectoria de origen:"), origenCombo),
                new HBox(8, new Label("RD de convalidacion:"), rdField),
                tablaEq, conteo);
        contenido.setPadding(new Insets(16));
        dialog.getDialogPane().setContent(contenido);

        // el dialogo no se cierra si falta la RD o algo no valida: se avisa y se queda abierto
        dialog.getDialogPane().lookupButton(ButtonType.OK).addEventFilter(javafx.event.ActionEvent.ACTION, evento -> {
            try {
                if (origenCombo.getValue() == null) {
                    throw new ValidacionException("Seleccione la trayectoria de origen.");
                }
                List<Long> ids = tablaEq.getItems().stream().filter(f -> f.marcada.get())
                        .map(f -> f.equivalencia.planCursoDestinoId()).toList();
                int n = convalidacionService.convalidar(origenCombo.getValue().getId(), destino.getId(), rdField.getText(), ids);
                new Alert(Alert.AlertType.INFORMATION, "Se convalidaron " + n + " cursos.", ButtonType.OK).showAndWait();
            } catch (ValidacionException e) {
                evento.consume();
                mostrarAdvertencia(e.getMessage());
            }
        });
        dialog.showAndWait();
        recargar();
    }

    @FXML
    public void onFinalizar() {
        trayectoriaService.obtenerActiva(estudiante.getId()).ifPresentOrElse(
                activa -> {
                    trayectoriaService.finalizar(activa.getId(), LocalDate.now(), null);
                    recargar();
                },
                () -> mostrarAdvertencia("El estudiante no tiene una trayectoria activa."));
    }

    @FXML
    public void onRetirar() {
        trayectoriaService.obtenerActiva(estudiante.getId()).ifPresentOrElse(
                activa -> {
                    trayectoriaService.retirar(activa.getId(), LocalDate.now(), null);
                    recargar();
                },
                () -> mostrarAdvertencia("El estudiante no tiene una trayectoria activa."));
    }

    /** Corrige Programa/Plan/fecha/observacion de la fila seleccionada -- sin importar su estado. */
    @FXML
    public void onEditar() {
        Trayectoria seleccionada = tabla.getSelectionModel().getSelectedItem();
        if (seleccionada == null) {
            mostrarAdvertencia("Seleccione una trayectoria de la tabla.");
            return;
        }
        mostrarFormularioPlan("Editar trayectoria", seleccionada, (programa, plan, fecha, observacion) -> {
            trayectoriaService.editar(seleccionada.getId(), programa.getId(), plan.getId(), fecha, observacion);
            recargar();
        });
    }

    /** Deshace un Finalizar/Retirar hecho por error. */
    @FXML
    public void onReactivar() {
        Trayectoria seleccionada = tabla.getSelectionModel().getSelectedItem();
        if (seleccionada == null) {
            mostrarAdvertencia("Seleccione una trayectoria de la tabla.");
            return;
        }
        try {
            trayectoriaService.reactivar(seleccionada.getId());
            recargar();
        } catch (ValidacionException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    @FXML
    public void onEliminar() {
        Trayectoria seleccionada = tabla.getSelectionModel().getSelectedItem();
        if (seleccionada == null) {
            mostrarAdvertencia("Seleccione una trayectoria de la tabla.");
            return;
        }
        Alert confirmacion = new Alert(Alert.AlertType.CONFIRMATION,
                "Esto eliminara de forma permanente la trayectoria en el plan '" + seleccionada.getPlanEstudio().getCodigo()
                        + "' y todas las notas registradas en ella.\n\n¿Desea continuar?",
                ButtonType.YES, ButtonType.NO);
        confirmacion.setHeaderText("Eliminar trayectoria");
        if (confirmacion.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) {
            return;
        }
        trayectoriaService.eliminar(seleccionada.getId());
        recargar();
    }

    private void mostrarFormularioPlan(String titulo, AccionPlan accion) {
        mostrarFormularioPlan(titulo, null, accion);
    }

    private void mostrarFormularioPlan(String titulo, Trayectoria existente, AccionPlan accion) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(titulo);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(16));

        ComboBox<ProgramaEstudio> programaCombo = new ComboBox<>();
        programaCombo.setConverter(convertidor(p -> p.getCodigo() + " - " + p.getNombre()));
        programaCombo.getItems().setAll(programaEstudioService.listar());

        ComboBox<PlanEstudio> planCombo = new ComboBox<>();
        planCombo.setConverter(convertidor(p -> p.getCodigo() + " - " + p.getNombre()));
        programaCombo.valueProperty().addListener((obs, anterior, nuevo) -> {
            List<PlanEstudio> planes = nuevo == null ? List.of() : planEstudioService.listarPorPrograma(nuevo.getId());
            planCombo.getItems().setAll(planes);
            if (existente != null && nuevo != null && nuevo.getId().equals(existente.getPrograma().getId())) {
                planes.stream().filter(p -> p.getId().equals(existente.getPlanEstudio().getId())).findFirst()
                        .ifPresentOrElse(planCombo.getSelectionModel()::select,
                                () -> { if (!planes.isEmpty()) { planCombo.getSelectionModel().selectFirst(); } });
            } else if (!planes.isEmpty()) {
                planCombo.getSelectionModel().selectFirst();
            }
        });

        DatePicker fechaPicker = new DatePicker(LocalDate.now());
        TextArea observacionField = new TextArea();
        observacionField.setPrefRowCount(3);

        if (existente != null) {
            fechaPicker.setValue(existente.getFechaInicio());
            observacionField.setText(existente.getObservacion() == null ? "" : existente.getObservacion());
            // Las entidades JPA no sobreescriben equals(): hay que buscar por
            // id en la lista ya cargada, select(objeto) no encontraria nada.
            programaCombo.getItems().stream().filter(p -> p.getId().equals(existente.getPrograma().getId()))
                    .findFirst()
                    // Dispara el listener de arriba, que tambien preselecciona el Plan.
                    .ifPresent(programaCombo.getSelectionModel()::select);
        }

        int fila = 0;
        grid.addRow(fila++, new Label("Programa:"), programaCombo);
        grid.addRow(fila++, new Label("Plan:"), planCombo);
        grid.addRow(fila++, new Label("Fecha:"), fechaPicker);
        grid.addRow(fila, new Label("Observacion:"), observacionField);

        dialog.getDialogPane().setContent(grid);

        dialog.showAndWait().filter(boton -> boton == ButtonType.OK).ifPresent(boton -> {
            if (programaCombo.getValue() == null || planCombo.getValue() == null) {
                mostrarAdvertencia("Seleccione programa y plan.");
                return;
            }
            try {
                accion.ejecutar(programaCombo.getValue(), planCombo.getValue(), fechaPicker.getValue(),
                        observacionField.getText());
            } catch (ValidacionException e) {
                mostrarAdvertencia(e.getMessage());
            }
        });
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

    private String textoFecha(LocalDate fecha) {
        return fecha == null ? "?" : fecha.toString();
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
    }

    @FunctionalInterface
    private interface AccionPlan {
        void ejecutar(ProgramaEstudio programa, PlanEstudio plan, LocalDate fecha, String observacion);
    }
}
