package pe.edu.sigfa.reporte.service;

import java.util.List;
import java.util.Set;

/**
 * Un reporte ya calculado y listo para mostrarse o exportar: una tabla con titulo, filtros aplicados, encabezados
 * (opcionalmente agrupados, como "LECTURA... | Sit. Nota PTJ") y filas de texto. Es independiente de la pantalla, del
 * Excel y del PDF: los tres leen esta misma estructura, asi que un reporte nuevo solo tiene que producir una tabla.
 *
 * @param subtitulo lineas bajo el titulo (programa, plan, ciclo, periodo...).
 * @param grupos    encabezado superior que agrupa columnas; null si no hay. Debe cubrir todas las columnas, en orden.
 * @param anchos    peso relativo del ancho de cada columna (para el PDF y el Excel).
 * @param numericas true en las columnas que se alinean a la derecha y se exportan como numero.
 * @param pie       notas al final (reglas aplicadas, leyenda).
 * @param firmas    true si el PDF lleva al final las lineas de firma (Secretario Academico / Director General).
 * @param secciones indices de las filas que son un titulo de seccion (p. ej. una especialidad): el PDF y el Excel las
 *                  dibujan como una franja de ancho completo con el primer texto no vacio de la fila.
 * @param seccionesAparte true si cada seccion va por separado: en el PDF cada una empieza en hoja nueva y en el Excel
 *                  cada una va en su propia pestana.
 */
public record TablaReporte(String titulo, List<String> subtitulo, List<Grupo> grupos, List<String> columnas,
                           List<Integer> anchos, List<Boolean> numericas, List<List<String>> filas, List<String> pie,
                           boolean firmas, Set<Integer> secciones, boolean seccionesAparte) {

    /** Un reporte con secciones continuas, una tras otra en la misma tabla (el cuadro de honor). */
    public TablaReporte(String titulo, List<String> subtitulo, List<Grupo> grupos, List<String> columnas,
                        List<Integer> anchos, List<Boolean> numericas, List<List<String>> filas, List<String> pie,
                        boolean firmas, Set<Integer> secciones) {
        this(titulo, subtitulo, grupos, columnas, anchos, numericas, filas, pie, firmas, secciones, false);
    }

    /** Un reporte sin filas de seccion (todos los anteriores). */
    public TablaReporte(String titulo, List<String> subtitulo, List<Grupo> grupos, List<String> columnas,
                        List<Integer> anchos, List<Boolean> numericas, List<List<String>> filas, List<String> pie,
                        boolean firmas) {
        this(titulo, subtitulo, grupos, columnas, anchos, numericas, filas, pie, firmas, Set.of());
    }

    /**
     * Parte la tabla en una por seccion (la franja de la seccion y sus filas), con el mismo encabezado y filtros: es lo
     * que el Excel escribe en una pestana cada una. Si no hay secciones devuelve la misma tabla.
     */
    public List<TablaReporte> partesPorSeccion() {
        List<Integer> inicios = secciones == null ? List.of() : secciones.stream().sorted().toList();
        if (inicios.isEmpty()) {
            return List.of(this);
        }
        List<TablaReporte> partes = new java.util.ArrayList<>();
        for (int k = 0; k < inicios.size(); k++) {
            int fin = k + 1 < inicios.size() ? inicios.get(k + 1) : filas.size();
            partes.add(new TablaReporte(titulo, subtitulo, grupos, columnas, anchos, numericas,
                    filas.subList(inicios.get(k), fin), pie, firmas, Set.of(0), false));
        }
        return partes;
    }

    public boolean esSeccion(int indiceFila) {
        return secciones != null && secciones.contains(indiceFila);
    }

    /** El texto de una fila de seccion: su primera celda no vacia. */
    public static String textoDeSeccion(List<String> fila) {
        return fila.stream().filter(s -> s != null && !s.isBlank()).findFirst().orElse("");
    }

    /** @param columnas cuantas columnas abarca este grupo (el texto puede ser "" para una columna sin grupo). */
    public record Grupo(String texto, int columnas) {
    }

    public boolean tieneGrupos() {
        return grupos != null && !grupos.isEmpty();
    }
}
