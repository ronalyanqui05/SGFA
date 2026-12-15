package pe.edu.sigfa.backup.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Respaldo automatico: uno al abrir SIGFA (si todavia no hay uno de hoy) y otro al cerrarlo. Un fallo aqui nunca debe
 * impedir abrir ni cerrar la aplicacion, por eso solo se registra en el log. Se apaga con
 * {@code sigfa.backup.auto=false} (las pruebas lo hacen en src/test/resources/application.properties).
 */
@Component
@ConditionalOnProperty(name = "sigfa.backup.auto", havingValue = "true", matchIfMissing = true)
public class BackupAutomatico {

    private static final Logger log = LoggerFactory.getLogger(BackupAutomatico.class);

    private final BackupService backupService;

    public BackupAutomatico(BackupService backupService) {
        this.backupService = backupService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void alAbrir() {
        ejecutar(true, "apertura");
    }

    @EventListener(ContextClosedEvent.class)
    public void alCerrar() {
        ejecutar(false, "cierre");
    }

    private void ejecutar(boolean soloSiNoHayDeHoy, String momento) {
        try {
            backupService.respaldarAutomatico(soloSiNoHayDeHoy)
                    .ifPresent(p -> log.info("Respaldo automatico de {}: {}", momento, p.getFileName()));
        } catch (RuntimeException e) {
            log.warn("No se pudo hacer el respaldo automatico de {}: {}", momento, e.getMessage());
        }
    }
}
