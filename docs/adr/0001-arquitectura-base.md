# ADR 0001: Arquitectura base de SIGFA

## Contexto

SIGFA es una aplicación de escritorio Windows offline (Java 21 + JavaFX +
Spring Boot + SQLite + JasperReports) para administrar fichas académicas.
Debe mantenerse durante años, ejecutarse sin servidor ni internet, y estar
preparada para escalar a otras instituciones más adelante.

## Decisiones

- **Sin `module-info.java` (classpath plano, no JPMS estricto)**: Spring,
  Hibernate, JasperReports y Apache POI no están pensados para JPMS
  estricto. JavaFX es modular, pero eso se aprovecha solo en el runtime
  generado por `jlink`/`jpackage` (fase de empaquetado), no en el código
  de la app.
- **Maven single-module**, organizado por capa (`config`, `shell`, `common`)
  y por *feature* a medida que se agreguen (`institucion`, `estudiante`,
  `trayectoria`, `nota`, `periodo`, `ficha`, `correlativo`, `usuario`,
  `auditoria`, `reporte`, `importacion`, `backup`, `meritos`), cada uno con
  `domain/dto/repository/service/ui` internamente.
- **Capas**: UI (JavaFX, controllers `@Component`) → Services (`@Service`,
  lógica y cálculos académicos, transacciones) → Repositories (Spring Data
  JPA) → SQLite. Nada de lógica de negocio en los controllers.
- **Spring Boot + JavaFX**: `SpringApplicationBuilder` arranca en
  `Application.init()` (hilo no-FX); el `ApplicationContext` se cierra en
  `Application.stop()`. `FXMLLoader` usa un `controllerFactory` respaldado
  por Spring.
- **Rutas de datos de usuario**: `%USERPROFILE%\.sigfa\{data,backups,
  documents,logs}`, resueltas por `AppPaths` (clase pura, testeable) y
  conectadas al arranque de Spring vía un `EnvironmentPostProcessor`
  (`META-INF/spring.factories`) que crea los directorios y fija
  `spring.datasource.url` antes de que se construya el `DataSource`.
- **Flyway controla el esquema**; Hibernate en `ddl-auto: none` en la Fase 1
  (sin entidades de dominio reales), pasando a `validate` desde la Fase 2 en
  adelante — nunca `update`/`create`.
- **SQLite**: dialecto `org.hibernate.community.dialect.SQLiteDialect`.
  Hikari `maximum-pool-size: 1` + `journal_mode=WAL` +
  `busy_timeout=5000`, porque SQLite solo admite un escritor concurrente.
- **Tipos JDBC en `ddl-auto: validate` (aplica a TODA entidad futura)**:
  SQLite no tiene tipos `BIGINT`/`BOOLEAN`/`TIMESTAMP` nativos, y su
  driver JDBC reporta el tipo Java segun el texto declarado en la DDL, no
  segun el tipo real de Hibernate. Esto rompe la validacion de esquema de
  forma silenciosa si no se corrige:
  - `id INTEGER PRIMARY KEY AUTOINCREMENT` (unico texto que SQLite acepta
    para el alias de rowid/autoincrement — `BIGINT` no sirve) se reporta
    como `Types.INTEGER`, no `Types.BIGINT`. Resuelto centralizando el id
    en `IdentifiableEntity` con `@JdbcTypeCode(SqlTypes.INTEGER)`, del que
    heredan `BaseEntity` y toda entidad.
  - Cualquier otro campo `Long` (FK cruda, no `@ManyToOne`) mapeado a una
    columna `INTEGER` necesita el mismo `@JdbcTypeCode(SqlTypes.INTEGER)`
    a mano (ver `Auditoria.usuarioId`). Un `@ManyToOne` hacia una entidad
    con `IdentifiableEntity` NO lo necesita: hereda el tipo del `@Id`
    referenciado automaticamente. Prefiere `@ManyToOne` sobre `Long`
    crudo por esta razon, salvo que el desacople sea deliberado (como en
    auditoria).
  - Campos `boolean` (columnas `INTEGER` 0/1) necesitan
    `@JdbcTypeCode(SqlTypes.INTEGER)` (ver `Usuario.activo`).
  - Campos `Instant` (columnas `TEXT` ISO-8601) **no** se resuelven con
    `@JdbcTypeCode(SqlTypes.VARCHAR)`: pasa la validacion de esquema pero
    revienta en tiempo de ejecucion (`Could not convert 'java.time.Instant'
    to 'java.lang.String'`). Se resuelve con un `@Convert(converter =
    InstantStringConverter.class)` explicito (`common.persistence`),
    usado por `BaseEntity.createdAt/updatedAt` y `Auditoria.fecha`.
- **Todo `@ManyToOne` usa `FetchType.EAGER`, no `LAZY`**: con
  `spring.jpa.open-in-view: false` (deliberado, ver mas abajo), cada
  metodo de repositorio no transaccional abre y cierra su propia sesion.
  Un proxy `LAZY` devuelto por un service de solo-lectura (ninguno de los
  `listar*`/`buscar*` esta anotado `@Transactional`) revienta con
  `LazyInitializationException` en cuanto la UI navega la relacion (p.ej.
  `registro.getSituacion()`, `planCurso.getCurso()`) fuera de esa sesion
  ya cerrada -- error descubierto en la Fase 8 (`RegistroAcademico.
  situacion`), pero que ya afectaba en silencio a `Trayectoria.programa/
  planEstudio` (Fase 7) y `PlanCurso.curso` (Fase 5) sin que ningun test
  automatizado lo hubiera ejercitado todavia. Como todas las entidades de
  este dominio son catalogos pequeños pensados para mostrarse siempre
  junto a su padre (nunca colecciones grandes en un loop), `EAGER` en
  todos lados es mas simple y robusto que perseguir cada caso con
  `@Transactional` o *fetch joins* ad-hoc.
- **`situaciones_academicas` es una tabla catalogo, no un enum fijo**: el
  pedido original exige que la lista de situaciones (APROBADO, DESAPROBADO,
  PENDIENTE, CONVALIDADO, RETIRADO, RECUPERACION...) sea ampliable desde
  Configuracion. Los demas estados operativos (estado de plan/estudiante/
  trayectoria/periodo, rol de usuario) SI usan `CHECK` porque estan atados a
  logica de la aplicacion, no a politica academica configurable.
- **Jar plano (maven-shade-plugin)** en vez del fat-jar por defecto de
  `spring-boot-maven-plugin` (jars anidados), porque el formato anidado es
  problemático para `jpackage`/`jlink` en la fase de empaquetado.
- **`headless(false)` explícito** al construir el `SpringApplicationBuilder`,
  porque Boot pone `java.awt.headless=true` por defecto, lo cual puede
  causar fallos sutiles con JasperReports (usa AWT/Graphics2D) más adelante.
- **Snapshot histórico de fichas = el PDF ya renderizado, sin tabla de
  datos aparte** (Fase 12): `fichas_generadas` guarda `archivo_path`
  apuntando al PDF exportado en el momento de confirmar. Si una nota
  cambia después, la ficha ya emitida sigue mostrando el valor que tenía
  al confirmarse porque nunca se vuelve a generar desde datos en vivo —
  el archivo en sí es la representación histórica, no hace falta
  serializar los datos de entrada por separado.
- **`previsualizar()`/`confirmarYGuardar()` como los únicos dos caminos
  para producir una ficha** (Fase 12): `previsualizar` renderiza con
  `correlativo=null` (la plantilla muestra "BORRADOR" en su lugar) y no
  toca la base de datos, así que se puede repetir libremente. Sólo
  `confirmarYGuardar` asigna el siguiente número correlativo (MAX+1 por
  año, vía `FichaGeneradaRepository.findTopByAnioOrderByNumeroSecuencialDesc`)
  y persiste el archivo + la fila histórica, dentro de una única
  transacción. Un `MAX+1` sin bloqueo explícito es seguro aquí porque
  SIGFA es monousuario por proceso (un solo hilo de conexión Hikari) —
  esto dejaría de ser válido si la app alguna vez ganara concurrencia
  real.
- **`FichaGenerada` no tiene setters de negocio salvo `anular()`**: una
  ficha oficial ya emitida no se edita nunca, sólo se puede marcar como
  anulada (con motivo) — igual que el PDF que referencia, es un
  documento histórico inmutable.
- **Importación Excel (Fase 13) nunca crea catálogos estructurales**:
  Programa, Plan, Ciclo, Curso, Periodo y Situación se resuelven por
  código/nombre pero deben existir de antemano (configurados a mano en
  "Catálogos académicos"); sólo Estudiante y Trayectoria se crean sobre
  la marcha si faltan. Evita que una fila mal tipeada cree silenciosamente
  un curso o periodo fantasma que después hay que limpiar a mano.
- **Un solo formato de fila cubre notas-de-existentes e
  histórico-completo**: si las columnas Programa/Plan vienen vacías,
  `ImportacionNotasService` usa la trayectoria activa del estudiante; si
  vienen llenas, la resuelve o la inicia. Mismo código, dos casos de uso,
  en vez de dos importadores separados.
- **Cada fila se procesa de forma independiente** (estudiantes y notas):
  una fila inválida no aborta el archivo completo, queda registrada en
  `ResultadoImportacion.errores()` con su número de fila. Las filas de
  notas válidas se agrupan por (trayectoria, periodo) para reutilizar
  `RegistroAcademicoService.guardarMasivo` tal cual, sin duplicar su
  lógica de "sólo toca lo que cambió".
- **Backup/restauración copia el archivo SQLite completo, no exporta/reimporta datos** (Fase 14): más simple y a prueba de futuros cambios de esquema. Como la base usa `journal_mode=WAL`, `respaldar()` fuerza `PRAGMA wal_checkpoint(FULL)` antes de copiar (si no, los cambios más recientes podrían seguir solo en el archivo `-wal` y no en `sigfa.db`). `restaurar()` cierra el pool Hikari antes de sobreescribir el archivo (en Windows no se puede reemplazar un archivo que el propio proceso tiene abierto) y borra los `-wal`/`-shm` sobrantes; la aplicación debe cerrarse y reabrirse después porque un `DataSource` de Spring ya cerrado no se puede "reabrir" en caliente. `restaurar()` además crea automáticamente un respaldo de seguridad del estado actual antes de sobreescribir, para que una restauración equivocada sea reversible.
- **Orden de mérito reutiliza los mismos servicios ADMIN-only de catálogos** (Fase 14) que ya usan los combos de `TrayectoriaController` para elegir programa/plan — por eso su acceso desde el dashboard también queda ADMIN-only, no porque el reporte en sí deba estarlo, sino porque `ProgramaEstudioService.listar()`/`PlanEstudioService.listarPorPrograma()` ya lo exigían desde la Fase 7.
- **Orden de mérito no persiste nada ni usa correlativo** (a diferencia de la ficha, Fase 12): es un reporte regenerable en cualquier momento a partir de datos en vivo, no un documento oficial cuyo contenido deba congelarse.
- **Nota sobre numeración de fases**: lo documentado aquí como "Fase 14" correspondía en realidad al roadmap original a Backup + la Fase 16 (Orden de mérito, adelantada). La Fase 15 real del roadmap es Auditoría — el registro (`AuditoriaService.registrar`) ya existía desde la Fase 6, lo que faltaba era el visor. No se renumeran las entradas ya escritas de este ADR para no reescribir historia; este comentario es la aclaración.
- **El visor de auditoría solo restringe la lectura, no el registro** (Fase 15): `AuditoriaService.registrar()` sigue sin exigir sesión (se llama, entre otros, desde un intento de login fallido sin usuario autenticado); solo los métodos nuevos de consulta (`buscar`, `listarAcciones`, `listarEntidades`) exigen rol ADMIN.
- **Filtro de auditoría con parámetros opcionales en una sola `@Query`** (`WHERE (:x IS NULL OR columna = :x) AND ...`) en vez de Specifications de Spring Data: consistente con el resto del proyecto (siempre `@Query`/derived queries explícitas, nunca Specification/Criteria API), y suficiente para los cinco filtros de esta pantalla.
- **Una sola hoja de estilos global (`/css/sigfa.css`), registrada de forma centralizada en `NavigationService`** (Fase 17, pulido visual), en vez de que cada FXML declare la suya: `mostrarEnVentanaPrincipal` la agrega una sola vez a la `Scene` persistente que comparten login y dashboard, y `abrirModal` la agrega a cada `Scene` nueva de cada modal. Así las ~15 pantallas existentes (y las futuras) heredan automáticamente la misma paleta/tipografía/estilo de tabla y botón sin que haga falta tocar cada archivo uno por uno — el `.button:default` (pseudo-clase que JavaFX ya aplica sola a cualquier botón con `defaultButton="true"`, atributo que varias pantallas ya traían) se resalta con el color de marca, dándole jerarquía visual a la acción principal de cada pantalla gratis.
- **`.button-danger` es una clase explícita, aplicada a mano solo en un puñado de botones realmente destructivos** (restaurar respaldo, anular ficha) en vez de inferirla del texto del botón: aplicarla en todos lados diluiría la señal de "esto es peligroso e irreversible".
- **JavaFX CSS no acepta la sintaxis `linear-gradient(to <corner>, ...)` de CSS3** (solo `from <punto> to <punto>` o un ángulo): se descubrió al revisar el archivo, antes de que causara una advertencia de parseo en tiempo de ejecución.
- **Empaquetado (Fase 18) via script (`scripts/build-installer.ps1`), no un plugin Maven de jpackage de terceros**: el pipeline (jlink → jpackage app-image → jpackage instalador) corre una sola vez por release, no en cada `mvn package`, y un script explícito es más fácil de auditar/documentar línea por línea que la configuración de un plugin externo — consistente con la filosofía del proyecto de preferir herramientas entendidas y explícitas.
- **La lista de módulos de `jlink` no puede salir solo de `jdeps --print-module-deps`**: se probó, y la salida no incluía `java.desktop` (necesario para `SwingNode`/`JRViewer`/`java.awt.Desktop`, ver Fase 11) porque `jdeps` solo ve referencias de bytecode estáticas, no las que Spring/Hibernate resuelven por reflexión ni las que dependen de las librerías nativas nada más. La lista final es la salida de `jdeps` ampliada a mano con los módulos que se sabe que la app usa, **verificada ejecutando la app real** con el runtime resultante antes de darla por buena — confiar ciegamente en `jdeps` para esto habría producido un instalador que falla en tiempo de ejecución con un error críptico de clase faltante.
- **`jpackage --type exe` (instalador real) requiere WiX Toolset 3.x instalado** (no viene con el JDK); `--type app-image` (carpeta con `SIGFA.exe` autocontenido, sin instalador) no lo necesita. El script detecta si `candle.exe` está en el PATH y genera solo el app-image si falta, con una advertencia, en vez de fallar duro.
- **`mainClass="pe.edu.sigfa.Launcher"` para jpackage, no `SigfaJavaFxApp` directamente**: mismo motivo que en `pom.xml` desde la Fase 1 — evita el chequeo de módulos de JavaFX que falla cuando la clase con `main()` extiende `Application` y se ejecuta desde un jar plano sin `module-info.java`.
- **OCR (importar fichas/notas escaneadas) via Tess4J (Tesseract local) + Apache PDFBox, no un servicio en la nube**: consistente con el principio "offline, sin internet" de este ADR — Tess4J trae JNA, que extrae librerías nativas de Tesseract/Leptonica a un directorio temporal en tiempo de ejecución; el `ServicesResourceTransformer` que ya tenía el `maven-shade-plugin` para otras dependencias fusiona sin configuración extra los `META-INF/services` que JNA necesita. Los datos de idioma (`spa.traineddata`) no caben dentro de lo que Tesseract puede leer de un jar, así que se embeben como recurso y se copian una sola vez a `sigfa.tessdata-dir` (ver `AppPaths`) la primera vez que se usa el OCR, mismo patrón que ya usa `InstitucionService` para el logo. **Se verificó ejecutando OCR real** (no solo compilando) tanto con el runtime generado por `jlink` como desde el jar sombreado final, antes de dar por buena la integración — misma disciplina que ya exigía este ADR para `java.desktop`/`jdk.unsupported`; no hizo falta ampliar la lista de módulos de `jlink`, JNA funcionó con los módulos ya presentes.
- **El OCR es un asistente de llenado, no un importador automático**: nunca guarda nada por sí solo. Pre-llena los mismos formularios/listas que ya existen (el diálogo "Nuevo estudiante", la pantalla de registro de notas) y el usuario revisa/corrige antes de confirmar con los botones de siempre, que llaman exactamente a los mismos métodos de servicio (`EstudianteService.crear`, `RegistroAcademicoService.guardarMasivo`) que usan la carga manual y el importador de Excel — el OCR no introduce una ruta de persistencia ni reglas de negocio nuevas.

## Consecuencias

- Los cambios de esquema no triviales en SQLite (sin `ALTER TABLE`
  completo) probablemente necesiten el patrón "crear tabla nueva → copiar
  datos → drop → rename" en los scripts Flyway.
- El paralelismo de acceso a datos está limitado por SQLite; ningún
  servicio futuro debe mantener transacciones largas en el hilo de UI.
- El proyecto queda fijado a Windows (`classifier=win` para JavaFX); dar
  soporte multi-SO en el futuro requeriría introducir `os-maven-plugin`.
- **OCR de un reporte de calificaciones por estudiante (cursos por NOMBRE)**: `ReconocedorReporteCalificaciones` lee por posicion las columnas de la tabla (anclando cada fila en la nota 0-20 de la columna "Calificacion para el sistema") y `EmparejadorNombres` empareja cada nombre contra los cursos del plan con tolerancia a errores del OCR (Levenshtein + comparacion palabra a palabra; "I" y "II" no se confunden: sin coincidencia exacta y con ambiguedad, la fila queda sin curso para que el usuario elija). Las fotos de celular no sirven tal cual: `PreprocesadorImagen` (ampliar, umbral adaptativo, borrar lineas de la tabla) fue lo que permitio leer las notas de las celdas. Si el estudiante ya existe (matricula = DNI/codigo) solo se agregan notas a su trayectoria; la situacion se deduce de la nota (`EscalaLiteral`), no del texto "Logrado/En proceso" impreso. Periodo/programa/plan/ciclo/curso nunca se crean desde el OCR.
- **La situacion se lee de la columna "Calificacion del curso" y la nota solo la respalda** (`LectorSituacion`): acepta la letra sola (D, L, E, I, P) o la palabra (Destacado, Logrado, En proceso, Inicio, Previo al inicio) con tolerancia a errores del OCR, tanto en el reporte de un estudiante como en el acta consolidada (donde "T" sigue siendo Retirado). Si lo leido contradice a la escala deducida de la nota, se avisa en pantalla: suele indicar una nota mal leida.
- **Formato impreso de la ficha**: columnas Curso (solo el nombre, sin codigo), Nota, Creditos, Puntaje (nota x creditos), Fecha y Observaciones; la Situacion ya no se imprime. El pie de cada ciclo pone el promedio ponderado semestral bajo Nota y las sumas de creditos y de puntaje bajo sus columnas. Firmas: "Secretario Académico" y "Director General". La fecha de emision es la de hoy (el dia que se genera), no el fin de un periodo; la columna Fecha de cada curso si sigue siendo el fin del periodo en que se registro la nota.
- **La ficha de cualquier especialidad cabe en 2 hojas como maximo** (10 ciclos, 55 cursos, nombres de hasta ~100 caracteres, todo calificado): se logro compactando margenes y alturas de banda y ensanchando la columna Curso, con las mismas columnas, tipografia y estilo; un nombre largo pasa a un segundo renglon en vez de cortarse. Cada ciclo sigue entero en una hoja (`keepTogether`). `FichaDosHojasTest` lo verifica con los 6 planes reales (copia del Excel en `src/test/resources/ficha/`).
- **Identificacion visual en la ficha**: la hoja 2 en adelante repite "institucion - estudiante - FICHA ACADEMICA" en cursiva con una linea gris tenue (el PDF estandar no soporta transparencia real en lineas, asi que "semi transparente" se logra con gris claro); el dato del programa se rotula "Programa de estudios"; y cada ciclo se distingue con una franja azulada en su titulo y franjas gris claro en el encabezado de columnas y en los totales, sin sumar altura (se mantienen las 2 hojas). El titulo de cada ciclo va solo en letras ("PRIMER CICLO" ... "DECIMO CICLO", `TituloCiclo`; sin el numero romano, que era redundante), calculado desde el numero de ciclo y no desde el nombre que tenga en el catalogo.
- **Encabezado de la ficha**: logo de 72 pt, nombre de la institucion centrado respecto a la hoja (en un campo simetrico de 359 pt entre el logo y el margen derecho, en negrita de 10 pt para que el nombre completo no choque con el logo) y sin la direccion; el parametro `institucionDireccion` sigue llegando a la plantilla pero ya no se imprime.
- **OCR de un PDF con muchos reportes (1 hoja = 1 estudiante)**: `LectorReportesPdf` rasteriza cada hoja a 300 DPI y la lee con el mismo `ReconocedorReporteCalificaciones`; si una hoja no se lee derecha prueba girarla 90/270/180 y se queda con la que mejor se lee. `ResolutorReporte` (compartido con la pantalla de un solo estudiante) convierte lo leido en una propuesta -estudiante existente o nuevo, plan, ciclo, periodo y curso del plan por cada renglon- y la clasifica LISTO o REVISAR: es REVISAR si algo no se identifico, si un curso se empareja dos veces, si la matricula existe pero con otro apellido, si dos hojas del lote repiten estudiante+ciclo+periodo, o si el promedio impreso no coincide con el calculado con los creditos del plan (la defensa principal contra una nota mal leida). La pantalla muestra la lista; las LISTO vienen marcadas, las dudosas se abren en la pantalla de un estudiante para corregirlas (la lista conserva su estado) y nada se guarda sin confirmar. Un aviso de situacion contradictoria solo salta si difiere en mas de un nivel de la escala, porque en el reporte real un 14 viene como EN PROCESO. Cada hoja guardada es independiente: una que falla no revierte las demas.
- **Bug corregido en `OcrService.rotar`**: giraba mal 90/270 (dejaba franjas negras y el contenido fuera del cuadro), por lo que el boton "Rotar 90°" de las pantallas de OCR entregaba una imagen inutil; ahora usa una `AffineTransform` y esta cubierto por `OcrServiceRotarTest`.
- **Mejora de la lectura de reportes con fotos reales** (medida con 8 fotos de reportes en un PDF y 12 fotos sueltas): la tabla ya no se ubica por sus encabezados (CURSOS/COMPETENCIA/SISTEMA, letra pequena y clara que Tesseract destroza en fotos) sino por los DATOS que si lee bien: las celdas "Competencia N" fijan la columna de competencias y las notas son los enteros 0-20 de la columna mas a la derecha; los encabezados quedan de respaldo. Resultado: de 18/48 notas correctas y 3 de 8 hojas con tabla a 48/48 notas, 48/48 situaciones, 8/8 promedios impresos y 8/8 hojas LISTO, y el tiempo bajo de ~11 s a ~3.5 s por hoja (las hojas ya no necesitan probar los 4 giros). En las 12 fotos sueltas (muchas de costado, enderezadas solas) 10 de 12 cuadran con su promedio impreso. Tambien: el nombre se toma de la celda entre "Estudiante:" y "Turno:" limpiando el ruido de cada palabra ("COS!" es COSI); el promedio impreso se busca cerca de la palabra PROMEDIO aunque no caiga en su misma linea; el semestre solo puede ser I o II (la institucion tiene 2 periodos por anio), asi que "1", "4", "IV" o una barra se leen como I; el ciclo ilegible se deduce de los cursos; un periodo ilegible se completa con el que tiene la mayoria del lote (se avisa como nota informativa, no bloquea). Una hoja sin promedio impreso legible, o con matricula de 7 digitos, pide revision: sin el promedio no hay con que verificar las notas. Los tests con las fotos reales (`PdfRealMasivoTest`, `PdfRealMasivoResolucionTest`) se omiten solos si el PDF no esta en el equipo, porque son datos de estudiantes.
- **Escala literal confirmada con los reportes reales**: 19-20 Destacado, **15-18 Logrado**, **11-14 En proceso**, 1-10 Inicio, 0 o sin nota Previo al inicio (antes estaba 14-18 / 11-13; en los reportes impresos el 14 figura como EN PROCESO). Solo afecta a lo que se autocompleta cuando no hay situacion leida; las situaciones ya guardadas se conservan tal cual.
- **Centro de reportes (fase 1)**: `ReporteService` produce cada reporte como una `TablaReporte` (titulo, filtros, encabezado opcionalmente agrupado, filas de texto) que la pantalla (`ReportesController`), `ExportadorExcel` (POI: numeros como numeros, celdas combinadas) y `ExportadorPdf` (PDFBox: paginado, encabezado repetido, "Pagina X de N", semaforo, firmas) leen igual: un reporte nuevo solo tiene que producir una tabla. Reportes: **acta consolidada** (mismo orden Sit./Nota/PTJ por curso que lee el OCR de actas, con promedio por curso al pie y firmas Secretario Academico / Director General), **cuadro de resultados por curso** (situaciones, aprobados, % de aprobacion, promedio, min/max), **estudiantes en riesgo y promocion**, **cobertura de notas por ciclo** y **pendientes de cargar** (cursos que faltan por estudiante y activos sin ninguna nota en el periodo). Reglas (`ReglasAcademicas`, confirmadas por la secretaria academica): se aprueba con nota >= 11 (asi "En proceso" 11-14 cuenta como aprobado) y se promueve con >= 75% de los creditos del ciclo aprobados. Riesgo: ALTO si no llega al 75% ni aprobando lo que falta, INCOMPLETO si faltan notas para decidir, MEDIO si promueve con cursos desaprobados, BAJO si todo en orden. Es informacion interna: no aparece en la ficha academica. Solo lectura y abierto a administrador y operador (usa repositorios, no los servicios de catalogo que exigen ADMIN). Probado con los datos reales (copia de la base): el acta del primer ciclo de Matematica reproduce los promedios de los reportes impresos.
- **El orden de merito pasa al Centro de reportes y se reescribe** (se elimina la pantalla y el `MeritoService` anteriores; el boton "Orden de merito" del menu queda como acceso directo, visible para administrador y operador). Reglas confirmadas: (1) entran TODOS los estudiantes con notas, tambien quien tiene cursos desaprobados o notas por cargar, con una columna Observacion que lo dice; (2) los empatados comparten el puesto (1, 2, 2, 4...) comparando el promedio a 2 decimales, como se imprime, sin desempatar por nombre; (3) tercio y quinto superior: el primer 1/3 y 1/5 de los estudiantes del orden, redondeado hacia arriba e incluyendo a los empatados en el corte; (4) se puede limitar a los N primeros puestos (cuadro de honor), tambien incluyendo empatados en el corte. Ambitos: un ciclo en un periodo, un ciclo con sus notas vigentes de cualquier periodo (una recuperacion reemplaza a la nota anterior), o el acumulado de todo el plan.
- **Version oficial de los documentos (acta consolidada, orden de merito)**: el reporte interno (Excel, PDF con "Reporte interno" al pie) sigue siendo la forma normal de consultarlos; "Emitir version oficial" genera ademas un PDF con logo, numero correlativo por tipo y anio (AC-000001-2026, OM-000001-2026), codigo de verificacion (12 caracteres de un SHA-256 del contenido y el numero), lineas de firma y sello (Secretario Academico / Director General) y nota de validez. El PDF queda guardado como snapshot inmutable (`documentos_emitidos`, migracion V10, mismo criterio que las fichas): si una nota cambia despues, el documento emitido conserva lo que se firmo. El historial ("Documentos emitidos") permite reabrirlo, anularlo (solo administrador, con motivo; el archivo no se borra) y verificar un papel por su numero y codigo. Cualquier usuario autenticado puede emitir y consultar.
- **Visor de PDF nativo de JavaFX (`VisorPdf`) en lugar de `JRViewer` + `SwingNode`**: la vista previa de la ficha incrustaba el visor Swing de JasperReports, y con el escalado de pantalla de Windows su barra de herramientas se recortaba (faltaban botones) y la pagina salia desfasada; no tenia arreglo estable porque es un problema de mezclar Swing y JavaFX. Ahora la ficha se convierte a PDF y se muestra con PDFBox en un visor propio: paginas en un solo desplazamiento continuo dibujadas en un hilo aparte y a la resolucion real de la pantalla (nitidas con escalado del 125-150%), barra completa (guardar copia, imprimir con el dialogo del sistema, primera/anterior/siguiente/ultima pagina o ir a una, acercar, alejar, ajustar al ancho o a la pagina completa), Ctrl+rueda para zoom, Ctrl+P y Ctrl+S. Es reutilizable: tambien muestra la vista previa de los reportes y reabre los documentos oficiales emitidos dentro de la aplicacion. Tras confirmar una ficha se muestra el PDF oficial tal como quedo guardado (el snapshot), no una regeneracion.
- **El logo de la institucion es la identidad visual de la app** (`IdentidadVisual`): una sola fuente (el logo configurado en "Configuracion de la institucion", leido sin exigir sesion para que tambien lo use el login) de la que salen el logo del menu lateral (reemplaza al cuadro "S" azul, que queda como valor por defecto), el logo del login y el icono de TODAS las ventanas (barra de titulo, barra de tareas, Alt+Tab y los cuadros de dialogo). El icono de ventana se entrega en 7 tamanos (16 a 256 px), cada uno cuadrado con el logo centrado y sin deformarse sobre fondo transparente, para que Windows elija el que mejor encaja; sin logo se dibuja un icono por defecto. Al cambiar el logo todo se actualiza en el momento, sin reiniciar. El icono del propio `SIGFA.exe`, del acceso directo y del instalador no puede cambiar en caliente (es un recurso del ejecutable): `scripts/build-installer.ps1` genera un `.ico` multitamano (PNG de 16 a 256) desde el logo configurado (o `-Logo ruta`) y lo pasa a `jpackage --icon`; tras cambiar el logo hay que reconstruir para que el .exe lo refleje.
- **Los iconos de ventana se dibujan con AWT, no con `Canvas.snapshot`**: la primera version creaba los iconos con un `Canvas` de JavaFX; los tests pasaban (la lista de iconos de la ventana estaba llena) pero Windows ignoraba esas imagenes y la barra de titulo seguia mostrando el icono generico de Java. Se comprobo preguntandole a Windows (mensaje WM_GETICON): una `Image` normal o una creada con `SwingFXUtils.toFXImage` si se asigna, la sacada de un snapshot no. Por eso `IdentidadVisual` dibuja con `BufferedImage` (reduccion por mitades + paso bicubico) y `IdentidadVisualTest` incluye pruebas que muestran una ventana real y verifican con WM_GETICON (via JNA) que Windows tiene el icono asignado.
- **Fondo del login cargable por la institucion** (migracion V11, columna `instituciones.fondo_login_path`; `InstitucionService.actualizarFondoLogin/quitarFondoLogin`, solo ADMIN, png/jpg, <=15 MB, >=640x360): `IdentidadVisual` calcula la luminancia media de la imagen y le dibuja un velo (blanco si la foto es clara, azul oscuro si es oscura; 55 %), de modo que las letras (oscuras o blancas) siempre contrastan. El fondo se aplica por CSS en linea (`-fx-background-image` + `cover`) y NO con `setBackground()`, porque la hoja de estilos (`-fx-background-color`) pisa el fondo puesto por codigo; los tests de estructura no lo detectaron y se verifico con capturas reales de la ventana (fondo claro y oscuro). Sin imagen, se usa el fondo oscuro de siempre.
- **Cuadro de honor por especialidad** (`ReporteService.cuadroDeHonor`): un solo reporte/PDF para un periodo con una franja por especialidad (todas, incluso las que no tienen notas, que lo dicen) y debajo sus 3 primeros lugares. Compiten juntos todos los ciclos de la especialidad con el promedio ponderado por creditos de las notas del periodo (columna Ciclo = el mas alto con notas); mismas reglas del orden de merito (solo trayectorias activas, empates comparten lugar 1-2-2-4, observacion de desaprobados/faltantes). Para dibujar las franjas `TablaReporte` gano un campo `secciones` (indices de filas-titulo) que el PDF, el Excel y la pantalla pintan como franja de ancho completo; el constructor anterior se conserva, asi que los demas reportes no cambian. No pide programa ni plan (`Tipo.usaPlan`). Por ahora solo version interna (no se emite como documento oficial numerado).
