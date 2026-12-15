package pe.edu.sigfa.ficha;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.data.JRBeanCollectionDataSource;
import org.junit.jupiter.api.Test;

import pe.edu.sigfa.ficha.service.FilaFichaCiclo;

/**
 * Un ciclo nunca se parte entre hojas ni deja su titulo huerfano al pie: si no cabe completo, pasa entero a la
 * siguiente. Se fuerza un caso largo (mas de 2 hojas) para que el salto de hoja ocurra varias veces.
 */
class FichaPaginacionTest {

    @Test
    void cadaCicloQuedaCompletoEnUnaSolaHoja() throws Exception {
        var plantilla = JasperCompileManager.compileReport(getClass().getResourceAsStream("/reports/ficha-academica.jrxml"));
        String[] romanos = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        List<FilaFichaCiclo> filas = new ArrayList<>();
        for (int ciclo = 1; ciclo <= 10; ciclo++) {
            for (int curso = 1; curso <= 9; curso++) {
                filas.add(new FilaFichaCiclo(ciclo, "Ciclo " + romanos[ciclo - 1], "C" + curso, "Curso " + curso, 3,
                        14.0, 42.0, "31/12/2026", null, 14.0, 27, 378.0));
            }
        }
        var parametros = new HashMap<String, Object>();
        for (String nombre : new String[] {"institucionNombre", "estudianteNombreCompleto", "programaNombre",
                "planNombre", "fechaEmision"}) {
            parametros.put(nombre, nombre);
        }

        JasperPrint print = JasperFillManager.fillReport(plantilla, parametros, new JRBeanCollectionDataSource(filas));

        assertThat(print.getPages().size()).isGreaterThanOrEqualTo(3);
        int titulos = 0;
        for (int pagina = 0; pagina < print.getPages().size(); pagina++) {
            long titulosDeLaHoja = textos(print, pagina).stream().filter(t -> t.matches("\\p{Lu}+ CICLO")).count();
            long pieDeLaHoja = textos(print, pagina).stream().filter(t -> t.startsWith("Promedio ponderado semestral")).count();
            // Cada titulo de ciclo tiene su pie (promedio y totales) en la misma hoja: ninguno quedo partido u huerfano.
            assertThat(pieDeLaHoja).as("hoja %d: ciclos completos", pagina + 1).isEqualTo(titulosDeLaHoja);
            titulos += titulosDeLaHoja;
        }
        assertThat(titulos).isEqualTo(10);
    }

    private static List<String> textos(JasperPrint print, int pagina) {
        return print.getPages().get(pagina).getElements().stream()
                .filter(JRPrintText.class::isInstance)
                .map(e -> ((JRPrintText) e).getFullText())
                .toList();
    }
}
