package pe.edu.sigfa.backup;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import pe.edu.sigfa.backup.service.BackupService;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class BackupAutomaticoTest {

    @BeforeAll
    static void home() throws IOException {
        System.setProperty("sigfa.home-dir", Files.createTempDirectory("sigfa-bkauto-test-home-").toString());
    }

    @Autowired
    BackupService backupService;
    @Value("${sigfa.backups-dir}")
    String backupsDir;

    private long contarAutomaticos() throws IOException {
        try (Stream<Path> s = Files.list(Path.of(backupsDir))) {
            return s.filter(p -> p.getFileName().toString().startsWith("sigfa_auto_")).count();
        }
    }

    @Test
    void creaUnoPorDiaYRotaConservandoLosUltimos() throws IOException {
        // Sin sesion: debe funcionar igual (se usa al abrir y cerrar la app).
        Optional<Path> primero = backupService.respaldarAutomatico(true);
        assertThat(primero).isPresent();
        assertThat(Files.size(primero.get())).isPositive();

        // Ya hay uno de hoy: al abrir no crea otro.
        assertThat(backupService.respaldarAutomatico(true)).isEmpty();
        assertThat(contarAutomaticos()).isEqualTo(1);

        // Al cerrar (soloSiNoHayDeHoy=false) siempre crea, pero nunca pasa del limite.
        for (int i = 0; i < BackupService.AUTO_CONSERVAR + 5; i++) {
            assertThat(backupService.respaldarAutomatico(false)).isPresent();
        }
        assertThat(contarAutomaticos()).isEqualTo(BackupService.AUTO_CONSERVAR);
    }
}
