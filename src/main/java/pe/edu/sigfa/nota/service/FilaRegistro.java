package pe.edu.sigfa.nota.service;

import pe.edu.sigfa.nota.domain.RegistroAcademico;
import pe.edu.sigfa.programa.domain.PlanCurso;

/** @param registro null significa "sin registro" para ese curso en ese periodo. */
public record FilaRegistro(PlanCurso planCurso, RegistroAcademico registro) {
}
