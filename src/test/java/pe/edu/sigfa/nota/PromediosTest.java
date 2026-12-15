package pe.edu.sigfa.nota;

import org.junit.jupiter.api.Test;

import pe.edu.sigfa.nota.service.Promedios;

import static org.assertj.core.api.Assertions.assertThat;

class PromediosTest {

    @Test
    void elPromedioSeCortaALosDosPrimerosDecimalesSinRedondear() {
        assertThat(Promedios.truncar2(95.5, 6)).isEqualTo(15.91);    // 15.9166...: redondeado seria 15.92
        assertThat(Promedios.truncar2(100, 7)).isEqualTo(14.28);     // 14.2857...: redondeado seria 14.29
        assertThat(Promedios.truncar2(56, 3)).isEqualTo(18.66);      // 18.6666...: redondeado seria 18.67
        assertThat(Promedios.truncar2(1.999, 1)).isEqualTo(1.99);
    }

    @Test
    void unPromedioExactoNoSePierdeUnCentesimoPorLaComaFlotante() {
        assertThat(Promedios.truncar2(72.1, 5)).isEqualTo(14.42);
        assertThat(Promedios.truncar2(15.83 * 3, 3)).isEqualTo(15.83);
        assertThat(Promedios.truncar2(150, 10)).isEqualTo(15.0);
    }
}
