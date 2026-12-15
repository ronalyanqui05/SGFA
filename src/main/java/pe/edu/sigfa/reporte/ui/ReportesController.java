package pe.edu.sigfa.reporte.ui;

import java.awt.Desktop;
import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import pe.edu.sigfa.common.exception.SigfaException;
import pe.edu.sigfa.ficha.service.FichaService;
import pe.edu.sigfa.ficha.service.TituloCiclo;
import pe.edu.sigfa.periodo.domain.PeriodoAcademico;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.reporte.domain.DocumentoEmitido;
import pe.edu.sigfa.reporte.domain.TipoDocumento;
import pe.edu.sigfa.reporte.service.DocumentoOficialService;
import pe.edu.sigfa.reporte.service.ExportadorExcel;
import pe.edu.sigfa.reporte.service.ExportadorPdf;
import pe.edu.sigfa.reporte.service.ReporteService;
import pe.edu.sigfa.reporte.service.ReporteService.AmbitoMerito;
import pe.edu.sigfa.reporte.service.TablaReporte;
import pe.edu.sigfa.shell.CerrarVistaEvent;
import pe.edu.sigfa.shell.NavigationService;

/**
 * Centro de reportes: se elige el reporte y los filtros (programa, plan, ciclo, periodo), se genera una tabla en
 * pantalla y se exporta a Excel o PDF (version interna) o se emite como documento oficial numerado (acta consolidada y
 * orden de merito). La pantalla no sabe como se calcula cada reporte (eso es de {@link ReporteService}); solo muestra
 * cualquier {@link TablaReporte}.
 */
@Component
@Scope("prototype")
public class ReportesController {

    /** Los reportes, que filtros usan y si se pueden emitir como documento oficial. */
    private enum Tipo {
        ACTA("Acta consolidada de notas", true, false, TipoDocumento.ACTA),
        MERITO("Orden de merito", true, false, TipoDocumento.ORDEN_MERITO),
        RESULTADOS("Cuadro de resultados por curso", true, false, null),
        RIESGO("Estudiantes en riesgo y promocion", true, false, null),
        COBERTURA("Cobertura de notas (que falta cargar, por ciclo)", false, false, null),
        PENDIENTES("Pendientes de cargar (detalle por estudiante)", true, true, null),
        HONOR("Cuadro de honor por periodo (1.°, 2.° y 3.° lugar de cada especialidad)", false, false, null, false),
        HISTORIAL("Historial de cursos desaprobados (estudiantes de un ciclo, por especialidad)", true, false, null, false);

        final String texto;
        final boolean usaCiclo;
        final boolean cicloOpcional;
        final TipoDocumento documento;
        /** false en los reportes que recorren todas las especialidades (no piden programa ni plan). */
        final boolean usaPlan;

        Tipo(String texto, boolean usaCiclo, boolean cicloOpcional, TipoDocumento documento) {
            this(texto, usaCiclo, cicloOpcional, documento, true);
        }

        Tipo(String texto, boolean usaCiclo, boolean cicloOpcional, TipoDocumento documento, boolean usaPlan) {
            this.usaPlan = usaPlan;
            this.texto = texto;
            this.usaCiclo = usaCiclo;
            this.cicloOpcional = cicloOpcional;
            this.documento = documento;
        }
    }

    private static final Map<String, String> COLORES = Map.ofEntries(
            Map.entry("ALTO", "#c62828"), Map.entry("NO PROMUEVE", "#c62828"), Map.entry("Sin notas", "#c62828"),
            Map.entry("MEDIO", "#c77700"), Map.entry("INCOMPLETO", "#c77700"), Map.entry("POR DEFINIR", "#c77700"),
            Map.entry("Parcial", "#c77700"), Map.entry("CON PENDIENTES", "#c62828"), Map.entry("RECUPERADOS", "#c77700"),
            Map.entry("SIN DESAPROBADOS", "#1e8e3e"),
            Map.entry("BAJO", "#1e8e3e"), Map.entry("PROMUEVE", "#1e8e3e"), Map.entry("Quinto superior", "#1e8e3e"),
            Map.entry("Tercio superior", "#1e8e3e"));

    private final ReporteService reporteService;
    private final ExportadorExcel exportadorExcel;
    private final ExportadorPdf exportadorPdf;
    private final DocumentoOficialService documentoOficialService;
    private final NavigationService navigationService;
    private final FichaService fichaService;

    @FXML
    private Button fichasButton;
    @FXML
    private ComboBox<Tipo> reporteCombo;
    @FXML
    private ComboBox<ProgramaEstudio> programaCombo;
    @FXML
    private ComboBox<PlanEstudio> planCombo;
    @FXML
    private ComboBox<Ciclo> cicloCombo;
    @FXML
    private CheckBox todosCiclosCheck;
    @FXML
    private ComboBox<PeriodoAcademico> periodoCombo;
    @FXML
    private HBox opcionesMeritoBox;
    @FXML
    private ComboBox<AmbitoMerito> ambitoCombo;
    @FXML
    private TextField limiteField;
    @FXML
    private Button generarButton;
    @FXML
    private Button excelButton;
    @FXML
    private Button pdfButton;
    @FXML
    private Button vistaPreviaButton;
    @FXML
    private Button oficialButton;
    @FXML
    private Label tituloLabel;
    @FXML
    private Label estadoLabel;
    @FXML
    private TableView<List<String>> tabla;

    private TablaReporte actual;
    private Tipo actualTipo;

    public ReportesController(ReporteService reporteService, ExportadorExcel exportadorExcel, ExportadorPdf exportadorPdf,
                               DocumentoOficialService documentoOficialService, NavigationService navigationService,
                               FichaService fichaService) {
        this.fichaService = fichaService;
        this.reporteService = reporteService;
        this.exportadorExcel = exportadorExcel;
        this.exportadorPdf = exportadorPdf;
        this.documentoOficialService = documentoOficialService;
        this.navigationService = navigationService;
    }

    @FXML
    public void initialize() {
        reporteCombo.getItems().setAll(Tipo.values());
        reporteCombo.setConverter(convertidor(t -> t.texto));
        reporteCombo.getSelectionModel().selectFirst();
        ambitoCombo.getItems().setAll(AmbitoMerito.values());
        ambitoCombo.setConverter(convertidor(a -> switch (a) {
            case CICLO_PERIODO -> "Un ciclo en un periodo";
            case CICLO_VIGENTE -> "Un ciclo (notas vigentes de cualquier periodo)";
            case PLAN_ACUMULADO -> "General del plan (acumulado)";
        }));
        ambitoCombo.getSelectionModel().selectFirst();
        programaCombo.setConverter(convertidor(ProgramaEstudio::getNombre));
        planCombo.setConverter(convertidor(p -> p.getCodigo() + " - " + p.getNombre()));
        cicloCombo.setConverter(convertidor(c -> TituloCiclo.de(c.getNumero())));
        periodoCombo.setConverter(convertidor(PeriodoAcademico::getNombre));

        programaCombo.getItems().setAll(reporteService.listarProgramas());
        periodoCombo.getItems().setAll(reporteService.listarPeriodos());
        periodoCombo.getSelectionModel().selectFirst();

        programaCombo.valueProperty().addListener((obs, antes, programa) -> {
            planCombo.getItems().clear();
            if (programa != null) {
                planCombo.getItems().setAll(reporteService.listarPlanes(programa.getId()));
                planCombo.getSelectionModel().selectFirst();
            }
        });
        planCombo.valueProperty().addListener((obs, antes, plan) -> {
            cicloCombo.getItems().clear();
            if (plan != null) {
                cicloCombo.getItems().setAll(reporteService.listarCiclos(plan.getId()));
                cicloCombo.getSelectionModel().selectFirst();
            }
        });
        reporteCombo.valueProperty().addListener((obs, antes, tipo) -> {
            if (tipo == Tipo.HISTORIAL) {
                // propone el ultimo periodo con notas (se puede cambiar): el primero de la lista puede ser uno futuro sin notas
                reporteService.ultimoPeriodoConNotas().ifPresent(ultimo -> periodoCombo.getItems().stream()
                        .filter(p -> p.getId().equals(ultimo.getId())).findFirst().ifPresent(periodoCombo::setValue));
            }
            actualizarFiltros();
        });
        ambitoCombo.valueProperty().addListener((obs, antes, ambito) -> actualizarFiltros());
        todosCiclosCheck.selectedProperty().addListener((obs, antes, ahora) -> actualizarFiltros());
        programaCombo.getSelectionModel().selectFirst();
        actualizarFiltros();
        excelButton.setDisable(true);
        pdfButton.setDisable(true);
        vistaPreviaButton.setDisable(true);
        oficialButton.setDisable(true);
        tabla.setPlaceholder(new Label("Elija el reporte y los filtros y pulse \"Generar\"."));
        tabla.getSelectionModel().setSelectionMode(javafx.scene.control.SelectionMode.MULTIPLE);
        fichasButton.setDisable(true);
        fichasButton.setVisible(false);
        fichasButton.setManaged(false);
    }

    /** Lo usa el acceso directo "Orden de merito" del menu. */
    public void elegirOrdenMerito() {
        reporteCombo.setValue(Tipo.MERITO);
    }

    private boolean necesitaCiclo(Tipo tipo) {
        if (tipo == null || !tipo.usaCiclo) {
            return false;
        }
        return !(tipo == Tipo.MERITO && ambitoCombo.getValue() == AmbitoMerito.PLAN_ACUMULADO)
                && !(tipo.cicloOpcional && todosCiclosCheck.isSelected());
    }

    private boolean necesitaPeriodo(Tipo tipo) {
        return tipo != null && !(tipo == Tipo.MERITO && ambitoCombo.getValue() != AmbitoMerito.CICLO_PERIODO);
    }

    /** Cada reporte pide solo los filtros que usa: las opciones del orden de merito, el ciclo y el periodo. */
    private void actualizarFiltros() {
        Tipo tipo = reporteCombo.getValue();
        boolean merito = tipo == Tipo.MERITO;
        opcionesMeritoBox.setVisible(merito);
        opcionesMeritoBox.setManaged(merito);
        boolean opcional = tipo != null && tipo.cicloOpcional;
        todosCiclosCheck.setVisible(opcional);
        todosCiclosCheck.setManaged(opcional);
        if (!opcional) {
            todosCiclosCheck.setSelected(false);
        }
        boolean usaPlan = tipo == null || tipo.usaPlan;
        programaCombo.setDisable(!usaPlan);
        planCombo.setDisable(!usaPlan);
        cicloCombo.setDisable(!necesitaCiclo(tipo));
        periodoCombo.setDisable(!necesitaPeriodo(tipo));
    }

    @FXML
    public void onGenerar() {
        Tipo tipo = reporteCombo.getValue();
        PlanEstudio plan = planCombo.getValue();
        PeriodoAcademico periodo = periodoCombo.getValue();
        Ciclo ciclo = cicloCombo.getValue();
        boolean todos = tipo != null && tipo.cicloOpcional && todosCiclosCheck.isSelected();
        AmbitoMerito ambito = ambitoCombo.getValue();
        if (tipo == null || (tipo.usaPlan && plan == null) || (necesitaPeriodo(tipo) && periodo == null)
                || (necesitaCiclo(tipo) && ciclo == null)) {
            mostrarAdvertencia("Elija el reporte" + (tipo == null || tipo.usaPlan ? ", el programa y el plan" : "")
                    + (necesitaCiclo(tipo) ? ", el ciclo" : "")
                    + (necesitaPeriodo(tipo) ? " y el periodo." : "."));
            return;
        }
        Integer limite = null;
        if (tipo == Tipo.MERITO && !limiteField.getText().isBlank()) {
            try {
                limite = Integer.parseInt(limiteField.getText().trim());
            } catch (NumberFormatException e) {
                limite = 0;
            }
            if (limite < 1) {
                mostrarAdvertencia("El numero de puestos a mostrar debe ser un entero positivo (o dejarlo vacio para ver todos).");
                return;
            }
        }
        Integer limitePuestos = limite;
        generarButton.setDisable(true);
        estadoLabel.setText("Generando...");
        Task<TablaReporte> tarea = new Task<>() {
            @Override
            protected TablaReporte call() {
                Long cicloId = ciclo == null ? null : ciclo.getId();
                Long periodoId = periodo == null ? null : periodo.getId();
                return switch (tipo) {
                    case HONOR -> reporteService.cuadroDeHonor(periodoId, 3);
                    case HISTORIAL -> reporteService.historialDesaprobados(periodoId, ciclo.getNumero());
                    case ACTA -> reporteService.actaConsolidada(plan.getId(), cicloId, periodoId);
                    case MERITO -> reporteService.ordenMerito(plan.getId(), ambito, cicloId, periodoId, limitePuestos);
                    case RESULTADOS -> reporteService.resultadosPorCurso(plan.getId(), cicloId, periodoId);
                    case RIESGO -> reporteService.riesgoYPromocion(plan.getId(), cicloId, periodoId);
                    case COBERTURA -> reporteService.coberturaPorCiclo(plan.getId(), periodoId);
                    case PENDIENTES -> reporteService.pendientes(plan.getId(), periodoId, todos ? null : cicloId);
                };
            }
        };
        tarea.setOnSucceeded(e -> {
            generarButton.setDisable(false);
            actualTipo = tipo;
            mostrar(tarea.getValue());
        });
        tarea.setOnFailed(e -> {
            generarButton.setDisable(false);
            estadoLabel.setText("");
            Throwable error = tarea.getException();
            mostrarAdvertencia(error instanceof SigfaException ? error.getMessage()
                    : "No se pudo generar el reporte: " + error.getMessage());
        });
        Thread hilo = new Thread(tarea, "sigfa-reporte");
        hilo.setDaemon(true);
        hilo.start();
    }

    // ---- mostrar cualquier tabla --------------------------------------------------------------

    private void mostrar(TablaReporte t) {
        actual = t;
        tabla.getColumns().clear();
        tabla.getItems().clear();
        tituloLabel.setText(t.titulo() + "   |   " + String.join("   |   ", t.subtitulo()));

        int indice = 0;
        if (t.tieneGrupos()) {
            for (TablaReporte.Grupo g : t.grupos()) {
                if (g.texto().isEmpty()) {
                    tabla.getColumns().add(columna(t, indice));
                    indice++;
                    continue;
                }
                TableColumn<List<String>, ?> padre = new TableColumn<>(g.texto());
                for (int k = 0; k < g.columnas(); k++) {
                    padre.getColumns().add(columna(t, indice++));
                }
                tabla.getColumns().add(padre);
            }
        } else {
            for (int i = 0; i < t.columnas().size(); i++) {
                tabla.getColumns().add(columna(t, i));
            }
        }
        tabla.getItems().setAll(t.filas());
        boolean hayDatos = !t.filas().isEmpty();
        excelButton.setDisable(!hayDatos);
        pdfButton.setDisable(!hayDatos);
        vistaPreviaButton.setDisable(!hayDatos);
        oficialButton.setDisable(!hayDatos || actualTipo == null || actualTipo.documento == null);
        boolean esHistorial = actualTipo == Tipo.HISTORIAL;
        fichasButton.setVisible(esHistorial);
        fichasButton.setManaged(esHistorial);
        fichasButton.setDisable(!hayDatos);
        estadoLabel.setText(hayDatos ? t.filas().size() + " fila(s). " + String.join(" ", t.pie())
                : "No hay datos para estos filtros: aun no se cargaron notas de este ciclo y periodo.");
        tabla.setPlaceholder(new Label("Sin datos para estos filtros."));
    }

    private TableColumn<List<String>, String> columna(TablaReporte t, int indice) {
        TableColumn<List<String>, String> col = new TableColumn<>(t.columnas().get(indice));
        col.setCellValueFactory(d -> new ReadOnlyStringWrapper(indice < d.getValue().size() ? d.getValue().get(indice) : ""));
        col.setPrefWidth(Math.max(40, t.anchos().get(indice) * 9));
        boolean numerica = t.numericas().get(indice);
        col.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(String valor, boolean vacio) {
                super.updateItem(valor, vacio);
                setText(vacio ? null : valor);
                setAlignment(numerica ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
                String color = vacio ? null : COLORES.get(valor);
                boolean seccion = !vacio && actual != null && actual.esSeccion(getIndex());
                setStyle(seccion ? "-fx-font-weight: bold; -fx-background-color: rgba(120,140,180,0.25);"
                        : color == null ? "" : "-fx-font-weight: bold; -fx-text-fill: " + color + ";");
            }
        });
        col.setSortable(false);
        return col;
    }

    // ---- exportar (version interna) -----------------------------------------------------------

    @FXML
    public void onExportarExcel() {
        if (actualTipo == Tipo.HISTORIAL) {
            onFichasExcel();   // el Excel del historial son las fichas: un curso por fila con su nota
            return;
        }
        exportar("xlsx", "Excel", exportadorExcel::escribir);
    }

    @FXML
    public void onExportarPdf() {
        exportar("pdf", "PDF", exportadorPdf::escribir);
    }

    private interface Escritor {
        void escribir(TablaReporte tabla, String institucion, java.nio.file.Path destino);
    }

    private void exportar(String extension, String descripcion, Escritor escritor) {
        if (actual == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Guardar reporte (" + descripcion + ")");
        chooser.setInitialFileName(nombreSugerido(extension));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(descripcion, "*." + extension));
        File archivo = chooser.showSaveDialog(tabla.getScene().getWindow());
        if (archivo == null) {
            return;
        }
        try {
            escritor.escribir(actual, reporteService.nombreInstitucion(), archivo.toPath());
            Alert info = new Alert(Alert.AlertType.INFORMATION, "Reporte guardado en:\n" + archivo, ButtonType.OK);
            info.setHeaderText(null);
            info.showAndWait();
            abrir(archivo);
        } catch (SigfaException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    // ---- fichas academicas del grupo ---------------------------------------------------------------

    /**
     * Las fichas academicas (todos los ciclos y cursos de cada plan, con sus notas) de los estudiantes del historial:
     * de los que se marcaron en la tabla o, si no se marco ninguno, de todos. Un solo PDF, una ficha tras otra.
     */
    @FXML
    public void onFichasDelGrupo() {
        PeriodoAcademico periodo = periodoCombo.getValue();
        Ciclo ciclo = cicloCombo.getValue();
        if (actualTipo != Tipo.HISTORIAL || periodo == null || ciclo == null) {
            return;
        }
        java.util.Set<String> matriculas = matriculasMarcadas();
        fichasButton.setDisable(true);
        estadoLabel.setText("Generando las fichas...");
        Task<byte[]> tarea = new Task<>() {
            @Override
            protected byte[] call() {
                List<Long> ids = reporteService.trayectoriasDelHistorial(periodo.getId(), ciclo.getNumero(), matriculas);
                return fichaService.generarLote(ids, "FICHA ACADEMICA - REPORTE INTERNO, no es un documento oficial");
            }
        };
        tarea.setOnSucceeded(e -> {
            fichasButton.setDisable(false);
            estadoLabel.setText("");
            verPdf(tarea.getValue(), "fichas_" + TituloCiclo.de(ciclo.getNumero()).toLowerCase(java.util.Locale.ROOT).replace(' ', '_')
                    + "_" + periodo.getNombre() + ".pdf", "Fichas academicas - " + TituloCiclo.de(ciclo.getNumero()) + " - " + periodo.getNombre());
        });
        tarea.setOnFailed(e -> {
            fichasButton.setDisable(false);
            estadoLabel.setText("");
            Throwable error = tarea.getException();
            mostrarAdvertencia(error instanceof SigfaException ? error.getMessage()
                    : "No se pudieron generar las fichas: " + error.getMessage());
        });
        Thread hilo = new Thread(tarea, "sigfa-fichas-grupo");
        hilo.setDaemon(true);
        hilo.start();
    }

    /** El DNI (o codigo) de los estudiantes marcados en la tabla; vacio si no se marco ninguno (= todos). */
    private java.util.Set<String> matriculasMarcadas() {
        java.util.Set<String> matriculas = new java.util.HashSet<>();
        for (int indice : tabla.getSelectionModel().getSelectedIndices()) {
            if (actual != null && indice >= 0 && indice < actual.filas().size() && !actual.esSeccion(indice)) {
                matriculas.add(actual.filas().get(indice).get(1));
            }
        }
        return matriculas;
    }

    /**
     * El Excel del historial: una pestana RESUMEN con la tabla y, por especialidad, las fichas de los estudiantes (todos
     * los ciclos y cursos, un curso por fila con su nota y, como observacion, PENDIENTE o SUBSANADO). De los marcados en
     * la tabla o, si no hay ninguno, de todos.
     */
    private void onFichasExcel() {
        PeriodoAcademico periodo = periodoCombo.getValue();
        Ciclo ciclo = cicloCombo.getValue();
        if (actualTipo != Tipo.HISTORIAL || periodo == null || ciclo == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Guardar fichas del grupo (Excel)");
        chooser.setInitialFileName("fichas_" + TituloCiclo.de(ciclo.getNumero()).toLowerCase(java.util.Locale.ROOT).replace(' ', '_')
                + "_" + periodo.getNombre() + ".xlsx");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel", "*.xlsx"));
        File archivo = chooser.showSaveDialog(tabla.getScene().getWindow());
        if (archivo == null) {
            return;
        }
        java.util.Set<String> matriculas = matriculasMarcadas();
        TablaReporte resumen = actual;
        excelButton.setDisable(true);
        estadoLabel.setText("Generando el Excel...");
        Task<Void> tarea = new Task<>() {
            @Override
            protected Void call() {
                var fichas = reporteService.fichasDelGrupo(periodo.getId(), ciclo.getNumero(), matriculas);
                exportadorExcel.escribirFichas(fichas, List.of("Periodo: " + periodo.getNombre(),
                        "Estudiantes que cursan el " + TituloCiclo.de(ciclo.getNumero()).toLowerCase(java.util.Locale.ROOT)
                                + " en ese periodo. Nota vigente hasta ese periodo; PENDIENTE = la nota vigente esta desaprobada (menor a 11); "
                                + "SUBSANADO = se desaprobo antes y luego se aprobo.",
                        "Emitido: " + java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))),
                        reporteService.nombreInstitucion(), archivo.toPath(), resumen,
                        reporteService.checklistDePendientes(fichas, periodo.getNombre(), ciclo.getNumero()));
                return null;
            }
        };
        tarea.setOnSucceeded(e -> {
            excelButton.setDisable(false);
            estadoLabel.setText("");
            Alert info = new Alert(Alert.AlertType.INFORMATION, "Reporte guardado en:\n" + archivo, ButtonType.OK);
            info.setHeaderText(null);
            info.showAndWait();
            abrir(archivo);
        });
        tarea.setOnFailed(e -> {
            excelButton.setDisable(false);
            estadoLabel.setText("");
            Throwable error = tarea.getException();
            mostrarAdvertencia(error instanceof SigfaException ? error.getMessage()
                    : "No se pudieron generar las fichas: " + error.getMessage());
        });
        Thread hilo = new Thread(tarea, "sigfa-fichas-excel");
        hilo.setDaemon(true);
        hilo.start();
    }

    // ---- version oficial ---------------------------------------------------------------------------

    @FXML
    public void onEmitirOficial() {
        if (actual == null || actualTipo == null || actualTipo.documento == null) {
            return;
        }
        Alert confirmar = new Alert(Alert.AlertType.CONFIRMATION, "Se emitira \"" + actual.titulo() + "\" como DOCUMENTO OFICIAL: "
                + "recibira un numero correlativo, un codigo de verificacion y quedara guardado en el historial tal como "
                + "esta ahora (no se puede modificar, solo anular). Imprimalo y firmelo.\n\n¿Emitir?", ButtonType.OK, ButtonType.CANCEL);
        confirmar.setHeaderText("Emitir version oficial");
        if (confirmar.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }
        try {
            DocumentoEmitido documento = documentoOficialService.emitir(actualTipo.documento, actual);
            Alert info = new Alert(Alert.AlertType.INFORMATION, "Documento emitido: " + documento.getCorrelativo()
                    + "\nCodigo de verificacion: " + documento.getCodigoVerificacion()
                    + "\n\nQueda guardado en \"Documentos emitidos\" para reimprimirlo cuando se necesite.", ButtonType.OK);
            info.setHeaderText(null);
            info.showAndWait();
            verPdf(java.nio.file.Files.readAllBytes(documentoOficialService.archivo(documento)),
                    documentoOficialService.archivo(documento).getFileName().toString(), documento.getCorrelativo());
        } catch (SigfaException | java.io.IOException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    /** Vista previa de la version interna (la misma que se exporta a PDF), dentro de la aplicacion. */
    @FXML
    public void onVistaPrevia() {
        if (actual == null) {
            return;
        }
        try {
            java.nio.file.Path temporal = java.nio.file.Files.createTempFile("sigfa-vista-previa-", ".pdf");
            try {
                exportadorPdf.escribir(actual, reporteService.nombreInstitucion(), temporal);
                verPdf(java.nio.file.Files.readAllBytes(temporal), nombreSugerido("pdf"), "Vista previa - " + actual.titulo());
            } finally {
                java.nio.file.Files.deleteIfExists(temporal);
            }
        } catch (SigfaException | java.io.IOException e) {
            mostrarAdvertencia(e.getMessage());
        }
    }

    private void verPdf(byte[] pdf, String nombre, String titulo) {
        navigationService.abrirVista("/fxml/reporte/vista-previa-pdf.fxml", titulo,
                controlador -> ((VistaPreviaPdfController) controlador).setDatos(pdf, nombre));
    }

    @FXML
    public void onDocumentosEmitidos() {
        navigationService.abrirVista("/fxml/reporte/documentos.fxml", "Documentos emitidos");
    }

    // ---- apoyo -------------------------------------------------------------------------------------

    private void abrir(File archivo) {
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(archivo);
            }
        } catch (Exception ignorada) {
            // abrirlo es una comodidad: si el equipo no tiene programa asociado, el archivo ya quedo guardado
        }
    }

    private String nombreSugerido(String extension) {
        String base = actual.titulo().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        PeriodoAcademico periodo = periodoCombo.getValue();
        return base + (periodo == null || periodoCombo.isDisabled() ? "" : "_" + periodo.getNombre()) + "." + extension;
    }

    @FXML
    public void onCerrar() {
        tabla.fireEvent(new CerrarVistaEvent());
    }

    private void mostrarAdvertencia(String mensaje) {
        new Alert(Alert.AlertType.WARNING, mensaje, ButtonType.OK).showAndWait();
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
}
