package pe.edu.sigfa.ficha.service;

import net.sf.jasperreports.engine.JasperPrint;

import pe.edu.sigfa.ficha.domain.FichaGenerada;

/**
 * Resultado de {@link FichaService#confirmarYGuardar}: el registro
 * historico ya persistido (con su correlativo) y el PDF recien renderizado
 * con ese mismo numero, listo para mostrarse en el visor sin reabrir el
 * archivo desde disco.
 */
public record FichaConfirmada(FichaGenerada registro, JasperPrint print) {
}
