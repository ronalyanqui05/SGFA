package pe.edu.sigfa.ocr.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Interpreta, por posicion, un "Reporte de calificaciones de cursos y
 * modulos" escaneado de UN estudiante: encabezado (periodo, ciclo, nombre,
 * N° de matricula) y tabla de cursos identificados por NOMBRE (no por
 * codigo) con su calificacion 0-20.
 *
 * <p>La tabla se lee con las columnas que marcan los encabezados
 * "CURSOS", "COMPETENCIA" y "SISTEMA" (de "Calificacion para el sistema de
 * educacion superior"): cada nota 0-20 de esa ultima columna ancla una
 * fila, y el nombre del curso son las palabras de la columna de cursos
 * alineadas con ella. El texto de "Logrado/En proceso" no se lee: se
 * deduce de la nota con {@code EscalaLiteral}.</p>
 *
 * <p>Es un asistente de precarga: el resultado siempre se muestra editable
 * antes de guardar. Nunca lanza excepcion; lo que no se reconoce queda
 * null / se avisa en {@link ReporteDetectado#advertencias()}.</p>
 */
public final class ReconocedorReporteCalificaciones {

    private static final Pattern MATRICULA = Pattern.compile("^\\d{7,8}$");
    private static final Pattern NOTA = Pattern.compile("^\\d{1,2}([.,]\\d{1,2})?$");
    private static final Pattern PERIODO = Pattern.compile("(20\\d{2})\\s*[-–—]\\s*(IV|III|II|I|[1-4]|[|!l]{1,3})(?![\\p{L}\\d])");
    // En mayuscula a proposito: la etiqueta del formulario ("Ciclo - Seccion:") va en minuscula.
    private static final Pattern CICLO = Pattern.compile("\\bCICLO\\s+([IVX]{1,4}|\\d{1,2}|[|!l]{1,3})(?![\\p{L}\\d])");
    private static final Pattern NOMBRE_COMPLETO = Pattern.compile(
            "((?:[A-ZÁÉÍÓÚÑ]{2,}\\s+)*[A-ZÁÉÍÓÚÑ]{2,})\\s*,\\s*"
                    + "([\\p{L}]+(?:\\s+[\\p{L}]+)*)");

    private ReconocedorReporteCalificaciones() {
    }

    public static ReporteDetectado reconocer(List<PalabraReconocida> palabras) {
        List<String> advertencias = new ArrayList<>();
        List<List<PalabraReconocida>> lineas = agruparEnLineas(palabras);
        String textoCompleto = String.join("\n", lineas.stream().map(ReconocedorReporteCalificaciones::textoDe).toList());

        String matricula = palabras.stream().map(PalabraReconocida::texto)
                .filter(t -> MATRICULA.matcher(t).matches()).findFirst().orElse(null);
        String periodo = buscarPeriodoPorPalabras(palabras);
        if (periodo == null) {
            periodo = buscarPeriodo(textoCompleto);
        }
        Integer ciclo = buscarCicloPorPalabras(palabras);
        if (ciclo == null) {
            ciclo = buscarCiclo(textoCompleto);
        }
        String[] nombre = buscarNombrePorPalabras(palabras);
        if (nombre == null) {
            nombre = buscarNombre(lineas);
        }

        List<CursoDetectado> cursos = leerTabla(palabras, advertencias);
        Double promedio = buscarPromedio(palabras);

        if (matricula == null) {
            advertencias.add("No se reconocio el N° de matricula.");
        }
        if (nombre == null) {
            advertencias.add("No se reconocio el nombre del estudiante.");
        }
        if (periodo == null) {
            advertencias.add("No se reconocio el periodo academico.");
        }
        if (ciclo == null) {
            advertencias.add("No se reconocio el ciclo.");
        }
        return new ReporteDetectado(matricula, nombre == null ? null : nombre[0], nombre == null ? null : nombre[1],
                nombre == null ? null : nombre[2], periodo, ciclo, textoCompleto, cursos, promedio, advertencias);
    }

    // ---- encabezado -------------------------------------------------------

    private static String buscarPeriodo(String texto) {
        Matcher m = PERIODO.matcher(texto);
        return m.find() ? m.group(1) + "-" + semestre(m.group(2)) : null;
    }

    private static Integer buscarCiclo(String texto) {
        Matcher m = CICLO.matcher(texto);
        return m.find() ? aNumero(comoRomano(m.group(1))) : null;
    }

    /**
     * El semestre es "I" o "II" (la institucion tiene dos periodos por anio). El OCR lee el trazo de la "I" como
     * "1", "4", "|", "!" o "IV", y la "II" como "2", "3" o "III": por eso cualquier otra lectura se lleva a uno de los dos.
     */
    private static String semestre(String valor) {
        return switch (valor) {
            case "1", "4", "I", "IV", "|", "!", "l" -> "I";
            case "2", "3", "II", "III", "||", "!!", "ll" -> "II";
            default -> comoRomano(valor).startsWith("II") ? "II" : "I";
        };
    }

    /** Respaldo cuando el texto de la fila quedo partido: "2026" y el semestre como palabras vecinas de la misma banda. */
    private static String buscarPeriodoPorPalabras(List<PalabraReconocida> palabras) {
        List<PalabraReconocida> anios = palabras.stream().filter(p -> p.texto().matches("20\\d{2}"))
                .sorted(Comparator.comparingInt(PalabraReconocida::y)).toList();
        for (PalabraReconocida anio : anios) {
            for (PalabraReconocida p : vecinasALaDerecha(palabras, anio)) {
                if (p.texto().matches("[-\u2013\u2014]+")) {
                    continue;
                }
                if (esRuido(p.texto())) {
                    continue;
                }
                String sufijo = p.texto().replaceFirst("^[-\u2013\u2014]+", "");
                if (sufijo.matches("IV|III|II|I|[1-4]|[|!l]{1,3}")) {
                    return anio.texto() + "-" + semestre(sufijo);
                }
                break;
            }
        }
        return null;
    }

    /** Respaldo para el ciclo: la palabra CICLO y lo que le sigue a la derecha en su misma banda. */
    private static Integer buscarCicloPorPalabras(List<PalabraReconocida> palabras) {
        for (PalabraReconocida ciclo : palabras.stream()
                .filter(p -> p.texto().equals(p.texto().toUpperCase(java.util.Locale.ROOT)) || p.texto().length() >= 5)
                .filter(p -> EmparejadorNombres.similitud(p.texto(), "CICLO") >= 0.7)
                .sorted(Comparator.comparingInt(PalabraReconocida::y)).toList()) {
            for (PalabraReconocida p : vecinasALaDerecha(palabras, ciclo)) {
                if (esRuido(p.texto())) {
                    continue;
                }
                if (p.texto().matches("[IVX]{1,4}|\\d{1,2}|[|!l]{1,3}")) {
                    return aNumero(comoRomano(p.texto()));
                }
                break;
            }
        }
        return null;
    }

    /** Un resto de la imagen sin ninguna letra ni numero (manchas, bordes de celda...), salvo la barra que puede ser una "I". */
    private static boolean esRuido(String texto) {
        return texto.codePoints().noneMatch(Character::isLetterOrDigit) && !texto.matches("[|!]+");
    }

    /** Palabras de la misma banda horizontal que {@code ancla} y a su derecha, de la mas cercana a la mas lejana. */
    private static List<PalabraReconocida> vecinasALaDerecha(List<PalabraReconocida> palabras, PalabraReconocida ancla) {
        return palabras.stream()
                .filter(p -> p != ancla && p.x() >= ancla.x() + (int) (ancla.ancho() * 0.6))
                .filter(p -> Math.abs(p.centroY() - ancla.centroY()) <= Math.max(10, ancla.alto()))
                .sorted(Comparator.comparingInt(PalabraReconocida::x)).toList();
    }

    /** Tesseract lee la "I" romana de una celda como "|" o "!": se traduce a "I" (una barra = I, dos = II...). */
    private static String comoRomano(String valor) {
        return valor.matches("[|!l]+") ? "I".repeat(valor.length()) : valor;
    }

    static Integer aNumero(String valor) {
        if (valor.matches("\\d+")) {
            return Integer.parseInt(valor);
        }
        int total = 0;
        int anterior = 0;
        for (int i = valor.length() - 1; i >= 0; i--) {
            int actual = switch (valor.charAt(i)) {
                case 'I' -> 1;
                case 'V' -> 5;
                case 'X' -> 10;
                default -> 0;
            };
            total += actual < anterior ? -actual : actual;
            anterior = Math.max(anterior, actual);
        }
        return total == 0 ? null : total;
    }

    private static final java.util.Set<String> CONECTORES = java.util.Set.of("DE", "DEL", "LA", "LAS", "LOS", "Y",
            "SAN", "SANTA", "VAN", "VON");

    /**
     * El nombre es lo que hay en la celda a la derecha de "...del Estudiante:" y antes de "Turno:", en una o dos
     * lineas (un nombre largo se parte). Se ignoran los restos sueltos que deja el ruido de la foto ("ss", "os").
     *
     * @return {apellidoPaterno, apellidoMaterno, nombres} o null si no se encontro la etiqueta.
     */
    private static String[] buscarNombrePorPalabras(List<PalabraReconocida> palabras) {
        PalabraReconocida etiqueta = palabras.stream()
                .filter(p -> EmparejadorNombres.similitud(p.texto(), "ESTUDIANTE") >= 0.7)
                .min(Comparator.comparingInt(PalabraReconocida::y)).orElse(null);
        if (etiqueta == null) {
            return null;
        }
        int alto = Math.max(10, etiqueta.alto());
        int xDerecha = palabras.stream()
                .filter(p -> EmparejadorNombres.similitud(p.texto(), "TURNO") >= 0.7)
                .filter(p -> Math.abs(p.centroY() - etiqueta.centroY()) <= 3 * alto && p.x() > etiqueta.x())
                .mapToInt(PalabraReconocida::x).min().orElse(Integer.MAX_VALUE);
        List<PalabraReconocida> celda = palabras.stream()
                .filter(p -> p.x() >= etiqueta.x() + etiqueta.ancho() - 4 && p.x() + p.ancho() <= xDerecha)
                .filter(p -> p.centroY() >= etiqueta.centroY() - alto * 1.3 && p.centroY() <= etiqueta.centroY() + alto * 2.6)
                .map(ReconocedorReporteCalificaciones::sinRuido)
                .filter(p -> p.texto().codePoints().noneMatch(Character::isDigit))
                .filter(p -> {
                    long letras = p.texto().codePoints().filter(Character::isLetter).count();
                    return letras >= 3 || (letras >= 1 && CONECTORES.contains(p.texto().toUpperCase(java.util.Locale.ROOT)));
                })
                .toList();
        if (celda.isEmpty()) {
            return null;
        }
        String texto = String.join(" ", agruparEnLineas(celda).stream().map(ReconocedorReporteCalificaciones::textoDe).toList());
        Matcher m = NOMBRE_COMPLETO.matcher(texto);
        if (!m.find()) {
            return null;
        }
        return partirNombre(m.group(1), m.group(2));
    }

    /** "COS!" es COSI (la I se lee como signo), "GARATE,." es "GARATE,": se limpian los restos de la foto en la palabra. */
    private static PalabraReconocida sinRuido(PalabraReconocida p) {
        String limpio = p.texto().replaceAll("[!|]", "I").replaceAll(",[.\u2022]+", ",")
                .replaceAll("^[^\\p{L}]+", "").replaceAll("[^\\p{L},]+$", "");
        return new PalabraReconocida(limpio, p.x(), p.y(), p.ancho(), p.alto());
    }

    private static String[] partirNombre(String apellidosTexto, String nombres) {
        String[] apellidos = apellidosTexto.strip().split("\\s+");
        nombres = nombres.strip().replaceAll("\\s+Turno.*$", "").strip();
        if (apellidos.length == 1) {
            return new String[] {apellidos[0], null, nombres};
        }
        // "DE LA CRUZ" y similares quedan mal partidos: el usuario corrige en pantalla.
        return new String[] {apellidos[0], String.join(" ", java.util.Arrays.copyOfRange(apellidos, 1, apellidos.length)),
                nombres};
    }

    /** @return {apellidoPaterno, apellidoMaterno, nombres} o null; mejor esfuerzo: las 2 primeras palabras son apellidos. */
    private static String[] buscarNombre(List<List<PalabraReconocida>> lineas) {
        // Se prefiere la fila de la etiqueta "...del Estudiante:" porque otras filas del encabezado
        // (p.ej. "EDUCACION SECUNDARIA, ESPECIALIDAD") tienen la misma forma "MAYUSCULAS, palabras".
        List<List<PalabraReconocida>> candidatas = new ArrayList<>(lineas.stream()
                .filter(l -> l.stream().anyMatch(p -> EmparejadorNombres.normalizar(p.texto()).equals("ESTUDIANTE")))
                .toList());
        if (candidatas.isEmpty()) {
            candidatas.addAll(lineas);
        }
        for (List<PalabraReconocida> linea : candidatas) {
            Matcher m = NOMBRE_COMPLETO.matcher(textoDe(linea));
            if (!m.find()) {
                continue;
            }
            // La linea puede traer a la derecha otra etiqueta ("Turno: Manana"): partirNombre la corta.
            return partirNombre(m.group(1), m.group(2));
        }
        return null;
    }

    /**
     * El promedio impreso es el numero con 2 decimales junto a "PROMEDIO PONDERADO..." (no siempre cae en la misma
     * linea que la palabra: la celda esta un poco mas arriba o abajo, sobre todo en fotos).
     */
    private static Double buscarPromedio(List<PalabraReconocida> palabras) {
        List<PalabraReconocida> promedios = palabras.stream()
                .filter(p -> EmparejadorNombres.similitud(p.texto(), "PROMEDIO") >= 0.75)
                .sorted(Comparator.comparingInt(PalabraReconocida::y)).toList();
        for (PalabraReconocida promedio : promedios) {
            PalabraReconocida mejor = null;
            for (PalabraReconocida p : palabras) {
                String limpio = p.texto().replaceAll("[^0-9.,]", "");
                if (!limpio.matches("\\d{1,2}[.,]\\d{2}") || p.centroX() < promedio.x()
                        || Math.abs(p.centroY() - promedio.centroY()) > 2.5 * Math.max(10, promedio.alto())) {
                    continue;
                }
                if (Double.parseDouble(limpio.replace(',', '.')) > 20) {
                    continue;
                }
                if (mejor == null || Math.abs(p.centroY() - promedio.centroY()) < Math.abs(mejor.centroY() - promedio.centroY())) {
                    mejor = p;
                }
            }
            if (mejor != null) {
                return Double.parseDouble(mejor.texto().replaceAll("[^0-9.,]", "").replace(',', '.'));
            }
        }
        return null;
    }

    // ---- tabla de cursos --------------------------------------------------

    /** Donde estan las columnas de la tabla en esta imagen (en pixeles); depende del escaneo/foto. */
    private record Geometria(int xNota, int tolNota, int izqCursos, int derCursos, int sitDesde, int sitHasta,
                             int yDesde, int yHasta, int alturaRef) {
    }

    private static boolean esCeldaCompetencia(PalabraReconocida p) {
        String t = p.texto();
        // Las celdas dicen "Competencia 3" (mixto); el encabezado va en MAYUSCULAS y no se cuenta como celda.
        return !t.equals(t.toUpperCase(java.util.Locale.ROOT)) && EmparejadorNombres.similitud(t, "COMPETENCIA") >= 0.72;
    }

    private static int mediana(List<Integer> valores) {
        List<Integer> orden = valores.stream().sorted().toList();
        return orden.get(orden.size() / 2);
    }

    /**
     * Ubica las columnas por los DATOS de la tabla, no por sus encabezados: las celdas "Competencia N" (repetidas
     * decenas de veces) fijan la columna de competencias, y las notas son los enteros 0-20 de la columna mas a la
     * derecha. Los encabezados son letra pequena y clara que en fotos se lee mal; los datos si se leen.
     */
    private static Geometria geometriaPorDatos(List<PalabraReconocida> palabras) {
        List<PalabraReconocida> celdas = palabras.stream().filter(ReconocedorReporteCalificaciones::esCeldaCompetencia).toList();
        if (celdas.size() < 4) {
            return null;
        }
        int xComp = mediana(celdas.stream().map(PalabraReconocida::x).toList());
        int ancho = mediana(celdas.stream().map(PalabraReconocida::ancho).toList());
        celdas = celdas.stream().filter(p -> Math.abs(p.x() - xComp) <= ancho * 0.6).toList();
        if (celdas.size() < 4) {
            return null;
        }
        int alto = Math.max(10, mediana(celdas.stream().map(PalabraReconocida::alto).toList()));
        int yMin = celdas.stream().mapToInt(PalabraReconocida::centroY).min().orElse(0);
        int yMax = celdas.stream().mapToInt(PalabraReconocida::centroY).max().orElse(0);

        List<PalabraReconocida> candidatas = palabras.stream()
                .filter(p -> p.texto().matches("\\d{1,2}") && Integer.parseInt(p.texto()) <= 20)
                .filter(p -> centroX(p) > xComp + 1.6 * ancho)
                .filter(p -> p.centroY() >= yMin - alto && p.centroY() <= yMax + alto)
                .toList();
        if (candidatas.size() < 3) {
            return null;
        }
        int xNota = mediana(candidatas.stream().map(ReconocedorReporteCalificaciones::centroX).toList());
        long enColumna = candidatas.stream().filter(p -> Math.abs(centroX(p) - xNota) <= 0.8 * ancho).count();
        if (enColumna < 3) {
            return null;
        }

        int d = Math.max(1, (int) ((xNota - xComp) / 0.78));   // mismas proporciones que la plantilla (ver geometriaPorEncabezados)
        Integer yPromedio = palabras.stream()
                .filter(p -> EmparejadorNombres.similitud(p.texto(), "PROMEDIO") >= 0.75)
                .map(PalabraReconocida::centroY).filter(y -> y > yMax).min(Integer::compare).orElse(null);
        int yHasta = Math.min(yPromedio == null ? Integer.MAX_VALUE : yPromedio - alto, yMax + 3 * alto);
        return new Geometria(xNota, (int) (d * 0.12), xNota - d - (int) (d * 0.23), xComp - Math.max(4, (int) (d * 0.02)),
                xNota - (int) (d * 0.30), xNota - (int) (d * 0.09), yMin - alto / 2, yHasta, alto);
    }

    /** Respaldo: ubica las columnas por los encabezados CURSOS / COMPETENCIA / SISTEMA cuando se leyeron bien. */
    private static Geometria geometriaPorEncabezados(List<PalabraReconocida> palabras) {
        PalabraReconocida competencia = palabras.stream()
                .filter(p -> EmparejadorNombres.normalizar(p.texto()).equals("COMPETENCIA"))
                .min(Comparator.comparingInt(PalabraReconocida::y)).orElse(null);
        PalabraReconocida sistema = palabras.stream()
                .filter(p -> EmparejadorNombres.normalizar(p.texto()).equals("SISTEMA"))
                .findFirst().orElse(null);
        if (competencia == null || sistema == null) {
            return null;
        }
        // "CURSOS" tambien aparece en el titulo del reporte: se toma el que esta en la misma fila que el encabezado de la tabla.
        PalabraReconocida cursos = palabras.stream()
                .filter(p -> EmparejadorNombres.normalizar(p.texto()).equals("CURSOS"))
                .min(Comparator.comparingInt(p -> Math.abs(p.centroY() - competencia.centroY()))).orElse(null);
        if (cursos == null) {
            return null;
        }
        int xNota = centroX(sistema);
        int distancia = Math.max(1, xNota - centroX(cursos));
        int yDesde = cursos.centroY() + (int) (1.5 * cursos.alto());
        Integer yPromedio = palabras.stream()
                .filter(p -> EmparejadorNombres.normalizar(p.texto()).equals("PROMEDIO"))
                .map(PalabraReconocida::centroY).filter(y -> y > yDesde).min(Integer::compare).orElse(null);
        return new Geometria(xNota, (int) (distancia * 0.12), centroX(cursos) - (int) (distancia * 0.23),
                competencia.x() - Math.max(4, (int) (distancia * 0.02)), xNota - (int) (distancia * 0.30),
                xNota - (int) (distancia * 0.09), yDesde, yPromedio == null ? Integer.MAX_VALUE : yPromedio - 5,
                cursos.alto());
    }

    private static List<CursoDetectado> leerTabla(List<PalabraReconocida> palabras, List<String> advertencias) {
        Geometria geo = geometriaPorDatos(palabras);
        if (geo == null) {
            geo = geometriaPorEncabezados(palabras);
        }
        if (geo == null) {
            advertencias.add("No se encontro la tabla de cursos (ni las celdas de competencias ni los encabezados). "
                    + "Pruebe girar la imagen o agregue los cursos a mano.");
            return List.of();
        }
        int xNota = geo.xNota();
        int toleranciaNota = geo.tolNota();
        int izquierdaCursos = geo.izqCursos();
        int derechaCursos = geo.derCursos();
        int yDesde = geo.yDesde();
        int yHasta = geo.yHasta();
        int alturaRef = geo.alturaRef();
        int situacionDesde = geo.sitDesde();
        int situacionHasta = geo.sitHasta();

        List<PalabraReconocida> notas = palabras.stream()
                .filter(p -> NOTA.matcher(p.texto()).matches())
                .filter(p -> Math.abs(centroX(p) - xNota) <= toleranciaNota)
                .filter(p -> p.centroY() > yDesde && p.centroY() < yHasta)
                .filter(p -> Double.parseDouble(p.texto().replace(',', '.')) <= 20)
                .sorted(Comparator.comparingInt(PalabraReconocida::centroY)).toList();

        List<PalabraReconocida> textoCursos = palabras.stream()
                .filter(p -> centroX(p) >= izquierdaCursos && p.x() + p.ancho() <= derechaCursos + 6)
                .filter(p -> p.centroY() > yDesde && p.centroY() < yHasta)
                // El N° de fila (1, 2, 3...) cae en el borde izquierdo de la columna.
                .filter(p -> !(p.texto().matches("\\d{1,2}")))
                .toList();
        List<List<PalabraReconocida>> lineasCurso = agruparEnLineas(textoCursos);

        int separacion = separacionTipica(notas, alturaRef);
        List<GrupoCurso> grupos = new ArrayList<>();
        for (PalabraReconocida nota : notas) {
            grupos.add(new GrupoCurso(nota));
        }
        List<GrupoCurso> sinNota = new ArrayList<>();
        for (List<PalabraReconocida> linea : lineasCurso) {
            int yLinea = (int) linea.stream().mapToInt(PalabraReconocida::centroY).average().orElse(0);
            GrupoCurso cercano = grupos.stream()
                    .min(Comparator.comparingInt(g -> Math.abs(g.nota.centroY() - yLinea))).orElse(null);
            if (cercano != null && Math.abs(cercano.nota.centroY() - yLinea) <= separacion * 0.6) {
                cercano.lineas.add(linea);
                continue;
            }
            // Curso con nombre pero sin nota (todavia no calificado): se agrupa con las lineas contiguas.
            GrupoCurso ultimo = sinNota.isEmpty() ? null : sinNota.get(sinNota.size() - 1);
            if (ultimo != null && yLinea - ultimo.yUltimaLinea() <= alturaRef * 1.8) {
                ultimo.lineas.add(linea);
            } else {
                GrupoCurso nuevo = new GrupoCurso(null);
                nuevo.lineas.add(linea);
                sinNota.add(nuevo);
            }
        }
        grupos.addAll(sinNota);
        grupos.sort(Comparator.comparingInt(GrupoCurso::yReferencia));

        // Columna "Calificacion del curso": a la izquierda de la de nota, entre ella y la de competencias.
        List<PalabraReconocida> textoSituacion = palabras.stream()
                .filter(p -> centroX(p) >= situacionDesde && centroX(p) <= situacionHasta)
                .filter(p -> p.centroY() > yDesde && p.centroY() < yHasta)
                .filter(p -> p.texto().codePoints().filter(Character::isLetter).count() >= 2
                        || p.texto().matches("[DLEIP]"))
                .toList();

        List<CursoDetectado> resultado = new ArrayList<>();
        for (GrupoCurso g : grupos) {
            String nombre = limpiarNombreCurso(
                    g.lineas.stream().flatMap(List::stream).map(PalabraReconocida::texto).toList());
            if (nombre.replaceAll("[^\\p{L}]", "").length() < 3) {
                continue; // fila de la tabla sin curso (p.ej. la fila 7 vacia del formato) o puro ruido
            }
            Double valor = g.nota == null ? null : Double.parseDouble(g.nota.texto().replace(',', '.'));
            String situacion = g.nota == null ? null : LectorSituacion.codigoDe(textoSituacion.stream()
                    .filter(p -> Math.abs(p.centroY() - g.nota.centroY()) <= separacion * 0.6)
                    .sorted(Comparator.comparingInt(PalabraReconocida::centroY).thenComparingInt(PalabraReconocida::x))
                    .map(PalabraReconocida::texto).toList());
            resultado.add(new CursoDetectado(nombre, valor, situacion));
        }
        return resultado;
    }

    /**
     * Quita el ruido que dejan las lineas de la tabla ("|", "!", letras sueltas) y convierte la barra final
     * en el numeral romano "I" (p.ej. "DESARROLLO PERSONAL |" es "... I").
     */
    private static String limpiarNombreCurso(List<String> tokens) {
        List<String> limpios = new ArrayList<>();
        boolean barraFinal = false;
        for (String token : tokens) {
            if (token.matches("[|!l]+")) {
                barraFinal = true;
                continue;
            }
            boolean tieneLetra = token.codePoints().anyMatch(Character::isLetter);
            boolean letraSuelta = token.length() == 1 && !"YEAOUIVX".contains(token);
            if (!tieneLetra || letraSuelta) {
                continue;
            }
            limpios.add(token);
            barraFinal = false;
        }
        if (barraFinal) {
            limpios.add("I");
        }
        return String.join(" ", limpios);
    }

    private static int separacionTipica(List<PalabraReconocida> notas, int alturaPalabra) {
        if (notas.size() < 2) {
            return Math.max(40, alturaPalabra * 4);
        }
        List<Integer> saltos = new ArrayList<>();
        for (int i = 1; i < notas.size(); i++) {
            saltos.add(notas.get(i).centroY() - notas.get(i - 1).centroY());
        }
        saltos.sort(Integer::compare);
        return saltos.get(saltos.size() / 2);
    }

    private static final class GrupoCurso {
        final PalabraReconocida nota;
        final List<List<PalabraReconocida>> lineas = new ArrayList<>();

        GrupoCurso(PalabraReconocida nota) {
            this.nota = nota;
        }

        int yUltimaLinea() {
            return (int) lineas.get(lineas.size() - 1).stream().mapToInt(PalabraReconocida::centroY).average().orElse(0);
        }

        int yReferencia() {
            return nota != null ? nota.centroY() : yUltimaLinea();
        }
    }

    // ---- utilidades ---------------------------------------------------------

    private static int centroX(PalabraReconocida p) {
        return p.x() + p.ancho() / 2;
    }

    private static String textoDe(List<PalabraReconocida> linea) {
        return String.join(" ", linea.stream().map(PalabraReconocida::texto).toList());
    }

    /** Agrupa palabras en lineas horizontales por su centro en Y (mismo criterio que {@link ReconocedorActa}). */
    private static List<List<PalabraReconocida>> agruparEnLineas(List<PalabraReconocida> palabras) {
        List<PalabraReconocida> ordenadas = palabras.stream()
                .sorted(Comparator.comparingInt(PalabraReconocida::centroY)).toList();
        if (ordenadas.isEmpty()) {
            return List.of();
        }
        int alturaTipica = (int) ordenadas.stream().mapToInt(PalabraReconocida::alto).average().orElse(20);
        int tolerancia = Math.max(8, alturaTipica / 2);

        List<List<PalabraReconocida>> lineas = new ArrayList<>();
        List<PalabraReconocida> actual = new ArrayList<>();
        int centro = 0;
        for (PalabraReconocida p : ordenadas) {
            if (actual.isEmpty() || Math.abs(p.centroY() - centro) <= tolerancia) {
                actual.add(p);
                centro = (int) actual.stream().mapToInt(PalabraReconocida::centroY).average().orElse(0);
            } else {
                lineas.add(ordenarPorX(actual));
                actual = new ArrayList<>(List.of(p));
                centro = p.centroY();
            }
        }
        lineas.add(ordenarPorX(actual));
        return lineas;
    }

    private static List<PalabraReconocida> ordenarPorX(List<PalabraReconocida> linea) {
        return linea.stream().sorted(Comparator.comparingInt(PalabraReconocida::x)).toList();
    }

    /**
     * @param situacion codigo de {@code EscalaLiteral} leido de la columna "Calificacion del curso" (D/Destacado,
     *                  L/Logrado, E/En proceso, I/Inicio, P/Previo al inicio), o null si no se pudo leer.
     * @param nota null si el curso aparece en el reporte pero sin calificacion. */
    public record CursoDetectado(String nombre, Double nota, String situacion) {
    }

    /**
     * @param periodo        con el formato del catalogo ("2026-I"), o null.
     * @param ciclo          numero de ciclo (CICLO I = 1), o null.
     * @param textoCompleto  todo el texto reconocido, para ubicar el programa de estudios contra el catalogo.
     * @param promedioReporte promedio ponderado que trae impreso el reporte, para contrastar con el calculado.
     */
    public record ReporteDetectado(String matricula, String apellidoPaterno, String apellidoMaterno, String nombres,
                                    String periodo, Integer ciclo, String textoCompleto, List<CursoDetectado> cursos,
                                    Double promedioReporte, List<String> advertencias) {
    }
}
