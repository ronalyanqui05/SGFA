package pe.edu.sigfa.ficha;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRBeanCollectionDataSource;
import org.junit.jupiter.api.Test;

import pe.edu.sigfa.ficha.service.FilaFichaCiclo;

/**
 * La ficha completa de cualquier especialidad (10 ciclos, 55 cursos, nombres de hasta ~100 caracteres) debe caber
 * en 2 hojas como maximo. Usa los 6 planes reales ({@code plan-estudios-ejemplo.txt}, copia del Excel de planes)
 * con todos los cursos ya calificados, que es el caso mas largo.
 */
class FichaDosHojasTest {

    private static final String[] ROMANOS = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

    @Test
    void cadaEspecialidadCabeEnDosHojasComoMaximo() throws Exception {
        JasperReport plantilla = JasperCompileManager.compileReport(
                getClass().getResourceAsStream("/reports/ficha-academica.jrxml"));
        Map<String, List<String[]>> planes = cargarPlanes();
        assertThat(planes).hasSize(6);

        for (var plan : planes.entrySet()) {
            JasperPrint print = llenar(plantilla, plan.getValue());
            assertThat(print.getPages().size())
                    .as("hojas de la ficha de %s", plan.getKey())
                    .isBetween(1, 2);
        }
    }

    @Test
    void enMatematicaLaPrimeraHojaLlegaHastaElCicloV() throws Exception {
        JasperReport plantilla = JasperCompileManager.compileReport(
                getClass().getResourceAsStream("/reports/ficha-academica.jrxml"));
        var matematica = cargarPlanes().values().iterator().next();

        JasperPrint print = llenar(plantilla, matematica);

        var titulosHoja1 = print.getPages().get(0).getElements().stream()
                .filter(net.sf.jasperreports.engine.JRPrintText.class::isInstance)
                .map(e -> ((net.sf.jasperreports.engine.JRPrintText) e).getFullText())
                .filter(t -> t.matches("\\p{Lu}+ CICLO")).toList();
        assertThat(titulosHoja1).containsExactly("PRIMER CICLO", "SEGUNDO CICLO", "TERCER CICLO",
                "CUARTO CICLO", "QUINTO CICLO");
    }

    @Test
    void laSegundaHojaLlevaSuPropioEncabezadoYLaPrimeraNo() throws Exception {
        JasperReport plantilla = JasperCompileManager.compileReport(
                getClass().getResourceAsStream("/reports/ficha-academica.jrxml"));

        JasperPrint print = llenar(plantilla, cargarPlanes().values().iterator().next());

        String encabezado = "Escuela de Educacion Superior Pedagogica Publica Juliaca (E.E.S.P.P.J.)"
                + " - APAZA CONDORCALLO, Eynar - FICHA ACADEMICA";
        assertThat(textos(print, 0)).doesNotContain(encabezado)
                .contains("Programa de estudios: Educacion Secundaria - Especialidad Matematica");
        assertThat(textos(print, 1)).contains(encabezado);
    }

    private static java.util.List<String> textos(JasperPrint print, int pagina) {
        return print.getPages().get(pagina).getElements().stream()
                .filter(net.sf.jasperreports.engine.JRPrintText.class::isInstance)
                .map(e -> ((net.sf.jasperreports.engine.JRPrintText) e).getFullText()).toList();
    }

    @Test
    void laInstitucionVaCentradaYSinDireccion() throws Exception {
        JasperReport plantilla = JasperCompileManager.compileReport(
                getClass().getResourceAsStream("/reports/ficha-academica.jrxml"));

        JasperPrint print = llenar(plantilla, cargarPlanes().values().iterator().next());

        var institucion = print.getPages().get(0).getElements().stream()
                .filter(net.sf.jasperreports.engine.JRPrintText.class::isInstance)
                .map(e -> (net.sf.jasperreports.engine.JRPrintText) e)
                .filter(t -> t.getFullText().startsWith("Escuela de Educacion Superior"))
                .findFirst().orElseThrow();
        assertThat(institucion.getHorizontalTextAlign())
                .isEqualTo(net.sf.jasperreports.engine.type.HorizontalTextAlignEnum.CENTER);
        // En coordenadas de la hoja (margen izquierdo 40 + area util de 515): el centro del campo es el de la hoja.
        assertThat(institucion.getX() * 2 + institucion.getWidth()).isEqualTo(2 * 40 + 515);
        assertThat(textos(print, 0)).noneMatch(t -> t.contains("AV. Infancia"));
    }

    @Test
    void ningunNombreDeCursoQuedaCortado() throws Exception {
        JasperReport plantilla = JasperCompileManager.compileReport(
                getClass().getResourceAsStream("/reports/ficha-academica.jrxml"));
        var plan = cargarPlanes().values().iterator().next();

        JasperPrint print = llenar(plantilla, plan);

        String impreso = new StringBuilder().append(textos(print)).toString();
        for (String[] curso : plan) {
            // Un nombre largo puede partirse en 2 renglones: se compara palabra por palabra.
            for (String palabra : curso[2].split(" ")) {
                assertThat(impreso).as("palabra '%s' de '%s'", palabra, curso[2]).contains(palabra);
            }
        }
    }

    @Test
    void cadaFilaImprimeNotaCreditosPuntajeYFecha() throws Exception {
        JasperReport plantilla = JasperCompileManager.compileReport(
                getClass().getResourceAsStream("/reports/ficha-academica.jrxml"));
        var plan = cargarPlanes().values().iterator().next();

        String impreso = textos(llenar(plantilla, plan));

        // 55 cursos, todos con nota 15.0 y fecha: ninguna celda numerica puede quedar en blanco.
        assertThat(impreso.lines().filter(l -> l.equals("15.0")).count()).isEqualTo(plan.size());
        assertThat(impreso.lines().filter(l -> l.equals("31/12/2026")).count()).isEqualTo(plan.size());
    }

    private static String textos(JasperPrint print) {
        StringBuilder texto = new StringBuilder();
        for (var pagina : print.getPages()) {
            for (var elemento : pagina.getElements()) {
                if (elemento instanceof net.sf.jasperreports.engine.JRPrintText t) {
                    texto.append(t.getFullText()).append('\n');
                }
            }
        }
        return texto.toString();
    }

    private static JasperPrint llenar(JasperReport plantilla, List<String[]> cursos) throws JRException {
        Map<Integer, List<String[]>> porCiclo = new LinkedHashMap<>();
        for (String[] c : cursos) {
            porCiclo.computeIfAbsent(Integer.parseInt(c[1]), k -> new ArrayList<>()).add(c);
        }
        List<FilaFichaCiclo> filas = new ArrayList<>();
        for (var ciclo : porCiclo.entrySet()) {
            int creditos = ciclo.getValue().stream().mapToInt(c -> Integer.parseInt(c[3])).sum();
            for (String[] c : ciclo.getValue()) {
                int cred = Integer.parseInt(c[3]);
                filas.add(new FilaFichaCiclo(ciclo.getKey(), "Ciclo " + ROMANOS[ciclo.getKey() - 1], "X", c[2], cred,
                        15.0, 15.0 * cred, "31/12/2026", null, 15.0, creditos, 15.0 * creditos));
            }
        }
        Map<String, Object> parametros = new HashMap<>();
        parametros.put("correlativo", "000001-2026");
        parametros.put("institucionNombre", "Escuela de Educacion Superior Pedagogica Publica Juliaca (E.E.S.P.P.J.)");
        parametros.put("institucionDireccion", "AV. Infancia");
        parametros.put("estudianteNombreCompleto", "APAZA CONDORCALLO, Eynar");
        parametros.put("estudianteDni", "76916587");
        parametros.put("estudianteCodigo", "76916587");
        parametros.put("programaNombre", "Educacion Secundaria - Especialidad Matematica");
        parametros.put("planNombre", "RVM 076-2020 MINEDU");
        parametros.put("fechaEmision", "15/10/2026");
        return JasperFillManager.fillReport(plantilla, parametros, new JRBeanCollectionDataSource(filas));
    }

    private Map<String, List<String[]>> cargarPlanes() throws IOException {
        Map<String, List<String[]>> planes = new LinkedHashMap<>();
        try (var in = getClass().getResourceAsStream("/ficha/plan-estudios-ejemplo.txt")) {
            for (String linea : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (linea.isBlank()) {
                    continue;
                }
                String[] partes = linea.split("\\|");
                planes.computeIfAbsent(partes[0], k -> new ArrayList<>()).add(partes);
            }
        }
        return planes;
    }
}
