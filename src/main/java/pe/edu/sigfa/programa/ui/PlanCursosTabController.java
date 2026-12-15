package pe.edu.sigfa.programa.ui;

import java.util.List;

import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.util.StringConverter;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.Curso;
import pe.edu.sigfa.programa.domain.PlanCurso;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.service.CicloService;
import pe.edu.sigfa.programa.service.CursoService;
import pe.edu.sigfa.programa.service.PlanCursoService;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.shell.ComboBoxUtil;
import pe.edu.sigfa.shell.Refrescable;

@Component
public class PlanCursosTabController implements Refrescable {

    private final ProgramaEstudioService programaEstudioService;
    private final PlanEstudioService planEstudioService;
    private final CicloService cicloService;
    private final CursoService cursoService;
    private final PlanCursoService planCursoService;

    @FXML
    private ComboBox<ProgramaEstudio> programaCombo;
    @FXML
    private ComboBox<PlanEstudio> planCombo;
    @FXML
    private ComboBox<Ciclo> cicloCombo;
    @FXML
    private ComboBox<Curso> cursoCombo;
    @FXML
    private TextField ordenField;
    @FXML
    private CheckBox obligatorioCheck;
    @FXML
    private TableView<PlanCurso> tabla;
    @FXML
    private TableColumn<PlanCurso, String> colCurso;
    @FXML
    private TableColumn<PlanCurso, String> colCreditos;
    @FXML
    private TableColumn<PlanCurso, String> colOrden;
    @FXML
    private TableColumn<PlanCurso, String> colObligatorio;

    public PlanCursosTabController(ProgramaEstudioService programaEstudioService, PlanEstudioService planEstudioService,
                                    CicloService cicloService, CursoService cursoService,
                                    PlanCursoService planCursoService) {
        this.programaEstudioService = programaEstudioService;
        this.planEstudioService = planEstudioService;
        this.cicloService = cicloService;
        this.cursoService = cursoService;
        this.planCursoService = planCursoService;
    }

    @FXML
    public void initialize() {
        programaCombo.setConverter(convertidor(p -> p.getCodigo() + " - " + p.getNombre()));
        planCombo.setConverter(convertidor(p -> p.getCodigo() + " - " + p.getNombre()));
        cicloCombo.setConverter(convertidor(c -> "Ciclo " + c.getNumero() + " - " + c.getNombre()));
        cursoCombo.setConverter(convertidor(c -> c.getCodigo() + " - " + c.getNombre()));

        colCurso.setCellValueFactory(d -> new SimpleStringProperty(
                d.getValue().getCurso().getCodigo() + " - " + d.getValue().getCurso().getNombre()));
        colCreditos.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(d.getValue().getCurso().getCreditos())));
        colOrden.setCellValueFactory(d -> new SimpleStringProperty(String.valueOf(d.getValue().getOrden())));
        colObligatorio.setCellValueFactory(d -> new SimpleStringProperty(d.getValue().isObligatorio() ? "Si" : "No"));

        cursoCombo.getItems().setAll(cursoService.listar());
        programaCombo.getItems().setAll(programaEstudioService.listar());
        programaCombo.valueProperty().addListener((obs, anterior, nuevo) -> recargarPlanes());
        planCombo.valueProperty().addListener((obs, anterior, nuevo) -> recargarCiclos());
        cicloCombo.valueProperty().addListener((obs, anterior, nuevo) -> recargarAsignaciones());
        if (!programaCombo.getItems().isEmpty()) {
            programaCombo.getSelectionModel().selectFirst();
        }
    }

    private void recargarPlanes() {
        ProgramaEstudio programa = programaCombo.getValue();
        planCombo.getItems().setAll(programa == null ? List.of() : planEstudioService.listarPorPrograma(programa.getId()));
        if (!planCombo.getItems().isEmpty()) {
            planCombo.getSelectionModel().selectFirst();
        } else {
            recargarCiclos();
        }
    }

    private void recargarCiclos() {
        PlanEstudio plan = planCombo.getValue();
        cicloCombo.getItems().setAll(plan == null ? List.of() : cicloService.listarPorPlan(plan.getId()));
        if (!cicloCombo.getItems().isEmpty()) {
            cicloCombo.getSelectionModel().selectFirst();
        } else {
            recargarAsignaciones();
        }
    }

    private void recargarAsignaciones() {
        Ciclo ciclo = cicloCombo.getValue();
        tabla.getItems().setAll(ciclo == null ? List.of() : planCursoService.listarPorCiclo(ciclo.getId()));
    }

    /**
     * Se llama al entrar a esta pestana: Programa/Plan/Ciclo/Curso pudieron
     * crearse en otras pestanas mientras esta ya estaba cargada.
     */
    @Override
    public void refrescarAlMostrar() {
        ComboBoxUtil.reemplazarPreservandoSeleccion(cursoCombo, cursoService.listar());
        ComboBoxUtil.reemplazarPreservandoSeleccion(programaCombo, programaEstudioService.listar());
        recargarPlanes();
    }

    @FXML
    public void onAgregar() {
        PlanEstudio plan = planCombo.getValue();
        Ciclo ciclo = cicloCombo.getValue();
        Curso curso = cursoCombo.getValue();
        if (plan == null || ciclo == null || curso == null) {
            mostrarAdvertencia("Seleccione plan, ciclo y curso.");
            return;
        }

        try {
            int orden = ordenField.getText() == null || ordenField.getText().isBlank()
                    ? 0 : Integer.parseInt(ordenField.getText().trim());
            planCursoService.asignar(plan.getId(), ciclo.getId(), curso.getId(), orden, obligatorioCheck.isSelected());
            recargarAsignaciones();
        } catch (NumberFormatException e) {
            mostrarAdvertencia("Ingrese un numero valido para el orden.");
        } catch (ValidacionException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    @FXML
    public void onQuitar() {
        PlanCurso seleccionado = tabla.getSelectionModel().getSelectedItem();
        if (seleccionado == null) {
            mostrarAdvertencia("Seleccione una asignacion.");
            return;
        }
        try {
            planCursoService.quitar(seleccionado.getId());
            recargarAsignaciones();
        } catch (ValidacionException e) {
            mostrarAdvertencia(e.getMessage());
        }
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
}
