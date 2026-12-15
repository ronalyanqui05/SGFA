package pe.edu.sigfa.seed;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import pe.edu.sigfa.SigfaApplication;
import pe.edu.sigfa.institucion.service.InstitucionService;
import pe.edu.sigfa.programa.domain.Ciclo;
import pe.edu.sigfa.programa.domain.Curso;
import pe.edu.sigfa.programa.domain.PlanEstudio;
import pe.edu.sigfa.programa.domain.ProgramaEstudio;
import pe.edu.sigfa.programa.repository.CicloRepository;
import pe.edu.sigfa.programa.repository.CursoRepository;
import pe.edu.sigfa.programa.repository.PlanCursoRepository;
import pe.edu.sigfa.programa.repository.PlanEstudioRepository;
import pe.edu.sigfa.programa.repository.ProgramaEstudioRepository;
import pe.edu.sigfa.programa.service.CicloService;
import pe.edu.sigfa.programa.service.CursoService;
import pe.edu.sigfa.programa.service.PlanCursoService;
import pe.edu.sigfa.programa.service.PlanEstudioService;
import pe.edu.sigfa.programa.service.ProgramaEstudioService;
import pe.edu.sigfa.usuario.domain.RolUsuario;
import pe.edu.sigfa.usuario.domain.Usuario;
import pe.edu.sigfa.usuario.repository.UsuarioRepository;
import pe.edu.sigfa.usuario.service.SesionActual;

/**
 * Script de carga inicial de UNA SOLA VEZ (no forma parte de la app):
 * institucion + 6 programas + 6 planes + ciclos I-X + los cursos de
 * Matematica ciclos I-V (unico set con creditos completos al momento de
 * escribirlo). Corre contra la base de datos REAL del usuario (no una de
 * prueba): reutiliza los mismos servicios que usaria la UI, para que
 * quede con la misma validacion y auditoria que una carga manual. Se
 * borra despues de ejecutarse.
 */
public class SeedInicial {

    private static final String[] ROMANOS = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

    public static void main(String[] args) {
        ConfigurableApplicationContext ctx = new SpringApplicationBuilder(SigfaApplication.class)
                .web(WebApplicationType.NONE)
                .run(args);
        try {
            ejecutar(ctx);
        } finally {
            ctx.close();
        }
    }

    private static void ejecutar(ConfigurableApplicationContext ctx) {
        UsuarioRepository usuarioRepository = ctx.getBean(UsuarioRepository.class);
        SesionActual sesionActual = ctx.getBean(SesionActual.class);
        Usuario admin = usuarioRepository.findAll().stream()
                .filter(u -> u.getRol() == RolUsuario.ADMIN)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No existe un usuario ADMIN en la base de datos."));
        sesionActual.iniciar(admin);
        System.out.println("Autenticado como: " + admin.getUsername());

        InstitucionService institucionService = ctx.getBean(InstitucionService.class);
        if (institucionService.obtenerPrincipal().isEmpty()) {
            institucionService.guardar("Escuela de Educacion Superior Pedagogica Publica \"Juliaca\"",
                    "EESPP Juliaca", null, null, null);
            System.out.println("Institucion creada.");
        } else {
            System.out.println("Institucion ya existia, no se modifica.");
        }

        ProgramaEstudioRepository programaEstudioRepository = ctx.getBean(ProgramaEstudioRepository.class);
        ProgramaEstudioService programaEstudioService = ctx.getBean(ProgramaEstudioService.class);
        PlanEstudioRepository planEstudioRepository = ctx.getBean(PlanEstudioRepository.class);
        PlanEstudioService planEstudioService = ctx.getBean(PlanEstudioService.class);
        CicloRepository cicloRepository = ctx.getBean(CicloRepository.class);
        CicloService cicloService = ctx.getBean(CicloService.class);
        CursoRepository cursoRepository = ctx.getBean(CursoRepository.class);
        CursoService cursoService = ctx.getBean(CursoService.class);
        PlanCursoService planCursoService = ctx.getBean(PlanCursoService.class);
        PlanCursoRepository planCursoRepository = ctx.getBean(PlanCursoRepository.class);

        record ProgDef(String codigo, String nombre) {
        }
        List<ProgDef> programas = List.of(
                new ProgDef("EI", "Educacion Inicial"),
                new ProgDef("EP", "Educacion Primaria"),
                new ProgDef("SEC-COM", "Educacion Secundaria - Especialidad Comunicacion"),
                new ProgDef("SEC-MAT", "Educacion Secundaria - Especialidad Matematica"),
                new ProgDef("SEC-CYT", "Educacion Secundaria - Especialidad Ciencia y Tecnologia"),
                new ProgDef("SEC-CCS", "Educacion Secundaria - Especialidad Ciudadania y Ciencias Sociales"));

        Map<String, ProgramaEstudio> programasPorCodigo = new LinkedHashMap<>();
        for (ProgDef pd : programas) {
            ProgramaEstudio programa = programaEstudioRepository.findByCodigo(pd.codigo())
                    .orElseGet(() -> programaEstudioService.crear(pd.codigo(), pd.nombre(), null, 10));
            programasPorCodigo.put(pd.codigo(), programa);
            System.out.println("Programa: " + pd.codigo() + " - " + pd.nombre());
        }

        record PlanDef(String progCodigo, String planCodigo, String planNombre) {
        }
        List<PlanDef> planes = List.of(
                new PlanDef("EI", "DCBN2019-EI", "DCBN 2019 - Educacion Inicial"),
                new PlanDef("EP", "DCBN2019-EP", "DCBN 2019 - Educacion Primaria"),
                new PlanDef("SEC-COM", "DCBN2020-COM", "DCBN 2020 - Secundaria Comunicacion"),
                new PlanDef("SEC-MAT", "DCBN2020-MAT", "DCBN 2020 - Secundaria Matematica"),
                new PlanDef("SEC-CYT", "DCBN2020-CYT", "DCBN 2020 - Secundaria Ciencia y Tecnologia"),
                new PlanDef("SEC-CCS", "DCBN2020-CCS", "DCBN 2020 - Secundaria Ciudadania y Ciencias Sociales"));

        Map<String, PlanEstudio> planesPorCodigo = new LinkedHashMap<>();
        for (PlanDef pd : planes) {
            ProgramaEstudio programa = programasPorCodigo.get(pd.progCodigo());
            PlanEstudio plan = planEstudioRepository.findByProgramaIdAndCodigo(programa.getId(), pd.planCodigo())
                    .orElseGet(() -> planEstudioService.crear(programa.getId(), pd.planCodigo(), pd.planNombre(), null, null));
            planesPorCodigo.put(pd.planCodigo(), plan);
            System.out.println("Plan: " + pd.planCodigo() + " - " + pd.planNombre());
        }

        Map<String, Map<Integer, Ciclo>> ciclosPorPlan = new LinkedHashMap<>();
        for (PlanEstudio plan : planesPorCodigo.values()) {
            Map<Integer, Ciclo> ciclosDelPlan = new LinkedHashMap<>();
            for (int numero = 1; numero <= 10; numero++) {
                int n = numero;
                Ciclo ciclo = cicloRepository.findByPlanEstudioIdAndNumero(plan.getId(), n)
                        .orElseGet(() -> cicloService.crear(plan.getId(), n, "Ciclo " + ROMANOS[n - 1], n));
                ciclosDelPlan.put(numero, ciclo);
            }
            ciclosPorPlan.put(plan.getCodigo(), ciclosDelPlan);
            System.out.println("Ciclos I-X creados/verificados para plan " + plan.getCodigo());
        }

        // Catalogo de cursos existentes por nombre exacto, para reutilizar
        // el mismo Curso cuando el nombre se repite (p.ej. un curso de
        // formacion general compartido entre varias especialidades, o el
        // mismo curso de ingles repetido tal cual en dos ciclos seguidos
        // del pedido original -- no se "corrige" a I/II porque no se debe
        // modificar el nombre dado).
        Map<String, Curso> cursosPorNombre = new LinkedHashMap<>();
        cursoRepository.findAll().forEach(c -> cursosPorNombre.put(c.getNombre(), c));

        record CursoDef(int ciclo, String nombre, int creditos, boolean obligatorio) {
            CursoDef(int ciclo, String nombre, int creditos) {
                this(ciclo, nombre, creditos, true);
            }
        }

        List<CursoDef> cursosMatematica = List.of(
                // Ciclo I
                new CursoDef(1, "Lectura y Escritura en la Educacion Superior", 3),
                new CursoDef(1, "Resolucion de Problemas Matematicos I", 3),
                new CursoDef(1, "Historia, Sociedad y Diversidad", 3),
                new CursoDef(1, "Desarrollo Personal", 5),
                new CursoDef(1, "Practica e Investigacion I", 5),
                new CursoDef(1, "Educacion y Sociedad en el siglo XXI", 4),
                // Ciclo II
                new CursoDef(2, "Comunicacion Oral en la Educacion Superior", 3),
                new CursoDef(2, "Resolucion de Problemas Matematicos II", 3),
                new CursoDef(2, "Ciencia y Epistemologia", 3),
                new CursoDef(2, "Practica e Investigacion II", 5),
                new CursoDef(2, "Las Adolescencias: Desarrollo, Cambios e Identidades", 5),
                new CursoDef(2, "Planificacion, Mediacion y Evaluacion de los Aprendizajes I", 5),
                // Ciclo III
                new CursoDef(3, "Arte, Creatividad y Aprendizaje", 3),
                new CursoDef(3, "Ingles para Principiantes / Beginner English (A1)", 3),
                new CursoDef(3, "Practica e Investigacion III", 5),
                new CursoDef(3, "Adolescencia y Aprendizajes", 3),
                new CursoDef(3, "Principios de la Didactica de la Matematica", 3),
                new CursoDef(3, "Cognicion y sus Fundamentos para el Aprendizaje y la Ensenanza", 3),
                new CursoDef(3, "Variaciones y sus Fundamentos para el Aprendizaje y la Ensenanza I", 3),
                // Ciclo IV
                new CursoDef(4, "Deliberacion y Participacion", 3),
                new CursoDef(4, "Ingles para Principiantes / Beginner English (A1)", 3),
                new CursoDef(4, "Practica e Investigacion IV", 5),
                new CursoDef(4, "Educacion Sexual Integral", 3),
                new CursoDef(4, "Planificacion, Mediacion y Evaluacion de los Aprendizajes II", 3),
                new CursoDef(4, "Gestion de Datos y sus Fundamentos para el Aprendizaje y la Ensenanza", 3),
                new CursoDef(4, "Algebra como Herramienta Modeladora", 3),
                // Ciclo V
                new CursoDef(5, "Literatura y Sociedad en Contextos Diversos", 3),
                new CursoDef(5, "Practica e Investigacion V", 5),
                new CursoDef(5, "Culturas Escolares y Cambio Educativo", 3),
                new CursoDef(5, "Forma, Movimiento y Localizacion y sus Fundamentos para el Aprendizaje y la Ensenanza I", 3),
                new CursoDef(5, "Incertidumbre y sus Fundamentos para el Aprendizaje y la Ensenanza", 3),
                new CursoDef(5, "Cantidad y sus Fundamentos para el Aprendizaje y la Ensenanza I", 3),
                new CursoDef(5, "Electivo 1", 3, false));

        PlanEstudio planMatematica = planesPorCodigo.get("DCBN2020-MAT");
        Map<Integer, Ciclo> ciclosMatematica = ciclosPorPlan.get("DCBN2020-MAT");
        Map<Integer, Integer> contadorPorCiclo = new LinkedHashMap<>();
        int creadosNuevos = 0;
        int reutilizados = 0;
        int enlacesCreados = 0;

        for (CursoDef cd : cursosMatematica) {
            Curso curso = cursosPorNombre.get(cd.nombre());
            if (curso == null) {
                int siguiente = contadorPorCiclo.merge(cd.ciclo(), 1, Integer::sum);
                String codigo = "MAT-C" + cd.ciclo() + "-" + String.format("%02d", siguiente);
                curso = cursoService.crear(codigo, cd.nombre(), cd.creditos(), null, null);
                cursosPorNombre.put(cd.nombre(), curso);
                creadosNuevos++;
            } else {
                reutilizados++;
            }

            Ciclo ciclo = ciclosMatematica.get(cd.ciclo());
            boolean yaAsignado = planCursoRepository
                    .existsByPlanEstudioIdAndCicloIdAndCursoId(planMatematica.getId(), ciclo.getId(), curso.getId());
            if (!yaAsignado) {
                planCursoService.asignar(planMatematica.getId(), ciclo.getId(), curso.getId(), 1, cd.obligatorio());
                enlacesCreados++;
            }
        }

        System.out.println();
        System.out.println("=== RESUMEN ===");
        System.out.println("Cursos nuevos creados: " + creadosNuevos);
        System.out.println("Cursos reutilizados (nombre repetido): " + reutilizados);
        System.out.println("Asignaciones curso-ciclo (plan_cursos) creadas: " + enlacesCreados);
        System.out.println("Listo.");
    }
}
