package pe.edu.sigfa.ocr.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import pe.edu.sigfa.nota.service.FilaRegistro;
import pe.edu.sigfa.nota.service.ItemNota;
import pe.edu.sigfa.programa.domain.PlanCurso;

/**
 * Interpreta, linea por linea, el texto (ya revisado/corregido por el
 * usuario) de un historial de notas escaneado, tratando de emparejar cada
 * linea con uno de los cursos del plan vigente para ese ciclo/periodo
 * (los mismos candidatos que ya lista la pantalla manual de registro de
 * notas, ver {@link pe.edu.sigfa.nota.service.RegistroAcademicoService#listarParaRegistro}).
 * No persiste nada -- solo arma la lista de {@link ItemNota} que despues
 * se guarda con {@code RegistroAcademicoService.guardarMasivo}, igual que
 * hace el importador de Excel.
 */
public final class ReconocedorFilasNotas {

    /** Numero 0-20 (con decimales opcionales) al final de la linea. */
    private static final Pattern NOTA_AL_FINAL = Pattern.compile("(\\d{1,2}([.,]\\d{1,2})?)\\s*$");

    private ReconocedorFilasNotas() {
    }

    public static Resultado reconocer(String texto, List<PlanCurso> candidatos, Long situacionId) {
        List<ItemNotaReconocida> items = new ArrayList<>();
        List<String> advertencias = new ArrayList<>();
        if (texto == null) {
            return new Resultado(items, advertencias);
        }

        for (String lineaOriginal : texto.split("\\R")) {
            String linea = lineaOriginal.strip();
            if (linea.isEmpty()) {
                continue;
            }

            Matcher notaMatcher = NOTA_AL_FINAL.matcher(linea);
            if (!notaMatcher.find()) {
                advertencias.add("\"" + linea + "\": no se encontro una nota (0-20) al final de la linea.");
                continue;
            }
            double nota;
            try {
                nota = Double.parseDouble(notaMatcher.group(1).replace(',', '.'));
            } catch (NumberFormatException e) {
                advertencias.add("\"" + linea + "\": la nota no es un numero valido.");
                continue;
            }
            if (nota < 0 || nota > 20) {
                advertencias.add("\"" + linea + "\": la nota " + nota + " esta fuera del rango 0-20.");
                continue;
            }

            String textoCurso = linea.substring(0, notaMatcher.start()).strip();
            if (textoCurso.isEmpty()) {
                advertencias.add("\"" + linea + "\": no se encontro el nombre del curso antes de la nota.");
                continue;
            }

            List<PlanCurso> coincidencias = emparejarCurso(textoCurso, candidatos);
            if (coincidencias.isEmpty()) {
                advertencias.add("\"" + linea + "\": no se identifico ningun curso del plan para \"" + textoCurso + "\".");
                continue;
            }
            if (coincidencias.size() > 1) {
                advertencias.add("\"" + linea + "\": \"" + textoCurso + "\" coincide con varios cursos, no se pudo elegir uno solo.");
                continue;
            }

            PlanCurso curso = coincidencias.get(0);
            ItemNota item = new ItemNota(curso.getId(), nota, situacionId, null);
            items.add(new ItemNotaReconocida(curso.getCurso().getCodigo() + " - " + curso.getCurso().getNombre(), nota, item));
        }

        return new Resultado(items, advertencias);
    }

    private static List<PlanCurso> emparejarCurso(String textoCurso, List<PlanCurso> candidatos) {
        // Quita puntuacion de cierre (":", "-", ".") que el OCR suele dejar
        // pegada entre el nombre/codigo del curso y la nota (p.ej. "MAT-101: 12").
        String normalizado = normalizar(textoCurso).replaceAll("[:\\-.,]+$", "").strip();

        List<PlanCurso> porCodigo = candidatos.stream()
                .filter(pc -> normalizar(pc.getCurso().getCodigo()).equals(normalizado)
                        || normalizado.startsWith(normalizar(pc.getCurso().getCodigo()) + " "))
                .toList();
        if (!porCodigo.isEmpty()) {
            return porCodigo;
        }

        List<PlanCurso> porNombre = candidatos.stream()
                .filter(pc -> {
                    String nombre = normalizar(pc.getCurso().getNombre());
                    return normalizado.contains(nombre) || nombre.contains(normalizado);
                })
                .toList();
        return porNombre;
    }

    private static String normalizar(String texto) {
        if (texto == null) {
            return "";
        }
        String sinTildes = java.text.Normalizer.normalize(texto, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return sinTildes.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    /** @param candidatos solo se usa para extraer {@link PlanCurso#getId()}/codigo/nombre, no se modifica. */
    public static List<PlanCurso> cursosDe(List<FilaRegistro> candidatos) {
        return candidatos.stream().map(FilaRegistro::planCurso).toList();
    }

    public record ItemNotaReconocida(String curso, double nota, ItemNota item) {
    }

    public record Resultado(List<ItemNotaReconocida> items, List<String> advertencias) {
    }
}
