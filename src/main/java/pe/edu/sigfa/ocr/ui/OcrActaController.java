package pe.edu.sigfa.ocr.ui;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.imageio.ImageIO;

import javafx.concurrent.Task;
import javafx.embed.swing.SwingFXUtils;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.cell.ComboBoxTableCell;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.repository.EstudianteRepository;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.nota.domain.SituacionAcademica;
import pe.edu.sigfa.nota.service.RegistroAcademicoService;
import pe.edu.sigfa.ocr.service.OcrService;
import pe.edu.sigfa.ocr.service.PalabraReconocida;
import pe.edu.sigfa.ocr.service.ReconocedorActa;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.PlanCurso;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.repository.PlanCursoRepository;
import pe.edu.sigfa.programa.service.CicloService;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.shell.CerrarVistaEvent;
import pe.edu.sigfa.trayectoria.domain.Trayectoria;
import pe.edu.sigfa.trayectoria.service.TrayectoriaService;

/**
 * Importa un Acta Consolidada (tabla de N estudiantes x M cursos)
 * escaneada: el OCR por coordenadas ({@link ReconocedorActa}) precarga una
 * grilla editable y el usuario revisa/corrige antes de guardar -- el
 * guardado reusa exactamente {@link RegistroAcademicoService#guardarMasivo},
 * la misma ruta que ya usan el importador de Excel y el OCR de una sola
 * fila (ver ADR 0001: "el OCR es un asistente de llenado, no un
 * importador automatico").
 *
 * <p>Los cursos del acta deben existir ya en Catalogos academicos --
 * Programa, Plan, Ciclo y Curso nunca se crean desde aqui, igual que el
 * importador de Excel.</p>
 */
@Component
public class OcrActaController {

    private final ProgramaEstudioService programaEstudioService;
    private final PlanEstudioService planEstudioService;
    private final CicloService cicloService;
    private final PeriodoAcademicoService periodoAcademicoService;
    private final PlanCursoRepository planCursoRepository;
    private final RegistroAcademicoService registroAcademicoService;
    private final EstudianteService estudianteService;
    private final EstudianteRepository estudianteRepository;
    private final TrayectoriaService trayectoriaService;
    private final OcrService ocrService;

    @FXML
    private ComboBox<ProgramaEstudio> programaCombo;
    @FXML
    private ComboBox<PlanEstudio> planCombo;
    @FXML
    private ComboBox<Ciclo> cicloCombo;
    @FXML
    private ComboBox<PeriodoAcademico> periodoCombo;
    @FXML
    private HBox mapeoCursosBox;
    @FXML
    private ImageView previewImageView;
    @FXML
    private Label paginaLabel;
    @FXML
    private Button reconocerButton;
    @FXML
    private TableView<FilaActaUI> tabla;
    @FXML
    private TextArea resultadoArea;

    private final List<ComboBox<PlanCurso>> combosMapeoCursos = new ArrayList<>();
    private final List<BufferedImage> paginasCargadas = new ArrayList<>();
    private int paginaActual = -1;
    private int rotacionActual;
    private Map<String, SituacionAcademica> situacionesPorCodigo = Map.of();

    public OcrActaController(ProgramaEstudioService programaEstudioService, PlanEstudioService planEstudioService,
                              CicloService cicloService, PeriodoAcademicoService periodoAcademicoService,
                              PlanCursoRepository planCursoRepository, RegistroAcademicoService registroAcademicoService,
                              EstudianteService estudianteService, EstudianteRepository estudianteRepository,
                              TrayectoriaService trayectoriaService, OcrService ocrService) {
        this.programaEstudioService = programaEstudioService;
        this.planEstudioService = planEstudioService;
        this.cicloService = cicloService;
        this.periodoAcademicoService = periodoAcademicoService;
        this.planCursoRepository = planCursoRepository;
        this.registroAcademicoService = registroAcademicoService;
        this.estudianteService = estudianteService;
        this.estudianteRepository = estudianteRepository;
        this.trayectoriaService = trayectoriaService;
        this.ocrService = ocrService;
    }

    @FXML
    public void initialize() {
        programaCombo.setConverter(convertidor(ProgramaEstudio::getNombre));
        planCombo.setConverter(convertidor(PlanEstudio::getCodigo));
        cicloCombo.setConverter(convertidor(c -> "Ciclo " + c.getNumero() + " - " + c.getNombre()));
        periodoCombo.setConverter(convertidor(PeriodoAcademico::getNombre));

        programaCombo.getItems().setAll(programaEstudioService.listar());
        periodoCombo.getItems().setAll(periodoAcademicoService.listar());

        programaCombo.valueProperty().addListener((obs, antes, programa) -> {
            planCombo.getItems().clear();
            cicloCombo.getItems().clear();
            if (programa != null) {
                planCombo.getItems().setAll(planEstudioService.listarPorPrograma(programa.getId()));
            }
        });
        planCombo.valueProperty().addListener((obs, antes, plan) -> {
            cicloCombo.getItems().clear();
            if (plan != null) {
                cicloCombo.getItems().setAll(cicloService.listarPorPlan(plan.getId()));
            }
        });
        cicloCombo.valueProperty().addListener((obs, antes, ciclo) -> reconstruirMapeoYColumnas(ciclo));

        situacionesPorCodigo = registroAcademicoService.listarSituaciones().stream()
                .collect(java.util.stream.Collectors.toMap(SituacionAcademica::getCodigo,
                        java.util.function.Function.identity(), (a, b) -> a));
    }

    /** D/Destacado, L/Logrado, E/En proceso, I/Inicio, P/Previo al inicio; "T" sigue siendo Retirado. */
    private SituacionAcademica situacionDeTexto(String texto) {
        if (texto.strip().equalsIgnoreCase("T")) {
            return situacionesPorCodigo.get("RETIRADO");
        }
        String codigo = pe.edu.sigfa.ocr.service.LectorSituacion.codigoDe(texto);
        return codigo == null ? null : situacionesPorCodigo.get(codigo);
    }

    private void reconstruirMapeoYColumnas(Ciclo ciclo) {
        mapeoCursosBox.getChildren().clear();
        combosMapeoCursos.clear();
        tabla.getColumns().clear();
        tabla.getItems().clear();

        if (ciclo == null) {
            return;
        }
        List<PlanCurso> planCursos = planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo.getId());
        if (planCursos.isEmpty()) {
            return;
        }

        agregarColumnaTexto("N° Orden", FilaActaUI::ordenNroProperty, 60);
        agregarColumnaTexto("N° Matricula", FilaActaUI::matriculaProperty, 90);
        agregarColumnaTexto("Apellido paterno", FilaActaUI::apellidoPaternoProperty, 110);
        agregarColumnaTexto("Apellido materno", FilaActaUI::apellidoMaternoProperty, 110);
        agregarColumnaTexto("Nombres", FilaActaUI::nombresProperty, 130);

        for (int i = 0; i < planCursos.size(); i++) {
            int indice = i;
            ComboBox<PlanCurso> mapeo = new ComboBox<>();
            mapeo.setConverter(convertidor(pc -> pc.getCurso().getCodigo()));
            mapeo.getItems().setAll(planCursos);
            mapeo.getSelectionModel().select(i);
            mapeo.setPromptText("Columna " + (i + 1));
            combosMapeoCursos.add(mapeo);
            mapeoCursosBox.getChildren().add(
                    new javafx.scene.layout.VBox(2, new Label("Col. " + (i + 1) + ":"), mapeo));

            TableColumn<FilaActaUI, SituacionAcademica> colSituacion =
                    new TableColumn<>(planCursos.get(i).getCurso().getCodigo() + " (sit.)");
            colSituacion.setCellValueFactory(d -> d.getValue().situacionProperty(indice));
            colSituacion.setCellFactory(ComboBoxTableCell.forTableColumn(
                    convertidor(SituacionAcademica::getCodigo),
                    javafx.collections.FXCollections.observableArrayList(registroAcademicoService.listarSituaciones())));
            colSituacion.setOnEditCommit(e -> e.getRowValue().situacionProperty(indice).set(e.getNewValue()));
            colSituacion.setPrefWidth(90);

            TableColumn<FilaActaUI, String> colNota = new TableColumn<>(planCursos.get(i).getCurso().getCodigo() + " (nota)");
            colNota.setCellValueFactory(d -> d.getValue().notaProperty(indice));
            colNota.setCellFactory(TextFieldTableCell.forTableColumn());
            colNota.setOnEditCommit(e -> e.getRowValue().notaProperty(indice).set(e.getNewValue()));
            colNota.setPrefWidth(60);

            tabla.getColumns().addAll(colSituacion, colNota);
        }
    }

    private void agregarColumnaTexto(String titulo, java.util.function.Function<FilaActaUI, javafx.beans.property.StringProperty> propiedad,
                                      double ancho) {
        TableColumn<FilaActaUI, String> columna = new TableColumn<>(titulo);
        columna.setCellValueFactory(d -> propiedad.apply(d.getValue()));
        columna.setCellFactory(TextFieldTableCell.forTableColumn());
        columna.setOnEditCommit(e -> propiedad.apply(e.getRowValue()).set(e.getNewValue()));
        columna.setPrefWidth(ancho);
        tabla.getColumns().add(columna);
    }

    @FXML
    public void onAgregarPagina() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Seleccionar pagina del acta");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Imagenes", "*.png", "*.jpg", "*.jpeg"));
        File archivo = chooser.showOpenDialog(tabla.getScene().getWindow());
        if (archivo == null) {
            return;
        }
        try {
            BufferedImage imagen = ImageIO.read(archivo);
            if (imagen == null) {
                mostrarAdvertencia("El archivo seleccionado no es una imagen valida.");
                return;
            }
            paginasCargadas.add(imagen);
            paginaActual = paginasCargadas.size() - 1;
            rotacionActual = 0;
            mostrarVistaPrevia();
        } catch (java.io.IOException e) {
            mostrarAdvertencia("No se pudo leer la imagen.");
        }
    }

    @FXML
    public void onRotar() {
        if (paginaActual < 0) {
            return;
        }
        rotacionActual = (rotacionActual + 90) % 360;
        mostrarVistaPrevia();
    }

    @FXML
    public void onPaginaAnterior() {
        if (paginaActual > 0) {
            paginaActual--;
            rotacionActual = 0;
            mostrarVistaPrevia();
        }
    }

    @FXML
    public void onPaginaSiguiente() {
        if (paginaActual < paginasCargadas.size() - 1) {
            paginaActual++;
            rotacionActual = 0;
            mostrarVistaPrevia();
        }
    }

    private void mostrarVistaPrevia() {
        BufferedImage rotada = ocrService.rotar(paginasCargadas.get(paginaActual), rotacionActual);
        previewImageView.setImage(SwingFXUtils.toFXImage(rotada, null));
        paginaLabel.setText("Pagina " + (paginaActual + 1) + " de " + paginasCargadas.size());
    }

    @FXML
    public void onReconocer() {
        if (paginasCargadas.isEmpty()) {
            mostrarAdvertencia("Agregue al menos una pagina del acta.");
            return;
        }
        if (combosMapeoCursos.isEmpty()) {
            mostrarAdvertencia("Seleccione Programa, Plan y Ciclo primero (para saber que cursos tiene el acta).");
            return;
        }

        reconocerButton.setDisable(true);
        resultadoArea.setText("Reconociendo texto, un momento...");
        int cantidadCursos = combosMapeoCursos.size();
        // La rotacion elegida en pantalla solo aplicaba a la pagina que se
        // estaba previsualizando; para reconocer TODAS las paginas de una
        // vez se asume que cada una ya quedo en su orientacion correcta
        // (el usuario navega con "Anterior/Siguiente" y gira cada una
        // antes de pasar a la siguiente).
        List<BufferedImage> paginasFinales = List.copyOf(paginasCargadas);

        Task<List<FilaActaUI>> tarea = new Task<>() {
            @Override
            protected List<FilaActaUI> call() {
                List<FilaActaUI> filas = new ArrayList<>();
                for (BufferedImage pagina : paginasFinales) {
                    List<PalabraReconocida> palabras = ocrService.reconocerPalabras(pagina);
                    List<ReconocedorActa.FilaActaDetectada> detectadas = ReconocedorActa.agrupar(palabras, cantidadCursos);
                    for (var detectada : detectadas) {
                        filas.add(FilaActaUI.desde(detectada, OcrActaController.this::situacionDeTexto));
                    }
                }
                return filas;
            }
        };
        tarea.setOnSucceeded(e -> {
            tabla.getItems().setAll(tarea.getValue());
            reconocerButton.setDisable(false);
            resultadoArea.setText(tarea.getValue().size() + " fila(s) detectada(s). Revise y corrija cada "
                    + "celda antes de guardar -- el OCR de esta tabla es un punto de partida, no un resultado final.");
        });
        tarea.setOnFailed(e -> {
            reconocerButton.setDisable(false);
            resultadoArea.clear();
            String mensaje = tarea.getException() instanceof SigfaException se
                    ? se.getMessage() : "No se pudo procesar las imagenes.";
            mostrarAdvertencia(mensaje);
        });
        new Thread(tarea, "sigfa-ocr-acta").start();
    }

    @FXML
    public void onAgregarFila() {
        if (combosMapeoCursos.isEmpty()) {
            mostrarAdvertencia("Seleccione Programa, Plan y Ciclo primero.");
            return;
        }
        tabla.getItems().add(new FilaActaUI(combosMapeoCursos.size()));
    }

    @FXML
    public void onGuardar() {
        ProgramaEstudio programa = programaCombo.getValue();
        PlanEstudio plan = planCombo.getValue();
        PeriodoAcademico periodo = periodoCombo.getValue();
        if (programa == null || plan == null || periodo == null || combosMapeoCursos.isEmpty()) {
            mostrarAdvertencia("Seleccione Programa, Plan, Ciclo y Periodo.");
            return;
        }
        List<Long> planCursoIdPorColumna = combosMapeoCursos.stream()
                .map(c -> c.getValue() == null ? null : c.getValue().getId())
                .toList();
        if (planCursoIdPorColumna.contains(null)) {
            mostrarAdvertencia("Falta indicar el curso de alguna columna.");
            return;
        }

        int guardadas = 0;
        List<String> errores = new ArrayList<>();
        for (FilaActaUI fila : tabla.getItems()) {
            if (!fila.tieneDatos()) {
                continue;
            }
            String descriptor = fila.matriculaProperty().get() + " " + fila.apellidoPaternoProperty().get();
            try {
                Estudiante estudiante = resolverEstudiante(fila);
                Trayectoria trayectoria = resolverTrayectoria(estudiante, programa, plan);
                List<pe.edu.sigfa.nota.service.ItemNota> items = fila.aItems(planCursoIdPorColumna);
                registroAcademicoService.guardarMasivo(trayectoria.getId(), periodo.getId(), items);
                guardadas++;
            } catch (SigfaException e) {
                errores.add(descriptor + ": " + e.getMessage());
            }
        }

        StringBuilder texto = new StringBuilder();
        texto.append("Guardadas: ").append(guardadas).append(" | Con error: ").append(errores.size()).append('\n');
        for (String error : errores) {
            texto.append("  ").append(error).append('\n');
        }
        resultadoArea.setText(texto.toString());
    }

    private Estudiante resolverEstudiante(FilaActaUI fila) {
        String matricula = fila.matriculaProperty().get();
        if (matricula == null || matricula.isBlank()) {
            throw new ValidacionException("Falta el N° de matricula (se usa como DNI y codigo del estudiante).");
        }
        Optional<Estudiante> existente = estudianteRepository.findByDni(matricula)
                .or(() -> estudianteRepository.findByCodigo(matricula));
        if (existente.isPresent()) {
            return existente.get();
        }
        String apellidoPaterno = fila.apellidoPaternoProperty().get();
        if (apellidoPaterno == null || apellidoPaterno.isBlank()) {
            throw new ValidacionException("Falta el apellido paterno (estudiante nuevo).");
        }
        String nombres = fila.nombresProperty().get();
        return estudianteService.crear(matricula, matricula,
                nombres == null || nombres.isBlank() ? apellidoPaterno : nombres, apellidoPaterno,
                fila.apellidoMaternoProperty().get(), null, null, null, null, null);
    }

    private Trayectoria resolverTrayectoria(Estudiante estudiante, ProgramaEstudio programa, PlanEstudio plan) {
        return trayectoriaService.listarPorEstudiante(estudiante.getId()).stream()
                .filter(t -> t.getPlanEstudio().getId().equals(plan.getId()))
                .findFirst()
                .orElseGet(() -> trayectoriaService.iniciar(estudiante.getId(), programa.getId(), plan.getId(), null,
                        "Importado desde Acta Consolidada (OCR)"));
    }

    @FXML
    public void onCerrar() {
        tabla.fireEvent(new CerrarVistaEvent());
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
