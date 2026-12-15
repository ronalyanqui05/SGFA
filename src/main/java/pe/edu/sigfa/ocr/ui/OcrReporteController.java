package pe.edu.sigfa.ocr.ui;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import javax.imageio.ImageIO;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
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
import javafx.scene.control.TextField;
import javafx.scene.control.cell.ComboBoxTableCell;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.scene.image.ImageView;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.common.exception.ValidacionException;
import pe.edu.sigfa.estudiante.domain.Estudiante;
import pe.edu.sigfa.estudiante.repository.EstudianteRepository;
import pe.edu.sigfa.estudiante.service.EstudianteService;
import pe.edu.sigfa.nota.domain.SituacionAcademica;
import pe.edu.sigfa.nota.service.EscalaLiteral;
import pe.edu.sigfa.nota.service.ItemNota;
import pe.edu.sigfa.nota.service.RegistroAcademicoService;
import pe.edu.sigfa.nota.service.ResultadoPromedio;
import pe.edu.sigfa.ocr.service.EmparejadorNombres;
import pe.edu.sigfa.ocr.service.OcrService;
import pe.edu.sigfa.ocr.service.ReconocedorReporteCalificaciones;
import pe.edu.sigfa.ocr.service.ResolutorReporte;
import pe.edu.sigfa.ocr.service.ResolutorReporte.Propuesta;
import pe.edu.sigfa.ocr.service.ReconocedorReporteCalificaciones.CursoDetectado;
import pe.edu.sigfa.ocr.service.ReconocedorReporteCalificaciones.ReporteDetectado;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.periodo.service.PeriodoAcademicoService;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.EstadoPlanEstudio;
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
 * Importa el "Reporte de calificaciones de cursos y modulos" escaneado de UN
 * estudiante (datos del estudiante + cursos por nombre + nota). El OCR
 * pre-llena el formulario y la tabla; el usuario revisa y confirma, y el
 * guardado reusa {@link RegistroAcademicoService#guardarMasivo} igual que
 * el importador de Excel y el de actas (el OCR es un asistente de llenado,
 * no un importador automatico, ver ADR 0001).
 *
 * <p>Si el estudiante ya existe (por N° de matricula = DNI/codigo) no se
 * crea ni se toca: solo se agregan las notas a su trayectoria, en el
 * ciclo y periodo indicados. Programa, plan, ciclo, periodo y cursos nunca
 * se crean desde aqui.</p>
 */
@Component
@Scope("prototype")
public class OcrReporteController {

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
    private final ResolutorReporte resolutor;

    @FXML
    private TextField matriculaField;
    @FXML
    private TextField paternoField;
    @FXML
    private TextField maternoField;
    @FXML
    private TextField nombresField;
    @FXML
    private ComboBox<ProgramaEstudio> programaCombo;
    @FXML
    private ComboBox<PlanEstudio> planCombo;
    @FXML
    private ComboBox<Ciclo> cicloCombo;
    @FXML
    private ComboBox<PeriodoAcademico> periodoCombo;
    @FXML
    private Label estadoEstudianteLabel;
    @FXML
    private ImageView previewImageView;
    @FXML
    private Button reconocerButton;
    @FXML
    private TableView<FilaCurso> tabla;
    @FXML
    private TextArea resultadoArea;

    private final ObservableList<PlanCurso> planCursosDelCiclo = FXCollections.observableArrayList();
    private BufferedImage imagenOriginal;
    private int rotacion;
    private Double promedioReporte;
    private Map<String, SituacionAcademica> situacionesPorCodigo = Map.of();
    /** Se llama tras guardar con exito; la usa la importacion de un PDF para marcar la hoja como guardada. */
    private Runnable alGuardar;

    public OcrReporteController(ProgramaEstudioService programaEstudioService, PlanEstudioService planEstudioService,
                                 CicloService cicloService, PeriodoAcademicoService periodoAcademicoService,
                                 PlanCursoRepository planCursoRepository, RegistroAcademicoService registroAcademicoService,
                                 EstudianteService estudianteService, EstudianteRepository estudianteRepository,
                                 TrayectoriaService trayectoriaService, OcrService ocrService, ResolutorReporte resolutor) {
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
        this.resolutor = resolutor;
    }

    @FXML
    public void initialize() {
        programaCombo.setConverter(convertidor(ProgramaEstudio::getNombre));
        planCombo.setConverter(convertidor(p -> p.getCodigo() + " - " + p.getNombre()));
        cicloCombo.setConverter(convertidor(c -> "Ciclo " + c.getNumero() + " - " + c.getNombre()));
        periodoCombo.setConverter(convertidor(PeriodoAcademico::getNombre));

        programaCombo.getItems().setAll(programaEstudioService.listar());
        periodoCombo.getItems().setAll(periodoAcademicoService.listar());
        situacionesPorCodigo = registroAcademicoService.listarSituaciones().stream()
                .collect(Collectors.toMap(SituacionAcademica::getCodigo, Function.identity(), (a, b) -> a));

        programaCombo.valueProperty().addListener((obs, antes, programa) -> {
            planCombo.getItems().clear();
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
        cicloCombo.valueProperty().addListener((obs, antes, ciclo) -> alCambiarCiclo(ciclo));
        matriculaField.textProperty().addListener((obs, antes, texto) -> actualizarEstadoEstudiante());

        construirColumnas();
        actualizarEstadoEstudiante();
    }

    private void construirColumnas() {
        TableColumn<FilaCurso, String> colDetectado = new TableColumn<>("Curso en el reporte");
        colDetectado.setCellValueFactory(d -> d.getValue().cursoDetectado);
        colDetectado.setPrefWidth(330);

        TableColumn<FilaCurso, PlanCurso> colPlan = new TableColumn<>("Curso del plan (en este ciclo)");
        colPlan.setCellValueFactory(d -> d.getValue().planCurso);
        colPlan.setCellFactory(ComboBoxTableCell.forTableColumn(
                convertidor(pc -> pc.getCurso().getCodigo() + " - " + pc.getCurso().getNombre()), planCursosDelCiclo));
        colPlan.setOnEditCommit(e -> e.getRowValue().planCurso.set(e.getNewValue()));
        colPlan.setPrefWidth(380);

        TableColumn<FilaCurso, String> colNota = new TableColumn<>("Nota");
        colNota.setCellValueFactory(d -> d.getValue().nota);
        colNota.setCellFactory(TextFieldTableCell.forTableColumn());
        colNota.setOnEditCommit(e -> e.getRowValue().nota.set(e.getNewValue()));
        colNota.setPrefWidth(70);

        TableColumn<FilaCurso, SituacionAcademica> colSituacion = new TableColumn<>("Situacion (leida / segun la nota)");
        colSituacion.setCellValueFactory(d -> d.getValue().situacion);
        colSituacion.setCellFactory(ComboBoxTableCell.forTableColumn(convertidor(SituacionAcademica::getNombre),
                FXCollections.observableArrayList(situacionesPorCodigo.values().stream()
                        .sorted(java.util.Comparator.comparing(SituacionAcademica::getNombre)).toList())));
        colSituacion.setOnEditCommit(e -> {
            e.getRowValue().situacionManual = true;
            e.getRowValue().situacion.set(e.getNewValue());
        });
        colSituacion.setPrefWidth(190);

        tabla.getColumns().addAll(colDetectado, colPlan, colNota, colSituacion);
    }

    /** La situacion que corresponde a una nota segun la escala literal (null si no hay nota). */
    private SituacionAcademica situacionPorNota(Double nota) {
        return nota == null ? null : situacionesPorCodigo.get(EscalaLiteral.codigoPara(nota));
    }

    // ---- imagen -------------------------------------------------------------

    @FXML
    public void onElegirImagen() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Seleccionar reporte de calificaciones");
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
            imagenOriginal = imagen;
            rotacion = 0;
            mostrarVistaPrevia();
        } catch (java.io.IOException e) {
            mostrarAdvertencia("No se pudo leer la imagen.");
        }
    }

    @FXML
    public void onRotar() {
        if (imagenOriginal == null) {
            return;
        }
        rotacion = (rotacion + 90) % 360;
        mostrarVistaPrevia();
    }

    private void mostrarVistaPrevia() {
        previewImageView.setImage(SwingFXUtils.toFXImage(ocrService.rotar(imagenOriginal, rotacion), null));
    }

    // ---- reconocimiento ------------------------------------------------------

    @FXML
    public void onReconocer() {
        if (imagenOriginal == null) {
            mostrarAdvertencia("Elija primero la imagen del reporte.");
            return;
        }
        reconocerButton.setDisable(true);
        resultadoArea.setText("Reconociendo texto, un momento...");
        BufferedImage imagen = ocrService.rotar(imagenOriginal, rotacion);

        Task<ReporteDetectado> tarea = new Task<>() {
            @Override
            protected ReporteDetectado call() {
                return ReconocedorReporteCalificaciones.reconocer(ocrService.reconocerPalabrasTabla(imagen));
            }
        };
        tarea.setOnSucceeded(e -> {
            reconocerButton.setDisable(false);
            aplicarReporte(tarea.getValue());
        });
        tarea.setOnFailed(e -> {
            reconocerButton.setDisable(false);
            resultadoArea.clear();
            mostrarAdvertencia(tarea.getException() instanceof SigfaException se
                    ? se.getMessage() : "No se pudo procesar la imagen.");
        });
        new Thread(tarea, "sigfa-ocr-reporte").start();
    }

    /**
     * Abre la pantalla con una hoja que ya se leyo (la importacion de un PDF con muchas): muestra su imagen y rellena
     * todo sin volver a reconocerla. Se llama justo despues de cargar la pantalla.
     */
    public void precargar(BufferedImage imagen, ReporteDetectado detectado, Runnable alGuardar) {
        this.imagenOriginal = imagen;
        this.rotacion = 0;
        this.alGuardar = alGuardar;
        mostrarVistaPrevia();
        aplicarReporte(detectado);
    }

    private void aplicarReporte(ReporteDetectado r) {
        Propuesta p = resolutor.proponer(r);
        promedioReporte = r.promedioReporte();
        matriculaField.setText(vacioSiNulo(p.matricula()));
        paternoField.setText(vacioSiNulo(p.apellidoPaterno()));
        maternoField.setText(vacioSiNulo(p.apellidoMaterno()));
        nombresField.setText(vacioSiNulo(p.nombres()));

        // Se cargan primero los cursos detectados: el listener del ciclo los empareja al elegirlo.
        tabla.getItems().setAll(r.cursos().stream()
                .map(c -> FilaCurso.desde(c, this::situacionPorNota, situacionesPorCodigo.get(c.situacion()))).toList());

        if (p.programa() != null) {
            programaCombo.getItems().stream().filter(x -> x.getId().equals(p.programa().getId())).findFirst()
                    .ifPresent(programaCombo::setValue);
        }
        if (p.plan() != null) {
            planCombo.getItems().stream().filter(x -> x.getId().equals(p.plan().getId())).findFirst()
                    .ifPresent(planCombo::setValue);
        }
        if (p.ciclo() != null) {
            cicloCombo.getItems().stream().filter(x -> x.getId().equals(p.ciclo().getId())).findFirst()
                    .ifPresent(cicloCombo::setValue);
        }
        if (p.periodo() != null) {
            periodoCombo.getItems().stream().filter(x -> x.getId().equals(p.periodo().getId())).findFirst()
                    .ifPresent(periodoCombo::setValue);
        }

        StringBuilder texto = new StringBuilder();
        texto.append(r.cursos().size()).append(" curso(s) leidos, ").append(p.cursosEmparejados())
                .append(" emparejado(s) con el plan. Revise y corrija todo antes de guardar.\n");
        if (r.promedioReporte() != null) {
            texto.append("Promedio ponderado impreso en el reporte: ").append(r.promedioReporte()).append('\n');
        }
        p.avisos().forEach(a -> texto.append("  - ").append(a).append('\n'));
        p.notas().forEach(n -> texto.append("  (i) ").append(n).append('\n'));
        resultadoArea.setText(texto.toString());
    }

    private void alCambiarCiclo(Ciclo ciclo) {
        planCursosDelCiclo.setAll(ciclo == null ? List.of() : planCursoRepository.findByCicloIdOrderByOrdenAsc(ciclo.getId()));
        for (FilaCurso fila : tabla.getItems()) {
            if (fila.cursoDetectado.get().isBlank()) {
                continue; // fila agregada a mano: conserva lo que el usuario eligio
            }
            fila.planCurso.set(EmparejadorNombres.mejorCoincidencia(fila.cursoDetectado.get(), planCursosDelCiclo,
                    pc -> pc.getCurso().getNombre()).orElse(null));
        }
        tabla.refresh();
    }

    // ---- estudiante -----------------------------------------------------------

    private Optional<Estudiante> buscarEstudiante(String matricula) {
        if (matricula == null || matricula.isBlank()) {
            return Optional.empty();
        }
        return estudianteRepository.findByDni(matricula.trim())
                .or(() -> estudianteRepository.findByCodigo(matricula.trim()));
    }

    private void actualizarEstadoEstudiante() {
        String matricula = matriculaField.getText();
        if (matricula == null || matricula.isBlank()) {
            estadoEstudianteLabel.setText("Indique el N° de matricula del estudiante.");
            return;
        }
        estadoEstudianteLabel.setText(buscarEstudiante(matricula)
                .map(e -> "Estudiante ya registrado: " + e.getApellidoPaterno() + " " + vacioSiNulo(e.getApellidoMaterno())
                        + ", " + e.getNombres() + ". Solo se agregaran las notas a su trayectoria.")
                .orElse("Estudiante nuevo: se registrara usando el N° de matricula como DNI y codigo."));
    }

    // ---- guardado ---------------------------------------------------------------

    @FXML
    public void onAgregarFila() {
        tabla.getItems().add(new FilaCurso("", null, "", this::situacionPorNota));
    }

    @FXML
    public void onGuardar() {
        String matricula = matriculaField.getText() == null ? "" : matriculaField.getText().trim();
        PlanEstudio plan = planCombo.getValue();
        Ciclo ciclo = cicloCombo.getValue();
        PeriodoAcademico periodo = periodoCombo.getValue();
        ProgramaEstudio programa = programaCombo.getValue();
        if (matricula.isBlank() || programa == null || plan == null || ciclo == null || periodo == null) {
            mostrarAdvertencia("Complete N° de matricula, Programa, Plan, Ciclo y Periodo.");
            return;
        }

        List<ItemNota> items = new ArrayList<>();
        List<String> omitidos = new ArrayList<>();
        Set<Long> yaUsados = new HashSet<>();
        for (FilaCurso fila : tabla.getItems()) {
            String etiqueta = fila.cursoDetectado.get().isBlank() ? "(fila sin nombre)" : fila.cursoDetectado.get();
            PlanCurso planCurso = fila.planCurso.get();
            Double nota = fila.notaComoNumero();
            if (planCurso == null || nota == null) {
                omitidos.add(etiqueta + (planCurso == null ? ": sin curso del plan asignado" : ": sin nota valida"));
                continue;
            }
            if (nota < 0 || nota > 20) {
                mostrarAdvertencia("La nota de \"" + etiqueta + "\" esta fuera del rango 0-20.");
                return;
            }
            if (!yaUsados.add(planCurso.getId())) {
                mostrarAdvertencia("El curso \"" + planCurso.getCurso().getNombre()
                        + "\" esta asignado a mas de una fila.");
                return;
            }
            SituacionAcademica situacion = fila.situacion.get() != null ? fila.situacion.get() : situacionPorNota(nota);
            if (situacion == null) {
                mostrarAdvertencia("Falta la escala literal en la base de datos (situaciones DESTACADO/LOGRADO/...).");
                return;
            }
            items.add(new ItemNota(planCurso.getId(), nota, situacion.getId(), null));
        }
        if (items.isEmpty()) {
            mostrarAdvertencia("No hay ninguna nota lista para guardar (cada fila necesita curso del plan y nota).");
            return;
        }

        Optional<Estudiante> existente = buscarEstudiante(matricula);
        String quien = existente.isPresent()
                ? "al estudiante ya registrado " + existente.get().getApellidoPaterno()
                : "a un estudiante NUEVO (" + paternoField.getText() + ")";
        Alert confirmar = new Alert(Alert.AlertType.CONFIRMATION, "Se guardaran " + items.size() + " nota(s) " + quien
                + " en " + ciclo.getNombre() + ", periodo " + periodo.getNombre() + ". ¿Continuar?",
                ButtonType.OK, ButtonType.CANCEL);
        if (confirmar.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }

        try {
            Estudiante estudiante = existente.orElseGet(this::crearEstudiante);
            Trayectoria trayectoria = trayectoriaService.listarPorEstudiante(estudiante.getId()).stream()
                    .filter(t -> t.getPlanEstudio().getId().equals(plan.getId()))
                    .findFirst()
                    .orElseGet(() -> trayectoriaService.iniciar(estudiante.getId(), programa.getId(), plan.getId(), null,
                            "Importado desde Reporte de calificaciones (OCR)"));
            registroAcademicoService.guardarMasivo(trayectoria.getId(), periodo.getId(), items);

            StringBuilder texto = new StringBuilder();
            texto.append("Guardado: ").append(items.size()).append(" nota(s) para ")
                    .append(estudiante.getApellidoPaterno()).append(' ')
                    .append(vacioSiNulo(estudiante.getApellidoMaterno()))
                    .append(", ").append(estudiante.getNombres()).append(" (")
                    .append(existente.isPresent() ? "ya registrado" : "registrado ahora").append(").\n");
            ResultadoPromedio promedio = registroAcademicoService.calcularPromedio(trayectoria.getId(), ciclo.getId(),
                    periodo.getId());
            if (promedio.promedio() != null) {
                texto.append(String.format("Promedio ponderado calculado: %.2f", promedio.promedio()));
                if (promedioReporte != null) {
                    texto.append(String.format(" | en el reporte: %.2f", promedioReporte));
                }
                texto.append('\n');
            }
            omitidos.forEach(o -> texto.append("  Omitido - ").append(o).append('\n'));
            resultadoArea.setText(texto.toString());
            actualizarEstadoEstudiante();
            if (alGuardar != null) {
                alGuardar.run();
            }
        } catch (SigfaException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    private Estudiante crearEstudiante() {
        String paterno = paternoField.getText() == null ? "" : paternoField.getText().trim();
        String nombres = nombresField.getText() == null ? "" : nombresField.getText().trim();
        if (paterno.isBlank() || nombres.isBlank()) {
            throw new ValidacionException("Estudiante nuevo: faltan el apellido paterno o los nombres.");
        }
        String matricula = matriculaField.getText().trim();
        String materno = maternoField.getText() == null || maternoField.getText().isBlank()
                ? null : maternoField.getText().trim();
        return estudianteService.crear(matricula, matricula, nombres, paterno, materno, null, null, null, null, null);
    }

    @FXML
    public void onCerrar() {
        tabla.fireEvent(new CerrarVistaEvent());
    }

    // ---- utilidades ---------------------------------------------------------------

    private static String vacioSiNulo(String texto) {
        return texto == null ? "" : texto;
    }

    private <T> StringConverter<T> convertidor(Function<T, String> textoDe) {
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

    /**
     * Una fila de la tabla: el curso tal como aparece en el reporte, el curso del plan elegido, la nota y la
     * situacion. La situacion arranca con la que se leyo del reporte (o la de la escala segun la nota); si se
     * corrige la nota y el usuario no eligio una situacion a mano, se vuelve a deducir de la nota.
     */
    public static final class FilaCurso {
        final StringProperty cursoDetectado;
        final ObjectProperty<PlanCurso> planCurso;
        final StringProperty nota;
        final ObjectProperty<SituacionAcademica> situacion = new SimpleObjectProperty<>();
        boolean situacionManual;

        FilaCurso(String cursoDetectado, PlanCurso planCurso, String nota,
                  Function<Double, SituacionAcademica> segunNota) {
            this.cursoDetectado = new SimpleStringProperty(cursoDetectado);
            this.planCurso = new SimpleObjectProperty<>(planCurso);
            this.nota = new SimpleStringProperty(nota);
            this.situacion.set(segunNota.apply(notaComoNumero()));
            this.nota.addListener((obs, antes, ahora) -> {
                if (!situacionManual) {
                    situacion.set(segunNota.apply(notaComoNumero()));
                }
            });
        }

        static FilaCurso desde(CursoDetectado detectado, Function<Double, SituacionAcademica> segunNota,
                               SituacionAcademica leida) {
            Double n = detectado.nota();
            String nota = n == null ? "" : (n % 1 == 0 ? String.valueOf(n.intValue()) : String.valueOf(n));
            FilaCurso fila = new FilaCurso(detectado.nombre(), null, nota, segunNota);
            if (leida != null) {
                fila.situacion.set(leida);
            }
            return fila;
        }

        Double notaComoNumero() {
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
    }
}
